// One account, opened from its row on Home: what's in it, this month in and
// out, and its records. Cash, the one account that can't fill
// itself in, can be counted: what's actually in the wallet becomes the
// balance, and the difference is recorded as an adjustment. Nothing here
// asks on a schedule.
import { useState, type FormEvent } from 'react';
import { api, errorMessage, type Transaction } from '../../api';
import { AccountMark, accountKinds } from '../../components/AccountMark';
import { Dialog } from '../../components/Dialog';
import { Figure } from '../../components/Figure';
import { Icon, icons } from '../../components/Icon';
import { SubHead } from '../../components/SubHead';
import { TransactionForm } from '../../components/TransactionForm';
import { TransactionList } from '../../components/TransactionList';
import { t } from '../../i18n';
import { addMonths, amountInput, currencySymbol, formatDay, monthStart, parseAmount, parseDay } from '../../money';
import { href, type Route } from '../../router';
import { useToast } from '../../toast';
import { useRecords } from '../../useRecords';
import { useWallet } from '../../wallet';
import { locale } from '../../language';
import { AccountForm } from '../settings/SettingsPage';
import { InvestmentDetails, useInvestments } from './InvestmentDetails';

export function AccountPage({ route }: { route: Route }) {
  const w = useWallet();
  const id = Number(route.params.get('id'));
  const account = w.account(id);
  const [month] = useState(() => monthStart(new Date()));
  const invests = account?.kind === 'investment';
  // A few buys a month: all of them, since what it's worth is what they all came to.
  const { records, reload } = useRecords(invests ? { account_id: id } : { account_id: id, from: month, to: addMonths(month, 1) });
  const [open, setOpen] = useState<Transaction | null>(null);
  const [counting, setCounting] = useState(false);
  const [editing, setEditing] = useState(false);
  // The day pointed at in an investment's chart: its value shows in place of today's.
  const [point, setPoint] = useState<{ day: string; value: number } | null>(null);

  if (!account) {
    return (
      <section>
        <SubHead back={href('home')} from={t('Home')} title={t('Accounts')} />
        <p className="card nothing">{t('This account no longer exists.')}</p>
      </section>
    );
  }

  const confirmed = (records ?? []).filter((r) => r.status === 'confirmed');
  // Money out of and into this account, transfers included.
  const out = confirmed.filter((r) => r.account_id === id && r.kind !== 'income').reduce((s, r) => s + r.amount, 0);
  const into = confirmed
    .filter((r) => (r.kind === 'income' && r.account_id === id) || (r.kind === 'transfer' && r.to_account_id === id))
    .reduce((s, r) => s + r.amount, 0);
  const monthName = month.toLocaleDateString(locale(), { month: 'long' });

  return (
    <section className="wide account-page">
      <SubHead back={href('home')} from={t('Home')} title={account.name}>
        <button type="button" className="round" aria-label={t('Edit {name}', { name: account.name })} onClick={() => setEditing(true)}>
          <Icon d={icons.edit} />
        </button>
      </SubHead>

      <div className="columns">
        <div>
          <div className="account-hero">
            <span className="account-kind muted">
              <AccountMark account={account} moves />
              {point ? formatDay(parseDay(point.day)) : t(accountKinds[account.kind]?.label ?? 'Other')}
            </span>
            <span className="big-figure" data-move={`account-${id}-amount`}>
              {point ? w.money(point.value) : <Figure id={`account-${id}`} amount={account.balance} />}
            </span>
          </div>

          {account.kind === 'cash' && (
            <button type="button" className="secondary count-cash" onClick={() => setCounting(true)}>
              {t('Count cash')}
            </button>
          )}

          {invests ? (
            <Invested id={id} balance={account.balance} onPoint={setPoint} />
          ) : (
            <div className="card figs" role="group" aria-label={monthName}>
              <span>
                <span className="muted small">{t('Out in {month}', { month: monthName })}</span>
                <strong>{w.money(out)}</strong>
              </span>
              <span>
                <span className="muted small">{t('In')}</span>
                <strong>{w.money(into)}</strong>
              </span>
            </div>
          )}
        </div>

        <div>
          {records === null ? (
            <div className="card waiting" />
          ) : records.length === 0 ? (
            !invests && <p className="card nothing">{t('Nothing recorded in this account this month.')}</p>
          ) : (
            <TransactionList records={records} onOpen={setOpen} label={t('Records')} detail={invests ? 'fund' : 'time'} />
          )}
        </div>
      </div>

      {open && <TransactionForm record={open} onClose={() => setOpen(null)} onSaved={reload} />}
      {editing && <AccountForm account={account} onClose={() => setEditing(false)} />}
      {counting && <CountCash id={id} onClose={() => setCounting(false)} onCounted={reload} />}
    </section>
  );
}

function Invested({ id, balance, onPoint }: { id: number; balance: number; onPoint: (p: { day: string; value: number } | null) => void }) {
  const { data, error, reload } = useInvestments(id, balance);
  return <InvestmentDetails accountId={id} onPoint={onPoint} data={data} error={error} onChanged={reload} />;
}

/** What's in the wallet now: the difference from the app's balance is recorded. */
function CountCash({ id, onClose, onCounted }: { id: number; onClose: () => void; onCounted: () => void }) {
  const w = useWallet();
  const toast = useToast();
  const account = w.account(id)!;
  const exp = w.settings.currency_exponent;
  const [text, setText] = useState(amountInput(account.balance, exp));
  const [error, setError] = useState('');
  const [busy, setBusy] = useState(false);

  async function save(e: FormEvent) {
    e.preventDefault();
    const minor = parseAmount(text, exp);
    if (minor === null) {
      setError(exp === 0 ? t('Enter an amount, like 1200.') : t('Enter an amount, like 12.50.'));
      return;
    }
    setBusy(true);
    try {
      const { transaction } = await api.reconcileAccount(id, minor);
      await w.refresh();
      toast(transaction ? t('Counted: {amount}', { amount: w.money(minor) }) : t('Already right: {amount}', { amount: w.money(minor) }));
      onCounted();
      onClose();
    } catch (err) {
      setError(errorMessage(err));
      setBusy(false);
    }
  }

  return (
    <Dialog title={t('Count cash')} onClose={onClose}>
      <form className="stack" onSubmit={save}>
        <p className="muted">{t('In the app: {amount}', { amount: w.money(account.balance) })}</p>
        <label className="amount-field">
          <span className="sr-only">{t('Amount ({currency})', { currency: w.settings.currency })}</span>
          <span className="currency" aria-hidden="true">
            {currencySymbol(w.settings)}
          </span>
          <input
            inputMode={exp === 0 ? 'numeric' : 'decimal'}
            autoComplete="off"
            size={Math.max(text.length, 1)}
            data-autofocus
            value={text}
            onChange={(e) => setText(e.target.value)}
          />
        </label>
        {error && (
          <p role="alert" className="error">
            {error}
          </p>
        )}
        <div className="row end dialog-actions">
          <button type="submit" disabled={busy}>
            {t('Save')}
          </button>
        </div>
      </form>
    </Dialog>
  );
}
