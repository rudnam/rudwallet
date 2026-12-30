// Payments waiting for a check, one card at a time: a tap files it (or, on a
// phone, a swipe right; left doesn't record it), and the next one comes up
// from under it. Once they're all through, what they went to.
import { useEffect, useRef, useState, type PointerEvent, type ReactNode, type RefObject } from 'react';
import { api, type Payday, type Transaction } from '../../api';
import { Figure } from '../../components/Figure';
import { Flow, FlowLayout } from '../../components/Flow';
import { CategoryIcon, Icon, icons } from '../../components/Icon';
import { TransactionForm } from '../../components/TransactionForm';
import { t } from '../../i18n';
import { locale } from '../../language';
import { addMonths, formatDay, formatTime, monthStart } from '../../money';
import { ease, still } from '../../motion';
import { useRecords } from '../../useRecords';
import { useWallet } from '../../wallet';
import { shortDate } from '../home/HomePage';
import { paidWith, Twin } from './DuplicatesPage';
import { Guesses } from './Guesses';
import { nameOf, type Waiting } from './useWaiting';

export const whenAndWith = (r: Transaction, account?: string) => {
  const at = new Date(r.occurred_at);
  return [`${formatDay(at)} ${formatTime(at)}`, paidWith(r, account)].filter(Boolean).join(', ');
};

export function CheckFlow({ waiting, onClose }: { waiting: Waiting; onClose: () => void }) {
  const w = useWallet();
  const [editing, setEditing] = useState<Transaction | null>(null);
  // Where what was checked here went.
  const [filed, setFiled] = useState<number[]>([]);
  // A possible duplicate the user keeps is filed like any other.
  const [kept, setKept] = useState<number[]>([]);
  const list = waiting.list ?? [];
  const top = list[0];
  const card = useRef<HTMLDivElement>(null);

  async function off(to: 1 | -1) {
    const el = card.current;
    if (!el || still()) return;
    await el
      .animate([{ transform: el.style.transform || 'none', opacity: 1 }, { transform: `translateX(${to * 115}%) rotate(${to * 5}deg)`, opacity: 0.4 }], { duration: 240, easing: ease, fill: 'forwards' })
      .finished.catch(() => {});
  }
  const busy = useRef(false);
  async function answer(to: 1 | -1, what: () => Promise<boolean>, category?: number | null) {
    if (busy.current) return;
    busy.current = true;
    await off(to);
    busy.current = false;
    if ((await what()) && category) setFiled((ids) => [...new Set([...ids, category])]);
  }
  const file = (r: Transaction, category: number | null, remember?: boolean) => answer(1, () => waiting.file(r, category, remember), category);
  const drop = (r: Transaction) => answer(-1, () => waiting.drop(r));

  return (
    <Flow label={t('Payments to check')} onClose={onClose}>
      {(close) => {
        if (waiting.list === null) return <FlowLayout onClose={close}>{null}</FlowLayout>;
        if (!top) return <AllChecked categories={filed} onDone={close} />;
        const twin = !!top.duplicate_of_id && !kept.includes(top.id);
        const guess = top.category_id ?? top.suggested_category_id ?? top.guessed_category_ids?.[0] ?? null;
        return (
          <FlowLayout
            onClose={close}
            head={t('{n} left', { n: list.length })}
            action={
              <button type="button" className="round" aria-label={t('Edit {name}', { name: nameOf(top) })} onClick={() => setEditing(top)}>
                <Icon d={icons.edit} />
              </button>
            }
            foot={
              <div className="foot-words">
                {!twin && (
                  <button type="button" className="cta-quiet" onClick={() => drop(top)}>
                    {t("Don't record")}
                  </button>
                )}
                {waiting.ready.length > 1 && (
                  <button
                    type="button"
                    className="cta-quiet"
                    onClick={async () => {
                      const all = await waiting.fileAll();
                      setFiled((ids) => [...new Set([...ids, ...all.map((r) => r.category_id!)])]);
                    }}
                  >
                    {waiting.ready.length === list.length ? t('Confirm all {n}', { n: list.length }) : t('Confirm {n} ready', { n: waiting.ready.length })}
                  </button>
                )}
              </div>
            }
          >
            <div className="deck">
              {list.length > 2 && <span className="deck-under two" aria-hidden="true" />}
              {list.length > 1 && <span className="deck-under" aria-hidden="true" />}
              <Card
                key={`${top.id}-${twin}`}
                cardRef={card}
                onRight={twin || top.amount <= 0 || (guess === null && top.kind !== 'transfer') ? undefined : () => file(top, top.kind === 'transfer' ? null : guess)}
                onLeft={twin ? undefined : () => drop(top)}
              >
                <h2>{nameOf(top)}</h2>
                <strong className={`check-amount ${top.kind}`}>{top.amount > 0 ? w.money(top.amount, top.kind === 'income') : t('Amount?')}</strong>
                <span className="muted">{whenAndWith(top, w.account(top.account_id)?.name)}</span>
                {top.note && <span className="muted check-note">{top.note}</span>}
                {twin ? (
                  <TwinChoice r={top} match={waiting.twin(top)} onSame={() => drop(top)} onKeep={() => setKept((ids) => [...ids, top.id])} />
                ) : top.amount <= 0 ? (
                  <div className="guesses">
                    <button type="button" className="best" onClick={() => setEditing(top)}>
                      {t('Enter the amount')}
                    </button>
                  </div>
                ) : top.kind === 'transfer' ? (
                  <div className="guesses">
                    <button type="button" className="best" onClick={() => file(top, null)}>
                      {t('Confirm')}
                    </button>
                  </div>
                ) : (
                  <Guesses r={top} more={2} onFile={(category, remember) => file(top, category, remember)} />
                )}
              </Card>
            </div>
            {editing && <TransactionForm record={editing} onClose={() => setEditing(null)} onSaved={waiting.reload} />}
          </FlowLayout>
        );
      }}
    </Flow>
  );
}

function TwinChoice({ r, match, onSame, onKeep }: { r: Transaction; match?: Transaction; onSame: () => void; onKeep: () => void }) {
  const w = useWallet();
  const at = match && new Date(match.occurred_at);
  return (
    <>
      <div className="check-twin" role="status">
        <p className="small attention">{t('Recorded already?')}</p>
        {match && at && (
          <Twin
            payee={match.payee || t('Payment')}
            when={`${formatDay(at)} ${formatTime(at)}`}
            amount={w.money(match.amount, match.kind === 'income')}
            account={w.account(match.account_id)?.name}
          />
        )}
      </div>
      <div className="guesses">
        <button type="button" className="best" onClick={onSame}>
          {t('Same payment')}
        </button>
        <button type="button" onClick={onKeep} aria-label={t('Keep {name} too', { name: nameOf(r) })}>
          {t('Keep both')}
        </button>
      </div>
    </>
  );
}

/** The card on top. A finger can take it either way; let go short of it, it settles back. */
function Card({ cardRef, onRight, onLeft, children }: { cardRef: RefObject<HTMLDivElement | null>; onRight?: () => void; onLeft?: () => void; children: ReactNode }) {
  const [dx, setDx] = useState(0);
  const start = useRef<{ x: number; y: number; id: number; sideways: boolean | null } | null>(null);
  const far = 96;
  function end(e: PointerEvent, act: boolean) {
    if (start.current?.id !== e.pointerId) return;
    start.current = null;
    const go = act && Math.abs(dx) >= far ? (dx > 0 ? onRight : onLeft) : undefined;
    if (go) go();
    else setDx(0);
  }
  return (
    <div
      ref={cardRef}
      className={dx ? 'check-card held' : 'check-card'}
      style={{ transform: dx ? `translateX(${dx}px) rotate(${dx / 40}deg)` : undefined }}
      onPointerDown={(e) => {
        if (e.pointerType === 'touch') start.current = { x: e.clientX, y: e.clientY, id: e.pointerId, sideways: null };
      }}
      onPointerMove={(e) => {
        const s = start.current;
        if (!s || s.id !== e.pointerId) return;
        const x = e.clientX - s.x;
        // Decide once whether this is a swipe or a scroll.
        if (s.sideways === null && Math.abs(x) + Math.abs(e.clientY - s.y) > 8) {
          s.sideways = Math.abs(x) > Math.abs(e.clientY - s.y);
          if (s.sideways) e.currentTarget.setPointerCapture(e.pointerId);
        }
        if (s.sideways) setDx((x > 0 && onRight) || (x < 0 && onLeft) ? x : x / 6);
      }}
      onPointerUp={(e) => end(e, true)}
      onPointerCancel={(e) => end(e, false)}
    >
      {children}
    </div>
  );
}

/** What this month comes to in the categories just filed under, and what's left. */
function AllChecked({ categories, onDone }: { categories: number[]; onDone: () => void }) {
  const w = useWallet();
  const [month] = useState(() => monthStart(new Date()));
  const { records, reload } = useRecords({ from: month, to: addMonths(month, 1) });
  const [payday, setPayday] = useState<Payday | null>(() => api.seen.payday()?.payday ?? null);
  // Once what was filed last is in.
  useEffect(() => {
    void reload();
    api.payday().then((r) => setPayday(r.payday), () => {});
  }, [categories, reload]);
  const rows = categories
    .map((id) => ({ c: w.category(id), sum: (records ?? []).filter((r) => r.category_id === id && r.status === 'confirmed').reduce((s, r) => s + r.amount, 0) }))
    .filter((x) => x.c && x.sum > 0)
    .sort((a, b) => b.sum - a.sum)
    .slice(0, 5);
  return (
    <FlowLayout
      onClose={onDone}
      foot={
        <button type="button" className="cta" onClick={onDone}>
          {t('Done')}
        </button>
      }
    >
      <div className="all-checked">
        <span className="big-check" aria-hidden="true">
          {/* A line of its own, so it can draw itself. */}
          <svg viewBox="0 0 24 24" aria-hidden="true">
            <path d="M5 12.5l4.5 4.5L19 7" />
          </svg>
        </span>
        <h1>{t('All checked')}</h1>
      </div>
      {rows.length > 0 && (
        <section>
          <div className="section-head">
            <h2>{month.toLocaleDateString(locale(), { month: 'long' })}</h2>
          </div>
          <ul className="list card flush">
            {rows.map(({ c, sum }) => (
              <li key={c!.id} className="record">
                <CategoryIcon icon={c!.icon} name={c!.name} color={c!.color} />
                <span className="grow record-title">{c!.name}</span>
                <span className="amount">
                  <Figure amount={sum} />
                </span>
              </li>
            ))}
          </ul>
        </section>
      )}
      {payday?.follow && (
        <dl className="card facts">
          <div>
            <dt>{t('Left until {date}', { date: shortDate(payday.until) })}</dt>
            <dd>{w.money(payday.left)}</dd>
          </div>
        </dl>
      )}
    </FlowLayout>
  );
}
