// Insights: spending in a week, a month, a year or any range, beside the ones
// before; where the money went and came from; in a month, its budgets; and
// what comes back every month.
import { useCallback, useEffect, useRef, useState } from 'react';
import { mainCategoryId, withSubcategories } from '../../categories';
import { api, errorMessage, type Budget, type Category, type RecurringOverview, type Stats } from '../../api';
import { PeriodBars, ShareLine } from '../../components/charts';
import { CategoryIcon, Icon, icons } from '../../components/Icon';
import { Periods } from '../../components/Periods';
import { Select } from '../../components/Select';
import { addMonths, dayKey, formatMonth, formatMonthShort, parseDay } from '../../money';
import { Figure } from '../../components/Figure';
import { href, navigate, type Route } from '../../router';
import { useWallet } from '../../wallet';
import { t, type Key } from '../../i18n';
import { locale } from '../../language';
import { Budgets } from '../budgets/Budgets';
import { StepButtons } from '../records/RecordsPage';
import { recurringGroups } from '../recurring/RecurringPage';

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
  const [recurring, setRecurring] = useState<RecurringOverview | null>(() => api.seen.recurring() ?? null);
  // The periods before this one, for the bars beside it.
  const window = barsAround(period);
  const [spentBy, setSpentBy] = useState<Stats | null>(() => (window ? (api.seen.stats(window[0].from, window[5].to, account) ?? null) : null));
  const [error, setError] = useState('');

  const loadBudgets = useCallback(() => {
    api.budgets().then(setBudgets, (err) => setError(errorMessage(err)));
  }, []);
  useEffect(() => {
    if (budgeting) loadBudgets();
  }, [budgeting, loadBudgets]);
  useEffect(() => {
    // Asked again with the figures: a record added may be a bill paid.
    api.recurring().then(setRecurring, () => {});
  }, [shown?.stats.now]);
  const windowKey = window ? `${window[0].from.getTime()}-${window[5].to.getTime()}-${account}` : '';
  useEffect(() => {
    if (!window) return;
    let current = true;
    const seen = api.seen.stats(window[0].from, window[5].to, account);
    if (seen) setSpentBy(seen);
    api.stats(window[0].from, window[5].to, account).then((s) => current && setSpentBy(s), () => {});
    return () => {
      current = false;
    };
  }, [windowKey]);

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
  const active = (stats?.past ?? []).filter((p) => p.days.length > 0);
  const usual = active.length > 0 ? Math.round(active.reduce((sum, p) => sum + p.spent, 0) / active.length) : null;
  const spending = s ? tally(s, 'expense', w.categories) : [];
  const income = s ? tally(s, 'income', w.categories) : [];
  // Records are listed a month at a time.
  const month = period.span === 'month' ? dayKey(period.from).slice(0, 7) : undefined;
  const stale = loading && stats ? 'loading-stale' : undefined;
  const headed = ahead && s ? headingFor(s, recurring?.month ?? null, days, period) : 0;

  return (
    <section className="wide insights">
      <header className="page-head">
        <h1>{t('Insights')}</h1>
        {/* Which accounts count: all of them unless one is picked. */}
        <Select
          ariaLabel={t('Account')}
          className={account ? 'quiet-select set' : 'quiet-select'}
          value={account ? String(account) : ''}
          onChange={(v) => go(period, Number(v) || undefined)}
          options={[
            { value: '', label: t('All accounts') },
            ...w.accounts.map((a) => ({ value: String(a.id), label: a.name })),
          ]}
        />
      </header>
      <Periods options={spans.map((o) => ({ value: o.span, label: t(o.label) }))} value={period.span} onChange={changeSpan} label={t('Period')} />
      {period.span === 'custom' && (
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
      )}
      {error && (
        <p role="alert" className="error">
          {error}
        </p>
      )}

      <div className="columns even">
        <div>
          <section className="card spent-card" aria-label={t('Spent')}>
            <div className="card-head">
              <h2 className="spend">{period.span === 'custom' ? t('Spent') : t('Spent in {period}', { period: periodTitle(period) })}</h2>
              {period.span !== 'custom' && (
                <StepButtons
                  previous={t(previousLabel[period.span])}
                  next={t(nextLabel[period.span])}
                  last={period.to > new Date()}
                  onPrevious={() => go(shift(period, -1))}
                  onNext={() => go(shift(period, 1))}
                />
              )}
            </div>
            <div className={stale}>
              <span className={s ? 'spent-figure' : 'spent-figure pending'}>
                <Figure key={s ? 'known' : 'loading'} id={s ? 'insights' : undefined} amount={s?.spent ?? 0} />
              </span>
              <Verdict spent={s?.spent} usual={usual} ongoing={ongoing} loading={!stats} />
            </div>
            {window && (
              <PeriodBars
                label={t('Spending by period')}
                chosen={window.findIndex((q) => q.from.getTime() === period.from.getTime())}
                onChoose={(i) => go(window[i])}
                bars={window.map((q) => {
                  const amount = spentIn(spentBy, q);
                  return { key: `${q.span}-${dayKey(q.from)}-${account ?? ''}`, label: barLabel(q), amount, told: `${periodTitle(q)}, ${w.money(amount)}` };
                })}
              />
            )}
          </section>

          {budgeting && s && month && (
            <Budgets
              budgets={budgets}
              spentOn={(b) => budgetSpentIn(s, b, w.categories)}
              month={month}
              today={new Date() < period.to ? { day: days, of: length } : undefined}
              heading={
                headed > 0
                  ? { label: t('{month} is heading for about', { month: period.from.toLocaleDateString(locale(), { month: 'long' }) }), amount: headed }
                  : undefined
              }
              open={p.has('budgets')}
              onChanged={loadBudgets}
            />
          )}
        </div>

        <div>
          <div className="section-head">
            <h2>{t('Where it went')}</h2>
          </div>
          <div key={`lists-${shown?.key ?? 'loading'}`} className={['insight-lists', stepClass, stale].filter(Boolean).join(' ')}>
            <section>
              {s === undefined ? (
                <div className="card waiting" />
              ) : spending.length === 0 ? (
                <p className="card nothing">{t('No spending recorded in this period.')}</p>
              ) : (
                <Tally items={spending} month={month} account={account} label={t('Spending by category')} />
              )}
            </section>
            {income.length > 0 && (
              <section>
                <div className="section-head">
                  <h2>{t('Where it came from')}</h2>
                </div>
                <Tally items={income} month={month} account={account} label={t('Income by category')} />
              </section>
            )}
          </div>
          {recurring && <EveryMonth overview={recurring} />}
        </div>
      </div>
    </section>
  );
}

/** What comes back every month: how many of each kind, what they come to, and the way to each. */
function EveryMonth({ overview }: { overview: RecurringOverview }) {
  const w = useWallet();
  return (
    <section aria-label={t('Every month')}>
      <div className="section-head">
        <h2>{t('Every month')}</h2>
        <a href={href('upcoming')}>{t('Coming up')}</a>
      </div>
      <ul className="list card flush plain-rows">
        {recurringGroups(overview).map((g) => (
          <li key={g.kind}>
            <a className="record" href={href('recurring', { kind: g.kind })}>
              <span className="grow">
                <span className="record-title">{t(g.heading)}</span>
                <span className="muted small">
                  {g.active.length > 0 ? t('{n} active', { n: g.active.length }) : t('None yet')}
                  {g.found.length > 0 && <span className="attention"> {t('{n} found', { n: g.found.length })}</span>}
                </span>
              </span>
              {g.active.length > 0 && (
                <span className="record-side">
                  <span className={g.kind === 'income' ? 'amount income' : 'amount'}>{w.money(g.monthly)}</span>
                  <span className="muted small">{t('a month')}</span>
                </span>
              )}
              <Icon d={icons.chevron} className="inline-icon chev-icon" />
            </a>
          </li>
        ))}
      </ul>
    </section>
  );
}

/** How the spending compares: with the average of up to three periods before, each up to the same point. */
function Verdict({ spent, usual, ongoing, loading }: { spent?: number; usual: number | null; ongoing: boolean; loading: boolean }) {
  const w = useWallet();
  if (loading || spent === undefined || usual === null) return <span className="verdict" />;
  const more = spent - usual;
  // Within this share of usual, it's about the same.
  if (Math.abs(more) <= usual * 0.02) return <span className="verdict">{ongoing ? t('About as much as usual by now') : t('About as much as usual')}</span>;
  const amount = w.money(Math.abs(more));
  if (more > 0) return <span className="verdict">{ongoing ? t('{amount} more than usual by now', { amount }) : t('{amount} more than usual', { amount })}</span>;
  return <span className="verdict less">{ongoing ? t('{amount} less than usual by now', { amount }) : t('{amount} less than usual', { amount })}</span>;
}

interface TallySubItem {
  key: string;
  /** The subcategory's id, or the main category's id when general is true. */
  id: number;
  amount: number;
  /** Direct records on the main category itself, shown alongside its subcategories. */
  general?: boolean;
}

interface TallyItem {
  key: string;
  /** null: no category. */
  id: number | null;
  amount: number;
  /** Non-empty when at least one subcategory has activity in this period. */
  subs: TallySubItem[];
}

/** Each main category, its subcategories counted in, the largest first. */
function tally(now: Stats, kind: 'expense' | 'income', categories: Category[]): TallyItem[] {
  const byMain = new Map<number | null, { amount: number; direct: number; subs: Map<number, number> }>();
  for (const c of now.categories) {
    if (c.kind !== kind || c.amount <= 0) continue;
    const mainId = mainCategoryId(c.category_id, categories);
    let entry = byMain.get(mainId);
    if (!entry) {
      entry = { amount: 0, direct: 0, subs: new Map() };
      byMain.set(mainId, entry);
    }
    entry.amount += c.amount;
    if (c.category_id !== null && c.category_id !== mainId) {
      entry.subs.set(c.category_id, (entry.subs.get(c.category_id) ?? 0) + c.amount);
    } else if (c.category_id !== null) {
      entry.direct += c.amount;
    }
  }
  return [...byMain]
    .map(([id, entry]) => {
      const subs: TallySubItem[] = [];
      if (id !== null && entry.subs.size > 0) {
        for (const [subId, amount] of entry.subs) subs.push({ key: String(subId), id: subId, amount });
        if (entry.direct > 0) subs.push({ key: `${id}-general`, id, amount: entry.direct, general: true });
        subs.sort((a, b) => b.amount - a.amount);
      }
      return { key: String(id), id, amount: entry.amount, subs };
    })
    .filter((i) => i.amount > 0)
    .sort((a, b) => b.amount - a.amount);
}

/** Categories and their amounts, each with a bar beside the largest. */
function Tally({
  items,
  month,
  account,
  label,
}: {
  items: TallyItem[];
  /** YYYY-MM: rows open the month's records. */
  month?: string;
  account?: number;
  label: string;
}) {
  const w = useWallet();
  const [open, setOpen] = useState<Set<string>>(() => new Set());
  const toggle = (key: string) =>
    setOpen((prev) => {
      const next = new Set(prev);
      if (next.has(key)) next.delete(key);
      else next.add(key);
      return next;
    });

  return (
    <ul className="list card flush tally" aria-label={label}>
      {items.map((i) => {
        const c = w.category(i.id);
        const name = c?.name ?? t('No category');
        const hasSubs = i.subs.length > 0;
        const isOpen = hasSubs && open.has(i.key);
        const row = (
          <>
            <CategoryIcon icon={c?.icon} name={c?.name} color={c?.color} payee={c ? undefined : ''} />
            <span className="grow">
              <span className="tally-line">
                <strong className="ellipsis">{name}</strong>
                <strong>{w.money(i.amount)}</strong>
              </span>
              <ShareLine id={`${label}-${i.key}`} share={i.amount / items[0].amount} color={c?.color} />
            </span>
          </>
        );
        return (
          <li key={i.key}>
            <div className={hasSubs ? 'tally-row has-subs' : 'tally-row'}>
              {month ? (
                <>
                  <a className="record" href={href('records', { category: i.id ?? 'none', month, ...(account ? { account } : {}) })}>
                    {row}
                  </a>
                  {hasSubs && (
                    <button
                      type="button"
                      className="tally-expand"
                      aria-expanded={isOpen}
                      aria-label={isOpen ? t('Hide subcategories of {name}', { name }) : t('Show subcategories of {name}', { name })}
                      onClick={() => toggle(i.key)}
                    >
                      <Icon d={icons.expand} className={isOpen ? 'picker-caret open' : 'picker-caret'} />
                    </button>
                  )}
                </>
              ) : hasSubs ? (
                <button type="button" className="record" aria-expanded={isOpen} onClick={() => toggle(i.key)}>
                  {row}
                  <Icon d={icons.expand} className={isOpen ? 'picker-caret open' : 'picker-caret'} />
                </button>
              ) : (
                <span className="record">{row}</span>
              )}
            </div>
            {isOpen && (
              <ul className="tally-subs panel-reveal" aria-label={t('{name} subcategories', { name })}>
                {i.subs.map((sub) => {
                  const sc = w.category(sub.id);
                  const subName = sub.general ? t('{name} (general)', { name: sc?.name ?? name }) : (sc?.name ?? '');
                  const subRow = (
                    <>
                      <CategoryIcon icon={sc?.icon} name={sc?.name} color={sc?.color} size="small" />
                      <span className="grow">
                        <span className="tally-line">
                          <strong className={sub.general ? 'ellipsis muted' : 'ellipsis'}>{subName}</strong>
                          <strong>{w.money(sub.amount)}</strong>
                        </span>
                        <ShareLine id={`${label}-${sub.key}`} share={sub.amount / i.amount} color={sc?.color} />
                      </span>
                    </>
                  );
                  return (
                    <li key={sub.key}>
                      {month && !sub.general ? (
                        <a className="record" href={href('records', { category: sub.id, month, ...(account ? { account } : {}) })}>
                          {subRow}
                        </a>
                      ) : (
                        <span className="record">{subRow}</span>
                      )}
                    </li>
                  );
                })}
              </ul>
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
function headingFor(now: Stats, recurring: RecurringOverview['month'] | null, days: number, period: Period): number {
  const length = lengthInDays(period);
  const m = recurring?.start === dayKey(period.from) ? recurring : null;
  if (!m) return Math.round((now.spent / days) * length);
  return Math.round((Math.max(0, now.spent - m.paid) / days) * length) + m.paid + m.upcoming;
}

// ---------- Periods ----------

function addDays(d: Date, n: number): Date {
  return new Date(d.getFullYear(), d.getMonth(), d.getDate() + n);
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
  // This year's months go by name alone.
  if (p.span === 'month') return p.from.getFullYear() === new Date().getFullYear() ? p.from.toLocaleDateString(locale(), { month: 'long' }) : formatMonth(p.from);
  if (p.span === 'year') return yearName(p.from);
  return new Intl.DateTimeFormat(locale(), dayFormat).formatRange(p.from, addDays(p.to, -1));
}

/** The three periods before, each only up to the same point as this one. */
function comparedWith(p: Period): Period[] {
  const days = elapsedDays(p);
  return [1, 2, 3].map((n) => samePoint(shift(p, -n), days));
}

/** The stats a period needs: its own, and those it's compared with. */
function statsPeriods(p: Period): Period[] {
  return [p, ...comparedWith(p)];
}

/** A period's stats, and those of the ones before. */
interface Loaded {
  now: Stats;
  past: Stats[];
}

/** The answers for statsPeriods, in its order. */
function loaded([now, ...past]: Stats[]): Loaded {
  return { now, past };
}

/** A period's stats if seen since the last change, plus any comparison periods already cached. */
function seenStats(p: Period, account?: number): Loaded | null {
  const seen = statsPeriods(p).map((q) => api.seen.stats(q.from, q.to, account));
  if (!seen[0]) return null;
  return { now: seen[0], past: seen.slice(1).filter((s): s is Stats => s !== undefined) };
}

/**
 * Six periods with this one among them: the last six, or the six up to it
 * when it's longer ago. None for a range: it has no neighbours to compare with.
 */
function barsAround(p: Period): Period[] | null {
  if (p.span === 'custom') return null;
  let end = periodAt(p.span, new Date());
  if (shift(end, -5).from > p.from || p.from > end.from) end = p;
  return Array.from({ length: 6 }, (_, i) => shift(end, i - 5));
}

function spentIn(s: Stats | null, p: Period): number {
  const [from, to] = [dayKey(p.from), dayKey(p.to)];
  return (s?.days ?? []).filter((d) => d.day >= from && d.day < to).reduce((sum, d) => sum + d.spent, 0);
}

/** Under a bar: the month, the year, or the day the week starts. */
function barLabel(p: Period): string {
  if (p.span === 'month') return formatMonthShort(p.from);
  if (p.span === 'year') return String(p.from.getFullYear());
  return p.from.toLocaleDateString(locale(), { month: 'numeric', day: 'numeric' });
}

/** Asks ahead for what a period's stats need; with no period, what Stats opens on (this month). */
export function prefetchStats(p: Period = periodAt('month', new Date()), account?: number) {
  const asked = new Set<string>();
  const ask = (from: Date, to: Date) => {
    const k = `${from.getTime()}-${to.getTime()}`;
    if (asked.has(k)) return;
    asked.add(k);
    api.prefetch.stats(from, to, account);
  };
  for (const q of statsPeriods(p)) ask(q.from, q.to);
  const bars = barsAround(p);
  if (bars) ask(bars[0].from, bars[5].to);
}

/** The period cut off after its first n days. */
function samePoint(p: Period, n: number): Period {
  const end = addDays(p.from, n);
  return { ...p, to: end < p.to ? end : p.to };
}
