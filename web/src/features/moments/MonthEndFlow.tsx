// The first days of a month: what the last one came to, and, with something
// left over, whether some of it goes to the next goal.
import { useState } from 'react';
import { api, errorMessage, type MonthEnd, type Plan } from '../../api';
import { Ring } from '../../components/charts';
import { Figure } from '../../components/Figure';
import { Flow, FlowLayout } from '../../components/Flow';
import { CategoryIcon } from '../../components/Icon';
import { MoneySlider, roundStep } from '../../components/MoneySlider';
import { t } from '../../i18n';
import { locale } from '../../language';
import { parseDay } from '../../money';
import { navigate } from '../../router';
import { useWallet } from '../../wallet';
import { readyAt, whenReady } from '../goals/when';

const nameOf = (m: MonthEnd) => parseDay(`${m.month}-01`).toLocaleDateString(locale(), { month: 'long' });

export function MonthEndCard({ month, onOpen }: { month: MonthEnd; onOpen: () => void }) {
  const w = useWallet();
  const kept = month.income - month.spent;
  return (
    <section className="card moment" aria-label={nameOf(month)}>
      <span className="grow">
        <span className="moment-name">{nameOf(month)}</span>
        <span className="moment-figure">{w.money(Math.abs(kept))}</span>
        <span className="muted small">{kept < 0 ? t('more out than in') : t('kept')}</span>
      </span>
      <button type="button" onClick={onOpen}>
        {t('Look back')}
      </button>
    </section>
  );
}

export function MonthEndFlow({ month, plan, onClose, onClosed }: { month: MonthEnd; plan: Plan | null; onClose: () => void; /** Once it's answered. */ onClosed: () => void }) {
  const w = useWallet();
  const goal = month.left_over > 0 ? plan?.goals.find((g) => g.id === month.goal_id) : undefined;
  const most = goal ? Math.min(month.left_over, goal.amount - goal.saved) : 0;
  const [asking, setAsking] = useState(false);
  const [amount, setAmount] = useState(most);
  const [error, setError] = useState('');
  const [busy, setBusy] = useState(false);
  const kept = month.income - month.spent;

  async function finish(close: () => void, put: number) {
    setBusy(true);
    setError('');
    try {
      await api.closeMonth(month.month, goal && put > 0 ? { id: goal.id, amount: put } : null);
      onClosed();
      close();
      if (goal && put > 0) navigate('goals');
    } catch (err) {
      setError(errorMessage(err));
      setBusy(false);
    }
  }
  const failed = error && (
    <p role="alert" className="error">
      {error}
    </p>
  );
  const before = goal && (readyAt(goal, goal.monthly) ?? goal.ready);
  const after = goal && (readyAt({ ...goal, saved: goal.saved + amount }, goal.monthly) ?? goal.ready);
  const step = roundStep(most / 100);

  return (
    <Flow label={t('{month} is over', { month: nameOf(month) })} onClose={onClose}>
      {(close) =>
        asking && goal ? (
          <FlowLayout
            key="goal"
            onBack={() => setAsking(false)}
            foot={
              <>
                {failed}
                <button type="button" className="cta" disabled={busy || amount === 0} onClick={() => finish(close, amount)}>
                  {t('Put it in')}
                </button>
                <button type="button" className="cta-quiet" disabled={busy} onClick={() => finish(close, 0)}>
                  {t('Leave it')}
                </button>
              </>
            }
          >
            <h1 className="flow-heading">{t('Put {amount} toward {goal}?', { amount: w.money(amount), goal: goal.name })}</h1>
            <div className="flow-ring">
              <Ring name={`goal-${goal.id}`} share={goal.saved / goal.amount} more={(goal.saved + amount) / goal.amount} size={230} stroke={22}>
                {after && before && after !== before && <s className="muted">{whenReady(before, plan!.settings)}</s>}
                <strong className="ring-date" aria-live="polite">
                  {goal.saved + amount >= goal.amount ? t('Ready') : after ? whenReady(after, plan!.settings) : ''}
                </strong>
              </Ring>
            </div>
            <MoneySlider label={t('From what’s left over')} value={amount} max={most} step={step} onMove={(a) => setAmount(most - a < step ? most : a)} />
          </FlowLayout>
        ) : (
          <FlowLayout
            key="month"
            onClose={close}
            foot={
              <>
                {failed}
                <button type="button" className="cta" disabled={busy} onClick={() => (goal ? setAsking(true) : finish(close, 0))}>
                  {goal ? t('Next') : t('Done')}
                </button>
              </>
            }
          >
            <h1 className="flow-heading">{t('{month} is over', { month: nameOf(month) })}</h1>
            <div className="flow-sum">
              <span className="muted">{kept < 0 ? t('More went out than came in') : t('You kept')}</span>
              <strong className="flow-figure">
                <Figure amount={Math.abs(kept)} />
              </strong>
            </div>
            <dl className="card facts">
              <Fact name={t('Came in')} amount={month.income} className="income" />
              <Fact name={t('Spent')} amount={month.spent} />
              {month.set_aside > 0 && <Fact name={t('Set aside')} amount={month.set_aside} className="goal" />}
              {month.left_over > 0 && <Fact name={t('Left over')} amount={month.left_over} />}
            </dl>
            {month.changed.length > 0 && (
              <section>
                <div className="section-head">
                  <h2>{t('Changed most')}</h2>
                </div>
                <ul className="list card flush">
                  {month.changed.map((c) => {
                    const cat = w.category(c.category_id);
                    const by = w.money(Math.abs(c.spent - c.usual));
                    return (
                      <li key={c.category_id} className="record">
                        <CategoryIcon icon={cat?.icon} name={cat?.name} color={cat?.color} />
                        <span className="grow record-title">{cat?.name}</span>
                        <span className="record-side">
                          <span className="amount">{w.money(c.spent)}</span>
                          <span className="muted small">{c.spent < c.usual ? t('{amount} less', { amount: by }) : t('{amount} more', { amount: by })}</span>
                        </span>
                      </li>
                    );
                  })}
                </ul>
              </section>
            )}
          </FlowLayout>
        )
      }
    </Flow>
  );
}

function Fact({ name, amount, className }: { name: string; amount: number; className?: string }) {
  const w = useWallet();
  return (
    <div>
      <dt>{name}</dt>
      <dd className={className}>{w.money(amount)}</dd>
    </div>
  );
}
