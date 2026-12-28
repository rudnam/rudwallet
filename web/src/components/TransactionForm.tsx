// Add, edit, or review a record.
import { useEffect, useState, type CSSProperties, type FormEvent } from 'react';
import { categoryPath } from '../categories';
import { api, errorMessage, type Fund, type Transaction, type TransactionInput, type TransactionKind } from '../api';
import { t, type Key } from '../i18n';
import { amountInput, currencySymbol, formatDay, formatTime, grouped, parseAmount, toLocalInput } from '../money';
import { useToast } from '../toast';
import { useWallet } from '../wallet';
import { CategoryPicker } from './CategoryPicker';
import { Dialog } from './Dialog';
import { AddFund, parseUnits, unitsInput } from './Funds';
import { addTag, TagField } from './TagField';
import { CategoryIcon, Icon, icons } from './Icon';

interface Props {
  /** The record to edit; omit to add a new one. */
  record?: Transaction;
  onClose: () => void;
  /** Called after a save or delete, so the page can reload. */
  onSaved: () => void;
  /** Starting values for a new record. */
  draft?: { payee?: string; note?: string; occurred_at?: string };
}

// New records start in the account used last time.
const lastAccountKey = 'wallet:last-account';

/** What the user did last time at each payee, from recent records. */
type Habit = { category_id: number | null; account_id: number; kind: TransactionKind };

/** One field an edit changes, as the user reads it. */
type Change = { field: string; from: string; to: string };

/**
 * The last payees fetched, for the next form: payees it fetches are suggested
 * at once.
 */
let knownHabits: Map<string, Habit> | null = null;
/** The fund last bought in each investment account, from the same records. */
let knownFunds = new Map<number, number>();

/** How many recent payees are offered as one-tap chips on a new record. */
const fewPayees = 4;

/**
 * Phones and tablets get the app's own number pad for the amount, so the
 * keyboard doesn't jump up over the form. A mouse and keyboard type as usual.
 */
const touch = typeof matchMedia === 'function' && matchMedia('(pointer: coarse)').matches;

const kindNames: Record<TransactionKind, Key> = { expense: 'Expense', income: 'Income', transfer: 'Transfer' };

export function TransactionForm({ record, onClose, onSaved, draft }: Props) {
  const w = useWallet();
  const toast = useToast();
  const exp = w.settings.currency_exponent;
  const reviewing = record?.status === 'review';
  const accounts = w.accounts.filter((a) => !a.archived || a.id === record?.account_id || a.id === record?.to_account_id);
  const remembered = Number(localStorage.getItem(lastAccountKey));

  const [kind, setKind] = useState<TransactionKind>(record?.kind ?? 'expense');
  const [amount, setAmount] = useState(record && record.amount > 0 ? amountInput(record.amount, exp) : '');
  const [accountId, setAccountId] = useState(
    record?.account_id ?? accounts.find((a) => a.id === remembered)?.id ?? accounts[0]?.id ?? 0,
  );
  const [toAccountId, setToAccountId] = useState(
    record?.to_account_id ?? accounts.find((a) => a.id !== accountId)?.id ?? 0,
  );
  const [categoryId, setCategoryId] = useState<number | null>(record?.category_id ?? null);
  const [when, setWhen] = useState(toLocalInput(new Date(record?.occurred_at ?? draft?.occurred_at ?? Date.now())));
  const [payee, setPayee] = useState(record?.payee ?? draft?.payee ?? '');
  const [note, setNote] = useState(record?.note ?? draft?.note ?? '');
  const [tags, setTags] = useState<string[]>(record?.tags ?? []);
  const [tagText, setTagText] = useState('');
  const [knownTags, setKnownTags] = useState<string[]>(() => api.seen.tags()?.map((x) => x.name) ?? []);
  const [habits, setHabits] = useState<Map<string, Habit>>(() => knownHabits ?? new Map());
  const [picking, setPicking] = useState(false);
  // What a transfer buys or sells. Not chosen yet, it's the account's usual one.
  const [fundId, setFundId] = useState<number | null | undefined>(record ? (record.fund_id ?? null) : undefined);
  const [units, setUnits] = useState(record?.units ? unitsInput(record.units) : '');
  const [addingFund, setAddingFund] = useState(false);
  const [newFunds, setNewFunds] = useState<Fund[]>([]);
  const [error, setError] = useState('');
  const [busy, setBusy] = useState(false);
  // An edit waiting for the user to check what it changes.
  const [pending, setPending] = useState<{ input: TransactionInput; changes: Change[] } | null>(null);
  // A new record on a touch screen is entered on the number pad, which stays
  // at the bottom of the sheet, in the thumb's reach, with Save on it. It
  // steps aside only while a text field has the phone's keyboard.
  const quick = touch && !record;
  const [typing, setTyping] = useState(false);
  const pad = quick && !typing;
  // The date shows as a chip until the user asks to change it.
  const [editingWhen, setEditingWhen] = useState(false);

  // Suggest payees from the last few months; picking one fills in its category.
  useEffect(() => {
    // From the start of a day, so every opening that day asks for the same
    // thing: the answer kept on the device is replaced, not added to (a new
    // one each time pushed out the months the Records page opens on).
    const from = new Date();
    from.setHours(0, 0, 0, 0);
    from.setDate(from.getDate() - 120);
    api.transactions({ from, status: 'confirmed' }).then(
      (list) => {
        const m = new Map<string, Habit>();
        for (const t of list) {
          if (t.payee && !m.has(t.payee)) m.set(t.payee, t);
        }
        const bought = new Map<number, number>();
        for (const t of list) {
          if (t.fund_id && t.to_account_id && !bought.has(t.to_account_id)) bought.set(t.to_account_id, t.fund_id);
        }
        knownFunds = bought;
        knownHabits = m;
        setHabits(m);
      },
      () => {},
    );
    api.tags().then((list) => setKnownTags(list.map((x) => x.name)), () => {});
  }, []);

  const chosen = kind === 'transfer' ? undefined : w.category(categoryId);
  const quickCategories = (() => {
    if (kind === 'transfer') return [];
    const mains = w.categories.filter((c) => c.kind === kind && c.parent_id === null);
    if (!chosen) return mains.slice(0, 4);
    const rest = mains.filter((c) => c.id !== chosen.id);
    return [chosen, ...rest].slice(0, 4);
  })();
  // A transfer into or out of an investment account buys or sells one of its funds.
  const invested =
    kind === 'transfer' ? [toAccountId, accountId].map((id) => w.account(id)).find((a) => a?.kind === 'investment') : undefined;
  const funds = invested ? [...(w.funds ?? []), ...newFunds.filter((f) => !w.funds?.some((o) => o.id === f.id))].filter((f) => f.account_id === invested.id) : [];
  const usual = funds.find((f) => f.id === knownFunds.get(invested?.id ?? 0)) ?? (funds.length === 1 ? funds[0] : undefined);
  const fund = fundId === undefined ? usual : funds.find((f) => f.id === fundId);
  const duplicate = record?.duplicate_of_id ? record.duplicate_of_id : null;

  function changeKind(k: TransactionKind) {
    setKind(k);
    if (w.category(categoryId)?.kind !== k) setCategoryId(null);
  }

  /** A key on the number pad: a digit, '000', the decimal point, or 'back'. */
  function press(key: string) {
    setAmount((a) => {
      if (key === 'back') return grouped(a.replace(/,/g, '').slice(0, -1));
      const plain = a.replace(/,/g, '');
      if (key === '.') return exp === 0 || plain.includes('.') ? a : (plain || '0') + '.';
      const [, frac] = plain.split('.');
      if (frac !== undefined && frac.length + key.length > exp) return a;
      if (plain.replace('.', '').length + key.length > 12) return a;
      // No leading zeros: 0 and 000 on nothing leave it as it is.
      if (plain === '0' || plain === '') return /^0+$/.test(key) ? plain : key;
      return grouped(plain + key);
    });
  }

  function changePayee(p: string) {
    setPayee(p);
    const h = habits.get(p);
    if (!h || record) return;
    if (h.kind !== 'transfer') setKind(h.kind);
    if (categoryId === null) setCategoryId(h.category_id);
    if (accounts.some((a) => a.id === h.account_id)) setAccountId(h.account_id);
  }

  async function save(e: FormEvent) {
    e.preventDefault();
    const minor = parseAmount(amount, exp);
    if (minor === null || minor <= 0) {
      setError(exp === 0 ? t('Enter an amount, like 1200.') : t('Enter an amount, like 12.50.'));
      return;
    }
    const bought = fund?.code && units.trim() ? parseUnits(units) : null;
    if (fund?.code && units.trim() && !bought) {
      setError(t('Enter units as a whole number.'));
      return;
    }
    setError('');
    const input = {
      kind,
      amount: minor,
      account_id: accountId,
      to_account_id: kind === 'transfer' ? toAccountId : null,
      category_id: kind === 'transfer' ? null : categoryId,
      // An untouched date keeps its seconds, so it doesn't count as a change.
      occurred_at: record && when === toLocalInput(new Date(record.occurred_at)) ? record.occurred_at : new Date(when).toISOString(),
      payee: kind === 'transfer' ? '' : payee,
      note,
      status: 'confirmed' as const,
      // A tag still being typed counts too.
      tags: addTag(tags, tagText),
      fund_id: fund?.id ?? null,
      units: bought,
    };
    // Editing a saved record: show what changes before saving it.
    if (record && !reviewing) {
      const changes = describeChanges(record, input);
      if (changes.length === 0) {
        onClose();
        return;
      }
      setPending({ input, changes });
      return;
    }
    await commit(input);
  }

  async function commit(input: TransactionInput) {
    setBusy(true);
    setError('');
    try {
      const saved = record ? await api.updateTransaction(record.id, input) : await api.createTransaction(input);
      if (!record) localStorage.setItem(lastAccountKey, String(accountId));
      // Kept on the phone for now: don't hold the form open waiting for the network.
      if (saved.unsent) void w.refresh();
      else await w.refresh();
      if (record && !reviewing) toast(t('Saved'), { label: t('Undo'), run: () => undo(record) });
      else if (saved.unsent) toast(t('Saved on this phone'));
      else toast(reviewing ? t('Confirmed') : t('Added {amount}', { amount: w.money(input.amount) }));
      onSaved();
      onClose();
    } catch (err) {
      setPending(null);
      setError(errorMessage(err));
    } finally {
      setBusy(false);
    }
  }

  // Puts the record back as it was before the edit. The form is closed by
  // now, so this uses only what it captured.
  async function undo(before: Transaction) {
    try {
      await api.updateTransaction(before.id, {
        kind: before.kind,
        amount: before.amount,
        account_id: before.account_id,
        to_account_id: before.to_account_id,
        category_id: before.category_id,
        occurred_at: before.occurred_at,
        payee: before.payee,
        note: before.note,
        status: before.status,
        tags: before.tags,
        fund_id: before.fund_id ?? null,
        units: before.units ?? null,
        // Restoring an old category doesn't teach it to the shop again.
        remember: false,
      });
      await w.refresh();
      toast(t('Change undone'));
      onSaved();
    } catch (err) {
      toast(t("Couldn't undo: {error}", { error: errorMessage(err) }));
    }
  }

  // Brings back the record just deleted, with its id and links.
  async function restore(id: number) {
    try {
      await api.restoreTransactions([id]);
      await w.refresh();
      toast(t('Record restored'));
      onSaved();
    } catch (err) {
      toast(t("Couldn't restore: {error}", { error: errorMessage(err) }));
    }
  }

  /** The fields an edit changes, old and new, in the order the form shows them. */
  function describeChanges(before: Transaction, after: TransactionInput): Change[] {
    const name = (id: number | null) => w.account(id)?.name ?? t('None');
    const category = (id: number | null) => w.category(id)?.name ?? t('None');
    const when = (iso: string) => {
      const d = new Date(iso);
      return `${formatDay(d)}, ${formatTime(d)}`;
    };
    const text = (s: string) => s || t('None');
    const fundName = (id?: number | null) => funds.find((f) => f.id === id)?.name ?? w.funds?.find((f) => f.id === id)?.name ?? t('None');
    const count = (n?: number | null) => (n ? unitsInput(n) : t('None'));
    const tagList = (tags: string[]) => text(tags.map((x) => `#${x}`).join(' '));
    const transfer = after.kind === 'transfer' || before.kind === 'transfer';
    const fields: [Key, string, string][] = [
      ['Type', t(kindNames[before.kind]), t(kindNames[after.kind])],
      ['Amount', w.money(before.amount), w.money(after.amount)],
      ['Category', category(before.category_id), category(after.category_id)],
      [transfer ? 'From' : 'Account', name(before.account_id), name(after.account_id)],
      ['To', name(before.to_account_id), name(after.to_account_id)],
      ['Fund', fundName(before.fund_id), fundName(after.fund_id)],
      ['Units', count(before.units), count(after.units)],
      ['Date', when(before.occurred_at), when(after.occurred_at)],
      ['Note', text(before.note), text(after.note)],
      [after.kind === 'income' ? 'From whom' : 'Payee', text(before.payee), text(after.payee)],
      ['Tags', tagList(before.tags), tagList(after.tags ?? before.tags)],
    ];
    return fields.filter(([, from, to]) => from !== to).map(([field, from, to]) => ({ field: t(field), from, to }));
  }

  async function remove() {
    if (!record || !confirm(t('Delete this record?'))) return;
    setBusy(true);
    try {
      await api.deleteTransaction(record.id);
      // One not sent yet is gone from the phone, with nothing to restore.
      if (record.unsent) toast(t('Deleted'));
      else {
        await w.refresh();
        toast(t('Deleted'), { label: t('Undo'), run: () => restore(record.id) });
      }
      onSaved();
      onClose();
    } catch (err) {
      setError(errorMessage(err));
      setBusy(false);
    }
  }

  // Accounts as a row of chips in their colours: for an expense or income, the
  // account; for a transfer, where from and where to.
  const accountPick = (label: string, name: string, value: number, set: (id: number) => void) => (
    <div className="detail">
      <span id={`record-${name}`}>{label}</span>
      <div className="account-pick" role="radiogroup" aria-labelledby={`record-${name}`}>
        {accounts.map((a) => (
          <label key={a.id} className={value === a.id ? 'on' : ''}>
            <input
              type="radio"
              name={name}
              checked={value === a.id}
              onChange={() => {
                set(a.id);
              }}
            />
            <span className="swatch" style={{ background: a.color }} aria-hidden="true" />
            {a.name}
          </label>
        ))}
      </div>
    </div>
  );
  const accountChips = accountPick(t('Account'), 'account', accountId, setAccountId);

  // Recent payees, offered while a new record has none yet.
  const recentPayees = !record && !payee ? [...habits.keys()].slice(0, fewPayees) : [];

  const title = reviewing ? t('Review payment') : record ? t('Edit record') : t('New record');
  if (pending) {
    return (
      <Dialog title={t('Save changes?')} onClose={onClose}>
        <div className="stack">
          <ul className="changes" aria-label={t('Changes')}>
            {pending.changes.map((c) => (
              <li key={c.field}>
                <span className="muted small">{c.field}</span>
                <span>
                  <s className="muted">{c.from}</s>
                  <Icon d={icons.level} className="inline-icon muted" />
                  <span>{c.to}</span>
                </span>
              </li>
            ))}
          </ul>
          <div className="row end">
            <button type="button" className="secondary" disabled={busy} onClick={() => setPending(null)}>
              {t('Back')}
            </button>
            <button type="button" disabled={busy} autoFocus onClick={() => commit(pending.input)}>
              {t('Save changes')}
            </button>
          </div>
        </div>
      </Dialog>
    );
  }
  return (
    <>
      <Dialog title={title} onClose={onClose}>
        <form
          className="stack"
          onSubmit={save}
          // The phone's keyboard and the number pad never show together.
          onFocus={(e) => setTyping(isTextField(e.target))}
          onBlur={(e) => setTyping(isTextField(e.relatedTarget))}
        >
        {duplicate && (
          <p className="notice warn small" role="status">
            <Icon d={icons.warning} className="inline-icon" /> {t('Possible duplicate: you already have a record of this amount around this time.')}
          </p>
        )}
        {record?.unsent && (
          <p className={record.unsent.error ? 'notice warn small' : 'notice small'}>
            {record.unsent.error
              ? t('The server didn’t take this record: {error}. Change it and save, or delete it.', { error: record.unsent.error })
              : t('Not sent yet')}
          </p>
        )}
        <div
          className="segmented"
          role="radiogroup"
          aria-label={t('Type')}
          style={{ '--seg-index': (['expense', 'income', 'transfer'] as const).indexOf(kind), '--seg-count': 3 } as CSSProperties}
        >
          {(['expense', 'income', 'transfer'] as const).map((k) => (
            <label key={k} className={kind === k ? 'on' : ''}>
              <input type="radio" name="kind" value={k} checked={kind === k} onChange={() => changeKind(k)} />
              {k === 'expense' ? t('Expense') : k === 'income' ? t('Income') : t('Transfer')}
            </label>
          ))}
        </div>
        <label className="amount-field">
          <span className="sr-only">{t('Amount ({currency})', { currency: w.settings.currency })}</span>
          <span className="currency" aria-hidden="true">
            {currencySymbol(w.settings)}
          </span>
          <input
            inputMode={quick ? 'none' : exp === 0 ? 'numeric' : 'decimal'}
            autoComplete="off"
            placeholder="0"
            // Grows with the number, so the currency sign stays beside it.
            size={Math.max(amount.length, 1)}
            required
            data-autofocus={!record || undefined}
            value={amount}
            onChange={(e) => setAmount(e.target.value)}
          />
        </label>
        {kind !== 'transfer' && (
          <div className="cat-rail" aria-label={t('Quick categories')}>
            {quickCategories.map((c) => {
              const on = c.id === categoryId;
              return (
                <button
                  key={c.id}
                  type="button"
                  className={on ? 'cat-rail-item on' : 'cat-rail-item'}
                  aria-pressed={on}
                  onClick={() => setCategoryId(on ? null : c.id)}
                >
                  <CategoryIcon icon={c.icon} name={c.name} color={c.color} selected={on} />
                  <span className="cat-rail-label">{c.name}</span>
                </button>
              );
            })}
            <button type="button" className="cat-rail-item" onClick={() => setPicking(true)}>
              <span className="cat-icon all" aria-hidden="true">
                <Icon d={icons.more} className="glyph" />
              </span>
              <span className="cat-rail-label">{t('All')}</span>
            </button>
          </div>
        )}
        <div className="details">
          {kind === 'transfer' ? (
            <>
              {accountPick(t('From'), 'from', accountId, setAccountId)}
              {accountPick(t('To'), 'to', toAccountId, setToAccountId)}
              {invested && (
                <div className="detail">
                  <span id="record-fund">{t('Fund')}</span>
                  <div className="account-pick" role="radiogroup" aria-labelledby="record-fund">
                    {funds.map((f) => (
                      <label key={f.id} className={fund?.id === f.id ? 'on' : ''}>
                        <input type="radio" name="fund" checked={fund?.id === f.id} onChange={() => setFundId(f.id)} />
                        {f.name}
                      </label>
                    ))}
                    <label className={fund ? '' : 'on'}>
                      <input type="radio" name="fund" checked={!fund} onChange={() => setFundId(null)} />
                      {t('No fund')}
                    </label>
                    <button type="button" onClick={() => setAddingFund(true)}>
                      {t('Add fund')}
                    </button>
                  </div>
                </div>
              )}
              {fund?.code && (
                <label className="detail">
                  <span>{t('Units')}</span>
                  <input value={units} inputMode="numeric" maxLength={20} autoComplete="off" placeholder={t('Optional')} onChange={(e) => setUnits(e.target.value)} />
                </label>
              )}
            </>
          ) : (
            <>
              <div className="detail" role="group" aria-labelledby="record-category">
                <span id="record-category">{t('Category')}</span>
                <button
                  type="button"
                  className={chosen ? 'category-field' : 'category-field muted'}
                  onClick={() => setPicking(true)}
                >
                  {chosen && <CategoryIcon icon={chosen.icon} name={chosen.name} color={chosen.color} size="small" />}
                  <span className="category-field-name">{chosen ? categoryPath(chosen.id, w.categories) : t('Choose a category')}</span>
                  <Icon d={icons.chevron} className="picker-caret" />
                </button>
              </div>
              {accountChips}
            </>
          )}
          {editingWhen ? (
            <label className="detail">
              <span>{t('Date')}</span>
              <input
                type="datetime-local"
                required
                autoFocus
                value={when}
                onChange={(e) => setWhen(e.target.value)}
                ref={(el) => {
                  // Straight to the phone's picker, where it can.
                  if (el && touch) {
                    try {
                      el.showPicker();
                    } catch {
                      /* not allowed here: the field is there to tap */
                    }
                  }
                }}
              />
            </label>
          ) : (
            <div className="detail" role="group" aria-labelledby="record-date">
              <span id="record-date">{t('Date')}</span>
              <button type="button" className="chip when" onClick={() => setEditingWhen(true)}>
                {when ? `${formatDay(new Date(when))}, ${formatTime(new Date(when))}` : t('Date')}
              </button>
            </div>
          )}
          <label className="detail">
            <span>{t('Note')}</span>
            <input value={note} maxLength={500} placeholder={t('Optional')} onChange={(e) => setNote(e.target.value)} />
          </label>
          {kind !== 'transfer' && (
            <>
              <label className="detail">
                <span>{kind === 'income' ? t('From whom') : t('Payee')}</span>
                <input
                  value={payee}
                  maxLength={500}
                  list="payees"
                  autoComplete="off"
                  placeholder={kind === 'income' ? t('Employer, friend…') : t('Shop or person')}
                  onChange={(e) => changePayee(e.target.value)}
                />
                <datalist id="payees">
                  {[...habits.keys()].map((p) => (
                    <option key={p} value={p} />
                  ))}
                </datalist>
              </label>
              {recentPayees.length > 0 && (
                <div className="detail payee-suggest">
                  <span className="sr-only">{t('Recently paid')}</span>
                  <ul className="chips" aria-label={t('Recently paid')}>
                    {recentPayees.map((p) => (
                      <li key={p}>
                        <button type="button" className="chip" onClick={() => changePayee(p)}>
                          {p}
                        </button>
                      </li>
                    ))}
                  </ul>
                </div>
              )}
            </>
          )}
          <div className="detail">
            <label htmlFor="record-tags">{t('Tags')}</label>
            <TagField id="record-tags" tags={tags} onTags={setTags} text={tagText} onText={setTagText} suggestions={knownTags} />
          </div>
        </div>
        {error && (
          <p role="alert" className="error">
            {error}
          </p>
        )}
        {pad ? (
          <NumberPad decimal={exp > 0} onPress={press} busy={busy} />
        ) : (
        <div className="row end dialog-actions">
          {record && (
            <button type="button" className="link danger" disabled={busy} onClick={remove}>
              {t('Delete')}
            </button>
          )}
          <span className="grow" />
          <button type="submit" disabled={busy}>
            {reviewing ? t('Confirm') : t('Save')}
          </button>
        </div>
        )}
      </form>
    </Dialog>
    {addingFund && invested && (
      <AddFund
        accountId={invested.id}
        onClose={() => setAddingFund(false)}
        onAdded={(f) => {
          setNewFunds((list) => [...list, f]);
          setFundId(f.id);
        }}
      />
    )}
    {picking && (
      <CategoryPicker
        categories={w.categories}
        kind={kind === 'transfer' ? undefined : kind}
        selected={categoryId}
        extras={[{ label: t('None'), selected: categoryId === null, onPick: () => setCategoryId(null) }]}
        onPick={(c) => setCategoryId(c.id)}
        onClose={() => setPicking(false)}
      />
    )}
    </>
  );
}

/** Fields that bring up the phone's keyboard: everything but the amount and the choices. */
function isTextField(el: EventTarget | null): boolean {
  return (
    el instanceof HTMLElement &&
    el.matches('input:not([type=radio]):not([type=checkbox]), textarea') &&
    !el.matches('.amount-field input')
  );
}

/**
 * The number pad, docked at the bottom of the sheet like the phone's own
 * keyboard, with Save beside the digits, so a record is a few taps of one
 * thumb: amount, category, Save.
 */
function NumberPad({ decimal, onPress, busy }: { decimal: boolean; onPress: (key: string) => void; busy: boolean }) {
  const key = (k: string, className = 'key') => (
    <button
      key={k}
      type="button"
      className={className}
      // Keep the amount focused, so its caret stays where the digits go.
      onPointerDown={(e) => e.preventDefault()}
      onClick={() => onPress(k)}
      aria-label={k === 'back' ? t('Delete last digit') : undefined}
    >
      {k === 'back' ? <Icon d={icons.backspace} className="glyph" /> : k}
    </button>
  );
  return (
    <div className="number-pad" role="group" aria-label={t('Number pad')}>
      {['1', '2', '3'].map((k) => key(k))}
      {key('back', 'key fn')}
      {['4', '5', '6'].map((k) => key(k))}
      <button type="submit" className="key save" disabled={busy}>
        {t('Save')}
      </button>
      {['7', '8', '9'].map((k) => key(k))}
      {key('0', 'key zero')}
      {/* Yen amounts are mostly round thousands; other currencies need cents. */}
      {key(decimal ? '.' : '000')}
    </div>
  );
}
