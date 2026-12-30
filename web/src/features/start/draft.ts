// What someone answers before they have an account. It's kept on the device
// while they sign up (Google's sign-in leaves the page and comes back), and
// sent once they're in.
import { api, ApiError, type StartInput } from '../../api';

const key = 'wallet:start';
const lasts = 24 * 3600_000;

/** What was answered, ready to send. A day later it's most likely someone else's. */
export const finished = {
  set: (s: StartInput) => localStorage.setItem(key, JSON.stringify({ at: Date.now(), start: s })),
  get(): StartInput | null {
    try {
      const kept = JSON.parse(localStorage.getItem(key) ?? 'null') as { at: number; start: StartInput } | null;
      return kept && Date.now() - kept.at < lasts ? kept.start : null;
    } catch {
      return null;
    }
  },
  clear: () => localStorage.removeItem(key),
};

/** Sets the wallet up from what was answered, if anything was. Kept for the next time when there's no connection. */
export async function sendFinished(): Promise<void> {
  const start = finished.get();
  if (!start) return finished.clear();
  try {
    await api.start(start);
  } catch (err) {
    if (!(err instanceof ApiError)) return;
  }
  finished.clear();
}
