// The first time: a new wallet's currency, and the first things to set up.
import { useEffect, useState, type FormEvent } from 'react';
import { api, errorMessage } from '../../api';
import { AccountMark, accountKinds } from '../../components/AccountMark';
import { Dialog } from '../../components/Dialog';
import { Icon, icons, Logo } from '../../components/Icon';
import { t, tx } from '../../i18n';
import { currencyName, currencyOptions, currencySymbol, formatMoney } from '../../money';
import { href } from '../../router';
import { useWallet } from '../../wallet';
import { AccountForm } from '../settings/SettingsPage';

/**
 * A new wallet's first question: its currency, starting on the server's
 * guess from the browser's language and region, so most people only press
 * Continue. A preview shows money in the currency chosen;
 * Change opens every currency, searchable by name or code. Closed without
 * choosing, it asks again next time. (The Android app's WelcomeScreen.)
 */
export function WelcomeCurrency() {
  const w = useWallet();
  const guessed = w.settings.currency;
  const [currency, setCurrency] = useState(guessed);
  const [choosing, setChoosing] = useState(false);
  const [closed, setClosed] = useState(false);
  const [busy, setBusy] = useState(false);
  const [error, setError] = useState('');
  if (closed) return null;
  async function submit(e: FormEvent) {
    e.preventDefault();
    setBusy(true);
    setError('');
    try {
      await api.updateSettings({ ...w.settings, currency });
      await w.refresh();
    } catch (err) {
      setError(errorMessage(err));
      setBusy(false);
    }
  }
  return (
    <Dialog title={t('Welcome to Fund')} className="welcome" onClose={() => setClosed(true)}>
      <form className="stack" onSubmit={submit}>
        <div className="welcome-hero">
          <Logo />
          <p className="welcome-title" aria-hidden="true">
            {t('Welcome to Fund')}
          </p>
        </div>
        {!choosing && <WelcomePreview currency={currency} />}
        {choosing ? (
          <CurrencyPicker
            chosen={currency}
            suggested={[guessed, ...commonCurrencies]}
            onChoose={(code) => {
              setCurrency(code);
              setChoosing(false);
            }}
          />
        ) : (
          <div className="welcome-currency" role="group" aria-label={t('Which currency do you use?')}>
            <span className="welcome-symbol" aria-hidden="true">
              {currencySymbol({ currency })}
            </span>
            <span className="grow">
              <strong>{currencyName(currency)}</strong>
              <span className="muted small">
                {currency} · {currency === guessed ? t("From your browser's language") : t('Your choice')}
              </span>
            </span>
            <button type="button" className="secondary" onClick={() => setChoosing(true)}>
              {t('Change')}
            </button>
          </div>
        )}
        {error && (
          <p role="alert" className="error">
            {error}
          </p>
        )}
        <button type="submit" className="welcome-continue" disabled={busy || choosing} data-autofocus>
          {t('Continue')}
        </button>
        <p className="muted small welcome-later">{t('It can’t be changed after your first record.')}</p>
      </form>
    </Dialog>
  );
}

/** The most used worldwide, suggested after the guess (Currencies.common in the Android app). */
const commonCurrencies = ['USD', 'EUR', 'GBP', 'JPY', 'CNY', 'INR', 'CAD', 'AUD'];

/** What the app will look like: the accounts and what's in them, in currency. */
function WelcomePreview({ currency }: { currency: string }) {
  const s = { currency, currency_exponent: exponentOf(currency) };
  const major = 10 ** s.currency_exponent;
  const accounts = [
    { id: 1, kind: 'bank' as const, name: t('Bank account'), color: accountKinds.bank.color, amount: 182_400 * major },
    { id: 2, kind: 'cash' as const, name: t('Cash'), color: accountKinds.cash.color, amount: 12_850 * major },
  ];
  return (
    <ul className="welcome-accounts" aria-hidden="true" key={currency}>
      {accounts.map((a) => (
        <li key={a.id}>
          <AccountMark account={a} />
          <span className="grow">{a.name}</span>
          <strong>{formatMoney(a.amount, s)}</strong>
        </li>
      ))}
    </ul>
  );
}

/** A currency's digits after the point, as the browser knows it (JPY 0, USD 2, BHD 3). */
function exponentOf(currency: string): number {
  try {
    return new Intl.NumberFormat('en', { style: 'currency', currency }).resolvedOptions().maximumFractionDigits ?? 2;
  } catch {
    return 2;
  }
}

/**
 * Every currency, as radio buttons: a search field, then suggested (the
 * guess first), then all of them by name. Searching lists only the matches.
 */
function CurrencyPicker({
  chosen,
  suggested,
  onChoose,
}: {
  chosen: string;
  suggested: string[];
  onChoose: (code: string) => void;
}) {
  const [query, setQuery] = useState('');
  const all = currencyOptions(chosen);
  const q = query.trim().toLowerCase();
  const found = q ? all.filter((c) => c.label.toLowerCase().includes(q) || currencySymbol({ currency: c.code }).toLowerCase() === q) : null;
  const top = [...new Set(suggested)].slice(0, 6);
  const list = (codes: { code: string; label: string }[], name: string) => (
    <fieldset className="welcome-choices" aria-label={name}>
      {codes.map((c) => (
        <label key={c.code}>
          <input
            type="radio"
            name="currency"
            checked={c.code === chosen}
            onChange={() => onChoose(c.code)}
            // Choosing the one already chosen changes nothing, but closes the list all the same.
            onClick={() => c.code === chosen && onChoose(c.code)}
          />
          <span className="grow">
            {currencyName(c.code)}
            <span className="muted small">
              {c.code}
              {currencySymbol({ currency: c.code }) !== c.code && ` · ${currencySymbol({ currency: c.code })}`}
            </span>
          </span>
        </label>
      ))}
    </fieldset>
  );
  return (
    <div className="welcome-picker">
      <input
        type="search"
        value={query}
        onChange={(e) => setQuery(e.target.value)}
        placeholder={t('Find a currency')}
        aria-label={t('Find a currency')}
        data-autofocus
        autoFocus
      />
      {found ? (
        found.length ? (
          list(found, t('Currencies found'))
        ) : (
          <p className="muted small">{tx('No currency matches “{q}”.', { q: query.trim() })}</p>
        )
      ) : (
        <>
          <h3 className="section-label">{t('Suggested')}</h3>
          {list(
            top.map((code) => all.find((c) => c.code === code)!).filter(Boolean),
            t('Suggested'),
          )}
          <h3 className="section-label">{t('All currencies')}</h3>
          {list(all, t('All currencies'))}
        </>
      )}
    </div>
  );
}

const setupDoneKey = 'wallet:setup-dismissed';

/**
 * The first things a new user does, ticked off as they go: their real
 * accounts, payment notifications and a budget. Hidden once done or dismissed.
 */
export function SetUp({ hasRecords, hasBudget }: { hasRecords: boolean; hasBudget: boolean }) {
  const w = useWallet();
  const [hidden, setHidden] = useState(() => localStorage.getItem(setupDoneKey) === '1');
  // Done once the phone has sent a payment app's notification.
  const [notified, setNotified] = useState<boolean | null>(null);
  const [addingAccount, setAddingAccount] = useState(false);

  useEffect(() => {
    if (!hidden) api.notifications().then((r) => setNotified(r.notifications.length > 0), () => setNotified(false));
  }, [hidden]);

  const steps = [
    {
      done: w.accounts.length > 1,
      title: t('Add your accounts'),
      action: (
        <button type="button" className="link" onClick={() => setAddingAccount(true)}>
          {t('Add account')}
        </button>
      ),
    },
    {
      done: !!notified,
      title: t('Turn on payment notifications'),
      action: <a href={href('settings', { section: 'notifications' })}>{t('Set up')}</a>,
    },
    {
      done: hasBudget,
      title: t('Set a monthly budget'),
      action: <a href={href('budgets')}>{t('Add budget')}</a>,
    },
  ];
  const left = steps.filter((s) => !s.done).length;
  if (hidden || notified === null || left === 0) return null;

  return (
    <section className="setup" aria-label={t('Get set up')}>
      <div className="section-head">
        <h2>{t('Get set up')}</h2>
        <span className="muted small">{t('{done} of {total}', { done: steps.length - left, total: steps.length })}</span>
        <button
          type="button"
          className="link"
          onClick={() => {
            localStorage.setItem(setupDoneKey, '1');
            setHidden(true);
          }}
        >
          {t('Hide')}
        </button>
      </div>
      <ol className="setup-steps card">
        {steps.map((s) => (
          <li key={s.title} className={s.done ? 'done' : ''}>
            <span className="setup-mark" aria-hidden="true">
              {s.done && <Icon d={icons.check} className="inline-icon" />}
            </span>
            <span className="grow">
              <strong>{s.title}</strong>
              {s.done && <span className="sr-only"> {t('(done)')}</span>}
            </span>
            {!s.done && s.action}
          </li>
        ))}
      </ol>
      {!hasRecords && (
        <p className="muted small">
          {tx('Amounts are in {currency}. {change} before your first record. Coming from BudgetBakers? {import}.', {
            currency: w.settings.currency,
            change: <a href={href('settings', { section: 'general' })}>{t('Change currency')}</a>,
            import: <a href={href('settings', { section: 'import' })}>{t('Import your history')}</a>,
          })}
        </p>
      )}
      {addingAccount && <AccountForm onClose={() => setAddingAccount(false)} />}
    </section>
  );
}

