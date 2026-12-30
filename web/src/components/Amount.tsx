// Typing an amount: the figure large in the middle, and on a phone the app's
// own number pad under it, so the keyboard never covers what it's about.
import { useRef, useState, type ComponentProps, type FormEvent } from 'react';
import type { Settings } from '../api';
import { t } from '../i18n';
import { useSlide } from '../motion';
import { amountInput, currencySymbol, grouped, parseAmount } from '../money';
import { Dialog } from './Dialog';
import { Icon, icons } from './Icon';

type Money = Pick<Settings, 'currency' | 'currency_exponent'>;

/** Phones and tablets get the number pad; a mouse and keyboard type as usual. */
export const touch = typeof matchMedia === 'function' && matchMedia('(pointer: coarse)').matches;

/** An amount as it's typed: "1,200", or nothing for zero. */
export const typedAmount = (amount: number, exp: number) => (amount > 0 ? grouped(amountInput(amount, exp)) : '');

/** What's typed after a key on the pad: a digit, '000', the decimal point, or 'back'. */
export function press(typed: string, key: string, exp: number): string {
  const plain = typed.replace(/,/g, '');
  if (key === 'back') return grouped(plain.slice(0, -1));
  if (key === '.') return exp === 0 || plain.includes('.') ? typed : (plain || '0') + '.';
  const [, frac] = plain.split('.');
  if (frac !== undefined && frac.length + key.length > exp) return typed;
  if (plain.replace('.', '').length + key.length > 12) return typed;
  // No leading zeros: 0 and 000 on nothing leave it as it is.
  if (plain === '0' || plain === '') return /^0+$/.test(key) ? '0' : key;
  return grouped(plain + key);
}

/**
 * What a field for an amount holds after a change. Commas come in as it's
 * typed, but not while a digit in the middle is changed (the caret would
 * jump), nor over a comma typed by hand, which can be the decimal mark
 * ("12,50"; parseAmount tells them apart).
 */
function typedIn({ value, selectionStart }: HTMLInputElement, before: string): string {
  const commas = (text: string) => text.split(',').length;
  if (selectionStart !== value.length || !/^-?[\d,]+(\.\d*)?$/.test(value)) return value;
  if (commas(value) > commas(before) || /,\d{0,2}$/.test(before)) return value;
  return grouped(value.replace(/,/g, ''));
}

/** Once the field is left: the amount that was read, written as amounts are. */
function tidied(typed: string, exp: number): string {
  const sign = typed.startsWith('-') ? '-' : '';
  const amount = parseAmount(typed.slice(sign.length).replace(/\.$/, ''), exp);
  return amount === null ? typed : sign + grouped(amountInput(amount, exp));
}

/** The box an amount is typed in, wherever one is. */
export function AmountField({ value, onType, exp, ...rest }: { value: string; onType: (typed: string) => void; exp: number } & Omit<ComponentProps<'input'>, 'value' | 'onChange' | 'onBlur'>) {
  return (
    <input
      inputMode={exp === 0 ? 'numeric' : 'decimal'}
      autoComplete="off"
      {...rest}
      value={value}
      onChange={(e) => onType(typedIn(e.target, value))}
      onBlur={() => onType(tidied(value, exp))}
    />
  );
}

export function AmountInput({ typed, onType, settings, label }: { typed: string; onType: (typed: string) => void; settings: Money; label?: string }) {
  const figure = useRef<HTMLLabelElement>(null);
  useSlide(figure, typed, touch);
  return (
    <label ref={figure} className={typed ? 'amount-input' : 'amount-input untyped'}>
      <span className="sr-only">{label ?? t('Amount ({currency})', { currency: settings.currency })}</span>
      <span aria-hidden="true">{currencySymbol(settings)}</span>
      <AmountField
        {...(touch && { inputMode: 'none' })}
        exp={settings.currency_exponent}
        placeholder="0"
        // Grows with the number, so the currency sign stays beside it.
        size={Math.max(typed.length, 1)}
        data-autofocus
        value={typed}
        onType={onType}
      />
    </label>
  );
}

/** The number pad, on a touch screen. */
export function NumberPad({ typed, onType, exp }: { typed: string; onType: (typed: string) => void; exp: number }) {
  if (!touch) return null;
  return (
    <div className="number-pad" role="group" aria-label={t('Number pad')}>
      {/* Yen amounts are mostly round thousands; other currencies need cents. */}
      {['1', '2', '3', '4', '5', '6', '7', '8', '9', exp > 0 ? '.' : '000', '0', 'back'].map((k) => (
        <button
          key={k}
          type="button"
          className={k === 'back' ? 'key fn' : 'key'}
          // Keep the amount focused, so its caret stays where the digits go.
          onPointerDown={(e) => e.preventDefault()}
          onClick={() => onType(press(typed, k, exp))}
          aria-label={k === 'back' ? t('Delete last digit') : undefined}
        >
          {k === 'back' ? <Icon d={icons.backspace} className="glyph" /> : k}
        </button>
      ))}
    </div>
  );
}

/** One amount to give, in a sheet: what an account holds, a goal's part of the pay. */
export function AmountSheet({
  title,
  amount,
  settings,
  max,
  onDone,
  onClose,
}: {
  title: string;
  amount: number | null;
  settings: Money;
  /** The most it can be. */
  max?: number;
  /** Null: left empty. */
  onDone: (amount: number | null) => void;
  onClose: () => void;
}) {
  const exp = settings.currency_exponent;
  const [typed, setTyped] = useState(() => (amount === 0 ? '0' : typedAmount(amount ?? 0, exp)));
  const [error, setError] = useState(false);
  function done(e: FormEvent) {
    e.preventDefault();
    const value = parseAmount(typed, exp);
    if (value === null && typed.trim()) return setError(true);
    onDone(value === null ? null : Math.min(value, max ?? value));
    onClose();
  }
  return (
    <Dialog title={title} className="amount-sheet" onClose={onClose}>
      <form onSubmit={done}>
        <AmountInput typed={typed} onType={setTyped} settings={settings} label={title} />
        {error && (
          <p role="alert" className="error">
            {t('Enter the amount as a number.')}
          </p>
        )}
        <button type="submit" className="cta">
          {t('Done')}
        </button>
        <NumberPad typed={typed} onType={setTyped} exp={exp} />
      </form>
    </Dialog>
  );
}
