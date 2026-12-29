// What's waiting for a check, on Home and Activity: the newest payment, filed
// with one tap where it stands, and the way to the rest. Nothing at all when
// nothing is waiting.
import { useEffect, useRef, useState } from 'react';
import type { Transaction } from '../../api';
import { t } from '../../i18n';
import { useWallet } from '../../wallet';
import { CheckFlow, whenAndWith } from './CheckFlow';
import { Guesses } from './Guesses';
import { nameOf, useWaiting, type Waiting } from './useWaiting';

export function ToCheck({ onChanged, open = false, first }: { onChanged: () => void; /** Opens on all of them. */ open?: boolean; /** The wallet has no records yet. */ first?: boolean }) {
  const waiting = useWaiting(onChanged);
  const [checking, setChecking] = useState(false);
  const list = waiting.list ?? [];
  const r = list[0];
  const asked = useRef(false);
  useEffect(() => {
    // The list seen last may be empty while the new one is on its way.
    if (!open || asked.current || !waiting.list?.length) return;
    asked.current = true;
    setChecking(true);
  }, [open, waiting.list]);
  return (
    <>
      {r && <Newest r={r} n={list.length} first={first} waiting={waiting} onCheck={() => setChecking(true)} />}
      {checking && <CheckFlow waiting={waiting} onClose={() => setChecking(false)} />}
    </>
  );
}

function Newest({ r, n, first, waiting, onCheck }: { r: Transaction; n: number; first?: boolean; waiting: Waiting; onCheck: () => void }) {
  const w = useWallet();
  const plain = r.amount > 0 && !r.duplicate_of_id && r.kind !== 'transfer';
  return (
    <section className="to-check" aria-label={t('Payments to check')}>
      <div className="section-head">
        <h2>{first ? t('First payment') : t('{n} to check', { n: n })}</h2>
        {n > 1 && (
          <button type="button" className="link" aria-label={t('Check all {n}', { n: n })} onClick={onCheck}>
            {t('All')}
          </button>
        )}
      </div>
      <div className="card check-first" key={r.id}>
        <button type="button" className="check-what" onClick={onCheck}>
          <span className="grow">
            <span className="record-title">{nameOf(r)}</span>
            <span className="muted small">{whenAndWith(r, w.account(r.account_id)?.name)}</span>
          </span>
          <strong className={`amount ${r.kind}`}>{r.amount > 0 ? w.money(r.kind === 'income' ? r.amount : -r.amount, true) : t('Amount?')}</strong>
        </button>
        {plain ? (
          <Guesses r={r} more={1} onFile={(category, remember) => waiting.file(r, category, remember)} />
        ) : (
          <div className="guesses">
            <button type="button" className="best" onClick={onCheck}>
              {t('Check')}
            </button>
          </div>
        )}
      </div>
    </section>
  );
}
