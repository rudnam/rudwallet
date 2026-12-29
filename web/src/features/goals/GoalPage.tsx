// One goal: how far along it is, when it's ready, and what it takes each month.
import { useEffect, useRef, useState, type CSSProperties } from 'react';
import { api, errorMessage, type Goal, type Plan } from '../../api';
import { Ring } from '../../components/charts';
import { Icon, icons } from '../../components/Icon';
import { SubHead } from '../../components/SubHead';
import { t } from '../../i18n';
import { formatDay } from '../../money';
import { href, type Route } from '../../router';
import { useToast } from '../../toast';
import { useWallet } from '../../wallet';
import { AddMoney, GoalForm, inputOf, PlanForm } from './forms';
import { percent, shareOf, usePlan } from './GoalsPage';
import { readyAt, whenReady } from './when';

export function GoalPage({ route }: { route: Route }) {
  const { plan, error, load } = usePlan();
  const goal = plan?.goals.find((g) => g.id === Number(route.params.get('id')));
  if (!plan || !goal) {
    return (
      <section>
        <SubHead back={href('goals')} from={t('Goals')} title="" />
        {error ? (
          <p role="alert" className="error">
            {error}
          </p>
        ) : (
          plan && <p className="card nothing">{t('This goal no longer exists.')}</p>
        )}
      </section>
    );
  }
  return <OneGoal key={goal.id} goal={goal} plan={plan} load={load} />;
}

function OneGoal({ goal, plan, load }: { goal: Goal; plan: Plan; load: () => Promise<void> }) {
  const w = useWallet();
  const toast = useToast();
  const [open, setOpen] = useState<'edit' | 'add' | 'plan' | null>(null);
  const [monthly, setMonthly] = useState(goal.monthly);
  const [error, setError] = useState('');
  useEffect(() => setMonthly(goal.monthly), [goal.monthly]);

  const share = shareOf(goal);
  const left = goal.amount - goal.saved;
  const reached = left <= 0;
  // While the slider moves, the answer moves with it; let go, the server's own takes over.
  const ready = monthly === goal.monthly ? goal.ready : readyAt(goal, monthly);

  async function act(what: () => Promise<unknown>, done?: string) {
    setError('');
    try {
      await what();
      await load();
      if (done) toast(done);
    } catch (err) {
      setMonthly(goal.monthly);
      setError(errorMessage(err));
    }
  }
  const saveMonthly = (amount: number) => amount !== goal.monthly && act(() => api.updateGoal(goal.id, { ...inputOf(goal), monthly: amount }));

  return (
    <section className="goal-page">
      <SubHead back={href('goals')} from={t('Goals')} title={goal.name}>
        <button type="button" className="round" aria-label={t('Edit {name}', { name: goal.name })} onClick={() => setOpen('edit')}>
          <Icon d={icons.edit} />
        </button>
      </SubHead>
      <Ring name={`goal-${goal.id}`} share={share} size={208} stroke={20} moves={`goal-${goal.id}`}>
        <span className="ring-figure">{percent(share)}</span>
        <span className="muted">{goal.done_at ? t('Done') : reached ? t('Ready') : t('{amount} to go', { amount: w.money(left) })}</span>
      </Ring>
      {error && (
        <p role="alert" className="error">
          {error}
        </p>
      )}
      <dl className="card facts">
        <div>
          <dt>{t('Saved so far')}</dt>
          <dd>{w.money(goal.saved)}</dd>
        </div>
        <div>
          <dt>{t('Target')}</dt>
          <dd>{w.money(goal.amount)}</dd>
        </div>
        {!goal.done_at && !reached && (
          <div>
            <dt>{t('Ready')}</dt>
            <dd aria-live="polite">{ready ? whenReady(ready, plan.settings) : t('No date yet')}</dd>
          </div>
        )}
        {goal.follows === 'worth' && !goal.done_at && !reached && (
          <button type="button" className="fact-button" onClick={() => setOpen('plan')}>
            <span>{t('Each month')}</span>
            <span>
              {w.money(plan.settings.monthly ?? plan.settings.usual)}
              <Icon d={icons.chevron} className="inline-icon chev-icon" />
            </span>
          </button>
        )}
      </dl>
      {goal.follows !== 'worth' && !goal.done_at && !reached && <Monthly goal={goal} monthly={monthly} onMove={setMonthly} onDone={saveMonthly} />}
      {reached && !goal.done_at && (
        <button type="button" className="wide-button" onClick={() => act(() => api.updateGoal(goal.id, { ...inputOf(goal), done: true }), t('Done'))}>
          {t('Mark as done')}
        </button>
      )}
      {goal.follows === 'set_aside' && (
        <>
          {!goal.done_at && !reached && (
            <button type="button" className="wide-button" onClick={() => setOpen('add')}>
              {t('Add money')}
            </button>
          )}
          {goal.deposits.length > 0 && (
            <section>
              <div className="section-head">
                <h2>{t('Added')}</h2>
              </div>
              <ul className="list card flush plain-rows" aria-label={t('Added')}>
                {goal.deposits.map((d) => {
                  const day = formatDay(new Date(d.at));
                  return (
                    <li key={d.id} className="deposit">
                      <span className="grow">{day}</span>
                      <span className="amount">{w.money(d.amount, true)}</span>
                      <button
                        type="button"
                        className="quiet-icon"
                        aria-label={t('Delete {name}', { name: `${day}, ${w.money(d.amount)}` })}
                        onClick={() => act(() => api.deleteDeposit(goal.id, d.id), t('Deleted'))}
                      >
                        <Icon d={icons.close} />
                      </button>
                    </li>
                  );
                })}
              </ul>
            </section>
          )}
        </>
      )}
      {open === 'edit' && <GoalForm goal={goal} onClose={() => setOpen(null)} onSaved={load} />}
      {open === 'add' && <AddMoney goal={goal} onClose={() => setOpen(null)} onSaved={load} />}
      {open === 'plan' && <PlanForm settings={plan.settings} onClose={() => setOpen(null)} onSaved={load} />}
    </section>
  );
}

/** What goes towards it each month, on a slider: the month it's ready follows. */
function Monthly({ goal, monthly, onMove, onDone }: { goal: Goal; monthly: number; onMove: (amount: number) => void; onDone: (amount: number) => void }) {
  const w = useWallet();
  // The scale stays put while it's moved, and after.
  const scale = useRef(scaleFor(goal)).current;
  const max = Math.max(scale.max, Math.ceil(goal.monthly / scale.step) * scale.step);
  return (
    <div className="card monthly">
      <label htmlFor="goal-monthly">
        <span>{t('Each month')}</span>
        <strong>{w.money(monthly)}</strong>
      </label>
      <input
        id="goal-monthly"
        type="range"
        min={0}
        max={max}
        step={scale.step}
        value={monthly}
        aria-valuetext={w.money(monthly)}
        style={{ '--q': `${(Math.min(monthly, max) / max) * 100}%` } as CSSProperties}
        onChange={(e) => onMove(Number(e.target.value))}
        onPointerUp={(e) => onDone(Number(e.currentTarget.value))}
        onKeyUp={(e) => onDone(Number(e.currentTarget.value))}
        onBlur={(e) => onDone(Number(e.currentTarget.value))}
      />
    </div>
  );
}

/** Up to twice what's put in now, or enough to be ready in half a year, in round steps. */
function scaleFor(g: Goal): { max: number; step: number } {
  const reach = Math.max(g.monthly * 2, (g.amount - g.saved) / 6, 40);
  const tenth = 10 ** Math.floor(Math.log10(reach / 40));
  const step = [1, 2, 5, 10].map((n) => n * tenth).find((s) => s * 50 >= reach)!;
  return { max: Math.ceil(reach / step) * step, step };
}
