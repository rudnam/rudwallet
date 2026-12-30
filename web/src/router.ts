// A tiny hash router: #/records?category=3. Hash routes need no server
// support and survive reloads.
import { useSyncExternalStore } from 'react';
import { flushSync } from 'react-dom';
import { ease, still } from './motion';

export interface Route {
  page: string;
  params: URLSearchParams;
}

function parse(): Route {
  const [path, qs = ''] = location.hash.replace(/^#\/?/, '').split('?');
  const params = new URLSearchParams(qs);
  // Budgets are part of Insights; links to the page they had open them there.
  if (path === 'budgets') return { page: 'stats', params: new URLSearchParams([...params, ['budgets', '1']]) };
  return { page: path || 'home', params };
}

// Moving between pages: the new page is drawn at once and slides in briefly (well
// under a fifth of a second), with only transform and opacity animating, so it runs
// on the GPU. The old page is gone at once: nothing is captured and nothing
// crossfades. Tabs slide in from the side of the tab chosen, a page opened from one
// comes in from the right and its tab from the left on the way back. An
// account's card and balance, and a goal's icon, travel between the row tapped
// and the page. With reduced motion, the page just changes.
const tabs = ['home', 'records', 'stats', 'goals', 'settings'];
/** Pages opened from a tab, and the tab they belong to. */
export const opened: Record<string, string> = {
  card: 'home',
  account: 'home',
  review: 'records',
  duplicates: 'records',
  recurring: 'stats',
  upcoming: 'home',
  goal: 'goals',
};

type Move = 'next' | 'prev' | 'forward' | 'back' | 'fade';

function place(r: Route) {
  return {
    tab: tabs.indexOf(opened[r.page] ?? r.page),
    deep: r.page in opened || (r.page === 'settings' && r.params.has('section')),
  };
}

/** How a change of route moves, or null when it stays on the same page (a new month, a filter). */
function move(from: Route, to: Route): Move | null {
  if (from.page === to.page && from.params.get('section') === to.params.get('section')) return null;
  const a = place(from);
  const b = place(to);
  if (a.tab < 0 || b.tab < 0) return 'fade';
  if (a.tab !== b.tab) return b.tab > a.tab ? 'next' : 'prev';
  if (b.deep && !a.deep) return 'forward';
  if (a.deep && !b.deep) return 'back';
  return 'fade';
}

const entrances: Record<Move, [Keyframe[], number]> = {
  next: [[{ opacity: 0.2, transform: 'translateX(14px)' }, { opacity: 1, transform: 'none' }], 160],
  prev: [[{ opacity: 0.2, transform: 'translateX(-14px)' }, { opacity: 1, transform: 'none' }], 160],
  forward: [[{ opacity: 0.2, transform: 'translateX(28px)' }, { opacity: 1, transform: 'none' }], 190],
  back: [[{ opacity: 0.2, transform: 'translateX(-20px)' }, { opacity: 1, transform: 'none' }], 170],
  fade: [[{ opacity: 0.2, transform: 'translateY(6px)' }, { opacity: 1, transform: 'none' }], 150],
};

/**
 * What travels between a row and the page it opens: [data-move="account-3"]
 * and its [data-move="account-3-amount"] are the same thing in both places.
 */
const travellers = '[data-move]';
const travelMs = 340;

function travelling(root: ParentNode, key: string): HTMLElement[] {
  return [...root.querySelectorAll<HTMLElement>(travellers)].filter((el) => el.dataset.move === key || el.dataset.move!.startsWith(`${key}-`));
}

/** Where they are now, before the page changes; nothing if they're off screen. */
function places(root: ParentNode, key: string): Map<string, DOMRect> {
  const out = new Map<string, DOMRect>();
  for (const el of travelling(root, key)) {
    const r = el.getBoundingClientRect();
    if (r.width && r.bottom > 0 && r.top < innerHeight) out.set(el.dataset.move!, r);
  }
  return out;
}

/** Each goes from where it was to where it is, everything round them comes in. */
function travel(main: HTMLElement, key: string, from: Map<string, DOMRect>): boolean {
  const els = travelling(main, key).filter((el) => from.has(el.dataset.move!));
  if (els.length === 0) return false;
  // Measured before anything moves.
  const to = els.map((el) => el.getBoundingClientRect());
  if (to.some((r) => !r.width || r.top > innerHeight)) return false;
  main.animate([{ opacity: 0.2 }, { opacity: 1 }], { duration: 200, easing: ease });
  els.forEach((el, i) => {
    const a = from.get(el.dataset.move!)!;
    const b = to[i];
    // An amount lines up on its right in a row and on its left on the page: scaled by its height, from the corner.
    el.animate(
      [
        { transformOrigin: 'top left', transform: `translate(${a.left - b.left}px, ${a.top - b.top}px) scale(${a.height / b.height})` },
        { transformOrigin: 'top left', transform: 'none' },
      ],
      { duration: travelMs, easing: ease },
    );
  });
  return true;
}

/** The thing a page is about, as data-move names it. */
function subject(r: Route): string | null {
  return r.page === 'account' || r.page === 'goal' ? `${r.page}-${r.params.get('id')}` : null;
}

let current = parse();
const listeners = new Set<() => void>();

function onHashChange() {
  const next = parse();
  const how = move(current, next);
  // What the row and the page share, measured before this page goes.
  const key = how === 'forward' ? subject(next) : how === 'back' ? subject(current) : null;
  const before = document.querySelector('main.page');
  const from = key && before ? places(before, key) : null;
  current = next;
  // Drawn now, so the new page is on screen in this same frame and can be animated.
  flushSync(() => listeners.forEach((l) => l()));
  if (how) window.scrollTo(0, 0);
  const html = document.documentElement;
  // Not the page's frame: the new-record button in it stays put (App.tsx).
  const main = document.querySelector<HTMLElement>('main.page .page-content');
  if (!how || !main || next.page === 'add' || still()) return;
  // The last move, for the tests.
  if (key && from && travel(main, key, from)) {
    html.dataset.nav = how === 'forward' ? 'open' : 'close';
    return;
  }
  html.dataset.nav = how;
  const [frames, duration] = entrances[how];
  main.animate(frames, { duration, easing: ease });
}
window.addEventListener('hashchange', onHashChange);

function subscribe(listener: () => void) {
  listeners.add(listener);
  return () => listeners.delete(listener);
}

export function useRoute(): Route {
  return useSyncExternalStore(subscribe, () => current);
}

export function href(page: string, params?: Record<string, string | number>): string {
  const qs = params ? new URLSearchParams(Object.entries(params).map(([k, v]) => [k, String(v)])).toString() : '';
  return `#/${page}${qs ? `?${qs}` : ''}`;
}

export function navigate(page: string, params?: Record<string, string | number>) {
  location.hash = href(page, params);
}

/** navigate, replacing the current history entry, e.g. to drop a used link's token. */
export function replaceRoute(page: string, params?: Record<string, string | number>) {
  history.replaceState(null, '', href(page, params));
  window.dispatchEvent(new HashChangeEvent('hashchange'));
}
