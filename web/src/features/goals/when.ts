// When a goal is reached, in words, and how that moves with what's saved.
import type { Goal, PlanSettings } from '../../api';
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
