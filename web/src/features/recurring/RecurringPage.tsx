// Upcoming: everything the user expects to pay or be paid, by date, with each
// account's balance after it. A payment that repeats is a recurring payment
// (subscriptions, bills and income that come back every month or few; the
// server finds them in the records and suggests them, and Insights counts
// what's still to come in the month's estimate); one that doesn't is a
// one-off, such as this month's card bill, paid by the record that turns up
// for it.
import { useCallback, useEffect, useId, useState, type CSSProperties, type FormEvent, type ReactNode } from 'react';
import { categoryPath } from '../../categories';
import {
  api,
  errorMessage,
  type Recurring,
  type RecurringInput,
  type RecurringKind,
  type RecurringOverview,
  type RecurringSuggestion,
  type OneOffInput,
  type Upcoming,
  type UpcomingItem,
  type UpcomingKind,
} from '../../api';
import { AmountField } from '../../components/Amount';
import { CategoryPicker } from '../../components/CategoryPicker';
import { Dialog } from '../../components/Dialog';
import { Figure } from '../../components/Figure';
import { CategoryIcon, Icon, icons } from '../../components/Icon';
import { SubHead } from '../../components/SubHead';
import { amountInput, dayKey, grouped, parseAmount, parseDay } from '../../money';
import { href, type Route } from '../../router';
import { shortDate, TransferIcon } from '../home/HomePage';
import { useWallet } from '../../wallet';
import { t, tn, type Key } from '../../i18n';
import { locale } from '../../language';
import { rows } from '../../motion';

const kinds: { kind: RecurringKind; label: Key; heading: Key }[] = [
  { kind: 'subscription', label: 'Subscription', heading: 'Subscriptions' },
  { kind: 'bill', label: 'Bill', heading: 'Bills and utilities' },
  { kind: 'income', label: 'Income', heading: 'Income' },
];

/** The recurring payments of one kind, as Insights and their own page show them. */
export interface RecurringGroup {
  kind: FormKind;
  heading: Key;
  active: Recurring[];
  stopped: Recurring[];
  /** Found in the records, not added yet. */
  found: RecurringSuggestion[];
  /** What the active ones come to in a month. */
  monthly: number;
}

/** Subscriptions and bills always; income and transfers once there are any. */
export function recurringGroups(o: RecurringOverview): RecurringGroup[] {
  const heads: { kind: FormKind; heading: Key }[] = [...kinds, { kind: 'transfer', heading: 'Transfers' }];
  return heads
    .map(({ kind, heading }) => {
      const mine = o.recurring.filter((r) => (kind === 'transfer' ? !!r.to_account_id : !r.to_account_id && r.kind === kind));
      const active = mine.filter((r) => r.active);
      return {
        kind,
        heading,
        active,
        stopped: mine.filter((r) => !r.active),
        found: o.suggestions.filter((s) => (kind === 'transfer' ? !!s.to_account_id : !s.to_account_id && s.kind === kind)),
        monthly: active.reduce((sum, r) => sum + Math.round(r.estimate / r.months), 0),
      };
    })
    .filter((g) => g.kind === 'subscription' || g.kind === 'bill' || g.active.length + g.stopped.length + g.found.length > 0);
}

/** What a recurring payment's form offers: a transfer is one that goes into an account of the user's own. */
type FormKind = RecurringKind | 'transfer';
const formKinds: { kind: FormKind; label: Key }[] = [...kinds, { kind: 'transfer', label: 'Transfer' }];

/** Under an amount: how often it's paid. */
const per: Record<number, Key> = {
  1: 'a month',
  2: 'every 2 months',
  3: 'every 3 months',
  6: 'every 6 months',
  12: 'a year',
};

const every: Record<number, Key> = {
  1: 'Every month',
  2: 'Every 2 months',
  3: 'Every 3 months',
  6: 'Every 6 months',
  12: 'Every year',
};

/** A YYYY-MM-DD day as "Dec 2" (with the year if it isn't this one). */
export function formatDate(day: string): string {
  const date = parseDay(day);
  const year = date.getFullYear() === new Date().getFullYear() ? undefined : 'numeric';
  return date.toLocaleDateString(locale(), { year, month: 'short', day: 'numeric' });
}

/** Both pages: #/upcoming, everything due by date, and #/recurring?kind=…, what comes back every month. */
export function RecurringPage({ route }: { route: Route }) {
  const w = useWallet();
  const [data, setData] = useState<RecurringOverview | null>(() => api.seen.recurring() ?? null);
  const [up, setUp] = useState<Upcoming | null>(() => api.seen.upcoming() ?? null);
  const [editing, setEditing] = useState<Recurring | RecurringSuggestion | 'new' | null>(null);
  const [oneOff, setOneOff] = useState<UpcomingItem | 'new' | null>(null);
  const [error, setError] = useState('');

  const load = useCallback(() => {
    Promise.all([api.recurring(), api.upcoming()]).then(
      ([d, u]) => {
        setData(d);
        setUp(u);
        setError('');
      },
      (err) => setError(errorMessage(err)),
    );
  }, []);
  // Adding asks whether it repeats: a one-off's form or a recurring payment's.
  const switcher = (repeats: boolean) => (
    <Repeats
      repeats={repeats}
      onChange={(r) => {
        setOneOff(r ? null : 'new');
        setEditing(r ? 'new' : null);
      }}
    />
  );
  const open = (it: UpcomingItem) => {
    if (it.type === 'one_off') setOneOff(it);
    else setEditing(data?.recurring.find((r) => r.id === it.id) ?? null);
  };
  useEffect(load, [load]);

  async function act(fn: () => Promise<unknown>) {
    try {
      await fn();
      load();
    } catch (err) {
      setError(errorMessage(err));
    }
  }

  const add = ({ name, kind, matches, amount, months, start_date, category_id, account_id }: RecurringSuggestion) =>
    api.createRecurring({ name, kind, matches, amount, months, start_date, category_id, account_id, active: true });
  const upcoming = route.page === 'upcoming';
  const groups = data ? recurringGroups(data) : [];
  const wanted = route.params.get('kind') ?? 'subscription';
  const group = groups.find((g) => g.kind === wanted) ?? groups[0];

  return (
    <section>
      {upcoming ? (
        <SubHead back={href('home')} from={t('Home')} title={t('Coming up')}>
          <button type="button" className="round" aria-label={t('Add a payment')} onClick={() => setOneOff('new')}>
            <Icon d={icons.plus} />
          </button>
        </SubHead>
      ) : (
        <SubHead back={href('stats')} from={t('Insights')} title={group ? t(group.heading) : ''}>
          <button type="button" className="round" aria-label={t('Add')} onClick={() => setEditing('new')}>
            <Icon d={icons.plus} />
          </button>
        </SubHead>
      )}
      {error && (
        <p role="alert" className="error">
          {error}
        </p>
      )}
      {upcoming ? (
        up === null ? (
          <div className="card waiting" />
        ) : up.upcoming.length === 0 ? (
          <p className="card nothing">{t('Nothing coming up yet')}</p>
        ) : (
          <ComingUp items={up.upcoming} onOpen={open} />
        )
      ) : (
        group && (
          <div className="recurring-page">
            {group.active.length > 0 && <div className="recurring-total">
              <span className="muted">{t('Every month')}</span>
              <span className="big-figure">
                <Figure id={`recurring-${group.kind}`} amount={group.monthly} />
              </span>
              <span className="muted">{t('{amount} a year', { amount: w.money(group.active.reduce((sum, r) => sum + Math.round((r.estimate * 12) / r.months), 0)) })}</span>
            </div>}
            {group.active.length + group.found.length === 0 && <p className="card nothing">{t('None yet')}</p>}
            {group.active.length > 0 && <Group title={t(group.heading)} items={group.active} onOpen={setEditing} />}
            {group.found.length > 0 && (
              <section aria-label={t('Found in your records')}>
                <div className="section-head">
                  <h2>{t('Found in your records')}</h2>
                  {group.found.length > 1 && (
                    <button type="button" className="link" onClick={() => act(() => Promise.all(group.found.map(add)))}>
                      {t('Add all')}
                    </button>
                  )}
                </div>
                <ul ref={rows} className="list card flush" aria-label={t('Suggestions')}>
                  {group.found.map((s) => {
                    const c = w.category(s.category_id);
                    return (
                      <li key={s.key} className="found">
                        <button type="button" className="record" aria-label={t('Review {name}', { name: s.name })} onClick={() => setEditing(s)}>
                          <CategoryIcon icon={c?.icon} name={c?.name ?? s.name} color={c?.color} />
                          <span className="grow">
                            <span className="record-title">{s.name}</span>
                            <span className="muted small">{tn(s.payments.length, '{n} payment', '{n} payments')}</span>
                          </span>
                          <span className="record-side">
                            <span className="amount">{w.money(s.amount)}</span>
                            <span className="muted small">{t(per[s.months])}</span>
                          </span>
                        </button>
                        <div className="found-actions">
                          <button type="button" className="pick suggested" aria-label={t('Add {name}', { name: s.name })} onClick={() => act(() => add(s))}>
                            {t('Add')}
                          </button>
                          <button type="button" className="pick" onClick={() => act(() => api.dismissRecurring(s.key))}>
                            {t(notThis[group.kind])}
                          </button>
                        </div>
                      </li>
                    );
                  })}
                </ul>
              </section>
            )}
            {group.stopped.length > 0 && (
              <section>
                <div className="section-head">
                  <h2>{t('Stopped')}</h2>
                </div>
                <Group title={t('Stopped')} items={group.stopped} onOpen={setEditing} />
              </section>
            )}
          </div>
        )
      )}
      {oneOff && (
        <OneOffForm
          item={oneOff === 'new' ? undefined : oneOff}
          switcher={oneOff === 'new' ? switcher(false) : undefined}
          onClose={() => setOneOff(null)}
          onSaved={() => {
            setOneOff(null);
            load();
          }}
        />
      )}
      {editing && (
        <RecurringForm
          switcher={editing === 'new' && upcoming ? switcher(true) : undefined}
          kindFirst={upcoming ? undefined : group?.kind}
          recurring={editing === 'new' ? undefined : editing}
          onClose={() => setEditing(null)}
          onSaved={() => {
            setEditing(null);
            load();
          }}
        />
      )}
    </section>
  );
}

/** What a suggestion's no is called, by its kind. */
const notThis: Record<FormKind, Key> = {
  subscription: 'Not a subscription',
  bill: 'Not recurring',
  income: 'Not recurring',
  transfer: 'Not recurring',
};

function Group({ title, items, onOpen }: { title: string; items: Recurring[]; onOpen: (r: Recurring) => void }) {
  const w = useWallet();
  return (
    <ul ref={rows} className="list card flush" aria-label={title}>
      {items.map((r) => {
        const c = w.category(r.category_id);
        return (
          <li key={r.id}>
            <button type="button" className="record" aria-label={t('Edit {name}', { name: r.name })} onClick={() => onOpen(r)}>
              {r.to_account_id ? <TransferIcon /> : <CategoryIcon icon={c?.icon} name={c?.name ?? r.name} color={c?.color} />}
              <span className="grow">
                <span className="record-title">{r.name}</span>
                <span className={r.active && r.late ? 'small late' : 'muted small'}>{status(r)}</span>
              </span>
              <span className="record-side">
                <span className="amount">
                  {r.kind === 'bill' && !r.to_account_id && r.payments.length > 1 ? '≈ ' : ''}
                  {w.money(r.estimate)}
                </span>
                <span className="muted small">{t(per[r.months])}</span>
              </span>
            </button>
          </li>
        );
      })}
    </ul>
  );
}

/** A day near today (within about half a year) without its year: "Jan 9", not "Jan 9, 2027". */
function nearDate(day: string): string {
  const away = Math.abs(parseDay(day).getTime() - Date.now());
  return away < 180 * 864e5 ? shortDate(day) : formatDate(day);
}

/** When it's next due, or was last paid. */
function status(r: Recurring): string {
  if (!r.active) return r.last_paid ? t('Last paid {date}', { date: nearDate(r.last_paid.date) }) : t('Stopped');
  if (!r.next_due) return '';
  return r.late ? t('Was due {date}', { date: nearDate(r.next_due) }) : t('Next {date}', { date: nearDate(r.next_due) });
}

function RecurringForm({
  recurring,
  switcher,
  kindFirst = 'subscription',
  onClose,
  onSaved,
}: {
  recurring?: Recurring | RecurringSuggestion;
  switcher?: ReactNode;
  /** What a new one starts as. */
  kindFirst?: FormKind;
  onClose: () => void;
  onSaved: () => void;
}) {
  const w = useWallet();
  const exp = w.settings.currency_exponent;
  const saved = recurring && 'id' in recurring ? recurring : undefined;
  const [name, setName] = useState(recurring?.name ?? '');
  const [kind, setKind] = useState<FormKind>(recurring?.to_account_id ? 'transfer' : (recurring?.kind ?? kindFirst));
  const [amount, setAmount] = useState(recurring ? grouped(amountInput(saved ? saved.amount : recurring.amount, exp)) : '');
  const [months, setMonths] = useState(recurring?.months ?? 1);
  const [start, setStart] = useState(saved?.next_due ?? recurring?.start_date ?? dayKey(new Date()));
  const [categoryId, setCategoryId] = useState<number | null>(recurring?.category_id ?? null);
  const [accountId, setAccountId] = useState<number | null>(recurring?.account_id ?? null);
  const [toId, setToId] = useState<number | null>(recurring?.to_account_id ?? w.accounts.find((a) => a.kind === 'investment' && !a.archived)?.id ?? null);
  const [matches, setMatches] = useState((recurring?.matches ?? []).join(', '));
  const [active, setActive] = useState(saved?.active ?? true);
  const [picking, setPicking] = useState(false);
  const [error, setError] = useState('');
  const catId = useId();
  const recordKind = kind === 'income' ? 'income' : 'expense';
  const rawChosen = w.category(categoryId);
  const chosen = rawChosen?.kind === recordKind ? rawChosen : undefined;

  async function save(e: FormEvent) {
    e.preventDefault();
    const minor = parseAmount(amount, exp);
    if (!minor) {
      setError(t('Enter an amount.'));
      return;
    }
    const transfer = kind === 'transfer';
    if (transfer && accountId === toId) {
      setError(t('Choose two different accounts.'));
      return;
    }
    const input: RecurringInput = {
      name: name.trim() || (transfer ? (w.account(toId)?.name ?? '') : ''),
      kind: transfer ? 'bill' : kind,
      matches: matches
        .split(',')
        .map((m) => m.trim())
        .filter(Boolean),
      amount: minor,
      months,
      start_date: start,
      category_id: !transfer && w.category(categoryId)?.kind === recordKind ? categoryId : null,
      account_id: accountId,
      to_account_id: transfer ? toId : null,
      active,
    };
    try {
      if (saved) await api.updateRecurring(saved.id, input);
      else await api.createRecurring(input);
      onSaved();
    } catch (err) {
      setError(errorMessage(err));
    }
  }

  async function remove() {
    if (!saved || !confirm(t('Delete "{name}"? Its records stay.', { name: saved.name }))) return;
    try {
      await api.deleteRecurring(saved.id);
      onSaved();
    } catch (err) {
      setError(errorMessage(err));
    }
  }

  return (
    <>
      <Dialog title={saved ? t('Edit recurring payment') : t('New recurring payment')} onClose={onClose}>
        <form className="stack" onSubmit={save}>
          {switcher}
          <div
            className="segmented"
            role="radiogroup"
            aria-label={t('Type')}
            style={{ '--seg-index': Math.max(0, formKinds.findIndex((k) => k.kind === kind)), '--seg-count': formKinds.length } as CSSProperties}
          >
            {formKinds.map((k) => (
              <label key={k.kind} className={kind === k.kind ? 'on' : ''}>
                <input type="radio" name="kind" value={k.kind} checked={kind === k.kind} onChange={() => setKind(k.kind)} />
                {t(k.label)}
              </label>
            ))}
          </div>
          <label className="field">
            {t('Name')}
            <input
              required={kind !== 'transfer'}
              maxLength={60}
              value={name}
              placeholder={kind === 'transfer' ? w.account(toId)?.name : undefined}
              onChange={(e) => setName(e.target.value)}
            />
          </label>
          <label className="field">
            {kind === 'bill' ? t('About how much ({currency})', { currency: w.settings.currency }) : t('Amount ({currency})', { currency: w.settings.currency })}
            <AmountField exp={exp} required value={amount} onType={setAmount} />
          </label>
          <fieldset className="chip-pick">
            <legend>{t('How often')}</legend>
            <div className="chips">
              {Object.entries(every).map(([m, label]) => (
                <label key={m} className={months === Number(m) ? 'chip on' : 'chip'}>
                  <input type="radio" name="months" checked={months === Number(m)} onChange={() => setMonths(Number(m))} />
                  {t(label)}
                </label>
              ))}
            </div>
          </fieldset>
          <label className="field">
            {t('Next due')}
            <input type="date" required value={start} onChange={(e) => setStart(e.target.value)} />
          </label>
          {kind !== 'transfer' && (
            <div className="field">
              <label htmlFor={catId}>{t('Category')}</label>
              <button
                id={catId}
                type="button"
                className={chosen ? 'picker-trigger' : 'picker-trigger placeholder'}
                aria-haspopup="dialog"
                aria-describedby={`${catId}-val`}
                onClick={() => setPicking(true)}
              >
                {chosen && <CategoryIcon icon={chosen.icon} name={chosen.name} color={chosen.color} size="small" />}
                <span id={`${catId}-val`} className="ellipsis grow">
                  {chosen ? (categoryPath(chosen.id, w.categories) ?? chosen.name) : t('No category')}
                </span>
                <Icon d={icons.expand} className="picker-caret" />
              </button>
            </div>
          )}
          <label className="field">
            {kind === 'transfer' ? t('From') : t('Account')}
            <select value={accountId ?? ''} onChange={(e) => setAccountId(e.target.value ? Number(e.target.value) : null)}>
              <option value="">{t('Any account')}</option>
              {w.accounts
                .filter((a) => !a.archived || a.id === accountId)
                .map((a) => (
                  <option key={a.id} value={a.id}>
                    {a.name}
                  </option>
                ))}
            </select>
          </label>
          {kind === 'transfer' ? (
            <label className="field">
              {t('To')}
              <select required value={toId ?? ''} onChange={(e) => setToId(e.target.value ? Number(e.target.value) : null)}>
                <option value="" disabled>
                  {t('Choose an account')}
                </option>
                {w.accounts
                  .filter((a) => !a.archived || a.id === toId)
                  .map((a) => (
                    <option key={a.id} value={a.id}>
                      {a.name}
                    </option>
                  ))}
              </select>
            </label>
          ) : (
            <label className="field">
              {t('Records it matches')}
              <input value={matches} placeholder={name} onChange={(e) => setMatches(e.target.value)} />
              <span className="muted small">{t('Separate names with commas')}</span>
            </label>
          )}
          {saved && (
            <label className="check">
              <input type="checkbox" checked={!active} onChange={(e) => setActive(!e.target.checked)} />
              {t('Stopped (cancelled, or paid off)')}
            </label>
          )}
          {saved && saved.payments.length > 0 && <Payments recurring={saved} />}
          {error && (
            <p role="alert" className="error">
              {error}
            </p>
          )}
          <div className="row end">
            {saved && (
              <button type="button" className="link danger" onClick={remove}>
                {t('Delete')}
              </button>
            )}
            <span className="grow" />
            <button type="submit">{saved ? t('Save') : t('Add')}</button>
          </div>
        </form>
      </Dialog>
      {picking && (
        <CategoryPicker
          categories={w.categories}
          kind={recordKind}
          selected={chosen?.id ?? null}
          title={t('Category')}
          extras={[{ label: t('No category'), selected: !chosen, onPick: () => setCategoryId(null) }]}
          onPick={(c) => setCategoryId(c.id)}
          onClose={() => setPicking(false)}
        />
      )}
    </>
  );
}

function Payments({ recurring }: { recurring: Recurring }) {
  const w = useWallet();
  return (
    <div className="stack tight">
      <h3 className="small muted">{t('Its records')}</h3>
      <ul className="list rows" aria-label={t('Its records')}>
        {recurring.payments.map((p) => (
          <li key={p.transaction_id} className="row">
            <span className="small muted">{formatDate(p.date)}</span>
            <span className="grow ellipsis small">{p.label}</span>
            <strong className="small">{w.money(p.amount)}</strong>
          </li>
        ))}
      </ul>
    </div>
  );
}

/** Whether a new payment repeats: a one-off's form, or a recurring payment's. */
function Repeats({ repeats, onChange }: { repeats: boolean; onChange: (repeats: boolean) => void }) {
  const options: { value: boolean; label: Key }[] = [
    { value: false, label: 'Once' },
    { value: true, label: 'Repeats' },
  ];
  return (
    <div
      className="segmented"
      role="radiogroup"
      aria-label={t('Repeats')}
      style={{ '--seg-index': repeats ? 1 : 0, '--seg-count': 2 } as CSSProperties}
    >
      {options.map((o) => (
        <label key={String(o.value)} className={repeats === o.value ? 'on' : ''}>
          <input type="radio" name="repeats" checked={repeats === o.value} onChange={() => onChange(o.value)} />
          {t(o.label)}
        </label>
      ))}
    </div>
  );
}

/** Everything due, by date, with the account's balance after each. */
function ComingUp({ items, onOpen }: { items: UpcomingItem[]; onOpen: (it: UpcomingItem) => void }) {
  const w = useWallet();
  const [all, setAll] = useState(false);
  const name = (id: number | null) => w.accounts.find((a) => a.id === id)?.name;
  // The next two weeks (and anything late); the rest on asking, since the
  // recurring ones are listed again below. At least the next three.
  const soon = dayKey(new Date(Date.now() + 14 * 864e5));
  const near = items.filter((it) => it.due_date <= soon || it.status === 'late');
  const shown = all ? items : near.length >= 3 ? near : items.slice(0, 3);
  const more = items.length - shown.length;
  return (
    <>
      <ul ref={rows} className="list card flush" aria-label={t('Coming up')}>
        {shown.map((it) => {
          const c = w.category(it.category_id);
          const from = name(it.account_id);
          const to = name(it.to_account_id);
          const when =
            it.status === 'paid'
              ? t('Paid, due {date}', { date: shortDate(it.due_date) })
              : it.status === 'late'
                ? t('Was due {date}', { date: shortDate(it.due_date) })
                : shortDate(it.due_date);
          return (
            <li key={`${it.type}-${it.id}`}>
              <button type="button" className="record" aria-label={t('Edit {name}', { name: it.name })} onClick={() => onOpen(it)}>
                {it.kind === 'transfer' ? <TransferIcon /> : <CategoryIcon icon={c?.icon} name={c?.name ?? it.name} color={c?.color} />}
                <span className="grow">
                  <span className="record-title">{it.name}</span>
                  <span className={it.status === 'late' ? 'small late block' : 'muted small block'}>
                    {when}
                  </span>
                  {from && it.status !== 'paid' && (
                    <span className={it.short ? 'small late block ellipsis' : 'muted small block ellipsis'}>
                      {it.short ? t('{account} would be short', { account: from }) : to ? `${from} → ${to}` : from}
                    </span>
                  )}
                </span>
                {/* The amount, and under it what the account has left once it's paid. */}
                <span className="record-side">
                  <span className={it.kind === 'income' ? 'amount income' : 'amount'}>
                    {it.kind === 'income' ? '+' : ''}
                    {it.type === 'recurring' && it.kind === 'expense' && it.months > 0 ? '≈ ' : ''}
                    {w.money(it.amount)}
                  </span>
                  {it.balance_after !== null && it.status !== 'paid' && (
                    <span className={it.short ? 'small late' : 'muted small'}>{t('{amount} left', { amount: w.money(it.balance_after) })}</span>
                  )}
                </span>
              </button>
            </li>
          );
        })}
      </ul>
      {(more > 0 || all) && items.length > 3 && (
        <button type="button" className="secondary show-all" onClick={() => setAll(!all)}>
          {all ? t('Show less') : t('Show all {n}', { n: items.length })}
        </button>
      )}
    </>
  );
}

const oneOffKinds: { kind: UpcomingKind; label: Key }[] = [
  { kind: 'transfer', label: 'Bill or transfer' },
  { kind: 'expense', label: 'Payment' },
  { kind: 'income', label: 'Income' },
];

/** A one-off: a card's bill (a transfer from the bank to the card), a payment, or income. */
function OneOffForm({
  item,
  switcher,
  onClose,
  onSaved,
}: {
  item?: UpcomingItem;
  switcher?: ReactNode;
  onClose: () => void;
  onSaved: () => void;
}) {
  const w = useWallet();
  const exp = w.settings.currency_exponent;
  const accounts = w.accounts.filter((a) => !a.archived || a.id === item?.account_id || a.id === item?.to_account_id);
  const [kind, setKind] = useState<UpcomingKind>(item?.kind ?? 'transfer');
  const [name, setName] = useState(item?.name ?? '');
  const [amount, setAmount] = useState(item ? grouped(amountInput(item.amount, exp)) : '');
  const [due, setDue] = useState(item?.due_date ?? dayKey(new Date()));
  const [from, setFrom] = useState<number | null>(item?.account_id ?? accounts.find((a) => a.kind === 'bank')?.id ?? accounts[0]?.id ?? null);
  const [to, setTo] = useState<number | null>(item?.to_account_id ?? accounts.find((a) => a.kind === 'credit_card')?.id ?? null);
  const [categoryId, setCategoryId] = useState<number | null>(item?.category_id ?? null);
  const [note, setNote] = useState(item?.note ?? '');
  const [picking, setPicking] = useState(false);
  const [error, setError] = useState('');
  const catId = useId();
  const rawChosen = w.category(categoryId);
  const chosen = kind !== 'transfer' && rawChosen?.kind === kind ? rawChosen : undefined;
  const toName = accounts.find((a) => a.id === to)?.name ?? '';

  async function save(e: FormEvent) {
    e.preventDefault();
    const minor = parseAmount(amount, exp);
    if (!minor) {
      setError(t('Enter an amount.'));
      return;
    }
    if (from === null) {
      setError(t('Choose an account.'));
      return;
    }
    const input: OneOffInput = {
      name: name.trim(),
      kind,
      amount: minor,
      due_date: due,
      account_id: from,
      to_account_id: kind === 'transfer' ? to : null,
      category_id: chosen?.id ?? null,
      note: note.trim(),
    };
    try {
      if (item) await api.updateUpcoming(item.id, input);
      else await api.createUpcoming(input);
      onSaved();
    } catch (err) {
      setError(errorMessage(err));
    }
  }

  async function remove() {
    if (!item || !confirm(t('Delete "{name}"? Its records stay.', { name: item.name }))) return;
    try {
      await api.deleteUpcoming(item.id);
      onSaved();
    } catch (err) {
      setError(errorMessage(err));
    }
  }

  return (
    <>
      <Dialog title={item ? t('Edit upcoming payment') : t('New upcoming payment')} onClose={onClose}>
        <form className="stack" onSubmit={save}>
          {switcher}
          <div
            className="segmented"
            role="radiogroup"
            aria-label={t('Type')}
            style={{ '--seg-index': Math.max(0, oneOffKinds.findIndex((k) => k.kind === kind)), '--seg-count': oneOffKinds.length } as CSSProperties}
          >
            {oneOffKinds.map((k) => (
              <label key={k.kind} className={kind === k.kind ? 'on' : ''}>
                <input type="radio" name="one-off-kind" value={k.kind} checked={kind === k.kind} onChange={() => setKind(k.kind)} />
                {t(k.label)}
              </label>
            ))}
          </div>
          <label className="field">
            {t('Amount ({currency})', { currency: w.settings.currency })}
            <AmountField exp={exp} required value={amount} onType={setAmount} />
          </label>
          <label className="field">
            {t('Due')}
            <input type="date" required value={due} onChange={(e) => setDue(e.target.value)} />
          </label>
          <label className="field">
            {kind === 'income' ? t('Into') : t('From')}
            <select required value={from ?? ''} onChange={(e) => setFrom(e.target.value ? Number(e.target.value) : null)}>
              {accounts.map((a) => (
                <option key={a.id} value={a.id}>
                  {a.name}
                </option>
              ))}
            </select>
          </label>
          {kind === 'transfer' && (
            <label className="field">
              {t('To')}
              <select required value={to ?? ''} onChange={(e) => setTo(e.target.value ? Number(e.target.value) : null)}>
                <option value="" disabled>
                  {t('Choose an account')}
                </option>
                {accounts
                  .filter((a) => a.id !== from)
                  .map((a) => (
                    <option key={a.id} value={a.id}>
                      {a.name}
                    </option>
                  ))}
              </select>
            </label>
          )}
          <label className="field">
            {t('Name')}
            <input
              required={kind !== 'transfer'}
              maxLength={60}
              value={name}
              placeholder={kind === 'transfer' ? toName : ''}
              onChange={(e) => setName(e.target.value)}
            />
          </label>
          {kind !== 'transfer' && (
            <div className="field">
              <label htmlFor={catId}>{t('Category')}</label>
              <button
                id={catId}
                type="button"
                className={chosen ? 'picker-trigger' : 'picker-trigger placeholder'}
                aria-haspopup="dialog"
                aria-describedby={`${catId}-val`}
                onClick={() => setPicking(true)}
              >
                {chosen && <CategoryIcon icon={chosen.icon} name={chosen.name} color={chosen.color} size="small" />}
                <span id={`${catId}-val`} className="ellipsis grow">
                  {chosen ? (categoryPath(chosen.id, w.categories) ?? chosen.name) : t('No category')}
                </span>
                <Icon d={icons.expand} className="picker-caret" />
              </button>
            </div>
          )}
          <label className="field">
            {t('Note')}
            <input maxLength={200} value={note} onChange={(e) => setNote(e.target.value)} />
          </label>
          {item?.status === 'paid' && <p className="muted small">{t('Paid')}</p>}
          {error && (
            <p role="alert" className="error">
              {error}
            </p>
          )}
          <div className="row end">
            {item && (
              <button type="button" className="link danger" onClick={remove}>
                {t('Delete')}
              </button>
            )}
            <span className="grow" />
            <button type="submit">{item ? t('Save') : t('Add')}</button>
          </div>
        </form>
      </Dialog>
      {picking && kind !== 'transfer' && (
        <CategoryPicker
          categories={w.categories}
          kind={kind}
          selected={chosen?.id ?? null}
          title={t('Category')}
          extras={[{ label: t('No category'), selected: !chosen, onPick: () => setCategoryId(null) }]}
          onPick={(c) => setCategoryId(c.id)}
          onClose={() => setPicking(false)}
        />
      )}
    </>
  );
}
