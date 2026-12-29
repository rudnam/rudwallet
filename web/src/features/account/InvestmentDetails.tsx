// An investment account under its card: what it gained, its value over time
// against what was put in, and what it holds.
import { useCallback, useEffect, useState } from 'react';
import { api, errorMessage, type Fund, type Investments } from '../../api';
import { LineChart } from '../../components/charts';
import { AddFund, EditFund } from '../../components/Funds';
import { t } from '../../i18n';
import { locale } from '../../language';
import { parseDay } from '../../money';
import { rows } from '../../motion';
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

/** Where the months start under the line, or the first and last day within one; years once there are many. */
function ticksFor(days: Date[]): { at: number; label: string }[] {
  const starts = days.flatMap((d, i) => (i > 0 && d.getMonth() !== days[i - 1].getMonth() ? [i] : []));
  if (starts.length === 0) {
    const day = (d: Date) => d.toLocaleDateString(locale(), { month: 'short', day: 'numeric' });
    return days.length < 2 ? [] : [0, days.length - 1].map((i) => ({ at: i, label: day(days[i]) }));
  }
  if (starts.length > 24) {
    const years = starts.filter((i) => days[i].getMonth() === 0);
    return years.filter((_, n) => n % Math.ceil(years.length / 5) === 0).map((i) => ({ at: i, label: days[i].toLocaleDateString(locale(), { year: 'numeric' }) }));
  }
  const every = Math.ceil(starts.length / 5);
  return starts.filter((_, n) => n % every === 0).map((i) => ({ at: i, label: days[i].toLocaleDateString(locale(), { month: 'short' }) }));
}

export function InvestmentDetails({
  accountId,
  data,
  error,
  onPoint,
  onChanged,
}: {
  accountId: number;
  data: Investments | null;
  error: string;
  /** The day pointed at in the chart, for the page to show its value. */
  onPoint: (p: { day: string; value: number } | null) => void;
  onChanged: () => void;
}) {
  const w = useWallet();
  const [editing, setEditing] = useState<Fund | null>(null);
  const [adding, setAdding] = useState(false);
  const [at, setAt] = useState<number | null>(null);
  const days = data?.history.map((p) => parseDay(p.day)) ?? [];
  // The day pointed at in the chart, or now.
  const point = at === null ? undefined : data?.history[at];
  const putIn = point ? point.put_in : data?.put_in;
  const gain = point ? point.value - point.put_in : data?.gain;
  return (
    <>
      <div className="card figs">
        <span>
          <span className="muted small">{t('Put in')}</span>
          <strong>{putIn !== undefined ? w.money(putIn) : '–'}</strong>
        </span>
        <span>
          <span className="muted small">{t('Gain')}</span>
          <strong className={gain && gain > 0 ? 'income' : undefined}>{gain !== undefined ? w.money(gain, true) : '–'}</strong>
        </span>
      </div>
      {error && !data && (
        <p role="alert" className="error">
          {error}
        </p>
      )}
      {data && days.length > 1 && (
        <LineChart
          values={data.history.map((p) => p.value)}
          against={data.history.map((p) => p.put_in)}
          ticks={ticksFor(days)}
          onPoint={(i) => {
            setAt(i);
            onPoint(i === null ? null : data.history[i]);
          }}
          label={t('Value over time, against what was put in')}
        />
      )}
      {data && (
        <ul ref={rows} className="list card flush fund-list" aria-label={t('Funds')}>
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
