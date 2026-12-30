// What an investment account holds: adding a fund, and changing one. A fund
// whose price is known is worth its units at that price; any other is worth
// what the user says.
import { useEffect, useState, type FormEvent, type ReactNode } from 'react';
import { api, errorMessage, type Fund } from '../api';
import { t } from '../i18n';
import { amountInput, currencySymbol, grouped, parseAmount } from '../money';
import { useToast } from '../toast';
import { useWallet } from '../wallet';
import { AmountField } from './Amount';
import { Dialog } from './Dialog';

/** Units as the user would type them: 2251 → "2,251". */
export const unitsInput = (units: number): string => grouped(String(units));

/** Reads what the user typed as units; null if it isn't a whole number. */
export function parseUnits(text: string): number | null {
  return parseAmount(text.replace(/口\s*$/, ''), 0);
}

/** `exp`: it's an amount, with that many decimals. */
function Row({ label, value, onChange, exp, required }: { label: string; value: string; onChange: (v: string) => void; exp?: number; required?: boolean }) {
  const rest = { maxLength: 100, required, placeholder: required ? undefined : t('Optional') };
  return (
    <label className="detail">
      <span>{label}</span>
      {exp === undefined ? (
        <input {...rest} value={value} autoComplete="off" onChange={(e) => onChange(e.target.value)} />
      ) : (
        <AmountField {...rest} exp={exp} value={value} onType={onChange} />
      )}
    </label>
  );
}

function Actions({ error, busy, children }: { error: string; busy: boolean; children?: ReactNode }) {
  return (
    <>
      {error && (
        <p role="alert" className="error">
          {error}
        </p>
      )}
      <div className="row end dialog-actions">
        {children}
        <span className="grow" />
        <button type="submit" disabled={busy}>
          {t('Save')}
        </button>
      </div>
    </>
  );
}

/** A fund added to an investment account: found by name, or named by hand. */
export function AddFund({ accountId, onClose, onAdded }: { accountId: number; onClose: () => void; onAdded: (f: Fund) => void }) {
  const w = useWallet();
  const exp = w.settings.currency_exponent;
  const [query, setQuery] = useState('');
  const [found, setFound] = useState<Pick<Fund, 'code' | 'name'>[]>([]);
  const [picked, setPicked] = useState<Pick<Fund, 'code' | 'name'> | null>(null);
  const [units, setUnits] = useState('');
  const [worth, setWorth] = useState('');
  const [paid, setPaid] = useState('');
  const [error, setError] = useState('');
  const [busy, setBusy] = useState(false);
  const typed = query.trim();

  useEffect(() => {
    if (!typed) {
      setFound([]);
      return;
    }
    let current = true;
    const wait = setTimeout(() => {
      api.searchFunds(typed).then(
        (list) => current && setFound(list),
        () => {},
      );
    }, 150);
    return () => {
      current = false;
      clearTimeout(wait);
    };
  }, [typed]);

  async function save(e: FormEvent) {
    e.preventDefault();
    if (!picked) return;
    const cost = paid.trim() ? parseAmount(paid, exp) : 0;
    const value = worth.trim() ? parseAmount(worth, exp) : undefined;
    const held = units.trim() ? parseUnits(units) : 0;
    if (cost === null || value === null) return setError(exp === 0 ? t('Enter an amount, like 1200.') : t('Enter an amount, like 12.50.'));
    if (held === null) return setError(t('Enter units as a whole number.'));
    // One without the other would read as all gain, or all loss.
    if (picked.code && held > 0 && !cost) return setError(t('Enter what you paid for them.'));
    if (picked.code && cost > 0 && !held) return setError(t('Enter how many units you hold.'));
    setBusy(true);
    try {
      const f = await api.createFund(accountId, { name: picked.name, code: picked.code, opening_units: held, opening_cost: cost, value });
      await w.refresh();
      onAdded(f);
      onClose();
    } catch (err) {
      setError(errorMessage(err));
      setBusy(false);
    }
  }

  return (
    <Dialog title={t('Add fund')} onClose={onClose}>
      {!picked ? (
        <div className="details fund-search">
          <label className="detail">
            <span>{t('Name')}</span>
            <input data-autofocus value={query} maxLength={100} autoComplete="off" onChange={(e) => setQuery(e.target.value)} />
          </label>
          <ul aria-label={t('Funds')}>
            {found.map((f) => (
              <li key={f.code}>
                <button type="button" onClick={() => setPicked(f)}>
                  {f.name}
                </button>
              </li>
            ))}
            {typed && (
              <li>
                <button type="button" onClick={() => setPicked({ code: '', name: typed })}>
                  {t('Use “{name}”', { name: typed })}
                </button>
              </li>
            )}
          </ul>
        </div>
      ) : (
        <form className="stack" onSubmit={save}>
          <div className="details">
            <div className="detail">
              <span>{t('Name')}</span>
              <span className="detail-text">{picked.name}</span>
            </div>
            {picked.code ? (
              <Row label={t('Units held')} value={units} onChange={setUnits} exp={0} />
            ) : (
              <Row label={t('Worth now')} value={worth} onChange={setWorth} exp={exp} />
            )}
            <Row label={t('Put in')} value={paid} onChange={setPaid} exp={exp} />
          </div>
          <Actions error={error} busy={busy} />
        </form>
      )}
    </Dialog>
  );
}

/**
 * A fund held. What's held and what was paid are shown as they stand, and
 * changing them moves what the records started from.
 */
export function EditFund({ fund, onClose, onSaved }: { fund: Fund; onClose: () => void; onSaved: () => void }) {
  const w = useWallet();
  const toast = useToast();
  const exp = w.settings.currency_exponent;
  const priced = fund.code !== '';
  const shown = {
    worth: grouped(amountInput(fund.value, exp)),
    units: unitsInput(fund.units ?? 0),
    // Sold for more than it cost: nothing left of what was paid.
    paid: fund.put_in > 0 ? grouped(amountInput(fund.put_in, exp)) : '',
  };
  const [name, setName] = useState(fund.name);
  const [worth, setWorth] = useState(shown.worth);
  const [units, setUnits] = useState(shown.units);
  const [paid, setPaid] = useState(shown.paid);
  const [error, setError] = useState('');
  const [busy, setBusy] = useState(false);

  async function act(what: () => Promise<unknown>, done: string) {
    setBusy(true);
    setError('');
    try {
      await what();
      await w.refresh();
      toast(done);
      onSaved();
      onClose();
    } catch (err) {
      setError(errorMessage(err));
      setBusy(false);
    }
  }

  function save(e: FormEvent) {
    e.preventDefault();
    const value = parseAmount(worth, exp);
    const cost = paid.trim() ? parseAmount(paid, exp) : 0;
    const held = parseUnits(units || '0');
    if (cost === null || (!priced && value === null)) return setError(exp === 0 ? t('Enter an amount, like 1200.') : t('Enter an amount, like 12.50.'));
    if (held === null) return setError(t('Enter units as a whole number.'));
    void act(async () => {
      await api.updateFund(fund.id, {
        name: name.trim(),
        code: fund.code,
        opening_units: fund.opening_units + (priced && units !== shown.units ? held - (fund.units ?? 0) : 0),
        opening_cost: fund.opening_cost + (paid !== shown.paid ? cost - fund.put_in : 0),
      });
      if (!priced && worth !== shown.worth) await api.setFundValue(fund.id, value!);
    }, t('Saved'));
  }

  function remove() {
    if (confirm(t('Delete {name}?', { name: fund.name }))) void act(() => api.deleteFund(fund.id), t('Deleted'));
  }

  return (
    <Dialog title={fund.name} onClose={onClose}>
      <form className="stack" onSubmit={save}>
        {!priced && (
          <label className="amount-field labelled">
            <span className="amount-label">{t('Worth now')}</span>
            <span className="currency" aria-hidden="true">
              {currencySymbol(w.settings)}
            </span>
            <AmountField
              exp={exp}
              size={Math.max(worth.length, 1)}
              required
              data-autofocus
              value={worth}
              onType={setWorth}
            />
          </label>
        )}
        <div className="details">
          <Row label={t('Name')} value={name} onChange={setName} required />
          {priced && <Row label={t('Units held')} value={units} onChange={setUnits} exp={0} />}
          <Row label={t('Put in')} value={paid} onChange={setPaid} exp={exp} />
        </div>
        <Actions error={error} busy={busy}>
          <button type="button" className="link danger" disabled={busy} onClick={remove}>
            {t('Delete')}
          </button>
        </Actions>
      </form>
    </Dialog>
  );
}
