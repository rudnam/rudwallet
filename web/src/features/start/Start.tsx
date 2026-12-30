// The first screens: what someone saves for, what they have now, and when
// they'd get there. Only then does it ask for an account, with a plan already
// theirs to keep. Someone who signed up another way sees them once inside.
import { useEffect, useRef, useState, type ReactNode } from 'react';
import { api, type AccountKind, type StartInput } from '../../api';
import { AccountMark, accountKinds } from '../../components/AccountMark';
import { AmountInput, AmountSheet, NumberPad, typedAmount } from '../../components/Amount';
import { useWidth } from '../../components/charts';
import { Dialog } from '../../components/Dialog';
import { Rolling } from '../../components/Figure';
import { FlowLayout } from '../../components/Flow';
import { glyphs, Icon, icons, Logo } from '../../components/Icon';
import { roundScale, Slider } from '../../components/MoneySlider';
import { t, type Key } from '../../i18n';
import { locale } from '../../language';
import { addMonths, formatMoney, monthStart, parseAmount, parseDay } from '../../money';
import { href, navigate, type Route } from '../../router';
import { readyAt } from '../goals/when';
import { commonCurrencies, CurrencyPicker, exponentOf } from './CurrencyPicker';
import { amountsIn, goalKinds, otherGoal, type GoalKind } from './goals';

const steps = ['what', 'name', 'amount', 'have', 'plan', 'sign-up'] as const;
type Step = (typeof steps)[number];

/** Where money tends to be. A credit card's is what's owed. */
const places: { key: string; label: Key; kind: AccountKind; only?: string; owed?: boolean }[] = [
  { key: 'bank', label: 'Bank', kind: 'bank' },
  { key: 'paypay', label: 'PayPay', kind: 'e_money', only: 'JPY' },
  { key: 'cash', label: 'Cash', kind: 'cash' },
  { key: 'card', label: 'Credit card', kind: 'credit_card', owed: true },
  { key: 'investments', label: 'Investments', kind: 'investment' },
];

export function Start({
  route,
  currency: known,
  onDone,
  onSkip,
  signUp,
  error,
}: {
  route: Route;
  /** The wallet's, for someone who has one already; else the server guesses. */
  currency?: string;
  /** Everything's answered. */
  onDone: (s: StartInput) => void;
  /** For someone already in: straight to the app. */
  onSkip?: (currency: string) => void;
  /** The last screen, for someone without an account. */
  signUp?: ReactNode;
  error?: string;
}) {
  const [kind, setKind] = useState<GoalKind | null | undefined>();
  const [name, setName] = useState('');
  const [typed, setTyped] = useState('');
  const [monthly, setMonthly] = useState<number | null>(null);
  const [saved, setSaved] = useState(0);
  const [has, setHas] = useState<Record<string, number>>({});
  const [guess, setGuess] = useState(known);
  const [chosen, setChosen] = useState<string>();
  const [sheet, setSheet] = useState<'currency' | 'saved' | (typeof places)[number] | null>(null);
  useEffect(() => {
    if (!known) api.authOptions().then((o) => setGuess(o.currency), () => {});
  }, [known]);

  const currency = chosen ?? (guess || 'USD');
  const settings = { currency, currency_exponent: exponentOf(currency) };
  const money = (a: number) => formatMoney(a, settings);
  const amount = parseAmount(typed, settings.currency_exponent) ?? 0;
  const title = kind === otherGoal ? name.trim() : kind ? t(kind.label) : '';
  const ownMoney = places.filter((p) => !p.only || p.only === currency);
  const total = ownMoney.reduce((sum, p) => sum + (has[p.key] ?? 0), 0);

  // A screen is part of the address, so the browser's own Back goes one back. One whose answers aren't there (a reload) starts over.
  const asked = steps.find((s) => s === route.params.get('step')) ?? 'what';
  const step: Step = kind === undefined || (asked === 'plan' && !(kind && amount > 0)) ? 'what' : asked;
  const last = useRef(0);
  const back = steps.indexOf(step) < last.current;
  useEffect(() => {
    last.current = steps.indexOf(step);
    window.scrollTo(0, 0);
  }, [step]);
  const go = (s: Step) => navigate('start', { step: s });
  const goBack = () => window.history.back();

  const plan = kind ? { amount, saved: Math.min(saved, amount) } : null;
  const perMonth = plan ? (monthly ?? usualFor(plan.amount - plan.saved, kind!.months)) : 0;

  function finish() {
    onDone({
      currency,
      accounts: ownMoney
        .filter((p) => p.key in has)
        .map((p) => ({ name: t(p.label), kind: p.kind, color: accountKinds[p.kind].color, balance: has[p.key] })),
      goal: kind && plan ? { name: title, icon: kind.icon, amount, monthly: perMonth, saved: plan.saved, spends: kind.spends } : null,
    });
    if (signUp) go('sign-up');
  }

  const currencyButton = (
    <button type="button" className="pill" aria-haspopup="dialog" aria-label={t('Currency: {currency}', { currency })} onClick={() => setSheet('currency')}>
      {currency}
    </button>
  );
  const next = (label: string, onClick: () => void, disabled = false) => (
    <button type="button" className="cta" disabled={disabled} onClick={onClick}>
      {/* The button stays through the steps; another thing to press fades in, an amount in it just changes. */}
      <span key={label.replace(/\d/g, '')} className="cta-says">
        {label}
      </span>
    </button>
  );

  let screen: ReactNode;
  switch (step) {
    case 'what':
      screen = (
        <FlowLayout
          lead={<Logo />}
          action={
            onSkip ? (
              <button type="button" className="link plain" onClick={() => onSkip(currency)}>
                {t('Skip')}
              </button>
            ) : (
              <a className="link plain" href={href('home')}>
                {t('Sign in')}
              </a>
            )
          }
          foot={
            <button
              type="button"
              className="cta-quiet"
              onClick={() => {
                setKind(null);
                go('have');
              }}
            >
              {t('Just track my spending')}
            </button>
          }
        >
          <h1 className="flow-heading">{t('What are you saving for?')}</h1>
          <ul className="list card flush">
            {[...goalKinds, otherGoal].map((g) => (
              <li key={g.key}>
                <button
                  type="button"
                  className="record"
                  onClick={() => {
                    if (g !== kind) {
                      setTyped('');
                      setSaved(0);
                      setMonthly(null);
                    }
                    setKind(g);
                    go(g === otherGoal ? 'name' : 'amount');
                  }}
                >
                  <GoalMark icon={g.icon} />
                  <span className="grow record-title">{t(g.label)}</span>
                  <Icon d={icons.chevron} className="inline-icon chev-icon" />
                </button>
              </li>
            ))}
          </ul>
        </FlowLayout>
      );
      break;
    case 'name':
      screen = (
        <form
          className="flow-form"
          onSubmit={(e) => {
            e.preventDefault();
            go('amount');
          }}
        >
          <FlowLayout
            onBack={goBack}
            foot={
              <button type="submit" className="cta" disabled={!name.trim()}>
                {t('Next')}
              </button>
            }
          >
            <h1 className="flow-heading">{t('What are you saving for?')}</h1>
            <input className="name-input" autoFocus maxLength={60} aria-label={t('Name')} value={name} onChange={(e) => setName(e.target.value)} />
          </FlowLayout>
        </form>
      );
      break;
    case 'amount':
      screen = (
        <FlowLayout onBack={goBack} head={title} action={currencyButton} foot={next(t('Next'), () => go('have'), amount <= 0)} pad={<NumberPad typed={typed} onType={setTyped} exp={settings.currency_exponent} />}>
          <form
            className="ask-amount"
            onSubmit={(e) => {
              e.preventDefault();
              if (amount > 0) go('have');
            }}
          >
            <span className="muted">{t('How much is it?')}</span>
            <AmountInput typed={typed} onType={setTyped} settings={settings} label={t('How much is it?')} />
            <div className="add-chips">
              {amountsIn(kind ?? otherGoal, currency, settings.currency_exponent).map((a) => (
                <button key={a} type="button" className="pill" onClick={() => setTyped(typedAmount(a, settings.currency_exponent))}>
                  {money(a)}
                </button>
              ))}
            </div>
          </form>
        </FlowLayout>
      );
      break;
    case 'have':
      screen = (
        <FlowLayout
          onBack={goBack}
          action={currencyButton}
          foot={
            <>
              {kind === null && error && (
                <p role="alert" className="error">
                  {error}
                </p>
              )}
              {next(t('Next'), () => (kind ? go('plan') : finish()))}
            </>
          }
        >
          <h1 className="flow-heading">{t('What do you have now?')}</h1>
          <strong className="big-figure" aria-live="polite">
            <Rolling id="start-total" amount={total} settings={settings} />
          </strong>
          <ul className="list card flush account-rows">
            {ownMoney.map((p) => (
              <li key={p.key}>
                <button type="button" className="record" aria-haspopup="dialog" onClick={() => setSheet(p)}>
                  <AccountMark account={{ id: 0, kind: p.kind, color: accountKinds[p.kind].color }} />
                  <span className="grow account-name">{t(p.label)}</span>
                  {p.key in has ? <span className="amount">{money(has[p.key])}</span> : <span className="muted">{t('Add')}</span>}
                </button>
              </li>
            ))}
          </ul>
        </FlowLayout>
      );
      break;
    case 'plan':
      screen = (
        <FlowLayout
          onBack={goBack}
          foot={
            <>
              {error && (
                <p role="alert" className="error">
                  {error}
                </p>
              )}
              {next(t('Save this plan'), finish)}
            </>
          }
        >
          <PlanScreen kind={kind!} name={title} plan={plan!} monthly={perMonth} onMonthly={setMonthly} money={money} onSaved={() => setSheet('saved')} />
        </FlowLayout>
      );
      break;
    case 'sign-up':
      screen = <FlowLayout onBack={goBack}>{signUp}</FlowLayout>;
  }

  return (
    <main className="start">
      <div key={step} className={back ? 'flow-panel from-left' : 'flow-panel'}>
        {screen}
      </div>
      {sheet === 'currency' && (
        <Dialog title={t('Currency')} onClose={() => setSheet(null)}>
          <CurrencyPicker
            chosen={currency}
            suggested={[guess || 'USD', ...commonCurrencies]}
            onChoose={(code) => {
              setSheet(null);
              if (code === currency) return;
              setChosen(code);
              // What was typed was in the other one.
              setTyped('');
              setSaved(0);
              setMonthly(null);
              setHas({});
              if (step === 'have' && kind) go('amount');
            }}
          />
        </Dialog>
      )}
      {sheet === 'saved' && (
        <AmountSheet
          title={t('Already saved')}
          amount={saved || null}
          max={amount}
          settings={settings}
          onDone={(a) => {
            setSaved(a ?? 0);
            setMonthly(null);
          }}
          onClose={() => setSheet(null)}
        />
      )}
      {sheet !== null && typeof sheet === 'object' && (
        <AmountSheet
          title={sheet.owed ? t('What you owe on it') : t(sheet.label)}
          amount={sheet.key in has ? Math.abs(has[sheet.key]) : null}
          settings={settings}
          onDone={(a) =>
            setHas(({ [sheet.key]: _, ...others }) => (a === null ? others : { ...others, [sheet.key]: sheet.owed && a > 0 ? -a : a }))
          }
          onClose={() => setSheet(null)}
        />
      )}
    </main>
  );
}

const GoalMark = ({ icon }: { icon: string }) => (
  <span className="cat-icon goal-icon">
    <Icon d={(glyphs[icon] ?? glyphs.savings).d} className="glyph" />
  </span>
);

/** A round amount a month that gets there in about that long. */
function usualFor(left: number, months: number): number {
  const { step } = roundScale((left / months) * 2.5);
  return Math.max(step, Math.ceil(left / months / step) * step);
}

/** The road from now to the goal. Putting more in, or having more already, brings it closer. */
function PlanScreen({
  kind,
  name,
  plan,
  monthly,
  onMonthly,
  money,
  onSaved,
}: {
  kind: GoalKind;
  name: string;
  plan: { amount: number; saved: number };
  monthly: number;
  onMonthly: (a: number) => void;
  money: (a: number) => string;
  onSaved: () => void;
}) {
  const left = plan.amount - plan.saved;
  // The scale stays put while the slider moves.
  const { max, step } = roundScale((plan.amount / kind.months) * 2.5);
  const each = Math.min(max, Math.max(step, monthly));
  const month = readyAt(plan, each);
  const far = month ? parseDay(`${month}-01`) : null;
  const soon = far !== null && far < addMonths(monthStart(new Date()), 36);
  const when = (long: boolean) => far?.toLocaleDateString(locale(), soon ? { year: 'numeric', month: long ? 'long' : 'short' } : { year: 'numeric' }) ?? '';
  return (
    <>
      <h1 className="flow-heading" aria-live="polite">
        {left <= 0 ? t('You have it already') : t(kind.title, { name, when: when(true) })}
      </h1>
      <div className="card road">
        <Road icon={kind.icon} share={left <= 0 ? 0 : left / each / kind.months} label={left <= 0 ? '' : when(false)} />
      </div>
      {left > 0 && <Slider label={t('Each month')} text={money(each)} value={each} max={max} step={step} onMove={(a) => onMonthly(Math.max(step, a))} />}
      <div className="card facts">
        <button type="button" className="fact-button" aria-haspopup="dialog" onClick={onSaved}>
          <span>{t('Already saved')}</span>
          {plan.saved > 0 ? <span>{money(plan.saved)}</span> : <span className="muted">{t('Add')}</span>}
        </button>
      </div>
    </>
  );
}

function Road({ icon, share, label }: { icon: string; /** How long it takes against what's usual: 1 is as long as most. */ share: number; label: string }) {
  const { box, width: W } = useWidth(330);
  const H = 226;
  const [x0, y0] = [8, H - 58];
  const reach = W - 46 - x0;
  // As long as most, and it's nearly across; longer than that goes on to the edge ever more slowly.
  const d = 1 - Math.exp(-2.2 * share);
  const x1 = x0 + reach * Math.max(0.12, d);
  const y1 = y0 - (y0 - 46) * Math.max(0.3, d);
  return (
    <div ref={box}>
      <svg width={W} height={H} aria-hidden="true">
        <path className="grid" d={`M0 ${H - 25.5}H${W}`} />
        <g className="road-line">
          <line className="ahead" x1={x0} y1={y0} x2={x1} y2={y1} />
        </g>
        <circle className="road-now" cx={x0} cy={y0} r={7} />
        <g transform={`translate(${x1 - 23} ${y1 - 23})`}>
          <g className="road-end">
            <circle cx={23} cy={23} r={23} />
            <svg x={12} y={12} width={22} height={22} viewBox="0 0 256 256">
              <path d={glyphs[icon].d} />
            </svg>
          </g>
        </g>
        <text x={0} y={H - 5}>
          {t('Now')}
        </text>
        <text className="road-when" x={Math.max(x1, 84)} y={H - 5} textAnchor="middle">
          {label}
        </text>
      </svg>
    </div>
  );
}
