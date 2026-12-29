// Caught duplicates: payments from the phone's notifications that looked
// like a record already there (the same amount within a day), so the server
// set them aside instead of adding them to review. Each shows what it
// matched; "Not a duplicate" puts it back in review.
import { useCallback, useEffect, useState } from 'react';
import { api, errorMessage, type SetAsideRecord, type Transaction } from '../../api';
import { SubHead } from '../../components/SubHead';
import { formatDay, formatTime } from '../../money';
import { href } from '../../router';
import { useToast } from '../../toast';
import { useWallet } from '../../wallet';
import { t, tn } from '../../i18n';
import { rows } from '../../motion';

export function DuplicatesPage() {
  const w = useWallet();
  const toast = useToast();
  const [records, setRecords] = useState<SetAsideRecord[] | null>(null);
  const [error, setError] = useState('');
  const [busy, setBusy] = useState<number | null>(null);

  const load = useCallback(() => {
    setError('');
    api.setAside().then(
      (r) => setRecords(r.duplicates),
      (err) => setError(errorMessage(err)),
    );
  }, []);
  useEffect(load, [load]);

  async function bringBack(r: SetAsideRecord) {
    setBusy(r.id);
    try {
      await api.restoreTransactions([r.id]);
      setRecords((list) => list?.filter((x) => x.id !== r.id) ?? null);
      await w.refresh();
      toast(t('{payee} is back in review', { payee: r.payee || t('Payment') }), { label: t('Review'), run: () => (location.hash = '#/review') });
    } catch (err) {
      setError(errorMessage(err));
    } finally {
      setBusy(null);
    }
  }

  const money = (x: { kind: string; amount: number }) => w.money(x.kind === 'income' ? x.amount : -x.amount, true);
  const when = (iso: string) => {
    const d = new Date(iso);
    return `${formatDay(d)} ${formatTime(d)}`;
  };

  return (
    <section className="duplicates">
      <SubHead back={href('records')} from={t('Activity')} title={t('Caught duplicates')} />
      {error && (
        <p role="alert" className="error">
          {error}
        </p>
      )}
      {records === null && !error && <div className="card waiting" />}
      {records?.length === 0 && (
        <p className="card nothing">{t('No duplicates caught lately.')}</p>
      )}
      {records && records.length > 0 && (
        <ul ref={rows} className="list card flush" aria-label={t('Caught duplicates')}>
          {records.map((r) => {
            const m = r.duplicate_of;
            const title = r.payee || t('Payment');
            return (
              <li key={r.id} className="review-item" aria-label={title}>
                <div className="review-what">
                  <div className="grow review-main">
                    <strong className="review-title">{title}</strong>
                    <span className="muted small">{when(r.occurred_at)}</span>
                  </div>
                  <span className="record-side">
                    <strong className={`amount ${r.kind}`}>{money(r)}</strong>
                    <span className="muted small">{paidWith(r, w.account(r.account_id)?.name)}</span>
                  </span>
                </div>
                <div className="twin" role="status">
                  <p className="small">{m ? t('Already recorded as') : t('The record it looked like has since been deleted.')}</p>
                  {m && <Twin payee={m.payee || t('Payment')} when={when(m.occurred_at)} amount={money(m)} account={w.account(m.account_id)?.name} />}
                  <button type="button" className="secondary" disabled={busy !== null} onClick={() => bringBack(r)}>
                    {t('Not a duplicate')}
                  </button>
                </div>
              </li>
            );
          })}
        </ul>
      )}
    </section>
  );
}

/** The card that paid, where it says more than the account's name (an email's sender doesn't). */
export function paidWith(r: Transaction, account?: string) {
  return r.source_label && r.source_label !== account && !r.source_label.includes('@') ? r.source_label : account;
}

/** The record a payment looks like, laid out as the payment above it is, so the two compare line by line. */
export function Twin({ payee, when, amount, account }: { payee: string; when: string; amount: string; account?: string }) {
  return (
    <span className="twin-record">
      <span className="grow">
        <span className="block">{payee}</span>
        <span className="muted small">{when}</span>
      </span>
      <span className="record-side">
        <span className="amount">{amount}</span>
        <span className="muted small">{account}</span>
      </span>
    </span>
  );
}

/** "N possible duplicates were set aside automatically", in Activity, leading to them. */
export function CaughtNote() {
  const w = useWallet();
  const n = w.set_aside_count ?? 0;
  if (n === 0) return null;
  return (
    <p className="row muted small caught-note">
      <span className="grow">
        {tn(n, '{n} possible duplicate', '{n} possible duplicates')}
      </span>
      <a href={href('duplicates')}>{t('Review')}</a>
    </p>
  );
}
