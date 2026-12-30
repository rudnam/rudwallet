// Goals: what the user has now and will have as the years go by, with each
// goal where it's reached, and the goals themselves.
import { useCallback, useEffect, useState } from 'react';
import { api, errorMessage, type Goal, type Plan } from '../../api';
import { LifeChart, type LifeMark, ShareLine } from '../../components/charts';
import { glyphs, Icon, icons } from '../../components/Icon';
import { t } from '../../i18n';
import { locale } from '../../language';
import { formatCompact, parseDay } from '../../money';
import { rows } from '../../motion';
import { href, type Route } from '../../router';
import { useWallet } from '../../wallet';
import { GoalForm, PlanForm } from './forms';
import { ageIn, whenReady } from './when';

/** What the plan is, as last seen at first, and a way to ask again. */
export function usePlan() {
  const [plan, setPlan] = useState<Plan | null>(() => api.seen.plan() ?? null);
  const [error, setError] = useState('');
  const load = useCallback(async () => {
    try {
      setPlan(await api.plan());
      setError('');
    } catch (err) {
      setError(errorMessage(err));
    }
  }, []);
  useEffect(() => {
    load();
  }, [load]);
  return { plan, error, load };
}

export function GoalsPage({ route }: { route: Route }) {
  const { plan, error, load } = usePlan();
  const [adding, setAdding] = useState(route.params.has('new'));
  const [planning, setPlanning] = useState(false);
  const w = useWallet();
  const monthly = plan ? (plan.settings.monthly ?? plan.settings.usual) : 0;

  return (
    <section className="goals-page">
      <header className="page-head">
        <h1>{t('Goals')}</h1>
        <button type="button" className="round" aria-label={t('New goal')} onClick={() => setAdding(true)}>
          <Icon d={icons.plus} />
        </button>
      </header>
      {error && !plan && (
        <p role="alert" className="error">
          {error}
        </p>
      )}
      {plan === null ? (
        <div className="card waiting life-waiting" />
      ) : (
        <>
          <div className="card life-card">
            <button type="button" className="life-head" onClick={() => setPlanning(true)}>
              {t('Saving {amount} a month', { amount: w.money(monthly) })}
              <Icon d={icons.edit} />
            </button>
            <LifeChart
              past={plan.past.map((p) => p.value)}
              ahead={plan.ahead.map((a) => ({ years: yearsTo(a.month), value: a.value }))}
              marks={marksOf(plan)}
              today={t('Today')}
              label={t('Net worth over the years, with each goal')}
              compact={(n) => formatCompact(n, w.settings)}
            />
          </div>
          {plan.goals.length === 0 ? (
            <button type="button" className="card add-first" onClick={() => setAdding(true)}>
              <Icon d={icons.plus} />
              {t('Set a goal')}
            </button>
          ) : (
            <ul ref={rows} className="list card flush goal-list" aria-label={t('Goals')}>
              {plan.goals.map((g) => (
                <GoalRow key={g.id} goal={g} plan={plan} />
              ))}
            </ul>
          )}
        </>
      )}
      {adding && <GoalForm onClose={() => setAdding(false)} onSaved={load} />}
      {planning && plan && <PlanForm plan={plan} onClose={() => setPlanning(false)} onSaved={load} />}
    </section>
  );
}

function GoalRow({ goal: g, plan }: { goal: Goal; plan: Plan }) {
  const w = useWallet();
  const share = shareOf(g);
  return (
    <li>
      <a className="record" href={href('goal', { id: g.id })}>
        <span className="cat-icon goal-icon" aria-hidden="true" data-move={`goal-${g.id}`}>
          <Icon d={(glyphs[g.icon] ?? glyphs.savings).d} className="glyph" />
        </span>
        <span className="grow">
          <span className="tally-line">
            <strong className="ellipsis">{g.name}</strong>
            <strong>{w.money(g.amount)}</strong>
          </span>
          <span className="tally-line muted small">
            <span>{g.done_at ? t('Done') : share >= 1 ? t('Ready') : g.ready ? whenReady(g.ready, plan.settings) : t('No date yet')}</span>
            <span>{percent(share)}</span>
          </span>
          <ShareLine id={`goal-${g.id}`} share={share} color="var(--goal-fill)" />
        </span>
      </a>
    </li>
  );
}

/** How much of it is there, 0 to 1. */
export const shareOf = (g: Goal) => (g.done_at ? 1 : Math.min(1, Math.max(0, g.saved / g.amount)));

/** "43%"; never 100% before it's all there. */
export function percent(share: number): string {
  return percentParts(wholePercent(share)).map((p) => p.value).join('');
}
export const wholePercent = (share: number) => (share >= 1 ? 100 : Math.min(99, Math.floor(share * 100 + 1e-6)));
export const percentParts = (n: number) => new Intl.NumberFormat(locale(), { style: 'percent' }).formatToParts(n / 100);

function yearsTo(month: string): number {
  const now = new Date();
  const d = parseDay(`${month}-01`);
  return Math.max(0, ((d.getFullYear() - now.getFullYear()) * 12 + d.getMonth() - now.getMonth()) / 12);
}

function marksOf(plan: Plan): LifeMark[] {
  return plan.goals.flatMap((g) => {
    if (g.done_at || !g.ready || g.worth_then === null) return [];
    const age = ageIn(g.ready, plan.settings);
    const year = parseDay(`${g.ready}-01`).toLocaleDateString(locale(), { year: 'numeric' });
    return [{ key: g.id, label: g.name, years: yearsTo(g.ready), value: g.worth_then, when: age === null ? year : t('Age {age}', { age }) }];
  });
}
