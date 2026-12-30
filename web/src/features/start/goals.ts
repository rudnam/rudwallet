// What people save for first, and what it tends to cost.
import type { Key } from '../../i18n';

export interface GoalKind {
  key: string;
  label: Key;
  icon: string;
  /** Over the plan: "Your car in July 2027". */
  title: Key;
  /** Round amounts to start from, in dollars. */
  amounts: number[];
  /** About how long people take over it, in months: the plan starts there. */
  months: number;
  /** Reached, the money is spent (a car), not kept (a rainy day). */
  spends: boolean;
}

export const goalKinds: GoalKind[] = [
  { key: 'car', label: 'Car', icon: 'car', title: 'Your car in {when}', amounts: [5000, 10_000, 20_000], months: 12, spends: true },
  { key: 'trip', label: 'Trip', icon: 'travel', title: 'Your trip in {when}', amounts: [500, 1000, 3000], months: 8, spends: true },
  { key: 'home', label: 'New home', icon: 'home', title: 'Your home in {when}', amounts: [30_000, 50_000, 100_000], months: 60, spends: true },
  { key: 'emergencies', label: 'Emergencies', icon: 'umbrella', title: 'Your safety net in {when}', amounts: [1000, 3000, 5000], months: 12, spends: false },
  { key: 'retirement', label: 'Retirement', icon: 'growth', title: 'Your retirement in {when}', amounts: [100_000, 200_000, 500_000], months: 240, spends: false },
];

/** Anything else, with a name of the user's own. */
export const otherGoal: GoalKind = { key: 'other', label: 'Something else', icon: 'pencil', title: '{name} in {when}', amounts: [500, 1000, 5000], months: 12, spends: true };

/** About how many of a currency make a dollar, in round figures; ones not here are near enough. */
const perDollar: Record<string, number> = {
  JPY: 100, KRW: 1000, IDR: 10_000, VND: 20_000, PHP: 50, INR: 100, THB: 20, TWD: 20, CNY: 5, HKD: 5, MXN: 20, BRL: 5, ZAR: 20,
  TRY: 50, RUB: 100, HUF: 500, CZK: 20, SEK: 10, NOK: 10, DKK: 5, PLN: 5, CLP: 1000, COP: 5000, ARS: 1000, EGP: 50, PKR: 200, BDT: 100,
  LKR: 200, NGN: 1000, KES: 100, UAH: 50, KZT: 500, ISK: 100, MYR: 5, AED: 5, SAR: 5, ILS: 5,
};

/** Those amounts in a currency's smallest unit. */
export const amountsIn = (kind: GoalKind, currency: string, exponent: number) => kind.amounts.map((a) => a * (perDollar[currency] ?? 1) * 10 ** exponent);
