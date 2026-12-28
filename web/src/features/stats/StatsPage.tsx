// Insights: spending over a week, a month, a year or any range, against the
// usual pace; in a month, its budgets; and where the money went and came from.
import { useCallback, useEffect, useRef, useState } from 'react';
import { byMainCategory, withSubcategories } from '../../categories';
import { api, errorMessage, type Budget, type RecurringMonth, type Stats } from '../../api';
import { PaceChart, ShareBar } from '../../components/charts';
import { CategoryIcon } from '../../components/Icon';
import { addMonths, dayKey, formatCompact, formatMonth } from '../../money';
import { useTabLine } from '../../motion';
import { Figure } from '../../components/Figure';
import { href, navigate, type Route } from '../../router';
import { useWallet } from '../../wallet';
import { t, tn, type Key } from '../../i18n';
import { locale } from '../../language';
import { Budgets } from '../budgets/Budgets';
import { StepButtons } from '../records/RecordsPage';

type Span = 'week' | 'month' | 'year' | 'custom';
const spans: { span: Span; label: Key }[] = [
  { span: 'week', label: 'Week' },
  { span: 'month', label: 'Month' },
  { span: 'year', label: 'Year' },
  { span: 'custom', label: 'Range' },
];

const previousLabel: Record<Span, Key> = { week: 'Previous week', month: 'Previous month', year: 'Previous year', custom: 'Previous period' };
const nextLabel: Record<Span, Key> = { week: 'Next week', month: 'Next month', year: 'Next year', custom: 'Next period' };

/** A period: from is its first moment, to the first moment after it (local time). */
interface Period {
  span: Span;
  from: Date;
  to: Date;
}

export function StatsPage({ route }: { route: Route }) {
  const w = useWallet();
  const p = route.params;
  const period = periodFrom(p);
  const account = Number(p.get('account')) || undefined;
  const days = elapsedDays(period);
  const length = lengthInDays(period);
  const ongoing = days > 0 && days < length;
  // Budgets are a month's, and count every account.
  const budgeting = period.span === 'month' && days > 0 && !account;
  // The month in progress, across all accounts, also shows where it's heading.
  const ahead = period.span === 'month' && ongoing && !account;
  const key = `${period.from.getTime()}-${period.to.getTime()}-${days}-${account}`;
  const [shown, setShown] = useState<{ key: string; span: Span; from: number; account?: number; stats: Loaded } | null>(() => {
    const s = seenStats(period, account);
    return s ? { key, span: period.span, from: period.from.getTime(), account, stats: s } : null;
  });
  const [loading, setLoading] = useState(() => !seenStats(period, account));
  const [budgets, setBudgets] = useState<Budget[]>(() => api.seen.budgets() ?? []);
  const [recurring, setRecurring] = useState<RecurringMonth | null>(() => api.seen.recurring()?.month ?? null);
  const [error, setError] = useState('');

  const loadBudgets = useCallback(() => {
    api.budgets().then(setBudgets, (err) => setError(errorMessage(err)));
  }, []);
  useEffect(() => {
    if (budgeting) loadBudgets();
  }, [budgeting, loadBudgets]);
  useEffect(() => {
    // Asked again with the figures: a record added may be a bill paid.
    if (ahead) api.recurring().then((o) => setRecurring(o.month), () => {});
  }, [ahead, shown?.stats.now]);

  useEffect(() => {
    let current = true;
    const cached = seenStats(period, account);
    if (cached) {
      setShown({ key, span: period.span, from: period.from.getTime(), account, stats: cached });
      setLoading(false);
    } else {
      setLoading(true);
    }
    const ask = (q: Period) => api.stats(q.from, q.to, account);
    Promise.all(statsPeriods(period).map(ask)).then(
      (answers) => {
        if (!current) return;
        setShown({ key, span: period.span, from: period.from.getTime(), account, stats: loaded(answers) });
        setLoading(false);
        setError('');
        // Load the periods either side, so stepping to them is instant.
        const neighbours = [shift(period, -1), shift(period, 1)].filter((q) => q.from <= new Date());
        for (const q of neighbours) prefetchStats(q, account);
      },
      (err) => {
        if (!current) return;
        setLoading(false);
        setError(errorMessage(err));
      },
    );
    return () => {
      current = false;
    };
    // The key holds everything the request depends on.
  }, [key]);

  function go(next: Period, acct = account) {
    const params: Record<string, string | number> = { span: next.span, start: dayKey(next.from) };
    if (next.span === 'custom') params.end = dayKey(addDays(next.to, -1));
    if (acct) params.account = acct;
    navigate('stats', params);
  }

  function changeSpan(span: Span) {
    // Keep looking at today if it's in view, else where the period starts.
    const now = new Date();
    const anchor = now >= period.from && now < period.to ? now : period.from;
    if (span === 'custom') go({ span, from: period.from, to: period.to });
    else go(periodAt(span, anchor));
  }

  const prevHeaderRef = useRef<{ span: Span; from: number } | null>(null);
  const titleStepClass = (() => {
    const prev = prevHeaderRef.current;
    const fromMs = period.from.getTime();
    if (!prev) return 'step-in-fade';
    if (prev.span === period.span) {
      if (prev.from === fromMs) return '';
      return fromMs > prev.from ? 'step-in-right' : 'step-in-left';
    }
    return 'step-in-fade';
  })();
  useEffect(() => {
    prevHeaderRef.current = { span: period.span, from: period.from.getTime() };
  }, [period.span, period.from]);

  const prevShownRef = useRef<{ key: string; span: Span; from: number; account?: number } | null>(null);
  const stepClass = (() => {
    const prev = prevShownRef.current;
    if (!shown || !prev || prev.key === shown.key) return '';
    if (prev.span === shown.span && prev.account === shown.account) {
      if (prev.from === shown.from) return '';
      return shown.from > prev.from ? 'step-in-right' : 'step-in-left';
    }
    return 'step-in-fade';
  })();
  useEffect(() => {
    if (shown) prevShownRef.current = { key: shown.key, span: shown.span, from: shown.from, account: shown.account };
  }, [shown]);

  const tabs = useTabLine<HTMLDivElement>(period.span);
  const stats = shown?.stats ?? null;
  const s = stats?.now;
  const active = (stats?.past ?? []).filter((p) => p.days.length > 0).map((p) => byMainCategory(p, w.categories));
  const usual = active.length > 0 ? Math.round(active.reduce((sum, p) => sum + p.spent, 0) / active.length) : null;
  const spending = s ? tally(byMainCategory(s, w.categories), 'expense', active) : [];
  const income = s ? tally(byMainCategory(s, w.categories), 'income', []) : [];
  const chart = stats ? pace(period, stats.now, stats.earlier) : null;
  // Records are listed a month at a time.
  const month = period.span === 'month' ? dayKey(period.from).slice(0, 7) : undefined;

  return (
    <section className="stack loose wide">
      <header className="page-head">
        <h1>{t('Insights')}</h1>
        {/* Which accounts count: all of them unless one is picked. */}
        <select
          aria-label={t('Account')}
          className={account ? 'quiet-select set' : 'quiet-select'}
          value={account ?? ''}
          onChange={(e) => go(period, Number(e.target.value) || undefined)}
        >
          <option value="">{t('All accounts')}</option>
          {w.accounts.map((a) => (
            <option key={a.id} value={a.id}>
              {a.name}
            </option>
          ))}
        </select>
      </header>

      <div className="columns even">
        <div>
          <div className="insight-head">
            <div className="tabs" role="radiogroup" aria-label={t('Period')} ref={tabs}>
              {spans.map((o) => (
                <label key={o.span} className={period.span === o.span ? 'on' : ''}>
                  <input type="radio" name="span" value={o.span} checked={period.span === o.span} onChange={() => changeSpan(o.span)} />
                  {t(o.label)}
                </label>
              ))}
            </div>
            {period.span === 'custom' ? (
              <div className="range-picker panel-reveal">
                <label>
                  <span className="muted small">{t('From')}</span>
                  <input
                    type="date"
                    value={dayKey(period.from)}
                    max={dayKey(addDays(period.to, -1))}
                    onChange={(e) => e.target.value && go({ ...period, from: parseDay(e.target.value) })}
                  />
                </label>
                <label>
                  <span className="muted small">{t('To')}</span>
                  <input
                    type="date"
                    value={dayKey(addDays(period.to, -1))}
                    min={dayKey(period.from)}
                    onChange={(e) => e.target.value && go({ ...period, to: addDays(parseDay(e.target.value), 1) })}
                  />
                </label>
              </div>
            ) : (
              <div className="month-picker">
                <h2 key={`${period.span}-${period.from.getTime()}`} className={titleStepClass}>
                  {periodTitle(period)}
                </h2>
                <StepButtons
                  previous={t(previousLabel[period.span])}
                  next={t(nextLabel[period.span])}
                  last={period.to > new Date()}
                  onPrevious={() => go(shift(period, -1))}
                  onNext={() => go(shift(period, 1))}
                />
              </div>
            )}
            {error && (
              <p role="alert" className="error">
                {error}
              </p>
            )}
            <div className={loading && stats ? 'insight-figure loading-stale' : 'insight-figure'}>
              <span className="muted small">{t('Spent')}</span>
              <span className={s ? 'hero-figure' : 'hero-figure pending'}>
                <Figure key={s ? 'known' : 'loading'} id={s ? 'insights' : undefined} amount={s?.spent ?? 0} />
              </span>
              <Verdict spent={s?.spent} usual={usual} ongoing={ongoing} loading={!stats} />
            </div>
          </div>

          {/* Drawn again for each period: the line runs up to today. */}
          <div className={loading && stats ? 'loading-stale' : undefined} key={shown?.key ?? 'loading'}>
            <PaceChart
              spent={chart?.spent ?? []}
              usual={chart?.usual ?? null}
              labelFor={(i) => dayLabel(chart!.days, i)}
              tick={(i, step) => dayTick(period, chart!.days, i, step)}
              spentKey={ongoing ? t(thisPeriod[period.span]) : t('Spent')}
              usualKey={t('Usual, {last}', { last: lastPeriods(period.span, chart?.periods ?? 0, length) })}
              label={t('Spending added up day by day, against the usual pace')}
              hint={t('Point at a day to see what was spent by then.')}
              format={(n) => w.money(n)}
              compact={(n) => formatCompact(n, w.settings)}
            />
          </div>

          <p className={loading && stats ? 'figs loading-stale' : 'figs'}>
            <span>
              <span className="muted small">{t('Per day')}</span>
              <strong>{s && days > 0 ? w.money(Math.round(s.spent / days)) : '–'}</strong>
            </span>
            {/* Income and net say nothing new without income. */}
            {s && s.income > 0 && (
              <>
                <span>
                  <span className="muted small">{t('Income')}</span>
                  <strong className="income">{w.money(s.income)}</strong>
                </span>
                <span>
                  <span className="muted small">{t('Net')}</span>
                  <strong>{w.money(s.income - s.spent, true)}</strong>
                </span>
              </>
            )}
          </p>

          {budgeting && s && month && (
            <Budgets
              budgets={budgets}
              spentOn={(b) => budgetSpentIn(s, b, w.categories)}
              month={month}
              today={new Date() < period.to ? { day: days, of: length } : undefined}
              heading={
                ahead && headingFor(s, recurring, days, period) > 0
                  ? {
                      label: t('{month} is heading for about', { month: period.from.toLocaleDateString(locale(), { month: 'long' }) }),
                      amount: headingFor(s, recurring, days, period),
                    }
                  : undefined
              }
              open={p.has('budgets')}
              onChanged={loadBudgets}
            />
          )}
        </div>

        <div key={`lists-${shown?.key ?? 'loading'}`} className={[stepClass, loading && stats ? 'loading-stale' : ''].filter(Boolean).join(' ')}>
          <section>
            <h2>{t('Where it went')}</h2>
            {s === undefined ? (
              <p className="muted">{t('Loading…')}</p>
            ) : s.spent === 0 && spending.length === 0 ? (
              <p className="muted">{t('No spending recorded in this period.')}</p>
            ) : (
              <>
                <ShareBar parts={spending.filter((c) => c.amount > 0).map((c) => ({ key: c.key, color: w.category(c.id)?.color, amount: c.amount }))} />
                <Tally items={spending} compared={usual !== null} month={month} account={account} label={t('Spending by category')} />
              </>
            )}
          </section>
          {income.length > 0 && (
            <section>
              <h2>{t('Where it came from')}</h2>
              <Tally items={income} compared={false} month={month} account={account} label={t('Income by category')} />
            </section>
          )}
        </div>
      </div>
    </section>
  );
}

const thisPeriod: Record<Span, Key> = { week: 'This week', month: 'This month', year: 'This year', custom: 'This period' };

/** How the spending compares: with the average of up to three periods before, each up to the same point. */
function Verdict({ spent, usual, ongoing, loading }: { spent?: number; usual: number | null; ongoing: boolean; loading: boolean }) {
  if (loading || spent === undefined) return <span className="verdict" />;
  if (usual === null) return <span className="verdict">{t('Nothing earlier to compare with yet')}</span>;
  const ratio = usual > 0 ? spent / usual - 1 : spent > 0 ? 1 : 0;
  const pct = Math.round(Math.abs(ratio) * 100);
  if (Math.abs(ratio) <= usualBand)
    return <span className="verdict">{ongoing ? t('About as much as usual by now') : t('About as much as usual')}</span>;
  if (ratio > 0)
    return <span className="verdict">{ongoing ? t('{pct}% more than usual by now', { pct }) : t('{pct}% more than usual', { pct })}</span>;
  return <span className="verdict less">{ongoing ? t('{pct}% less than usual by now', { pct }) : t('{pct}% less than usual', { pct })}</span>;
}

/** Within this share of usual counts as "about as much". */
const usualBand = 0.1;

interface TallyItem {
  key: string;
  /** null: no category. */
  id: number | null;
  amount: number;
  /** What it usually comes to by this point. */
  usual: number;
}

/**
 * Each main category, its subcategories counted in, the largest first; then
 * the ones that usually have something by now and don't yet.
 */
function tally(now: Stats, kind: 'expense' | 'income', past: Stats[]): TallyItem[] {
  const by = new Map<string, TallyItem>();
  const item = (id: number | null) => {
    const key = String(id);
    if (!by.has(key)) by.set(key, { key, id, amount: 0, usual: 0 });
    return by.get(key)!;
  };
  for (const c of now.categories) if (c.kind === kind) item(c.category_id).amount += c.amount;
  for (const p of past) for (const c of p.categories) if (c.kind === kind) item(c.category_id).usual += c.amount / past.length;
  const all = [...by.values()].map((i) => ({ ...i, usual: Math.round(i.usual) }));
  // Something bought once in a while isn't missed.
  const enough = all.reduce((sum, i) => sum + i.usual, 0) * 0.02;
  return all.filter((i) => i.amount > 0 || i.usual > enough).sort((a, b) => b.amount - a.amount || b.usual - a.usual);
}

/** Categories and their amounts: against their usual, or else as shares of the whole. */
function Tally({
  items,
  compared,
  month,
  account,
  label,
}: {
  items: TallyItem[];
  compared: boolean;
  /** YYYY-MM: rows open the month's records. */
  month?: string;
  account?: number;
  label: string;
}) {
  const w = useWallet();
  const total = items.reduce((sum, i) => sum + i.amount, 0);
  return (
    <ul className="tally" aria-label={label}>
      {items.map((i) => {
        const c = w.category(i.id);
        const diff = i.amount - i.usual;
        const row = (
          <>
            <CategoryIcon icon={c?.icon} name={c?.name} color={c?.color} payee={c ? undefined : ''} />
            <span className="grow">
              <strong>{c?.name ?? t('No category')}</strong>
              {compared && <span className="muted small">{t('Usually {amount}', { amount: w.money(i.usual) })}</span>}
            </span>
            <span className="record-side">
              <strong>{w.money(i.amount)}</strong>
              {compared && <span className="muted small">{diff === 0 ? t('Same') : w.money(diff, true)}</span>}
            </span>
            {!compared && <span className="share">{total ? Math.round((i.amount / total) * 100) : 0}%</span>}
          </>
        );
        return (
          <li key={i.key}>
            {month && i.amount > 0 ? (
              <a className="record" href={href('records', { category: i.id ?? 'none', month, ...(account ? { account } : {}) })}>
                {row}
              </a>
            ) : (
              <span className="record">{row}</span>
            )}
          </li>
        );
      })}
    </ul>
  );
}

/** What a month's spending comes to under a budget; a main category's counts its subcategories. */
function budgetSpentIn(s: Stats, b: Budget, categories: Parameters<typeof withSubcategories>[1]): number {
  if (b.category_id === null) return s.spent;
  const ids = withSubcategories(b.category_id, categories);
  return s.categories.filter((c) => c.kind === 'expense' && c.category_id !== null && ids.has(c.category_id)).reduce((sum, c) => sum + c.amount, 0);
}

/**
 * Where the month in progress is heading. Subscriptions and bills come once,
 * not every day: the rest of the spending goes on at its rate so far, and
 * they add what they still take.
 */
function headingFor(now: Stats, recurring: RecurringMonth | null, days: number, period: Period): number {
  const length = lengthInDays(period);
  const m = recurring?.start === dayKey(period.from) ? recurring : null;
  if (!m) return Math.round((now.spent / days) * length);
  return Math.round((Math.max(0, now.spent - m.paid) / days) * length) + m.paid + m.upcoming;
}

// ---------- Periods ----------

function addDays(d: Date, n: number): Date {
  return new Date(d.getFullYear(), d.getMonth(), d.getDate() + n);
}

/** YYYY-MM-DD as local midnight. */
function parseDay(s: string): Date {
  const [y, m, d] = s.split('-').map(Number);
  return new Date(y, m - 1, d);
}

function validDay(s: string | null): Date | null {
  if (!s || !/^\d{4}-\d{2}-\d{2}$/.test(s)) return null;
  const d = parseDay(s);
  return isNaN(d.getTime()) ? null : d;
}

/** The week (from Monday), month or year containing d. */
function periodAt(span: Exclude<Span, 'custom'>, d: Date): Period {
  if (span === 'week') {
    const from = addDays(new Date(d.getFullYear(), d.getMonth(), d.getDate()), -((d.getDay() + 6) % 7));
    return { span, from, to: addDays(from, 7) };
  }
  if (span === 'year') {
    const from = new Date(d.getFullYear(), 0, 1);
    return { span, from, to: addMonths(from, 12) };
  }
  const from = new Date(d.getFullYear(), d.getMonth(), 1);
  return { span, from, to: addMonths(from, 1) };
}

function periodFrom(p: URLSearchParams): Period {
  const span = (['week', 'month', 'year', 'custom'] as const).find((s) => s === p.get('span')) ?? 'month';
  const start = validDay(p.get('start')) ?? new Date();
  if (span !== 'custom') return periodAt(span, start);
  const end = validDay(p.get('end'));
  if (!validDay(p.get('start')) || !end) return { span, ...lastDays(30) };
  const [a, b] = end < start ? [end, start] : [start, end];
  return { span, from: a, to: addDays(b, 1) };
}

/** The last n days, today included. */
function lastDays(n: number): { from: Date; to: Date } {
  const now = new Date();
  const to = addDays(new Date(now.getFullYear(), now.getMonth(), now.getDate()), 1);
  return { from: addDays(to, -n), to };
}

function lengthInDays(p: Period): number {
  return Math.round((p.to.getTime() - p.from.getTime()) / 86_400_000);
}

/** The period n steps later (or earlier): the next week, month or year, or a range of the same length. */
function shift(p: Period, n: number): Period {
  if (p.span === 'week') return { ...p, from: addDays(p.from, 7 * n), to: addDays(p.to, 7 * n) };
  if (p.span === 'month') return { ...p, from: addMonths(p.from, n), to: addMonths(p.to, n) };
  if (p.span === 'year') return { ...p, from: addMonths(p.from, 12 * n), to: addMonths(p.to, 12 * n) };
  const len = lengthInDays(p);
  return { ...p, from: addDays(p.from, len * n), to: addDays(p.to, len * n) };
}

/** Days of the period so far: a period that is still going counts up to today. */
function elapsedDays(p: Period): number {
  const end = p.to < lastDays(1).to ? p.to : lastDays(1).to;
  return Math.max(0, Math.round((end.getTime() - p.from.getTime()) / 86_400_000));
}

const dayFormat: Intl.DateTimeFormatOptions = { year: 'numeric', month: 'short', day: 'numeric' };

/** "2026", or in Japanese 2026年. */
function yearName(d: Date): string {
  return d.toLocaleDateString(locale(), { year: 'numeric' });
}

function periodTitle(p: Period): string {
  if (p.span === 'month') return formatMonth(p.from);
  if (p.span === 'year') return yearName(p.from);
  return new Intl.DateTimeFormat(locale(), dayFormat).formatRange(p.from, addDays(p.to, -1));
}

/** The three periods before, each only up to the same point as this one. */
function comparedWith(p: Period): Period[] {
  const days = elapsedDays(p);
  return [1, 2, 3].map((n) => samePoint(shift(p, -n), days));
}

/**
 * The stats a period needs: its own, the three before up to the same point
 * (the trend), and, while it's going on, the three before whole (the chart's
 * usual pace to its end; once it's over, the trend's are those).
 */
function statsPeriods(p: Period): Period[] {
  const days = elapsedDays(p);
  const whole = days > 0 && days < lengthInDays(p) ? [1, 2, 3].map((n) => shift(p, -n)) : [];
  return [p, ...comparedWith(p), ...whole];
}

/** A period's stats ([now]), those of the trend ([past]) and of the chart's usual pace ([earlier]). */
interface Loaded {
  now: Stats;
  past: Stats[];
  earlier: Stats[];
}

/** The answers for statsPeriods, in its order. */
function loaded([now, ...rest]: Stats[]): Loaded {
  const past = rest.slice(0, 3);
  return { now, past, earlier: rest.length > 3 ? rest.slice(3) : past };
}

/** A period's stats and those it's compared with, if all were seen since the last change. */
function seenStats(p: Period, account?: number): Loaded | null {
  const seen = statsPeriods(p).map((q) => api.seen.stats(q.from, q.to, account));
  return seen.every((s) => s !== undefined) ? loaded(seen as Stats[]) : null;
}

/** Asks ahead for what a period's stats need; with no period, what Stats opens on (this month). */
export function prefetchStats(p: Period = periodAt('month', new Date()), account?: number) {
  for (const q of statsPeriods(p)) api.prefetch.stats(q.from, q.to, account);
}

/** The period cut off after its first n days. */
function samePoint(p: Period, n: number): Period {
  const end = addDays(p.from, n);
  return { ...p, to: end < p.to ? end : p.to };
}
/** "last 3 months", "last week", "last 2 30-day periods". */
function lastPeriods(span: Span, n: number, len: number): string {
  switch (span) {
    case 'week':
      return tn(n, 'last week', 'last {n} weeks');
    case 'month':
      return tn(n, 'last month', 'last {n} months');
    case 'year':
      return tn(n, 'last year', 'last {n} years');
    default:
      return tn(n, 'last {len}-day period', 'last {n} {len}-day periods', { len });
  }
}

// ---------- The chart ----------

/**
 * Spending added up day by day, against the usual pace: the average of the
 * periods before (newest first in earlier), each added up the same way, of
 * those with records by this point, as the verdict counts them. So on the last
 * day so far it's the verdict's usual. A shorter period stays at its total.
 */
function pace(p: Period, now: Stats, earlier: Stats[]) {
  const len = lengthInDays(p);
  const elapsed = elapsedDays(p);
  const days = Array.from({ length: len }, (_, i) => addDays(p.from, i));
  const totals = (from: Date, s: Stats) => {
    const index = new Map(Array.from({ length: len }, (_, i) => [dayKey(addDays(from, i)), i]));
    const out = new Array<number>(len).fill(0);
    for (const d of s.days) {
      const i = index.get(d.day);
      if (i !== undefined) out[i] += d.spent;
    }
    for (let i = 1; i < len; i++) out[i] += out[i - 1];
    return out;
  };
  const before = earlier.flatMap((s, n) => {
    const from = shift(p, -(n + 1)).from;
    const by = dayKey(addDays(from, elapsed));
    return s.days.some((d) => d.day >= dayKey(from) && d.day < by) ? [totals(from, s)] : [];
  });
  return {
    days,
    spent: totals(p.from, now).slice(0, elapsed),
    usual: before.length > 0 ? days.map((_, i) => Math.round(before.reduce((sum, b) => sum + b[i], 0) / before.length)) : null,
    periods: before.length,
  };
}

/** "Sat, Nov 14", with the year over longer periods. */
function dayLabel(days: Date[], i: number): string {
  return days[i].toLocaleDateString(
    locale(),
    days.length <= 62 ? { weekday: 'short', month: 'short', day: 'numeric' } : { year: 'numeric', month: 'short', day: 'numeric' },
  );
}

/** The axis label under day i: weekdays, day numbers, months or years, as the period's length allows. */
function dayTick(p: Period, days: Date[], i: number, step: number): string | null {
  const d = days[i];
  if (p.span === 'week') return d.toLocaleDateString(locale(), { weekday: 'short' });
  // Day numbers every 5 or 10 days, and where a range starts.
  if (days.length <= 62) return i === 0 || d.getDate() % (step < 14 ? 10 : 5) === 0 ? String(d.getDate()) : null;
  const last = days[days.length - 1];
  const months = (last.getFullYear() - days[0].getFullYear()) * 12 + last.getMonth() - days[0].getMonth() + 1;
  // A year's months by name, where each starts.
  if (months <= 12) return d.getDate() === 1 ? d.toLocaleDateString(locale(), { month: step * 30 >= 26 ? 'short' : 'narrow' }) : null;
  // Over longer ranges, where each year starts (every other one if they're close).
  if (d.getMonth() === 0 && d.getDate() === 1) return step * 365 >= 30 || d.getFullYear() % 2 === 0 ? String(d.getFullYear()) : null;
  return null;
}
