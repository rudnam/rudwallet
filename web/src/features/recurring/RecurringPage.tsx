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
import { CategoryPicker } from '../../components/CategoryPicker';
import { Dialog } from '../../components/Dialog';
import { CategoryIcon, Icon, icons } from '../../components/Icon';
import { amountInput, dayKey, parseAmount } from '../../money';
import { href } from '../../router';
import { useWallet } from '../../wallet';
import { t, tn, type Key } from '../../i18n';
import { locale } from '../../language';

const kinds: { kind: RecurringKind; label: Key; heading: Key }[] = [
  { kind: 'subscription', label: 'Subscription', heading: 'Subscriptions' },
  { kind: 'bill', label: 'Bill', heading: 'Bills and utilities' },
  { kind: 'income', label: 'Income', heading: 'Income' },
];

/** What a recurring payment's form offers: a transfer is one that goes into an account of the user's own. */
type FormKind = RecurringKind | 'transfer';
const formKinds: { kind: FormKind; label: Key }[] = [...kinds, { kind: 'transfer', label: 'Transfer' }];

const every: Record<number, Key> = {
  1: 'Every month',
  2: 'Every 2 months',
  3: 'Every 3 months',
  6: 'Every 6 months',
  12: 'Every year',
};

/** A YYYY-MM-DD day as "Dec 2" (with the year if it isn't this one). */
export function formatDate(day: string): string {
  const [y, m, d] = day.split('-').map(Number);
  const date = new Date(y, m - 1, d);
  const year = y === new Date().getFullYear() ? undefined : 'numeric';
  return date.toLocaleDateString(locale(), { year, month: 'short', day: 'numeric' });
}

/** A YYYY-MM-DD day as "Jan 1", without the year: upcoming days are at most two months away. */
export function shortDate(day: string): string {
  const [y, m, d] = day.split('-').map(Number);
  return new Date(y, m - 1, d).toLocaleDateString(locale(), { month: 'short', day: 'numeric' });
}

export function RecurringPage() {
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
  const suggestions = data?.suggestions ?? [];
  const active = data?.recurring.filter((r) => r.active) ?? [];
  const stopped = data?.recurring.filter((r) => !r.active) ?? [];

  return (
    <section className="stack">
      <a className="back" href={href('home')}>
        <Icon d={icons.back} />
        {t('Home')}
      </a>
      <header className="page-head">
        <div>
          <h1>{t('Upcoming')}</h1>
        </div>
        <button type="button" className="secondary" onClick={() => setOneOff('new')}>
          {t('Add')}
        </button>
      </header>
      {error && (
        <p role="alert" className="error">
          {error}
        </p>
      )}
      {data === null ? (
        <p className="muted">{t('Loading…')}</p>
      ) : (
        <>
          {up && up.upcoming.length > 0 && <ComingUp items={up.upcoming} onOpen={open} />}

          {suggestions.length > 0 && (
            <div className="card stack" aria-label={t('Found in your records')}>
              <div className="section-head">
                <h2>{t('Found in your records')}</h2>
                {suggestions.length > 1 && (
                  <button type="button" className="link" onClick={() => act(() => Promise.all(suggestions.map(add)))}>
                    {t('Add all')}
                  </button>
                )}
              </div>
              <ul className="list flush rows" aria-label={t('Suggestions')}>
                {suggestions.map((s) => {
                  const c = w.category(s.category_id);
                  return (
                    <li key={s.key} className="stack tight">
                      <div className="row">
                        <CategoryIcon icon={c?.icon} name={c?.name ?? s.name} color={c?.color} />
                        <button
                          type="button"
                          className="grow unstyled"
                          aria-label={t('Review {name}', { name: s.name })}
                          onClick={() => setEditing(s)}
                        >
                          <strong className="block ellipsis">{s.name}</strong>
                          <span className="muted small">
                            {t(kindLabel(s.kind))} · {t(every[s.months])}
                          </span>
                        </button>
                        <span className="recurring-figures">
                          <strong className="block">{w.money(s.amount)}</strong>
                          <span className="muted small">{tn(s.payments.length, '{n} payment', '{n} payments')}</span>
                        </span>
                      </div>
                      <div className="recurring-actions">
                        <button type="button" className="link quiet" onClick={() => act(() => api.dismissRecurring(s.key))}>
                          {t('Not recurring')}
                        </button>
                        <button type="button" className="link" aria-label={t('Add {name}', { name: s.name })} onClick={() => act(() => add(s))}>
                          {t('Add')}
                        </button>
                      </div>
                    </li>
                  );
                })}
              </ul>
            </div>
          )}

          {data.recurring.length === 0 && suggestions.length === 0 && (up?.upcoming.length ?? 0) === 0 && (
            <div className="card stack empty">
              <span className="empty-mark" aria-hidden="true">
                <Icon d={icons.repeat} className="glyph" />
              </span>
              <h2>{t('Nothing coming up yet')}</h2>
              <button type="button" onClick={() => setOneOff('new')}>
                {t('Add a payment')}
              </button>
            </div>
          )}

          {kinds.map(({ kind, heading }) => {
            const items = active.filter((r) => r.kind === kind && !r.to_account_id);
            return items.length > 0 && <Group key={kind} title={t(heading)} items={items} onOpen={setEditing} />;
          })}
          {active.some((r) => r.to_account_id) && (
            <Group title={t('Transfers')} items={active.filter((r) => r.to_account_id)} onOpen={setEditing} />
          )}
          {stopped.length > 0 && <Group title={t('Stopped')} items={stopped} onOpen={setEditing} />}
        </>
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
          switcher={editing === 'new' ? switcher(true) : undefined}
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

function kindLabel(kind: RecurringKind): Key {
  return kinds.find((k) => k.kind === kind)!.label;
}

function Group({ title, items, onOpen }: { title: string; items: Recurring[]; onOpen: (r: Recurring) => void }) {
  const w = useWallet();
  const total = items.reduce((sum, r) => sum + Math.round(r.estimate / r.months), 0);
  return (
    <div className="stack tight">
      <div className="section-head">
        <h2>{title}</h2>
        {items[0].active && <span className="muted small">{t('About {amount} a month', { amount: w.money(total) })}</span>}
      </div>
      <ul className="list card flush" aria-label={title}>
        {items.map((r) => {
          const c = w.category(r.category_id);
          return (
            <li key={r.id}>
              <button type="button" className="record" aria-label={t('Edit {name}', { name: r.name })} onClick={() => onOpen(r)}>
                {r.to_account_id ? (
                  <span className="cat-icon" aria-hidden="true">
                    <Icon d={icons.transfer} className="glyph" />
                  </span>
                ) : (
                  <CategoryIcon icon={c?.icon} name={c?.name ?? r.name} color={c?.color} />
                )}
                <span className="grow">
                  <strong className="block ellipsis">{r.name}</strong>
                  <span className={r.active && r.late ? 'small late' : 'muted small'}>{status(r)}</span>
                </span>
                <span className="recurring-figures">
                  <strong className="block">
                    {r.kind === 'bill' && !r.to_account_id && r.payments.length > 1 ? '≈ ' : ''}
                    {w.money(r.estimate)}
                  </strong>
                  <span className="muted small">{t(every[r.months])}</span>
                </span>
              </button>
            </li>
          );
        })}
      </ul>
    </div>
  );
}

/** A day near today (within about half a year) without its year: "Jan 9", not "Jan 9, 2027". */
function nearDate(day: string): string {
  const [y, m, d] = day.split('-').map(Number);
  const away = Math.abs(new Date(y, m - 1, d).getTime() - Date.now());
  return away < 180 * 864e5 ? shortDate(day) : formatDate(day);
}

/** When it was paid and when it's next due, in a line. */
function status(r: Recurring): string {
  const formatDate = nearDate;
  if (!r.active) return r.last_paid ? t('Last paid {date}', { date: formatDate(r.last_paid.date) }) : t('Stopped');
  if (!r.next_due) return '';
  if (r.late) return t('Was due {date}', { date: formatDate(r.next_due) });
  const next = t('Next {date}', { date: formatDate(r.next_due) });
  return r.last_paid ? `${t('Paid {date}', { date: formatDate(r.last_paid.date) })} · ${next}` : next;
}

function RecurringForm({
  recurring,
  switcher,
  onClose,
  onSaved,
}: {
  recurring?: Recurring | RecurringSuggestion;
  switcher?: ReactNode;
  onClose: () => void;
  onSaved: () => void;
}) {
  const w = useWallet();
  const exp = w.settings.currency_exponent;
  const saved = recurring && 'id' in recurring ? recurring : undefined;
  const [name, setName] = useState(recurring?.name ?? '');
  const [kind, setKind] = useState<FormKind>(recurring?.to_account_id ? 'transfer' : (recurring?.kind ?? 'subscription'));
  const [amount, setAmount] = useState(recurring ? amountInput(saved ? saved.amount : recurring.amount, exp) : '');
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
            <input inputMode="decimal" required value={amount} onChange={(e) => setAmount(e.target.value)} />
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
    <div className="stack tight">
      <div className="section-head">
        <h2>{t('Coming up')}</h2>
        {(more > 0 || all) && items.length > 3 && (
          <button type="button" className="link" onClick={() => setAll(!all)}>
            {all ? t('Show less') : t('Show all {n}', { n: items.length })}
          </button>
        )}
      </div>
      <ul className="list card flush" aria-label={t('Coming up')}>
        {shown.map((it) => {
          const c = w.category(it.category_id);
          const from = name(it.account_id);
          const to = name(it.to_account_id);
          const when =
            it.status === 'paid'
              ? t('Paid · was due {date}', { date: shortDate(it.due_date) })
              : it.status === 'late'
                ? t('Was due {date}', { date: shortDate(it.due_date) })
                : shortDate(it.due_date);
          return (
            <li key={`${it.type}-${it.id}`}>
              <button type="button" className="record" aria-label={t('Edit {name}', { name: it.name })} onClick={() => onOpen(it)}>
                {it.kind === 'transfer' ? (
                  <span className="cat-icon" aria-hidden="true">
                    <Icon d={icons.transfer} className="glyph" />
                  </span>
                ) : (
                  <CategoryIcon icon={c?.icon} name={c?.name ?? it.name} color={c?.color} />
                )}
                <span className="grow">
                  <strong className="block ellipsis">{it.name}</strong>
                  <span className={it.status === 'late' ? 'small late block' : 'muted small block'}>
                    {when}
                    {it.months > 0 && ` · ${t(every[it.months])}`}
                  </span>
                  {from && it.status !== 'paid' && (
                    <span className={it.short ? 'small late block ellipsis' : 'muted small block ellipsis'}>
                      {it.short ? t('{account} would be short', { account: from }) : to ? `${from} → ${to}` : from}
                    </span>
                  )}
                </span>
                {/* The amount, and under it what the account has left once it's paid. */}
                <span className="recurring-figures">
                  <strong className={it.kind === 'income' ? 'block income' : 'block'}>
                    {it.kind === 'income' ? '+' : ''}
                    {it.type === 'recurring' && it.kind === 'expense' && it.months > 0 ? '≈ ' : ''}
                    {w.money(it.amount)}
                  </strong>
                  {it.balance_after !== null && it.status !== 'paid' && (
                    <span className={it.short ? 'small late' : 'muted small'}>{t('{amount} left', { amount: w.money(it.balance_after) })}</span>
                  )}
                </span>
              </button>
            </li>
          );
        })}
      </ul>
    </div>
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
  const [amount, setAmount] = useState(item ? amountInput(item.amount, exp) : '');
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
            <input inputMode="decimal" required value={amount} onChange={(e) => setAmount(e.target.value)} />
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
