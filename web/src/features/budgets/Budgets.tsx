// Monthly spending limits, per category or for everything: a section of
// Insights. Tapping one opens its records; Edit turns the taps into changes.
import { useEffect, useId, useRef, useState, type FormEvent } from 'react';
import { categoryPath } from '../../categories';
import { api, errorMessage, type Budget } from '../../api';
import { AmountField } from '../../components/Amount';
import { CategoryPicker } from '../../components/CategoryPicker';
import { BudgetBar } from '../../components/charts';
import { Dialog } from '../../components/Dialog';
import { CategoryIcon, Icon, icons } from '../../components/Icon';
import { amountInput, grouped, parseAmount } from '../../money';
import { href } from '../../router';
import { useWallet } from '../../wallet';
import { t } from '../../i18n';
import { rows } from '../../motion';

export function Budgets({
  budgets,
  spentOn,
  month,
  today,
  heading,
  open,
  onChanged,
}: {
  budgets: Budget[];
  /** What a budget has had spent on it this month. */
  spentOn: (b: Budget) => number;
  /** YYYY-MM, for the records behind each. */
  month: string;
  /** In the month going on: its day, and its length. */
  today?: { day: number; of: number };
  /** Where the month is heading, once there's something to go by. */
  heading?: { label: string; amount: number };
  /** Opened to change them (#/budgets). */
  open: boolean;
  onChanged: () => void;
}) {
  const w = useWallet();
  const [changing, setChanging] = useState(open);
  const [editing, setEditing] = useState<Budget | 'new' | null>(null);
  const section = useRef<HTMLElement>(null);
  useEffect(() => {
    if (open) section.current?.scrollIntoView({ block: 'center' });
  }, [open]);

  return (
    <section ref={section} aria-label={t('Budgets')}>
      <div className="section-head">
        <h2>{t('Budgets')}</h2>
        {budgets.length === 0 ? (
          <button type="button" className="link" onClick={() => setEditing('new')}>
            {t('Set a budget')}
          </button>
        ) : (
          <button type="button" className="link" onClick={() => setChanging(!changing)}>
            {changing ? t('Done') : t('Edit')}
          </button>
        )}
      </div>
      {budgets.length > 0 && (
        <ul ref={rows} className="list card flush" aria-label={t('Budgets')}>
          {budgets.map((b) => {
            const c = w.category(b.category_id);
            const spent = spentOn(b);
            const over = spent > b.amount;
            const daysLeft = today ? today.of - today.day + 1 : 0; // today included
            const row = (
              <>
                {c ? (
                  <CategoryIcon icon={c.icon} name={c.name} color={c.color} />
                ) : (
                  <span className="cat-icon plain" aria-hidden="true">
                    <Icon d={icons.budgets} className="glyph" />
                  </span>
                )}
                <span className="grow">
                  <strong>{b.name}</strong>
                  <span className="muted small">{t('{spent} of {limit}', { spent: w.money(spent), limit: w.money(b.amount) })}</span>
                </span>
                {changing ? (
                  <Icon d={icons.edit} className="nav-icon chev-icon" />
                ) : (
                  <span className="record-side">
                    <strong className={over ? 'over-text' : undefined}>
                      {over ? t('{amount} over', { amount: w.money(spent - b.amount) }) : t('{amount} left', { amount: w.money(b.amount - spent) })}
                    </strong>
                    {today && !over && (
                      <span className="muted small">{t('{amount} a day', { amount: w.money(Math.floor((b.amount - spent) / daysLeft)) })}</span>
                    )}
                  </span>
                )}
                <BudgetBar
                  id={b.category_id === null ? 'everything' : `budget-${b.id}`}
                  spent={spent}
                  limit={b.amount}
                  format={(n) => w.money(n)}
                  today={today && today.day / today.of}
                />
              </>
            );
            return (
              <li key={b.id}>
                {changing ? (
                  <button type="button" className="record budget" aria-label={t('Edit budget {name}', { name: b.name })} onClick={() => setEditing(b)}>
                    {row}
                  </button>
                ) : (
                  <a className="record budget" href={href('records', { month, ...(b.category_id === null ? {} : { category: b.category_id }) })}>
                    {row}
                  </a>
                )}
              </li>
            );
          })}
        </ul>
      )}
      {changing && budgets.length > 0 && (
        <button type="button" className="secondary panel-reveal new-budget" onClick={() => setEditing('new')}>
          {t('New budget')}
        </button>
      )}
      {heading && !changing && (
        <p className="heading-for">
          <span>{heading.label}</span> <strong>{w.money(heading.amount)}</strong>
        </p>
      )}
      {editing && (
        <BudgetForm
          budget={editing === 'new' ? undefined : editing}
          onClose={() => setEditing(null)}
          onSaved={() => {
            setEditing(null);
            onChanged();
          }}
        />
      )}
    </section>
  );
}

function BudgetForm({ budget, onClose, onSaved }: { budget?: Budget; onClose: () => void; onSaved: () => void }) {
  const w = useWallet();
  const exp = w.settings.currency_exponent;
  const [name, setName] = useState(budget?.name ?? '');
  const [categoryId, setCategoryId] = useState<number | null>(budget?.category_id ?? null);
  const [amount, setAmount] = useState(budget ? grouped(amountInput(budget.amount, exp)) : '');
  const [picking, setPicking] = useState(false);
  const [error, setError] = useState('');
  const catId = useId();
  const chosen = w.category(categoryId);

  async function save(e: FormEvent) {
    e.preventDefault();
    const minor = parseAmount(amount, exp);
    if (!minor) {
      setError(t('Enter a monthly limit.'));
      return;
    }
    const input = { name: name || w.category(categoryId)?.name || t('All spending'), category_id: categoryId, amount: minor };
    try {
      if (budget) await api.updateBudget(budget.id, input);
      else await api.createBudget(input);
      onSaved();
    } catch (err) {
      setError(errorMessage(err));
    }
  }

  async function remove() {
    if (!budget || !confirm(t('Delete the budget "{name}"?', { name: budget.name }))) return;
    try {
      await api.deleteBudget(budget.id);
      onSaved();
    } catch (err) {
      setError(errorMessage(err));
    }
  }

  return (
    <>
      <Dialog title={budget ? t('Edit budget') : t('New budget')} onClose={onClose}>
        <form className="stack" onSubmit={save}>
          <div className="field">
            <label htmlFor={catId}>{t('Category')}</label>
            <button id={catId} type="button" className="picker-trigger" aria-haspopup="dialog" aria-describedby={`${catId}-val`} onClick={() => setPicking(true)}>
              {chosen ? (
                <CategoryIcon icon={chosen.icon} name={chosen.name} color={chosen.color} size="small" />
              ) : (
                <span className="cat-icon small" aria-hidden="true">
                  <Icon d={icons.budgets} className="glyph" />
                </span>
              )}
              <span id={`${catId}-val`} className="ellipsis grow">
                {categoryPath(categoryId, w.categories) ?? t('All spending')}
              </span>
              <Icon d={icons.expand} className="picker-caret" />
            </button>
          </div>
          <label className="field">
            {t('Monthly limit ({currency})', { currency: w.settings.currency })}
            <AmountField exp={exp} required value={amount} onType={setAmount} />
          </label>
          <label className="field">
            {t('Name (optional)')}
            <input value={name} maxLength={60} onChange={(e) => setName(e.target.value)} />
          </label>
          {error && (
            <p role="alert" className="error">
              {error}
            </p>
          )}
          <div className="row end">
            {budget && (
              <button type="button" className="link danger" onClick={remove}>
                {t('Delete')}
              </button>
            )}
            <span className="grow" />
            <button type="submit">{t('Save')}</button>
          </div>
        </form>
      </Dialog>
      {picking && (
        <CategoryPicker
          categories={w.categories}
          kind="expense"
          selected={categoryId}
          title={t('Category')}
          mainTakesInSubs
          extras={[{ label: t('All spending'), selected: categoryId === null, onPick: () => setCategoryId(null) }]}
          onPick={(c) => setCategoryId(c.id)}
          onClose={() => setPicking(false)}
        />
      )}
    </>
  );
}
