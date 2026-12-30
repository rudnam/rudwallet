// The day the pay comes in: what's left to spend until the next one, and
// each goal's part of it. The parts are remembered for the next payday.
import { useState } from 'react';
import { api, errorMessage, type Payday, type Plan } from '../../api';
import { AmountSheet } from '../../components/Amount';
import { Figure } from '../../components/Figure';
import { Flow, FlowLayout } from '../../components/Flow';
import { glyphs, Icon, icons } from '../../components/Icon';
import { roundStep } from '../../components/MoneySlider';
import { t } from '../../i18n';
import { href } from '../../router';
import { useWallet } from '../../wallet';
import { whenReady } from '../goals/when';
import { shortDate } from '../home/HomePage';

export function PaydayCard({ payday, onOpen }: { payday: Payday; onOpen: () => void }) {
  return (
    <section className="card moment" aria-label={t('Payday')}>
      <span className="grow">
        <span className="moment-name income">{t('Payday')}</span>
        <span className="moment-figure">
          <Figure amount={payday.amount} />
        </span>
      </span>
      <button type="button" onClick={onOpen}>
        {t('Share it out')}
      </button>
    </section>
  );
}

export function PaydayFlow({ payday, plan, onClose, onSaved }: { payday: Payday; plan: Plan; onClose: () => void; onSaved: (p: Payday) => void }) {
  const w = useWallet();
  const parts = payday.goals.map((g) => ({ ...g, goal: plan.goals.find((x) => x.id === g.id)! })).filter((g) => g.goal);
  const [amounts, setAmounts] = useState(() => new Map(parts.map((g) => [g.id, g.amount])));
  const [typing, setTyping] = useState<(typeof parts)[number] | null>(null);
  const [error, setError] = useState('');
  const [busy, setBusy] = useState(false);
  const step = roundStep(payday.amount / 50);
  const aside = [...amounts.values()].reduce((s, a) => s + a, 0);
  const before = parts.reduce((s, g) => s + g.amount, 0);
  // Money already in a savings account is off what's left whichever goal it's for.
  const left = payday.left + Math.max(before, payday.moved) - Math.max(aside, payday.moved);
  const set = (id: number, amount: number) => setAmounts((m) => new Map(m).set(id, amount));

  async function save(close: () => void) {
    setBusy(true);
    setError('');
    try {
      const saved = await api.sharePay(payday.transaction_id, parts.map((g) => ({ id: g.id, amount: amounts.get(g.id)! })));
      onSaved(saved.payday);
      close();
    } catch (err) {
      setError(errorMessage(err));
      setBusy(false);
    }
  }

  const bar = [
    { key: 'bills', className: 'bills', amount: payday.bills.total },
    ...parts.map((g, i) => ({ key: g.id, className: i % 2 ? 'part other' : 'part', amount: amounts.get(g.id)! })),
    { key: 'left', className: 'rest', amount: Math.max(left, 0) },
  ];

  return (
    <Flow label={t('Payday')} onClose={onClose}>
      {(close) => (
        <FlowLayout
          onClose={close}
          head={t('Payday')}
          foot={
            <>
              {error && (
                <p role="alert" className="error">
                  {error}
                </p>
              )}
              <button type="button" className="cta" disabled={busy} onClick={() => save(close)}>
                {aside > 0 ? t('Set aside {amount}', { amount: w.money(aside) }) : t('Set nothing aside')}
              </button>
            </>
          }
        >
          <div className="payday-left">
            <span className="muted">{left < 0 ? t('Short until {date}', { date: shortDate(payday.until) }) : t('Left to spend until {date}', { date: shortDate(payday.until) })}</span>
            <strong className={left < 0 ? 'flow-figure over-text' : 'flow-figure'} aria-live="polite">
              <Figure id="payday-left" amount={Math.abs(left)} />
            </strong>
          </div>
          <div className="share-bar" aria-hidden="true">
            {bar.map((b) => (
              <span key={b.key} className={b.className} style={{ flexGrow: b.amount }} />
            ))}
          </div>
          <ul className="list card flush shares">
            {payday.bills.count > 0 && (
              <li>
                <a className="record" href={href('upcoming')}>
                  <span className="cat-icon plain">
                    <Icon d={glyphs.receipt.d} className="glyph" />
                  </span>
                  <span className="grow">
                    <span className="record-title">{t('Bills to pay')}</span>
                    <span className="muted small">{t('{n} before {date}', { n: payday.bills.count, date: shortDate(payday.until) })}</span>
                  </span>
                  <span className="amount">{w.money(payday.bills.total)}</span>
                </a>
              </li>
            )}
            {parts.map((g) => {
              const amount = amounts.get(g.id)!;
              const name = g.goal.name;
              return (
                <li key={g.id} className="record">
                  <span className="cat-icon goal-icon">
                    <Icon d={(glyphs[g.goal.icon] ?? glyphs.savings).d} className="glyph" />
                  </span>
                  <span className="grow">
                    <span className="record-title">{name}</span>
                    {g.goal.ready && <span className="muted small">{whenReady(g.goal.ready, plan.settings)}</span>}
                  </span>
                  <span className="stepper">
                    <button type="button" aria-label={t('Less for {name}', { name })} disabled={amount <= 0} onClick={() => set(g.id, Math.max(0, (Math.ceil(amount / step) - 1) * step))}>
                      <Icon d={icons.minus} />
                    </button>
                    <button type="button" className="stepper-amount" aria-label={t('{name}: {amount}', { name, amount: w.money(amount) })} onClick={() => setTyping(g)}>
                      {w.money(amount)}
                    </button>
                    <button type="button" aria-label={t('More for {name}', { name })} disabled={amount >= g.needs} onClick={() => set(g.id, Math.min(g.needs, (Math.floor(amount / step) + 1) * step))}>
                      <Icon d={icons.plus} />
                    </button>
                  </span>
                </li>
              );
            })}
          </ul>
          {typing && (
            <AmountSheet
              title={typing.goal.name}
              amount={amounts.get(typing.id) || null}
              max={typing.needs}
              settings={w.settings}
              onDone={(a) => set(typing.id, a ?? 0)}
              onClose={() => setTyping(null)}
            />
          )}
        </FlowLayout>
      )}
    </Flow>
  );
}
