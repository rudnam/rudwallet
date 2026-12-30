// The sheets behind goals: a goal itself, money added to one, and the plan
// the years ahead are worked out from.
import { useState, type CSSProperties, type FormEvent } from 'react';
import { api, errorMessage, type Goal, type GoalFollows, type GoalInput, type PlanSettings } from '../../api';
import { Dialog } from '../../components/Dialog';
import { glyphs, Icon } from '../../components/Icon';
import { t, type Key } from '../../i18n';
import { amountInput, grouped, parseAmount } from '../../money';
import { useToast } from '../../toast';
import { useWallet } from '../../wallet';

/** A goal as PUT takes it. */
export function inputOf(g: Goal): GoalInput {
  const { name, icon, amount, follows, account_id, monthly, add_day, spends } = g;
  return { name, icon, amount, follows, account_id, monthly, add_day, spends, done: g.done_at !== null };
}

const goalIcons = ['car', 'home', 'travel', 'savings', 'bank', 'school', 'kids', 'laptop', 'phone', 'gift', 'health', 'sofa', 'shield', 'sport', 'palette', 'fun'];
const ways: { value: GoalFollows; label: Key }[] = [
  { value: 'set_aside', label: 'Set aside' },
  { value: 'account', label: 'An account' },
  { value: 'worth', label: 'Net worth' },
];

export function GoalForm({ goal, onClose, onSaved }: { goal?: Goal; onClose: () => void; onSaved: () => Promise<void> }) {
  const w = useWallet();
  const toast = useToast();
  const exp = w.settings.currency_exponent;
  const typed = (v: number) => amountInput(v, exp);
  const accounts = w.accounts.filter((a) => !a.archived || a.id === goal?.account_id);
  const [name, setName] = useState(goal?.name ?? '');
  const [icon, setIcon] = useState(goal?.icon ?? goalIcons[0]);
  const [amount, setAmount] = useState(goal ? typed(goal.amount) : '');
  const [follows, setFollows] = useState<GoalFollows>(goal?.follows ?? 'set_aside');
  const [account, setAccount] = useState<number | null>(goal?.account_id ?? accounts[0]?.id ?? null);
  const [monthly, setMonthly] = useState(goal && goal.monthly > 0 ? typed(goal.monthly) : '');
  const [day, setDay] = useState<number | null>(goal ? goal.add_day : 25);
  const [spends, setSpends] = useState(goal?.spends ?? true);
  const [deleting, setDeleting] = useState(false);
  const [error, setError] = useState('');
  const shownIcons = goalIcons.includes(icon) ? goalIcons : [icon, ...goalIcons];

  async function save(e: FormEvent) {
    e.preventDefault();
    const target = parseAmount(amount, exp);
    const each = follows === 'worth' || monthly.trim() === '' ? 0 : parseAmount(monthly, exp);
    if (target === null || target <= 0 || each === null) {
      setError(t('Enter the amount as a number.'));
      return;
    }
    const input: GoalInput = {
      name: name.trim(),
      icon,
      amount: target,
      follows,
      account_id: follows === 'account' ? account : null,
      monthly: each,
      add_day: follows === 'set_aside' ? day : null,
      spends: follows === 'worth' ? false : spends,
      ...(goal ? { done: goal.done_at !== null } : {}),
    };
    try {
      if (goal) await api.updateGoal(goal.id, input);
      else await api.createGoal(input);
      await onSaved();
      toast(goal ? t('Saved') : t('Added {name}', { name: input.name }));
      onClose();
    } catch (err) {
      setError(errorMessage(err));
    }
  }

  async function remove() {
    try {
      await api.deleteGoal(goal!.id);
      toast(t('Deleted {name}', { name: goal!.name }));
      location.hash = '#/goals';
    } catch (err) {
      setError(errorMessage(err));
    }
  }

  return (
    <Dialog title={goal ? t('Edit goal') : t('New goal')} onClose={onClose}>
      <form className="stack" onSubmit={save}>
        <label className="field">
          {t('Name')}
          <input required maxLength={60} value={name} data-autofocus={goal ? undefined : ''} onChange={(e) => setName(e.target.value)} />
        </label>
        <label className="field">
          {t('Amount ({currency})', { currency: w.settings.currency })}
          <input inputMode="decimal" required value={amount} onChange={(e) => setAmount(grouped(e.target.value))} />
        </label>
        <fieldset className="chip-pick">
          <legend>{t('Icon')}</legend>
          <div className="icon-pick">
            {shownIcons.map((k) => (
              <label key={k} className={icon === k ? 'on' : ''} title={t(glyphs[k].label)}>
                <input type="radio" name="goal-icon" aria-label={t(glyphs[k].label)} checked={icon === k} onChange={() => setIcon(k)} />
                <Icon d={glyphs[k].d} className="glyph" />
              </label>
            ))}
          </div>
        </fieldset>
        <div className="field">
          {t('What counts')}
          <div
            className="segmented"
            role="radiogroup"
            aria-label={t('What counts')}
            style={{ '--seg-index': ways.findIndex((o) => o.value === follows), '--seg-count': ways.length } as CSSProperties}
          >
            {ways.map((o) => (
              <label key={o.value} className={follows === o.value ? 'on' : ''}>
                <input type="radio" name="goal-follows" value={o.value} checked={follows === o.value} onChange={() => setFollows(o.value)} />
                {t(o.label)}
              </label>
            ))}
          </div>
        </div>
        {follows === 'account' && (
          <label className="field">
            {t('Account')}
            <select required value={account ?? ''} onChange={(e) => setAccount(Number(e.target.value))}>
              {accounts.map((a) => (
                <option key={a.id} value={a.id}>
                  {a.name}
                </option>
              ))}
            </select>
          </label>
        )}
        {follows !== 'worth' && (
          <label className="field">
            {t('Each month ({currency})', { currency: w.settings.currency })}
            <input inputMode="decimal" value={monthly} placeholder="0" onChange={(e) => setMonthly(grouped(e.target.value))} />
          </label>
        )}
        {follows === 'set_aside' && (
          <label className="field">
            {t('Added on')}
            <select value={day ?? ''} onChange={(e) => setDay(Number(e.target.value) || null)}>
              {Array.from({ length: 31 }, (_, i) => i + 1).map((d) => (
                <option key={d} value={d}>
                  {t('Day {day}', { day: d })}
                </option>
              ))}
              <option value="">{t('By hand')}</option>
            </select>
          </label>
        )}
        {follows !== 'worth' && (
          <label className="check">
            <span className="grow">{t('Spent when it’s reached')}</span>
            <input type="checkbox" checked={spends} onChange={(e) => setSpends(e.target.checked)} />
          </label>
        )}
        {error && (
          <p role="alert" className="error">
            {error}
          </p>
        )}
        <div className="row end dialog-actions">
          {goal && (
            <button type="button" className={deleting ? 'danger' : 'link danger'} onClick={() => (deleting ? remove() : setDeleting(true))}>
              {deleting ? t('Delete this goal?') : t('Delete')}
            </button>
          )}
          <span className="grow" />
          <button type="submit">{goal ? t('Save') : t('Add goal')}</button>
        </div>
      </form>
    </Dialog>
  );
}

export function AddMoney({ goal, onClose, onSaved }: { goal: Goal; onClose: () => void; onSaved: () => Promise<void> }) {
  const w = useWallet();
  const toast = useToast();
  const [amount, setAmount] = useState('');
  const [error, setError] = useState('');
  async function save(e: FormEvent) {
    e.preventDefault();
    const value = parseAmount(amount, w.settings.currency_exponent);
    if (value === null || value <= 0) {
      setError(t('Enter the amount as a number.'));
      return;
    }
    try {
      await api.addToGoal(goal.id, value);
      await onSaved();
      toast(t('Added {name}', { name: w.money(value) }));
      onClose();
    } catch (err) {
      setError(errorMessage(err));
    }
  }
  return (
    <Dialog title={t('Add money')} onClose={onClose}>
      <form className="stack" onSubmit={save}>
        <label className="field">
          {t('Amount ({currency})', { currency: w.settings.currency })}
          <input inputMode="decimal" required data-autofocus="" value={amount} onChange={(e) => setAmount(grouped(e.target.value))} />
        </label>
        {error && (
          <p role="alert" className="error">
            {error}
          </p>
        )}
        <div className="row end dialog-actions">
          <button type="submit">{t('Add')}</button>
        </div>
      </form>
    </Dialog>
  );
}

/** What's saved each month, how it grows, and when the user was born (for their age beside a year). */
export function PlanForm({ settings, onClose, onSaved }: { settings: PlanSettings & { usual: number }; onClose: () => void; onSaved: () => Promise<void> }) {
  const w = useWallet();
  const toast = useToast();
  const exp = w.settings.currency_exponent;
  const [monthly, setMonthly] = useState(settings.monthly === null ? '' : amountInput(settings.monthly, exp));
  const [growth, setGrowth] = useState(String(settings.growth / 100));
  const [born, setBorn] = useState(settings.birth_year ? String(settings.birth_year) : '');
  const [error, setError] = useState('');
  async function save(e: FormEvent) {
    e.preventDefault();
    const each = monthly.trim() === '' ? null : parseAmount(monthly, exp);
    const rate = Number(growth.trim().replace(',', '.').replace(/[%％]$/, ''));
    if ((monthly.trim() !== '' && each === null) || growth.trim() === '' || Number.isNaN(rate)) {
      setError(t('Enter the amount as a number.'));
      return;
    }
    try {
      await api.setPlan({ monthly: each, growth: Math.round(rate * 100), birth_year: born.trim() === '' ? null : Number(born) });
      await onSaved();
      toast(t('Saved'));
      onClose();
    } catch (err) {
      setError(errorMessage(err));
    }
  }
  return (
    <Dialog title={t('Plan')} onClose={onClose}>
      <form className="stack" onSubmit={save}>
        <label className="field">
          {t('Saved each month ({currency})', { currency: w.settings.currency })}
          <input
            inputMode="decimal"
            value={monthly}
            placeholder={t('{amount}, as usual', { amount: grouped(amountInput(Math.max(0, settings.usual), exp)) })}
            onChange={(e) => setMonthly(grouped(e.target.value))}
          />
        </label>
        <label className="field">
          {t('Growth a year (%)')}
          <input inputMode="decimal" required value={growth} onChange={(e) => setGrowth(e.target.value)} />
        </label>
        <label className="field">
          {t('Birth year')}
          <input type="number" inputMode="numeric" min={1900} max={new Date().getFullYear()} value={born} placeholder={t('Optional')} onChange={(e) => setBorn(e.target.value)} />
        </label>
        {error && (
          <p role="alert" className="error">
            {error}
          </p>
        )}
        <div className="row end dialog-actions">
          <button type="submit">{t('Save')}</button>
        </div>
      </form>
    </Dialog>
  );
}
