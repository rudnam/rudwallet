// Change a record, or one still to check. New ones are added in AddRecord.tsx.
import { useEffect, useState, type CSSProperties, type FormEvent } from 'react';
import { categoryPath } from '../categories';
import { api, errorMessage, type Fund, type Transaction, type TransactionInput, type TransactionKind } from '../api';
import { useHabits } from '../habits';
import { t, type Key } from '../i18n';
import { amountInput, currencySymbol, formatDay, formatTime, grouped, parseAmount, toLocalInput } from '../money';
import { useToast } from '../toast';
import { useWallet } from '../wallet';
import { AccountSheet, FundSheet } from './AccountSheet';
import { CategoryPicker } from './CategoryPicker';
import { Dialog } from './Dialog';
import { kindNames } from './AddRecord';
import { touch, typedIn } from './Amount';
import { parseUnits, unitsInput } from './Funds';
import { addTag, TagField } from './TagField';
import { CategoryIcon, Icon, icons } from './Icon';

interface Props {
  record: Transaction;
  onClose: () => void;
  /** Called after a save or delete, so the page can reload. */
  onSaved: () => void;
}

/** One field an edit changes, as the user reads it. */
type Change = { field: string; from: string; to: string };

export function TransactionForm({ record, onClose, onSaved }: Props) {
  const w = useWallet();
  const toast = useToast();
  const exp = w.settings.currency_exponent;
  const reviewing = record.status === 'review';
  const accounts = w.accounts.filter((a) => !a.archived || a.id === record.account_id || a.id === record.to_account_id);

  const [kind, setKind] = useState<TransactionKind>(record.kind);
  const [amount, setAmount] = useState(record.amount > 0 ? grouped(amountInput(record.amount, exp)) : '');
  const [accountId, setAccountId] = useState(record.account_id);
  const [toAccountId, setToAccountId] = useState(
    record.to_account_id ?? accounts.find((a) => a.id !== accountId)?.id ?? 0,
  );
  const [categoryId, setCategoryId] = useState<number | null>(record.category_id);
  const [when, setWhen] = useState(toLocalInput(new Date(record.occurred_at)));
  const [payee, setPayee] = useState(record.payee);
  const [note, setNote] = useState(record.note);
  const [tags, setTags] = useState<string[]>(record.tags);
  const [tagText, setTagText] = useState('');
  const [knownTags, setKnownTags] = useState<string[]>(() => api.seen.tags()?.map((x) => x.name) ?? []);
  const habits = useHabits();
  const [picking, setPicking] = useState(false);
  const [sheet, setSheet] = useState<'from' | 'to' | 'fund' | null>(null);
  // What a transfer buys or sells.
  const [fundId, setFundId] = useState<number | null>(record.fund_id ?? null);
  const [units, setUnits] = useState(record.units ? unitsInput(record.units) : '');
  const [newFunds, setNewFunds] = useState<Fund[]>([]);
  const [error, setError] = useState('');
  const [busy, setBusy] = useState(false);
  // An edit waiting for the user to check what it changes.
  const [pending, setPending] = useState<{ input: TransactionInput; changes: Change[] } | null>(null);
  // The date is a row like the others until the user asks to change it.
  const [editingWhen, setEditingWhen] = useState(false);

  useEffect(() => {
    api.tags().then((list) => setKnownTags(list.map((x) => x.name)), () => {});
  }, []);

  const chosen = kind === 'transfer' ? undefined : w.category(categoryId);
  // A transfer into or out of an investment account buys or sells one of its funds.
  const invested =
    kind === 'transfer' ? [toAccountId, accountId].map((id) => w.account(id)).find((a) => a?.kind === 'investment') : undefined;
  const funds = invested ? [...(w.funds ?? []), ...newFunds.filter((f) => !w.funds?.some((o) => o.id === f.id))].filter((f) => f.account_id === invested.id) : [];
  const fund = funds.find((f) => f.id === fundId);
  const duplicate = record.duplicate_of_id;

  function changeKind(k: TransactionKind) {
    setKind(k);
    if (w.category(categoryId)?.kind !== k) setCategoryId(null);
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
      occurred_at: when === toLocalInput(new Date(record.occurred_at)) ? record.occurred_at : new Date(when).toISOString(),
      payee: kind === 'transfer' ? '' : payee,
      note,
      status: 'confirmed' as const,
      // A tag still being typed counts too.
      tags: addTag(tags, tagText),
      fund_id: fund?.id ?? null,
      units: bought,
    };
    // Editing a saved record: show what changes before saving it.
    if (!reviewing) {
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
      const saved = await api.updateTransaction(record.id, input);
      // Kept on the phone for now: don't hold the form open waiting for the network.
      if (saved.unsent) void w.refresh();
      else await w.refresh();
      if (!reviewing) toast(t('Saved'), { label: t('Undo'), run: () => undo(record) });
      else toast(t('Confirmed'));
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
    if (!confirm(t('Delete this record?'))) return;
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

  // A row that opens what it can be, as when adding.
  const choice = (label: string, value: string | undefined, onOpen: () => void, color?: string) => (
    <div className="detail">
      <span aria-hidden="true">{label}</span>
      <button type="button" className="category-field" aria-label={`${label}: ${value ?? ''}`} onClick={onOpen}>
        {color && <span className="swatch" style={{ background: color }} aria-hidden="true" />}
        <span className="category-field-name">{value}</span>
        <Icon d={icons.chevron} className="picker-caret" />
      </button>
    </div>
  );
  const from = w.account(accountId);
  const to = w.account(toAccountId);

  const title = reviewing ? t('Review payment') : t('Edit record');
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
        <form className="stack" onSubmit={save}>
        {duplicate && (
          <p className="small attention" role="status">
            {t('Possible duplicate: you already have a record of this amount around this time.')}
          </p>
        )}
        {record.unsent && (
          <p className={record.unsent.error ? 'small attention' : 'small'}>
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
              {t(kindNames[k])}
            </label>
          ))}
        </div>
        <label className="amount-field">
          <span className="sr-only">{t('Amount ({currency})', { currency: w.settings.currency })}</span>
          <span className="currency" aria-hidden="true">
            {currencySymbol(w.settings)}
          </span>
          <input
            inputMode={exp === 0 ? 'numeric' : 'decimal'}
            autoComplete="off"
            placeholder="0"
            // Grows with the number, so the currency sign stays beside it.
            size={Math.max(amount.length, 1)}
            required
            value={amount}
            onChange={(e) => setAmount(typedIn(e.target))}
          />
        </label>
        <div className="details">
          {kind === 'transfer' ? (
            <>
              {choice(t('From'), from?.name, () => setSheet('from'), from?.color)}
              {choice(t('To'), to?.name, () => setSheet('to'), to?.color)}
              {invested && choice(t('Fund'), fund?.name ?? t('No fund'), () => setSheet('fund'))}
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
              {choice(t('Account'), from?.name, () => setSheet('from'), from?.color)}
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
            choice(t('Date'), when ? `${formatDay(new Date(when))}, ${formatTime(new Date(when))}` : '', () => setEditingWhen(true))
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
                  onChange={(e) => setPayee(e.target.value)}
                />
                <datalist id="payees">
                  {[...habits.payees.keys()].map((p) => (
                    <option key={p} value={p} />
                  ))}
                </datalist>
              </label>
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
        <div className="row end dialog-actions">
          <button type="button" className="link danger" disabled={busy} onClick={remove}>
            {t('Delete')}
          </button>
          <span className="grow" />
          <button type="submit" disabled={busy}>
            {reviewing ? t('Confirm') : t('Save')}
          </button>
        </div>
      </form>
    </Dialog>
    {(sheet === 'from' || sheet === 'to') && (
      <AccountSheet
        title={sheet === 'to' ? t('To') : kind === 'transfer' ? t('From') : t('Account')}
        accounts={accounts}
        chosen={sheet === 'to' ? toAccountId : accountId}
        onPick={sheet === 'to' ? setToAccountId : setAccountId}
        onClose={() => setSheet(null)}
      />
    )}
    {sheet === 'fund' && invested && (
      <FundSheet
        accountId={invested.id}
        funds={funds}
        chosen={fund?.id ?? null}
        onPick={setFundId}
        onAdded={(f) => setNewFunds((list) => [...list, f])}
        onClose={() => setSheet(null)}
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
