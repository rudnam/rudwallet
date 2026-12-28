// An investment account under its card: what it gained, its value over time
// against what was put in, and what it holds.
import { useCallback, useEffect, useState } from 'react';
import { api, errorMessage, type Fund, type Investments } from '../../api';
import { PaceChart } from '../../components/charts';
import { AddFund, EditFund } from '../../components/Funds';
import { t } from '../../i18n';
import { locale } from '../../language';
import { formatCompact, formatDay } from '../../money';
import { useWallet } from '../../wallet';

/** What the account is worth; it loads again whenever its balance changes. */
export function useInvestments(accountId: number, balance: number | undefined) {
  const [data, setData] = useState<Investments | null>(() => api.seen.investments(accountId) ?? null);
  const [error, setError] = useState('');
  const load = useCallback(() => {
    api.investments(accountId).then(
      (d) => {
        setData(d);
        setError('');
      },
      (err) => setError(errorMessage(err)),
    );
  }, [accountId]);
  useEffect(load, [load, balance]);
  return { data, error, reload: load };
}

const dateOf = (day: string) => {
  const [y, m, d] = day.split('-').map(Number);
  return new Date(y, m - 1, d);
};

/**
 * Names the months under the points where they start: all of them, or every
 * second, third... where they don't fit, and only years once those are a year apart.
 */
function monthTicks(days: Date[]): (i: number, step: number) => string | null {
  const starts = days.map((d, i) => i > 0 && d.getMonth() !== days[i - 1].getMonth());
  if (!starts.some(Boolean)) {
    // Within one month: its first and last day.
    const day = (d: Date) => d.toLocaleDateString(locale(), { month: 'short', day: 'numeric' });
    return (i) => (i === 0 || i === days.length - 1 ? day(days[i]) : null);
  }
  return (i, step) => {
    if (!starts[i]) return null;
    const every = [1, 2, 3, 6, 12, 24].find((n) => n * 30 * step >= 44) ?? 60;
    const d = days[i];
    if ((d.getFullYear() * 12 + d.getMonth()) % every !== 0) return null;
    return d.toLocaleDateString(locale(), every < 12 ? { month: 'short' } : { year: 'numeric' });
  };
}

export function InvestmentDetails({ accountId, data, error, onChanged }: { accountId: number; data: Investments | null; error: string; onChanged: () => void }) {
  const w = useWallet();
  const [editing, setEditing] = useState<Fund | null>(null);
  const [adding, setAdding] = useState(false);
  const days = data?.history.map((p) => dateOf(p.day)) ?? [];
  const ticks = monthTicks(days);
  return (
    <>
      <p className="figs">
        <span>
          <span className="muted small">{t('Gain')}</span>
          <strong className={data && data.gain > 0 ? 'income' : undefined}>{data ? w.money(data.gain, true) : '–'}</strong>
        </span>
        <span>
          <span className="muted small">{t('Put in')}</span>
          <strong>{data ? w.money(data.put_in) : '–'}</strong>
        </span>
      </p>
      {error && !data && (
        <p role="alert" className="error">
          {error}
        </p>
      )}
      {data && days.length > 1 && (
        <PaceChart
          spent={data.history.map((p) => p.value)}
          usual={data.history.map((p) => p.put_in)}
          labelFor={(i) => formatDay(days[i])}
          tick={ticks}
          format={(n) => w.money(n)}
          compact={(n) => (w.hideAmounts ? '' : formatCompact(n, w.settings))}
          spentKey={t('Value')}
          usualKey={t('Put in')}
          label={t('Value over time, against what was put in')}
          hint={t('Point at a day to see its value.')}
          tell={(i) => `${w.money(data.history[i].value)} (${w.money(data.history[i].value - data.history[i].put_in, true)})`}
        />
      )}
      {data && (
        <ul className="list card flush fund-list" aria-label={t('Funds')}>
          {data.funds.map((f) => (
            <li key={f.id}>
              <button type="button" className="record" onClick={() => setEditing(f)}>
                <span className="grow">
                  <span className="record-title">{f.name}</span>
                </span>
                <span className="amount">{w.money(f.value)}</span>
              </button>
            </li>
          ))}
          <li>
            <button type="button" className="record quiet" onClick={() => setAdding(true)}>
              {t('Add fund')}
            </button>
          </li>
        </ul>
      )}
      {editing && <EditFund fund={editing} onClose={() => setEditing(null)} onSaved={onChanged} />}
      {adding && <AddFund accountId={accountId} onClose={() => setAdding(false)} onAdded={onChanged} />}
    </>
  );
}
