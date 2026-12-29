// Adding a record: an amount, then a category, and that tap saves it. What
// the user keeps adding is there to add again while nothing is typed yet.
import { useEffect, useRef, useState } from 'react';
import { api, errorMessage, type Account, type Again, type Fund, type TransactionInput, type TransactionKind } from '../api';
import { useHabits } from '../habits';
import { t, type Key } from '../i18n';
import { formatDay, formatTime, parseAmount, toLocalInput } from '../money';
import { useToast } from '../toast';
import { useWallet } from '../wallet';
import { AccountMark } from './AccountMark';
import { AmountInput, NumberPad } from './Amount';
import { CategoryGrid } from './CategoryGrid';
import { Dialog } from './Dialog';
import { Flow, FlowLayout } from './Flow';
import { AddFund, parseUnits } from './Funds';
import { CategoryIcon, Icon, icons } from './Icon';
import { addTag, TagField } from './TagField';

/** What each kind is called where it's chosen. */
export const kindNames: Record<TransactionKind, Key> = { expense: 'Spent', income: 'Got', transfer: 'Moved' };

// New records start in the account used last time.
const lastAccountKey = 'wallet:last-account';

export function AddRecord({ onClose, onSaved }: { onClose: () => void; onSaved: () => void }) {
  const w = useWallet();
  const toast = useToast();
  const habits = useHabits();
  const exp = w.settings.currency_exponent;
  const accounts = w.accounts.filter((a) => !a.archived);
  const [kind, setKind] = useState<TransactionKind>('expense');
  const [typed, setTyped] = useState('');
  const [accountId, setAccountId] = useState(() => {
    const last = Number(localStorage.getItem(lastAccountKey));
    return (accounts.find((a) => a.id === last) ?? accounts[0])?.id ?? 0;
  });
  const [toId, setToId] = useState(() => accounts.find((a) => a.id !== accountId)?.id ?? 0);
  // Null: now, whenever it's saved.
  const [when, setWhen] = useState<string | null>(null);
  const [payee, setPayee] = useState('');
  const [note, setNote] = useState('');
  const [tags, setTags] = useState<string[]>([]);
  // What a transfer buys or sells. Not chosen yet, it's the account's usual one.
  const [fundId, setFundId] = useState<number | null>();
  const [units, setUnits] = useState('');
  const [newFunds, setNewFunds] = useState<Fund[]>([]);
  const [sheet, setSheet] = useState<'from' | 'to' | 'more' | 'fund' | 'new-fund' | null>(null);
  const [error, setError] = useState('');
  const [busy, setBusy] = useState(false);
  const [again, setAgain] = useState<Again[]>(() => api.seen.again()?.again ?? []);
  const date = useRef<HTMLInputElement>(null);
  useEffect(() => {
    api.again().then((r) => setAgain(r.again), () => {});
  }, []);

  const amount = typed ? parseAmount(typed, exp) : 0;
  const from = w.account(accountId);
  const to = w.account(toId);
  const invested = kind === 'transfer' ? [to, from].find((a) => a?.kind === 'investment') : undefined;
  const funds = [...(w.funds ?? []), ...newFunds.filter((f) => !w.funds?.some((o) => o.id === f.id))].filter((f) => f.account_id === invested?.id);
  const usual = funds.find((f) => f.id === habits.funds.get(invested?.id ?? 0)) ?? (funds.length === 1 ? funds[0] : undefined);
  const fund = fundId === undefined ? usual : funds.find((f) => f.id === fundId);
  const at = when ? new Date(when) : new Date();

  async function add(input: TransactionInput, close: () => void, name?: string) {
    if (busy) return;
    setBusy(true);
    setError('');
    try {
      const saved = await api.createTransaction({ ...input, status: 'confirmed' });
      localStorage.setItem(lastAccountKey, String(input.account_id));
      const undo = async () => {
        try {
          await api.deleteTransaction(saved.id);
          await w.refresh();
          onSaved();
        } catch (err) {
          toast(errorMessage(err));
        }
      };
      const sum = w.money(input.amount);
      toast(saved.unsent ? t('Saved on this phone') : name ? t('{amount} under {category}', { amount: sum, category: name }) : t('Added {amount}', { amount: sum }), { label: t('Undo'), run: undo });
      // Kept on the phone for now: don't hold the screen open waiting for the network.
      if (saved.unsent) void w.refresh();
      else await w.refresh();
      onSaved();
      close();
    } catch (err) {
      setError(errorMessage(err));
      setBusy(false);
    }
  }

  function save(category: number | null, close: () => void) {
    if (!amount || amount <= 0) {
      setError(exp === 0 ? t('Enter an amount, like 1200.') : t('Enter an amount, like 12.50.'));
      return;
    }
    const bought = kind === 'transfer' && fund?.code && units.trim() ? parseUnits(units) : null;
    if (kind === 'transfer' && fund?.code && units.trim() && !bought) {
      setError(t('Enter units as a whole number.'));
      return;
    }
    const moved = kind === 'transfer';
    void add(
      {
        kind,
        amount,
        account_id: accountId,
        to_account_id: moved ? toId : null,
        category_id: moved ? null : category,
        occurred_at: at.toISOString(),
        payee: moved ? '' : payee.trim(),
        note: note.trim(),
        tags,
        fund_id: moved ? (fund?.id ?? null) : null,
        units: bought,
      },
      close,
      moved ? undefined : w.category(category)?.name,
    );
  }

  const known = habits.payees.get(payee);
  function changePayee(p: string) {
    setPayee(p);
    const h = habits.payees.get(p);
    if (!h || h.kind === 'transfer') return;
    setKind(h.kind);
    if (accounts.some((a) => a.id === h.account_id)) setAccountId(h.account_id);
  }

  return (
    <Flow label={t('New record')} onClose={onClose}>
      {(close) => (
        <FlowLayout
          onClose={close}
          head={
            <div className="words" role="radiogroup" aria-label={t('Type')}>
              {(['expense', 'income', 'transfer'] as const).map((k) => (
                <label key={k} className={kind === k ? 'on' : ''}>
                  <input type="radio" name="kind" value={k} checked={kind === k} onChange={() => setKind(k)} />
                  {t(kindNames[k])}
                </label>
              ))}
            </div>
          }
          foot={
            kind === 'transfer' && (
              <button type="button" className="cta" disabled={busy || !amount || accountId === toId} onClick={() => save(null, close)}>
                {t('Move')}
              </button>
            )
          }
          pad={<NumberPad typed={typed} onType={setTyped} exp={exp} />}
        >
          <div className="add">
            <AmountInput typed={typed} onType={setTyped} settings={w.settings} />
            <div className="add-chips">
              {kind !== 'transfer' && (
                <button type="button" className="pill" aria-haspopup="dialog" aria-label={t('Account: {name}', { name: from?.name ?? '' })} onClick={() => setSheet('from')}>
                  {from && <span className="swatch" style={{ background: from.color }} aria-hidden="true" />}
                  <span className="ellipsis">{from?.name}</span>
                </button>
              )}
              <span className="pill date-pill">
                <button
                  type="button"
                  aria-label={t('Date: {date}', { date: formatDay(at) })}
                  onClick={() => {
                    try {
                      date.current?.showPicker();
                    } catch {
                      date.current?.focus(); // not allowed here: the field is there to type in
                    }
                  }}
                >
                  {formatDay(at)}
                  {when && `, ${formatTime(at)}`}
                </button>
                <input ref={date} type="datetime-local" tabIndex={-1} aria-label={t('Date')} value={when ?? toLocalInput(at)} onChange={(e) => setWhen(e.target.value || null)} />
              </span>
              <button type="button" className="pill" aria-haspopup="dialog" aria-label={t('Shop, note and tags')} onClick={() => setSheet('more')}>
                <span className="ellipsis">{(kind !== 'transfer' && payee) || note || tags[0] || (kind === 'expense' ? t('Shop') : kind === 'income' ? t('From whom') : t('Note'))}</span>
              </button>
            </div>
            {error && (
              <p role="alert" className="error">
                {error}
              </p>
            )}
            {kind === 'transfer' ? (
              <ul className="list card flush moves">
                <Choice label={t('From')} value={from?.name} onOpen={() => setSheet('from')} />
                <Choice label={t('To')} value={to?.name} onOpen={() => setSheet('to')} />
                {invested && <Choice label={t('Fund')} value={fund?.name ?? t('No fund')} onOpen={() => setSheet('fund')} />}
                {fund?.code && (
                  <li>
                    <label className="record">
                      <span>{t('Units')}</span>
                      <input value={units} inputMode="numeric" maxLength={20} autoComplete="off" placeholder={t('Optional')} onChange={(e) => setUnits(e.target.value)} />
                    </label>
                  </li>
                )}
              </ul>
            ) : !typed && kind === 'expense' && again.length > 0 ? (
              <section className="again">
                <div className="section-head">
                  <h2>{t('Again')}</h2>
                </div>
                <ul className="list card flush">
                  {again.map((a, i) => {
                    const c = w.category(a.category_id);
                    const title = a.payee || c?.name;
                    return (
                      <li key={i}>
                        <button
                          type="button"
                          className="record"
                          disabled={busy}
                          onClick={() => add({ ...a, to_account_id: null, occurred_at: at.toISOString(), note: '' }, close, c?.name)}
                        >
                          <CategoryIcon icon={c?.icon} name={c?.name} color={c?.color} />
                          <span className="grow record-title">{title}</span>
                          <span className={`amount ${a.kind}`}>{w.money(a.amount, a.kind === 'income')}</span>
                        </button>
                      </li>
                    );
                  })}
                </ul>
              </section>
            ) : (
              <CategoryGrid
                key={kind}
                kind={kind}
                habits={habits}
                first={known?.kind === kind ? [known.category_id] : []}
                none
                disabled={busy}
                onPick={(c) => save(c?.id ?? null, close)}
              />
            )}
          </div>
          {(sheet === 'from' || sheet === 'to') && (
            <AccountSheet
              title={sheet === 'to' ? t('To') : kind === 'transfer' ? t('From') : t('Account')}
              accounts={accounts}
              chosen={sheet === 'to' ? toId : accountId}
              onPick={(id) => {
                // Choosing the other side's account swaps them.
                if (sheet === 'to') {
                  if (id === accountId) setAccountId(toId);
                  setToId(id);
                } else {
                  if (id === toId) setToId(accountId);
                  setAccountId(id);
                }
                setFundId(undefined);
              }}
              onClose={() => setSheet(null)}
            />
          )}
          {sheet === 'fund' && invested && (
            <Dialog title={t('Fund')} onClose={() => setSheet(null)}>
              <ul className="list flush">
                {[...funds.map((f) => ({ id: f.id as number | null, name: f.name })), { id: null, name: t('No fund') }].map((f) => (
                  <li key={f.id}>
                    <button
                      type="button"
                      className="record"
                      aria-pressed={(fund?.id ?? null) === f.id}
                      onClick={() => {
                        setFundId(f.id);
                        setSheet(null);
                      }}
                    >
                      <span className="grow">{f.name}</span>
                      {(fund?.id ?? null) === f.id && <Icon d={icons.check} className="picker-tick" />}
                    </button>
                  </li>
                ))}
                <li>
                  <button type="button" className="record" onClick={() => setSheet('new-fund')}>
                    {t('Add fund')}
                  </button>
                </li>
              </ul>
            </Dialog>
          )}
          {sheet === 'new-fund' && invested && (
            <AddFund
              accountId={invested.id}
              onClose={() => setSheet(null)}
              onAdded={(f) => {
                setNewFunds((list) => [...list, f]);
                setFundId(f.id);
              }}
            />
          )}
          {sheet === 'more' && (
            <MoreSheet
              kind={kind}
              payees={[...habits.payees.keys()]}
              payee={payee}
              onPayee={changePayee}
              note={note}
              onNote={setNote}
              tags={tags}
              onTags={setTags}
              onClose={() => setSheet(null)}
            />
          )}
        </FlowLayout>
      )}
    </Flow>
  );
}

function Choice({ label, value, onOpen }: { label: string; value?: string; onOpen: () => void }) {
  return (
    <li>
      <button type="button" className="record" aria-haspopup="dialog" onClick={onOpen}>
        <span>{label}</span>
        <span className="grow choice">{value}</span>
        <Icon d={icons.chevron} className="inline-icon chev-icon" />
      </button>
    </li>
  );
}

export function AccountSheet({ title, accounts, chosen, onPick, onClose }: { title: string; accounts: Account[]; chosen: number; onPick: (id: number) => void; onClose: () => void }) {
  const w = useWallet();
  return (
    <Dialog title={title} onClose={onClose}>
      <ul className="list flush account-rows">
        {accounts.map((a) => (
          <li key={a.id}>
            <button
              type="button"
              className="record"
              aria-pressed={a.id === chosen}
              onClick={() => {
                onPick(a.id);
                onClose();
              }}
            >
              <AccountMark account={a} />
              <span className="grow account-name">{a.name}</span>
              <span className="muted">{w.money(a.balance)}</span>
              {a.id === chosen && <Icon d={icons.check} className="picker-tick" />}
            </button>
          </li>
        ))}
      </ul>
    </Dialog>
  );
}

/** What a record can say besides its amount: none of it is needed. */
function MoreSheet({
  kind,
  payees,
  payee,
  onPayee,
  note,
  onNote,
  tags,
  onTags,
  onClose,
}: {
  kind: TransactionKind;
  payees: string[];
  payee: string;
  onPayee: (p: string) => void;
  note: string;
  onNote: (n: string) => void;
  tags: string[];
  onTags: (t: string[]) => void;
  onClose: () => void;
}) {
  const [text, setText] = useState('');
  const [known, setKnown] = useState<string[]>(() => api.seen.tags()?.map((x) => x.name) ?? []);
  useEffect(() => {
    api.tags().then((list) => setKnown(list.map((x) => x.name)), () => {});
  }, []);
  // A tag still being typed counts too.
  const done = () => {
    if (text.trim()) onTags(addTag(tags, text));
    onClose();
  };
  return (
    <Dialog title={kind === 'expense' ? t('Shop') : kind === 'income' ? t('From whom') : t('Note')} onClose={done}>
      <form
        className="stack"
        onSubmit={(e) => {
          e.preventDefault();
          done();
        }}
      >
        {kind !== 'transfer' && (
          <>
            <input
              value={payee}
              maxLength={500}
              list="new-payees"
              autoComplete="off"
              data-autofocus
              aria-label={kind === 'income' ? t('From whom') : t('Payee')}
              placeholder={kind === 'income' ? t('Employer, friend…') : t('Shop or person')}
              onChange={(e) => onPayee(e.target.value)}
            />
            <datalist id="new-payees">
              {payees.map((p) => (
                <option key={p} value={p} />
              ))}
            </datalist>
            {payees.length > 0 && !payee && (
              <ul className="chips" aria-label={t('Recently paid')}>
                {payees.slice(0, 6).map((p) => (
                  <li key={p}>
                    <button type="button" className="chip" onClick={() => onPayee(p)}>
                      {p}
                    </button>
                  </li>
                ))}
              </ul>
            )}
          </>
        )}
        <label className="field">
          {t('Note')}
          <input value={note} maxLength={500} placeholder={t('Optional')} onChange={(e) => onNote(e.target.value)} />
        </label>
        <div className="field">
          <label htmlFor="new-tags">{t('Tags')}</label>
          <TagField id="new-tags" tags={tags} onTags={onTags} text={text} onText={setText} suggestions={known} />
        </div>
        <button type="submit" className="cta">
          {t('Done')}
        </button>
      </form>
    </Dialog>
  );
}
