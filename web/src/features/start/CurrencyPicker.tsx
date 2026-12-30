// Choosing a currency, from every one there is.
import { useState } from 'react';
import { t, tx } from '../../i18n';
import { currencyName, currencyOptions, currencySymbol } from '../../money';

/** The most used worldwide, suggested after the guess (Currencies.common in the Android app). */
export const commonCurrencies = ['USD', 'EUR', 'GBP', 'JPY', 'CNY', 'INR', 'CAD', 'AUD'];

/** A currency's digits after the point, as the browser knows it (JPY 0, USD 2, BHD 3). */
export function exponentOf(currency: string): number {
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
export function CurrencyPicker({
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
            <span className="muted small">{c.code}</span>
          </span>
          {currencySymbol({ currency: c.code }) !== c.code && <span className="muted">{currencySymbol({ currency: c.code })}</span>}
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
