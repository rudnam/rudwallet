// When a goal is reached, in words, and how that moves with what's saved.
import type { Goal, Plan, PlanSettings } from '../../api';
import { t } from '../../i18n';
import { locale } from '../../language';
import { addMonths, dayKey, monthStart, parseDay } from '../../money';

/** Later than this, it isn't counted as reached (the server stops there too). */
const maxMonths = 80 * 12;

/** The user's age in a month's year, once they've said when they were born. */
export function ageIn(month: string, settings: PlanSettings): number | null {
  return settings.birth_year ? Number(month.slice(0, 4)) - settings.birth_year : null;
}

/** "Aug 2027", and for years away just the year, with the user's age then. */
export function whenReady(month: string, settings: PlanSettings): string {
  const date = parseDay(`${month}-01`);
  if (date < addMonths(monthStart(new Date()), 36)) return date.toLocaleDateString(locale(), { year: 'numeric', month: 'short' });
  const year = date.toLocaleDateString(locale(), { year: 'numeric' });
  const age = ageIn(month, settings);
  return age === null ? year : t('{year}, age {age}', { year, age });
}

/** The month a goal is ready putting this much towards it each month; null if it never is. */
export function readyAt(g: Pick<Goal, 'amount' | 'saved'> & { next_add?: string | null }, monthly: number): string | null {
  const now = monthStart(new Date());
  const left = g.amount - g.saved;
  if (left <= 0) return dayKey(now).slice(0, 7);
  if (monthly <= 0) return null;
  // This month's share is still to come, or the first is next month's.
  const soon = g.next_add?.slice(0, 7) === dayKey(now).slice(0, 7) ? 1 : 0;
  const months = Math.ceil(left / monthly) - soon;
  return months > maxMonths ? null : dayKey(addMonths(now, months)).slice(0, 7);
}

/**
 * The years ahead putting this much aside each month, growing this much a year
 * (hundredths of a percent): when each goal that goes by net worth is reached,
 * null if never, and what there is in ten years. The server's own reckoning
 * (internal/goals/plan.go, ahead), done here so it follows the slider.
 */
export function aheadWith({ goals, past }: Pick<Plan, 'goals' | 'past'>, monthly: number, growth: number): { ready: Map<number, string | null>; inTenYears: number } {
  const now = monthStart(new Date());
  const rate = (1 + growth / 10_000) ** (1 / 12);
  const open = goals.filter((g) => !g.done_at && g.saved < g.amount);
  const worth = new Map(open.filter((g) => g.follows === 'worth').map((g) => [g.id, -1]));
  const spent = new Map<number, number>(); // by how many months from now
  for (const g of open) {
    if (!g.spends || worth.has(g.id) || !g.ready) continue;
    const at = parseDay(`${g.ready}-01`);
    const n = (at.getFullYear() - now.getFullYear()) * 12 + at.getMonth() - now.getMonth();
    spent.set(n, (spent.get(n) ?? 0) + g.amount);
  }
  let value = past[past.length - 1]?.value ?? 0;
  let inTenYears = value;
  for (let n = 0; n <= 60 * 12; n++) {
    if (n > 0) value = Math.min((value > 0 ? value * rate : value) + monthly, 1e15);
    if (n === 120) inTenYears = Math.round(value);
    for (const g of open) if (worth.get(g.id) === -1 && value >= g.amount) worth.set(g.id, n);
    value -= spent.get(n) ?? 0;
  }
  return { ready: new Map([...worth].map(([id, n]) => [id, n < 0 ? null : dayKey(addMonths(now, n)).slice(0, 7)])), inTenYears };
}
