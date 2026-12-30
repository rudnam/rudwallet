// Home: what the user has in all and how it got there, how the month and the
// next goal stand, what's coming up, each account, and the latest records.
import { useCallback, useEffect, useState } from 'react';
import { withSubcategories } from '../../categories';
import { api, type Budget, type Category, type Goal, type MonthEnd, type Payday, type Plan, type Stats, type Transaction, type Upcoming, type Worth, type WorthPoint } from '../../api';
import { LineChart, MiniBars, Ring } from '../../components/charts';
import { Figure } from '../../components/Figure';
import { CategoryIcon, Icon, icons } from '../../components/Icon';
import { Periods } from '../../components/Periods';
import { TransactionRows } from '../../components/TransactionList';
import { t, type Key } from '../../i18n';
import { locale } from '../../language';
import { addMonths, dayKey, formatMonthShort, monthStart, parseDay } from '../../money';
import { rows } from '../../motion';
import { href } from '../../router';
import { useRecords } from '../../useRecords';
import { useWallet } from '../../wallet';
import { whenReady } from '../goals/when';
import { MonthEndCard, MonthEndFlow } from '../moments/MonthEndFlow';
import { PaydayCard, PaydayFlow } from '../moments/PaydayFlow';
import { RecordView } from '../records/RecordView';
import { ToCheck } from '../review/ToCheck';
import { AccountList, GroupedAccountList } from './AccountList';

const accountsByTypeKey = 'wallet:accounts-by-type';

export function HomePage({ onAdd }: { onAdd: () => void }) {
  const w = useWallet();
  const [month] = useState(() => monthStart(new Date()));
  const { records, reload: reloadRecords } = useRecords({ from: month, to: addMonths(month, 1) });
  const [budgets, setBudgets] = useState<Budget[] | null>(() => api.seen.budgets() ?? null);
  const [upcoming, setUpcoming] = useState<Upcoming | null>(() => api.seen.upcoming() ?? null);
  const [worth, setWorth] = useState<Worth | null>(() => api.seen.worth() ?? null);
  const [plan, setPlan] = useState<Plan | null>(() => api.seen.plan() ?? null);
  const [six, setSix] = useState<Stats | null>(() => api.seen.sixMonths() ?? null);
  const [payday, setPayday] = useState<Payday | null>(() => api.seen.payday()?.payday ?? null);
  const [monthEnd, setMonthEnd] = useState<MonthEnd | null>(() => api.seen.monthEnd()?.month_end ?? null);
  const [open, setOpen] = useState<Transaction | null>(null);
  const [moment, setMoment] = useState<'payday' | 'month' | null>(null);
  const [byType, setByType] = useState(() => localStorage.getItem(accountsByTypeKey) === '1');

  function chooseByType(next: boolean) {
    setByType(next);
    if (next) localStorage.setItem(accountsByTypeKey, '1');
    else localStorage.removeItem(accountsByTypeKey);
  }

  const load = useCallback(() => {
    api.budgets().then(setBudgets, () => setBudgets((b) => b ?? []));
    // Offline, what was seen last stays.
    const kept = () => {};
    api.upcoming().then(setUpcoming, kept);
    api.worth().then(setWorth, kept);
    api.plan().then(setPlan, kept);
    api.sixMonths().then(setSix, kept);
    api.payday().then((r) => setPayday(r.payday), kept);
    api.monthEnd().then((r) => setMonthEnd(r.month_end), kept);
  }, []);
  useEffect(load, [load]);
  const reload = useCallback(async () => {
    load();
    await reloadRecords();
  }, [load, reloadRecords]);

  const accounts = w.accounts.filter((a) => !a.archived);
  const total = accounts.reduce((s, a) => s + a.balance, 0);
  const latest = records?.filter((r) => r.status !== 'review').slice(0, 6) ?? null;

  return (
    <section className="wide home">
      <h1 className="sr-only">{t('Home')}</h1>
      <div className="home-columns">
        <div>
          <NetWorth total={total} worth={worth} />
          <section className="home-accounts" aria-label={t('Accounts')}>
            <div className="section-head">
              <h2>{t('Accounts')}</h2>
              {accounts.length >= 2 && (
                <div className="view-toggle" role="radiogroup" aria-label={t('Account view')}>
                  <label className={!byType ? 'on' : ''}>
                    <input type="radio" name="account-view" checked={!byType} onChange={() => chooseByType(false)} />
                    {t('All')}
                  </label>
                  <label className={byType ? 'on' : ''}>
                    <input type="radio" name="account-view" checked={byType} onChange={() => chooseByType(true)} />
                    {t('By type')}
                  </label>
                </div>
              )}
            </div>
            {byType && accounts.length >= 2 ? <GroupedAccountList accounts={accounts} /> : <AccountList accounts={accounts} />}
          </section>
        </div>
        <div>
          {/* One at a time: the pay first, for what's left of the month depends on it. */}
          {payday?.ask && plan ? (
            <PaydayCard payday={payday} onOpen={() => setMoment('payday')} />
          ) : (
            monthEnd && <MonthEndCard month={monthEnd} onOpen={() => setMoment('month')} />
          )}
          <div className="tiles">
            {payday?.follow && !payday.ask && plan ? <PaydayTile payday={payday} month={month} records={records} six={six} onOpen={() => setMoment('payday')} /> : <MonthTile month={month} records={records} budgets={budgets} six={six} />}
            <GoalTile plan={plan} />
          </div>
          <ToCheck onChanged={reload} first={latest !== null && latest.length === 0} />
          {upcoming && <ComingUp upcoming={upcoming} />}
          <section className="home-latest" aria-label={t('Latest')}>
            <div className="section-head">
              <h2>{t('Latest')}</h2>
              {latest !== null && latest.length > 0 && (
                <a href={href('records')} aria-label={t('All records')}>
                  {t('All')}
                </a>
              )}
            </div>
            {latest === null ? (
              <div className="card waiting" />
            ) : latest.length === 0 ? (
              <button type="button" className="card add-first" onClick={onAdd}>
                <Icon d={icons.plus} />
                {t('Add a record')}
              </button>
            ) : (
              <TransactionRows records={latest} onOpen={setOpen} label={t('Latest records')} />
            )}
          </section>
        </div>
      </div>
      {open && (
        <RecordView
          record={open}
          onClose={() => setOpen(null)}
          onSaved={reload}
        />
      )}
      {moment === 'payday' && payday && plan && (
        <PaydayFlow
          payday={payday}
          plan={plan}
          onClose={() => setMoment(null)}
          onSaved={(p) => {
            setPayday(p);
            load();
          }}
        />
      )}
      {moment === 'month' && monthEnd && <MonthEndFlow month={monthEnd} plan={plan} onClose={() => setMoment(null)} onClosed={load} />}
    </section>
  );
}

type Range = '1m' | '6m' | '1y' | 'all';
const ranges: { value: Range; label: Key; over?: Key; months: number }[] = [
  { value: '1m', label: '1M', over: 'in a month', months: 1 },
  { value: '6m', label: '6M', over: 'in 6 months', months: 6 },
  { value: '1y', label: '1Y', over: 'in a year', months: 12 },
  { value: 'all', label: 'All', months: Infinity },
];

/** What the user has, how it changed over the period chosen, and any day of it under the finger. */
function NetWorth({ total, worth }: { total: number; worth: Worth | null }) {
  const w = useWallet();
  const [range, setRange] = useState<Range>('1y');
  const [at, setAt] = useState<number | null>(null);
  const chosen = ranges.find((r) => r.value === range)!;
  const points = worth ? pointsIn(worth, chosen.months, total) : [];
  // Shorter than the period asked for: from when it starts.
  const whole = worth !== null && (range === '1m' ? points.length > 28 : points.length > chosen.months);
  const point = at === null ? undefined : points[at];
  const change = points.length > 1 ? total - points[0].value : 0;
  return (
    <section className="net-worth" aria-label={t('Net worth')}>
      <div className="net-worth-head">
        <span className="muted">{t('Net worth')}</span>
        <HideAmounts />
        <span className="grow" />
        <a className="round phone-only" href={href('records', { search: 1 })} aria-label={t('Search records')}>
          <Icon d={icons.search} />
        </a>
        <a className="round phone-only" href={href('settings')} aria-label={t('Settings')}>
          <Icon d={icons.settings} />
        </a>
      </div>
      <span className="big-figure">{point ? w.money(point.value) : <Figure id="total" amount={total} />}</span>
      <p className="net-worth-change">
        {point ? (
          <span className="muted">{longDay(point.day)}</span>
        ) : points.length > 1 ? (
          <>
            <strong className={change > 0 ? 'income' : undefined}>{w.money(change, true)}</strong>{' '}
            <span className="muted">{whole && chosen.over ? t(chosen.over) : t('since {date}', { date: longDay(points[0].day) })}</span>
          </>
        ) : null}
      </p>
      {worth === null ? (
        <div className="line-chart waiting" />
      ) : (
        points.length > 1 && (
          <>
            <LineChart values={points.map((p) => p.value)} ticks={ticksFor(points, range)} onPoint={setAt} label={t('Net worth over time')} />
            <Periods options={ranges.map((r) => ({ value: r.value, label: t(r.label) }))} value={range} onChange={setRange} label={t('Period')} />
          </>
        )
      )}
    </section>
  );
}

/** The points of the last months, the last of them what's there now (records not sent yet count already). */
function pointsIn(worth: Worth, months: number, total: number): WorthPoint[] {
  // Too new for months: its days.
  const list = months === 1 || worth.months.length < 3 ? worth.days : worth.months.slice(months === Infinity ? 0 : -months - 1);
  return list.map((p, i) => (i === list.length - 1 ? { ...p, value: total } : p));
}

const longDay = (day: string) => parseDay(day).toLocaleDateString(locale(), { year: 'numeric', month: 'short', day: 'numeric' });

/** At most five labels: days within a month, months within two years, then years. */
function ticksFor(points: WorthPoint[], range: Range): { at: number; label: string }[] {
  const last = points.length - 1;
  const dates = points.map((p) => parseDay(p.day));
  if (range === 'all' && points.length > 24) {
    const years = dates.flatMap((d, i) => (d.getMonth() === 0 ? [{ at: i, label: d.toLocaleDateString(locale(), { year: 'numeric' }) }] : []));
    const every = Math.ceil(years.length / 5);
    return years.filter((_, i) => i % every === 0);
  }
  const daily = last > 0 && dates[last].getTime() - dates[0].getTime() < 40 * 864e5;
  // Evenly apart, counted back from now.
  const step = Math.max(1, Math.ceil(last / 4));
  const at = dates.map((_, i) => i).filter((i) => (last - i) % step === 0);
  const ticks = at.map((i) => ({ at: i, label: daily ? dates[i].toLocaleDateString(locale(), { month: 'short', day: 'numeric' }) : formatMonthShort(dates[i]) }));
  // The first point can fall in the same month as the next: said once.
  return ticks.filter((tick, i) => tick.label !== ticks[i + 1]?.label);
}

/** The eye beside the total: amounts out of sight, on every page. */
function HideAmounts() {
  const w = useWallet();
  return (
    <button
      type="button"
      className="hide-amounts"
      aria-label={w.hideAmounts ? t('Show amounts') : t('Hide amounts')}
      aria-pressed={w.hideAmounts}
      onClick={w.toggleHideAmounts}
    >
      <Icon d={w.hideAmounts ? icons.eyeOff : icons.eye} />
    </button>
  );
}

/** This month: what its budget (one for everything) still leaves, or else what's spent, beside the five before it. */
function MonthTile({ month, records, budgets, six }: { month: Date; records: Transaction[] | null; budgets: Budget[] | null; six: Stats | null }) {
  const ready = records !== null && budgets !== null;
  const spent = ready ? budgetSpent({ category_id: null }, records) : 0;
  const overall = budgets?.find((b) => b.category_id === null);
  const left = overall ? overall.amount - spent : 0;
  const bars = sixBars(month, six, ready ? spent : null);
  return (
    <a className="tile" href={href('stats')}>
      <span className="tile-name spend">{month.toLocaleDateString(locale(), { month: 'long' })}</span>
      <span className={ready ? 'tile-figure' : 'tile-figure pending'}>
        <Figure key={ready ? 'known' : 'loading'} id={ready ? 'month' : undefined} amount={overall ? Math.abs(left) : spent} />
      </span>
      <span className={overall && left < 0 ? 'small over-text' : 'muted small'}>{overall ? (left < 0 ? t('over budget') : t('left to spend')) : t('spent')}</span>
      <MiniBars name="home" amounts={bars} />
    </a>
  );
}

/** What's spent in each of six months, the last of them as it stands now. */
function sixBars(month: Date, six: Stats | null, now: number | null): number[] {
  return Array.from({ length: 6 }, (_, i) => {
    const ym = dayKey(addMonths(month, i - 5)).slice(0, 7);
    if (i === 5 && now !== null) return now;
    return (six?.days ?? []).filter((d) => d.day.startsWith(ym)).reduce((sum, d) => sum + d.spent, 0);
  });
}

/** For someone who shares their pay out: what's left of it until the next. */
function PaydayTile({ payday, month, records, six, onOpen }: { payday: Payday; month: Date; records: Transaction[] | null; six: Stats | null; onOpen: () => void }) {
  return (
    <button type="button" className="tile" onClick={onOpen}>
      <span className="tile-name spend">{t('Until {date}', { date: shortDate(payday.until) })}</span>
      <span className="tile-figure">
        <Figure id="left" amount={Math.abs(payday.left)} />
      </span>
      <span className={payday.left < 0 ? 'small over-text' : 'muted small'}>{payday.left < 0 ? t('short') : t('left to spend')}</span>
      <MiniBars name="home" amounts={sixBars(month, six, records && budgetSpent({ category_id: null }, records))} />
    </button>
  );
}

/** The next goal: what's saved, when it'll all be there, and how far along that is. */
function GoalTile({ plan }: { plan: Plan | null }) {
  const w = useWallet();
  const goal: Goal | undefined = plan?.goals.find((g) => !g.done_at);
  if (!goal) {
    return (
      <a className="tile" href={href('goals', plan ? { new: 1 } : {})}>
        <span className="tile-name goal">{t('Goals')}</span>
        {plan && <strong className="tile-empty">{t('Set a goal')}</strong>}
        <span className="tile-foot">
          <span className="grow" />
          <Ring name="none" share={0} size={44} stroke={7} />
        </span>
      </a>
    );
  }
  return (
    <a className="tile" href={href('goal', { id: goal.id })}>
      <span className="tile-name goal ellipsis">{goal.name}</span>
      <span className="tile-figure">
        <Figure id={`goal-${goal.id}`} amount={goal.saved} />
      </span>
      <span className="muted small ellipsis">{t('of {amount}', { amount: w.money(goal.amount) })}</span>
      <span className="tile-foot">
        <strong className="small">{goal.saved >= goal.amount ? t('Ready') : goal.ready ? whenReady(goal.ready, plan!.settings) : ''}</strong>
        <Ring name={`tile-${goal.id}`} share={goal.saved / goal.amount} size={44} stroke={7} moves={`goal-${goal.id}`} />
      </span>
    </a>
  );
}

/** The next payments, and a warning when an account won't cover them; nothing at all with nothing due. */
function ComingUp({ upcoming }: { upcoming: Upcoming }) {
  const w = useWallet();
  const { soon } = upcoming;
  const next = upcoming.upcoming.filter((it) => it.status !== 'paid').slice(0, 3);
  if (next.length === 0) return null;
  const short = soon.short ? (w.account(soon.short_account_id ?? null)?.name ?? t('An account')) : null;
  return (
    <section aria-label={t('Coming up')}>
      <div className="section-head">
        <h2>{t('Coming up')}</h2>
        <a href={href('upcoming')} aria-label={t('Everything coming up')}>
          {t('All')}
        </a>
      </div>
      <ul ref={rows} className="list card flush">
        {short && (
          <li>
            <a className="record short" href={href('upcoming')}>
              <span className="cat-icon">
                <Icon d={icons.warning} className="glyph" />
              </span>
              <span className="grow">{t('{account} won’t cover what’s coming up', { account: short })}</span>
            </a>
          </li>
        )}
        {next.map((it) => {
          const c = w.category(it.category_id);
          return (
            <li key={`${it.type}-${it.id}`}>
              <a className="record" href={href('upcoming')}>
                {it.kind === 'transfer' ? <TransferIcon /> : <CategoryIcon icon={c?.icon} name={c?.name ?? it.name} color={c?.color} />}
                <span className="grow">
                  <span className="record-title">{it.name}</span>
                  <span className={it.status === 'late' ? 'small late' : 'muted small'}>{shortDate(it.due_date)}</span>
                </span>
                <span className="record-side">
                  <span className={it.kind === 'income' ? 'amount income' : 'amount'}>{w.money(it.amount, it.kind === 'income')}</span>
                  <span className="muted small">{w.account(it.account_id)?.name}</span>
                </span>
              </a>
            </li>
          );
        })}
      </ul>
    </section>
  );
}

/** A YYYY-MM-DD day as "Jan 1", without the year: upcoming days are at most two months away. */
export function shortDate(day: string): string {
  return parseDay(day).toLocaleDateString(locale(), { month: 'short', day: 'numeric' });
}

export function TransferIcon() {
  return (
    <span className="cat-icon transfer" aria-hidden="true">
      <Icon d={icons.transfer} className="glyph" />
    </span>
  );
}

/** What's spent on a budget; a main category's counts its subcategories too ([categories]). */
export function budgetSpent(b: Pick<Budget, 'category_id'>, list: Transaction[], categories: Category[] = []): number {
  const ids = b.category_id === null ? null : withSubcategories(b.category_id, categories);
  return list
    .filter((t) => t.kind === 'expense' && t.status === 'confirmed' && (ids === null || (t.category_id !== null && ids.has(t.category_id))))
    .reduce((s, t) => s + t.amount, 0);
}
