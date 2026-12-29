// Money and date helpers. Amounts are integers in minor units.
import type { Settings } from './api';
import { t } from './i18n';
import { locale } from './language';

/**
 * Japanese writes the yen sign full-width (￥); the app's font
 * draws the plain ¥, so that one is used everywhere.
 */
const plainYen = (s: string) => s.replace(/￥/g, '¥');

/** A true minus sign (−), the width of a plus, not a hyphen (-). */
const trueMinus = (s: string) => s.replace(/-/g, '\u2212');

/** Formats minor units as money, e.g. 4994 JPY → "¥4,994". */
export function formatMoney(amount: number, s: Pick<Settings, 'currency' | 'currency_exponent'>, signed = false): string {
  return moneyParts(amount, s, signed).map((p) => p.value).join('');
}

/**
 * The parts of formatMoney's text, so a large figure can set the currency
 * sign apart from the digits: [{type: 'minusSign', value: '−'}, {type: 'currency', value: '¥'}, …].
 */
export function moneyParts(
  amount: number,
  s: Pick<Settings, 'currency' | 'currency_exponent'>,
  signed = false,
): Intl.NumberFormatPart[] {
  return new Intl.NumberFormat(locale(), {
    style: 'currency',
    currency: s.currency,
    minimumFractionDigits: s.currency_exponent,
    maximumFractionDigits: s.currency_exponent,
    signDisplay: signed ? 'exceptZero' : 'auto',
  })
    .formatToParts(amount / 10 ** s.currency_exponent)
    .map((p) => ({ ...p, value: trueMinus(plainYen(p.value)) }));
}

/** Short form for axis ticks: ¥12K, or in Japanese ¥1.2万. */
export function formatCompact(amount: number, s: Pick<Settings, 'currency' | 'currency_exponent'>): string {
  return trueMinus(plainYen(new Intl.NumberFormat(locale(), {
    style: 'currency',
    currency: s.currency,
    notation: 'compact',
    maximumFractionDigits: 1,
  }).format(amount / 10 ** s.currency_exponent)));
}

/**
 * Parses what the user typed ("1,200", "12.50", full-width "１２００円") into
 * minor units, or null. In a currency with decimals, a comma before the last
 * one or two digits is the decimal mark, as much of the world types it
 * ("12,50", "1.234,5"); before three, it marks thousands ("1,250").
 */
export function parseAmount(text: string, exponent: number): number | null {
  let cleaned = text.normalize('NFKC').replace(/[\s¥$€£円]/g, '');
  if (exponent > 0 && /^(\d+|\d{1,3}(\.\d{3})+),\d{1,2}$/.test(cleaned)) cleaned = cleaned.replace(/\./g, '').replace(',', '.');
  cleaned = cleaned.replace(/,/g, '');
  if (!/^\d+(\.\d+)?$/.test(cleaned)) return null;
  const [whole, frac = ''] = cleaned.split('.');
  if (frac.length > exponent) return null;
  return Number(whole) * 10 ** exponent + Number(frac.padEnd(exponent, '0') || '0');
}

/** The amount as the user would type it back: 1250 (USD) → "12.50". */
export function amountInput(amount: number, exponent: number): string {
  return exponent === 0 ? String(amount) : (amount / 10 ** exponent).toFixed(exponent);
}

/** First moment of the month containing d, in local time. */
export function monthStart(d: Date): Date {
  return new Date(d.getFullYear(), d.getMonth(), 1);
}

export function addMonths(d: Date, n: number): Date {
  return new Date(d.getFullYear(), d.getMonth() + n, 1);
}

export function daysInMonth(d: Date): number {
  return new Date(d.getFullYear(), d.getMonth() + 1, 0).getDate();
}

export function formatMonth(d: Date): string {
  return d.toLocaleDateString(locale(), { year: 'numeric', month: 'long' });
}

/** A local date key, YYYY-MM-DD, for grouping by day. */
export function dayKey(d: Date): string {
  const p = (n: number) => String(n).padStart(2, '0');
  return `${d.getFullYear()}-${p(d.getMonth() + 1)}-${p(d.getDate())}`;
}

/** YYYY-MM-DD as local midnight. */
export function parseDay(day: string): Date {
  const [y, m, d] = day.split('-').map(Number);
  return new Date(y, m - 1, d);
}

/** "Dec", or in Japanese 12月. */
export function formatMonthShort(d: Date): string {
  return d.toLocaleDateString(locale(), { month: 'short' });
}

/** A day as a heading: Today, Yesterday, the last week's by name, then the date. */
export function dayName(d: Date): string {
  const today = new Date();
  const ago = Math.round((parseDay(dayKey(today)).getTime() - parseDay(dayKey(d)).getTime()) / 864e5);
  if (ago >= 0 && ago < 2) return formatDay(d);
  if (ago >= 0 && ago < 7) return d.toLocaleDateString(locale(), { weekday: 'long' });
  return d.toLocaleDateString(locale(), { month: 'long', day: 'numeric', year: d.getFullYear() === today.getFullYear() ? undefined : 'numeric' });
}

export function formatDay(d: Date): string {
  const today = dayKey(new Date());
  const yesterday = dayKey(new Date(Date.now() - 86_400_000));
  const key = dayKey(d);
  if (key === today) return t('Today');
  if (key === yesterday) return t('Yesterday');
  const year = d.getFullYear() === new Date().getFullYear() ? undefined : 'numeric';
  return d.toLocaleDateString(locale(), { weekday: 'short', year, month: 'short', day: 'numeric' });
}

export function formatTime(d: Date): string {
  return d.toLocaleTimeString(locale(), { hour: '2-digit', minute: '2-digit' });
}

/** Value for <input type="datetime-local">, in local time. */
export function toLocalInput(d: Date): string {
  const p = (n: number) => String(n).padStart(2, '0');
  return `${dayKey(d)}T${p(d.getHours())}:${p(d.getMinutes())}`;
}

/** The currency's sign as the user's locale writes it: "¥", "$", "€". */
export function currencySymbol(s: Pick<Settings, 'currency'>): string {
  return plainYen(
    new Intl.NumberFormat(locale(), { style: 'currency', currency: s.currency })
      .formatToParts(0)
      .find((p) => p.type === 'currency')?.value ?? s.currency,
  );
}

/**
 * The currencies a wallet can be in: the ISO 4217 currencies in use, as the
 * server lists them (internal/wallet/currencies.go; the Android app's
 * Currencies.kt keeps the same).
 */
export const currencyCodes = (
  'AED AFN ALL AMD AOA ARS AUD AWG AZN BAM BBD BDT BHD BIF BMD BND BOB BRL BSD BTN BWP BYN BZD CAD CDF CHF CLP CNY ' +
  'COP CRC CUP CVE CZK DJF DKK DOP DZD EGP ERN ETB EUR FJD FKP GBP GEL GHS GIP GMD GNF GTQ GYD HKD HNL HTG HUF IDR ' +
  'ILS INR IQD IRR ISK JMD JOD JPY KES KGS KHR KMF KPW KRW KWD KYD KZT LAK LBP LKR LRD LSL LYD MAD MDL MGA MKD MMK ' +
  'MNT MOP MRU MUR MVR MWK MXN MYR MZN NAD NGN NIO NOK NPR NZD OMR PAB PEN PGK PHP PKR PLN PYG QAR RON RSD RUB RWF ' +
  'SAR SBD SCR SDG SEK SGD SHP SLE SOS SRD SSP STN SYP SZL THB TJS TMT TND TOP TRY TTD TWD TZS UAH UGX USD UYU UZS ' +
  'VES VND VUV WST XAF XCD XCG XOF XPF YER ZAR ZMW ZWG'
).split(' ');

/** A currency's name in the app's language ("Philippine Peso"), else its code. */
export function currencyName(code: string): string {
  try {
    return new Intl.DisplayNames([locale()], { type: 'currency' }).of(code) ?? code;
  } catch {
    return code;
  }
}

/** The choices for a currency select, by name, with [current] in them even if it isn't listed. */
export function currencyOptions(current: string): { code: string; label: string }[] {
  const codes = currencyCodes.includes(current) ? currencyCodes : [current, ...currencyCodes];
  return codes
    .map((code) => ({ code, label: `${currencyName(code)} (${code})` }))
    .sort((a, b) => a.label.localeCompare(b.label, locale()));
}

/** "12000.5" → "12,000.5": thousands marked, as an amount is tapped in or shown to edit (parseAmount drops the commas). */
export function grouped(plain: string): string {
  const [whole, frac] = plain.split('.');
  const w = whole.replace(/\B(?=(\d{3})+(?!\d))/g, ',');
  return frac === undefined ? w : `${w}.${frac}`;
}
