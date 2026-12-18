// Spending and income over a week, a month, a year or any range, compared
// with the period before.
import { useEffect, useRef, useState, type CSSProperties } from 'react';
import { byMainCategory, withSubcategories } from '../../categories';
import { api, errorMessage, type Budget, type RecurringMonth, type Stats } from '../../api';
import { CategoryBars, PaceChart, type BarItem } from '../../components/charts';
import { CategoryIcon, Icon, icons } from '../../components/Icon';
import { addMonths, dayKey, formatCompact, formatMonth } from '../../money';
import { Figure } from '../../components/Figure';
import { href, navigate, type Route } from '../../router';
import { useWallet } from '../../wallet';
import { t, tn, tx, type Key } from '../../i18n';
import { locale } from '../../language';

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
  const ongoing = days > 0 && days < lengthInDays(period);
  // The month in progress, across all accounts, also shows where it's heading.
  const ahead = period.span === 'month' && ongoing && !account;
  const key = `${period.from.getTime()}-${period.to.getTime()}-${days}-${account}`;
  const [shown, setShown] = useState<{ key: string; span: Span; from: number; account?: number; stats: Loaded } | null>(() => {
    const s = seenStats(period, account);
    return s ? { key, span: period.span, from: period.from.getTime(), account, stats: s } : null;
  });
  const [loading, setLoading] = useState(() => !seenStats(period, account));
  const [budgets, setBudgets] = useState<Budget[]>(() => api.seen.budgets() ?? []);
  const [recurring, setRecurring] = useState<{ month: RecurringMonth; count: number } | null>(() => recurringMonth(api.seen.recurring()));
  const [error, setError] = useState('');

  useEffect(() => {
    if (!ahead) return;
    api.budgets().then(setBudgets, () => {});
    // Asked again with the figures: a record added may be a bill paid.
    api.recurring().then((o) => setRecurring(recurringMonth(o)), () => {});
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

  const stats = shown?.stats ?? null;
  const s = stats?.now;
  const expenses = s ? categoryBars(s, 'expense', w) : [];
  const incomes = s ? categoryBars(s, 'income', w) : [];
  const chart = stats ? pace(period, stats.now, stats.earlier) : null;
  const spanIndex = Math.max(0, spans.findIndex((o) => o.span === period.span));

  return (
    <section className="stack loose">
      <header className="page-head">
        <div>
          <h1>{t('Insights')}</h1>
        </div>
        {/* Which accounts count: all of them unless one is picked. */}
          <select
            aria-label={t('Account')}
            className={account ? 'chip-select set' : 'chip-select'}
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

      <div className="stack">
        <div
          className="segmented four"
          role="radiogroup"
          aria-label={t('Period')}
          style={{ '--seg-index': spanIndex, '--seg-count': spans.length } as CSSProperties}
        >
          {spans.map((o) => (
            <label key={o.span} className={period.span === o.span ? 'on' : ''}>
              <input type="radio" name="span" value={o.span} checked={period.span === o.span} onChange={() => changeSpan(o.span)} />
              {t(o.label)}
            </label>
          ))}
        </div>
        {period.span === 'custom' ? (
          <div className="card range-picker panel-reveal">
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
            <button type="button" className="link" aria-label={t(previousLabel[period.span])} onClick={() => go(shift(period, -1))}>
              ‹
            </button>
            <strong key={`${period.span}-${period.from.getTime()}`} className={titleStepClass}>
              {periodTitle(period)}
            </strong>
            <button
              type="button"
              className="link"
              aria-label={t(nextLabel[period.span])}
              disabled={period.to > new Date()}
              onClick={() => go(shift(period, 1))}
            >
              ›
            </button>
          </div>
        )}
      </div>

      {error && (
        <p role="alert" className="error">
          {error}
        </p>
      )}

      <div className={loading && stats ? 'hero plain balance loading-stale' : 'hero plain balance'}>
        <span className="muted">{t('Spent')}</span>
        <span className="hero-figure">{s ? <Figure amount={s.spent} animate /> : '…'}</span>
        {/* Per day, and income and net (which say nothing new without income). */}
        <span className="balance-month">
          <span>
            {t('Per day')} <strong>{s && days > 0 ? w.money(Math.round(s.spent / days)) : '–'}</strong>
          </span>
          {s && s.income > 0 && (
            <>
              <span>
                {t('Income')} <strong>{w.money(s.income)}</strong>
              </span>
              <span>
                {t('Net')} <strong>{w.money(s.income - s.spent, true)}</strong>
              </span>
            </>
          )}
        </span>
      </div>

      <div key={shown?.key ?? 'loading'} className={[`stack loose`, stepClass, loading && stats ? 'loading-stale' : ''].filter(Boolean).join(' ')}>

        {stats && ahead && (
          <MonthAhead now={stats.now} budgets={budgets} recurring={recurring} days={days} period={period} />
        )}

        <div className="card stack">
          <h2>{t('Where it went')}</h2>
          {s === undefined ? (
            <p className="muted">{t('Loading…')}</p>
          ) : expenses.length === 0 ? (
            <p className="muted">{t('No spending recorded in this period.')}</p>
          ) : (
            <CategoryBars
              items={expenses}
              format={(n) => w.money(n)}
              // Records are listed a month at a time.
              onSelect={
                period.span === 'month'
                  ? (k) =>
                      navigate('records', {
                        category: k,
                        month: dayKey(period.from).slice(0, 7),
                        ...(account ? { account } : {}),
                      })
                  : undefined
              }
            />
          )}
        </div>

        {stats && days > 0 && <Trends now={stats.now} past={stats.past} period={period} days={days} ongoing={ongoing} />}

        <div className="card stack">
          <h2>{t('Spending over time')}</h2>
          {chart === null ? (
            <p className="muted">{t('Loading…')}</p>
          ) : (
            <PaceChart
              spent={chart.spent}
              usual={chart.usual}
              labelFor={(i) => dayLabel(chart.days, i)}
              tick={(i, step) => dayTick(period, chart.days, i, step)}
              spentKey={t('Spent')}
              usualKey={t('Usual: the average of {last}', { last: lastPeriods(period.span, chart.periods, lengthInDays(period)) })}
              label={t('Spending added up day by day, against the usual pace')}
              hint={t('Point at a day to see what was spent by then.')}
              format={(n) => w.money(n)}
              compact={(n) => formatCompact(n, w.settings)}
            />
          )}
        </div>

        {incomes.length > 0 && (
          <div className="card stack">
            <h2>{t('Where it came from')}</h2>
            <CategoryBars items={incomes} format={(n) => w.money(n)} label={t('Income by category')} />
          </div>
        )}
      </div>
    </section>
  );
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
// ---------- Trends ----------

const notEnough: Record<Span, Key> = {
  week: 'Not enough history yet. Once you have records from the weeks before this one, you’ll see how this week compares.',
  month: 'Not enough history yet. Once you have records from the months before this one, you’ll see how this month compares.',
  year: 'Not enough history yet. Once you have records from the years before this one, you’ll see how this year compares.',
  custom: 'Not enough history yet. Once you have records from the {n} days before this range, you’ll see how it compares.',
};

/** "the last 3 months", "the last week", "the last 2 30-day periods". */
function lastPeriods(span: Span, n: number, len: number): string {
  switch (span) {
    case 'week':
      return tn(n, 'the last week', 'the last {n} weeks');
    case 'month':
      return tn(n, 'the last month', 'the last {n} months');
    case 'year':
      return tn(n, 'the last year', 'the last {n} years');
    default:
      return tn(n, 'the last {len}-day period', 'the last {n} {len}-day periods', { len });
  }
}

/** Within this share of usual counts as "about usual". */
const usualBand = 0.1;

/**
 * Is this period's spending high? Compared with the average of the periods
 * before that have any records (up to three), each up to the same point.
 */
function Trends({ now: raw, past, period, days, ongoing }: { now: Stats; past: Stats[]; period: Period; days: number; ongoing: boolean }) {
  const w = useWallet();
  // Categories that move are main categories, their subcategories counted in.
  const now = byMainCategory(raw, w.categories);
  const active = past.filter((s) => s.days.length > 0).map((s) => byMainCategory(s, w.categories));
  const len = lengthInDays(period);
  // "by this point", put before or after the sentence as the language needs.
  const when = ongoing ? (period.span === 'year' || period.span === 'custom' ? t('by day {n}', { n: days }) : t('by this point')) : '';

  if (active.length === 0) {
    return (
      <div className="card stack">
        <h2>{t('Trends')}</h2>
        <p className="muted">{t(notEnough[period.span], { n: len })}</p>
      </div>
    );
  }

  const usual = Math.round(active.reduce((t, s) => t + s.spent, 0) / active.length);
  const ratio = usual > 0 ? now.spent / usual - 1 : now.spent > 0 ? 1 : 0;
  const verdict = Math.abs(ratio) <= usualBand ? 'usual' : ratio > 0 ? 'more' : 'less';
  const last = lastPeriods(period.span, active.length, len);
  const basis = ongoing ? t('the average of {last} at the same point', { last }) : t('the average of {last}', { last });

  // Categories that moved most against their own usual.
  const usualBy = new Map<string, number>();
  for (const s of active)
    for (const c of s.categories)
      if (c.kind === 'expense') usualBy.set(String(c.category_id), (usualBy.get(String(c.category_id)) ?? 0) + c.amount / active.length);
  const nowBy = new Map(now.categories.filter((c) => c.kind === 'expense').map((c) => [String(c.category_id), c.amount]));
  // Ignore changes too small to matter: under 5% of usual spending.
  const floor = Math.max(usual * 0.05, 1);
  const moves = [...new Set([...usualBy.keys(), ...nowBy.keys()])]
    .map((k) => {
      const amount = nowBy.get(k) ?? 0;
      const before = Math.round(usualBy.get(k) ?? 0);
      return { key: k, amount, before, diff: amount - before };
    })
    .filter((m) => Math.abs(m.diff) >= floor && (m.before === 0 || Math.abs(m.diff) / m.before > 0.25));
  const up = moves.filter((m) => m.diff > 0).sort((a, b) => b.diff - a.diff).slice(0, 3);
  const down = moves.filter((m) => m.diff < 0).sort((a, b) => a.diff - b.diff).slice(0, 3);

  const share = now.income > 0 ? Math.round((now.spent / now.income) * 100) : null;

  return (
    <div className="card stack trends" aria-label={t('Trends')}>
      <h2>{t('Trends')}</h2>
      <div className={`trend-verdict ${verdict}`}>
        <span className="trend-mark" aria-hidden="true">
          <Icon d={verdict === 'more' ? icons.up : verdict === 'less' ? icons.down : icons.level} />
        </span>
        <div className="grow">
          <strong>
            {t(verdict === 'usual' ? 'About your usual spending {when}' : verdict === 'more' ? '{pct}% more than usual {when}' : '{pct}% less than usual {when}', {
              pct: Math.round(Math.abs(ratio) * 100),
              when,
            }).trim()}
          </strong>
          <span className="muted small block">
            {t('{now} against {usual}, {basis}.', { now: w.money(now.spent), usual: w.money(usual), basis })}
          </span>
        </div>
      </div>
      {share !== null && (
        <p className="small">
          {share <= 100
            ? tx(when ? 'You spent {share} of what came in {when}, keeping {kept}.' : 'You spent {share} of what came in, keeping {kept}.', {
                share: <strong>{share}%</strong>,
                when,
                kept: w.money(now.income - now.spent),
              })
            : tx(when ? 'You spent {over} more than came in {when}.' : 'You spent {over} more than came in.', {
                over: <strong>{w.money(now.spent - now.income)}</strong>,
                when,
              })}
        </p>
      )}
      {up.length > 0 && <Movers title={t('Higher than usual')} items={up} />}
      {down.length > 0 && <Movers title={t('Lower than usual')} items={down} />}
    </div>
  );
}

/**
 * The month in progress: where its spending is heading at the same rate per
 * day as so far, and how much each budget leaves to spend per day.
 */
function MonthAhead({
  now,
  budgets,
  recurring,
  days,
  period,
}: {
  now: Stats;
  budgets: Budget[];
  recurring: { month: RecurringMonth; count: number } | null;
  days: number;
  period: Period;
}) {
  const w = useWallet();
  const len = lengthInDays(period);
  const left = len - days + 1; // today included
  // Subscriptions and bills come once, not every day: the rest of the
  // spending goes on at its rate so far, and they add what they still take.
  const m = recurring?.month.start === dayKey(period.from) ? recurring.month : null;
  const heading = m ? Math.round((Math.max(0, now.spent - m.paid) / days) * len) + m.paid + m.upcoming : Math.round((now.spent / days) * len);
  const forBudget = (b: Budget) => (s: Stats) =>
    b.category_id === null
      ? s.spent
      : s.categories
          .filter((c) => c.kind === 'expense' && c.category_id !== null && withSubcategories(b.category_id!, w.categories).has(c.category_id))
          .reduce((sum, c) => sum + c.amount, 0);
  const title = t('Rest of {month}', { month: period.from.toLocaleDateString(locale(), { month: 'long' }) });

  return (
    <div className="card stack month-ahead" aria-label={title}>
      <div className="section-head">
        <h2>{title}</h2>
        <a href={href('budgets')}>{budgets.length > 0 ? t('Edit budgets') : t('Set a budget')}</a>
      </div>
      <strong className="block">{t('Heading for about {amount}', { amount: w.money(heading) })}</strong>
      <p className="small muted recurring-line">
        {m && m.upcoming > 0
          ? tx('With {amount} of bills and subscriptions still to come. {link}', {
              amount: <strong>{w.money(m.upcoming)}</strong>,
              link: <a href={href('recurring')}>{t('See them')}</a>,
            })
          : m && recurring!.count > 0
            ? tx('Your bills and subscriptions are paid for this month. {link}', { link: <a href={href('recurring')}>{t('See them')}</a> })
            : tx('Add your subscriptions and bills for a better estimate. {link}', { link: <a href={href('recurring')}>{t('Recurring payments')}</a> })}
      </p>
      {budgets.length > 0 && (
        <div className="stack tight">
          <h3 className="small muted">{tn(left, 'To stay within budget, {n} day left', 'To stay within budget, {n} days left')}</h3>
          <ul className="movers" aria-label={t('Per day to stay within budget')}>
            {budgets.map((b) => {
              const c = w.category(b.category_id);
              const spent = forBudget(b)(now);
              // The most a day that keeps within it, against the rate so far.
              const allowed = Math.floor((b.amount - spent) / left);
              const rate = Math.round(spent / days);
              return (
                <li key={b.id}>
                  {c ? (
                    <CategoryIcon icon={c.icon} name={c.name} color={c.color} size="small" />
                  ) : (
                    <span className="cat-icon small" aria-hidden="true">
                      <Icon d={icons.budgets} className="glyph" />
                    </span>
                  )}
                  <span className="grow ellipsis">{b.name}</span>
                  <span className="mover-figures">
                    {spent >= b.amount ? (
                      <strong className="over">{t('Over by {amount}', { amount: w.money(spent - b.amount) })}</strong>
                    ) : (
                      <strong>{t('Up to {amount} a day', { amount: w.money(allowed) })}</strong>
                    )}
                    <span className="muted small block">
                      {spent < b.amount && rate > allowed && <Icon d={icons.warning} className="inline-icon" />}{' '}
                      {t('Now {amount} a day', { amount: w.money(rate) })}
                    </span>
                  </span>
                </li>
              );
            })}
          </ul>
        </div>
      )}
    </div>
  );
}

function Movers({ title, items }: { title: string; items: { key: string; amount: number; before: number; diff: number }[] }) {
  const w = useWallet();
  return (
    <div className="stack tight">
      <h3 className="small muted">{title}</h3>
      <ul className="movers" aria-label={title}>
        {items.map((m) => {
          const c = m.key === 'null' ? undefined : w.category(Number(m.key));
          return (
            <li key={m.key}>
              <CategoryIcon icon={c?.icon} name={c?.name} color={c?.color} size="small" />
              <span className="grow ellipsis">{c?.name ?? t('No category')}</span>
              <span className="mover-figures">
                <strong>
                  {m.diff > 0 ? '+' : '−'}
                  {w.money(Math.abs(m.diff))}
                </strong>
                <span className="muted small block">
                  {t('{amount}, usually {before}', { amount: w.money(m.amount), before: w.money(m.before) })}
                </span>
              </span>
            </li>
          );
        })}
      </ul>
    </div>
  );
}

// ---------- The chart ----------

/**
 * Spending added up day by day, against the usual pace: the average of the
 * periods before (newest first in earlier), each added up the same way, of
 * those with records by this point, as Trends counts them. So on the last day
 * so far it's the trend's usual. A shorter period stays at its total.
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

/** One bar per main category, its subcategories counted in. */
function categoryBars(s: Stats, kind: 'expense' | 'income', w: ReturnType<typeof useWallet>): BarItem[] {
  return byMainCategory(s, w.categories).categories
    .filter((c) => c.kind === kind)
    .map((total) => {
      const c = total.category_id === null ? undefined : w.category(total.category_id);
      return {
        key: total.category_id ?? 'none',
        label: c?.name ?? t('No category'),
        icon: <CategoryIcon icon={c?.icon} name={c?.name} color={c?.color} size="small" />,
        amount: total.amount,
      };
    });
}

/** This month's recurring payments, and how many are tracked, from GET /api/recurring. */
function recurringMonth(o: { month: RecurringMonth; recurring: { active: boolean; kind: string }[] } | undefined) {
  if (!o) return null;
  return { month: o.month, count: o.recurring.filter((r) => r.active && r.kind !== 'income').length };
}
