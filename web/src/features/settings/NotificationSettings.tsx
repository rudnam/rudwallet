// Settings › Payment notifications: the Android app reads PayPay's and
// Google Wallet's payment notifications once the user gives it notification
// access, and each payment becomes a record to review. Where those records
// go, and what arrived, are here too.
import { useEffect, useState } from 'react';
import { api, errorMessage, type PaymentNotification } from '../../api';
import { Select } from '../../components/Select';
import { formatDay, formatTime } from '../../money';
import { useWallet } from '../../wallet';
import { serverText, t, type Key } from '../../i18n';
import { rows } from '../../motion';

const statusText: Record<PaymentNotification['status'], Key> = {
  payment: 'Recorded',
  matched: 'Already recorded',
  ignored: 'Not a payment',
  unparsed: 'Needs you',
};

export function NotificationSettings() {
  const w = useWallet();
  // Shown at once; the server's answer follows.
  const [autoConfirm, setAutoConfirm] = useState(w.settings.auto_confirm);
  const [recent, setRecent] = useState<PaymentNotification[] | null>(() => api.seen.notifications()?.notifications ?? null);
  const [error, setError] = useState('');

  useEffect(() => {
    api.notifications().then((r) => setRecent(r.notifications), (err) => setError(errorMessage(err)));
  }, []);

  async function setSetting(changes: { auto_confirm?: boolean; default_account_id?: number | null }) {
    if (changes.auto_confirm !== undefined) setAutoConfirm(changes.auto_confirm);
    try {
      await api.updateSettings({ ...w.settings, ...changes });
      await w.refresh();
    } catch (err) {
      setAutoConfirm(w.settings.auto_confirm);
      setError(errorMessage(err));
    }
  }

  return (
    <div className="card stack">
      {recent?.length === 0 && <p>{t('Turn it on in the Android app.')}</p>}
      <label className="check with-icon">
        <input type="checkbox" checked={autoConfirm} onChange={(e) => setSetting({ auto_confirm: e.target.checked })} />
        <span className="grow">{t('Confirm known shops automatically')}</span>
      </label>
      <label className="field">
        {t('Payments go to')}
        <Select
          value={w.settings.default_account_id !== null ? String(w.settings.default_account_id) : ''}
          onChange={(v) => setSetting({ default_account_id: v ? Number(v) : null })}
          options={[
            { value: '', label: t('First account') },
            ...w.accounts
              .filter((a) => !a.archived)
              .map((a) => ({ value: String(a.id), label: a.name })),
          ]}
        />
      </label>

      {error && (
        <p role="alert" className="error">
          {error}
        </p>
      )}

      {recent && recent.length > 0 && (
        <div className="stack tight">
          <h3>{t('Recent notifications')}</h3>
          <ul ref={rows} className="list rows" aria-label={t('Recent notifications')}>
            {recent.slice(0, 10).map((n) => (
              <li key={n.id} className="row">
                <span className="grow">
                  <span className="block ellipsis">{n.title || n.app}</span>
                  <span className="block muted small ellipsis">{(n.status === 'unparsed' && n.detail && serverText(n.detail)) || n.text || n.app || n.package}</span>
                </span>
                <span className="record-side">
                  <span className={n.status === 'unparsed' ? 'small attention' : 'small'}>{t(statusText[n.status])}</span>
                  <span className="muted small">
                    {formatDay(new Date(n.posted_at))} {formatTime(new Date(n.posted_at))}
                  </span>
                </span>
              </li>
            ))}
          </ul>
        </div>
      )}
    </div>
  );
}
