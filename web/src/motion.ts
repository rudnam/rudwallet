// Movement the pages share. It says what just changed: an amount rolls from
// what it was, a budget fills from where it stood, a payment dealt with
// slides away. All of it is short, settles without a bounce, and is off for
// people who ask for less motion.
import { useEffect, useLayoutEffect, useRef, useState } from 'react';

/** Fast at first, then settling: the one curve everything uses (styles.css --ease). */
export const ease = 'cubic-bezier(0.2, 0.8, 0.2, 1)';

/** The person asked for less motion. */
export const still = () => matchMedia('(prefers-reduced-motion: reduce)').matches;

// Values as last seen on screen, by name. They outlive the page: leave Home,
// add a record, come back, and the total moves from what it was.
const seen = new Map<string, number>();

/** Another person's wallet starts afresh. */
export function forgetSeen() {
  seen.clear();
}

/**
 * Where a value is drawn on its way to `value`: first where it was last seen
 * (or `first`, the first time), then, a frame later, the value itself, for a
 * CSS transition to carry it there. `moving` is true until that's done.
 */
export function useMoving(name: string | undefined, value: number, first = 0, ms = 700): { at: number; moving: boolean } {
  const [at, setAt] = useState(() => (name === undefined || still() ? value : (seen.get(name) ?? first)));
  const [moving, setMoving] = useState(at !== value);
  useLayoutEffect(() => {
    if (name !== undefined) seen.set(name, value);
    if (at === value) return;
    if (name === undefined || still()) {
      setAt(value);
      setMoving(false);
      return;
    }
    setMoving(true);
    let frame = requestAnimationFrame(() => {
      frame = requestAnimationFrame(() => setAt(value));
    });
    const done = setTimeout(() => setMoving(false), ms);
    return () => {
      cancelAnimationFrame(frame);
      clearTimeout(done);
    };
    // `at` follows value: only a new value starts a move.
  }, [name, value]);
  return { at, moving: moving || at !== value };
}

/** Slides a row off to the side while the ones below close the gap. Resolves once it's gone. */
export async function slideAway(row: HTMLElement | null, to: 1 | -1 = 1): Promise<void> {
  if (!row || still()) return;
  const height = row.offsetHeight;
  row.style.overflow = 'hidden';
  row.style.pointerEvents = 'none';
  await row.animate(
    [
      { height: `${height}px`, opacity: 1, transform: 'none' },
      { height: `${height}px`, opacity: 0, transform: `translateX(${to * 48}px)`, offset: 0.45 },
      { height: '0px', paddingTop: 0, paddingBottom: 0, opacity: 0, transform: `translateX(${to * 48}px)` },
    ],
    { duration: 340, easing: ease, fill: 'forwards' },
  ).finished.catch(() => {});
}

/** Opens the space for something just added to a list as it comes in, so what's under it moves down instead of jumping. */
export function comeIn(el: HTMLElement | null) {
  if (!el || still()) return;
  const gap = parseFloat(getComputedStyle(el.parentElement!).rowGap) || 0;
  el.animate(
    [
      { height: '0px', marginBottom: `${-gap}px`, opacity: 0, overflow: 'clip' },
      { opacity: 0, overflow: 'clip', offset: 0.3 },
      { height: `${el.offsetHeight}px`, marginBottom: 0, opacity: 1, overflow: 'clip' },
    ],
    { duration: 320, easing: ease },
  );
}

/** The chosen tab's place in its row, as --x and --s (its width / 100px) on the row, for the line under it to slide to. */
export function useTabLine<T extends HTMLElement>(chosen: unknown) {
  const row = useRef<T>(null);
  useEffect(() => {
    const el = row.current;
    if (!el) return;
    const place = () => {
      const on = el.querySelector<HTMLElement>('.on');
      if (!on) return;
      el.style.setProperty('--x', `${on.offsetLeft}px`);
      el.style.setProperty('--s', String(on.offsetWidth / 100));
    };
    place();
    // There from the start; only a change of tab slides it.
    const frame = requestAnimationFrame(() => (el.dataset.placed = ''));
    // Again when the font or the width changes the tabs.
    const ro = new ResizeObserver(place);
    ro.observe(el);
    for (const tab of el.children) ro.observe(tab);
    return () => {
      cancelAnimationFrame(frame);
      ro.disconnect();
    };
  }, [chosen]);
  return row;
}
