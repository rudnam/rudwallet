// Movement the pages share, by the same rules as the app's (android's
// core/designsystem/theme/Motion.kt):
//
// 1. It answers someone, or shows what changed. Nothing moves by itself, and
//    nothing loops but loading.
// 2. What's pressed gives a little (styles.css, button:active), whatever comes of it.
// 3. It's short: under 300 ms, and quicker going than coming. What came from
//    below goes back down.
// 4. The more often something's done, the less it moves: a digit typed on the
//    pad takes 160 ms, and one typed on a keyboard moves nothing.
// 5. It carries on from where things stood: an amount rolls from what it was,
//    a chart's line bends into the next one, rows close up.
// 6. The long ones (up to 700 ms) are kept for what's rare: the first plan,
//    all checked, a goal reached.
// 7. Nobody waits for it: a tap counts at once.
// 8. It moves and fades what's there, and never the layout under a finger.
//
// All of it is off for people who ask for less motion.
import { useLayoutEffect, useRef, useState } from 'react';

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

/**
 * For a list's `ref`: a row that's gone fades and the others close up, one
 * that's added has its place opened, and what's under the list goes along.
 * Another list altogether (a new filter, another page of it) is simply there.
 */
export function rows(list: HTMLElement | null) {
  if (!list) return;
  let places = new Map<Element, { top: number; height: number }>();
  let height = 0;
  let drawn = 0;
  let sizing: Animation | undefined;
  const going = new Set<Element>();
  // A sheet opened from a row is on the page, not in the list.
  const inside = () => Array.from(list.children).filter((el): el is HTMLElement => el instanceof HTMLElement && !going.has(el) && el.tagName !== 'DIALOG' && getComputedStyle(el).position !== 'fixed');
  const look = () => {
    const top = list.getBoundingClientRect().top;
    places = new Map(inside().map((el) => [el, { top: el.getBoundingClientRect().top - top - shifted(el), height: el.offsetHeight }]));
    drawn = list.offsetHeight;
    if (sizing?.playState !== 'running') height = drawn;
  };
  look();
  const resized = new ResizeObserver(look);
  resized.observe(list);
  const changed = new MutationObserver((changes) => {
    const before = places;
    // As tall as it's drawn now, should the last change still be on its way.
    const was = sizing?.playState === 'running' ? drawn : height;
    sizing?.cancel();
    look();
    const now = new Set<Node>(places.keys());
    const gone = Array.from(before.keys()).filter((el) => !now.has(el) && !el.isConnected && changes.some((c) => Array.from(c.removedNodes).includes(el))) as HTMLElement[];
    const stayed = [...places.keys()].filter((el) => before.has(el)) as HTMLElement[];
    const added = [...places.keys()].filter((el) => !before.has(el)) as HTMLElement[];
    if (still() || stayed.length === 0 || gone.length + added.length === 0 || gone.length + added.length > 3) return;
    for (const el of stayed) {
      const dy = before.get(el)!.top + shifted(el) - places.get(el)!.top;
      if (Math.abs(dy) > 0.5) el.animate([{ transform: `translateY(${dy}px)` }, { transform: 'none' }], { duration: 240, easing: ease });
    }
    // One already coming in by itself (comeIn) is left to it.
    for (const el of added) if (el.getAnimations().length === 0) el.animate([{ opacity: 0 }, { opacity: 0, offset: 0.25 }, { opacity: 1 }], { duration: 240, easing: ease });
    if (was !== height) sizing = list.animate([{ height: `${was}px`, overflow: 'clip' }, { height: `${height}px`, overflow: 'clip' }], { duration: 240, easing: ease });
    for (const el of gone) {
      const ghost = el.cloneNode(true) as HTMLElement;
      const { top, height: tall } = before.get(el)!;
      ghost.setAttribute('aria-hidden', 'true');
      ghost.inert = true;
      ghost.style.cssText += `;position:absolute;inset:${top}px 0 auto;height:${tall}px;margin:0;pointer-events:none`;
      const placed = getComputedStyle(list).position !== 'static';
      if (!placed) list.style.position = 'relative';
      going.add(ghost);
      list.append(ghost);
      ghost.animate([{ opacity: 1 }, { opacity: 0 }], { duration: 160, easing: 'ease-out', fill: 'forwards' }).onfinish = () => {
        ghost.remove();
        going.delete(ghost);
        if (!placed && going.size === 0) list.style.position = '';
      };
    }
    changed.takeRecords();
  });
  changed.observe(list, { childList: true });
  return () => {
    changed.disconnect();
    resized.disconnect();
  };
}

/** How far from its place something is drawn just now. */
const shifted = (el: Element) => {
  const { transform } = getComputedStyle(el);
  return transform === 'none' ? 0 : new DOMMatrixReadOnly(transform).m42;
};

/**
 * What's in the middle and grows as it's typed on the pad slides to its new
 * place from where it was. On a keyboard it's simply there: the hands are
 * faster than any movement.
 */
export function useSlide(ref: { current: HTMLElement | null }, typed: string, on: boolean) {
  const left = useRef<number>(undefined);
  useLayoutEffect(() => {
    const el = ref.current;
    if (!el) return;
    const drawn = new DOMMatrixReadOnly(getComputedStyle(el).transform).m41;
    const now = (el.firstElementChild?.nextElementSibling ?? el).getBoundingClientRect().left - drawn;
    const from = left.current;
    left.current = now;
    if (!on || from === undefined || still() || Math.abs(from + drawn - now) < 0.5) return;
    el.animate([{ transform: `translateX(${from + drawn - now}px)` }, { transform: 'none' }], { duration: 160, easing: ease });
  }, [typed]);
}

/**
 * A line that becomes another one (a year of days, then a month of them) bends
 * into it. `heights` are where its points go, from 0 (the lowest) to 1; what's
 * returned says where point `i` of `last` stands now, on its way to `to`.
 */
export function useBend(heights: number[], ms = 450): (to: number, i: number, last: number) => number {
  const line = useRef({ from: heights, to: heights, p: 1 });
  const [, draw] = useState(0);
  const key = heights.join();
  const l = line.current;
  if (l.to.join() !== key) {
    // On from where it is, if it's still bending.
    const from = l.p >= 1 ? l.to : l.to.map((to, i) => mix(alongAt(l.from, i, l.to.length - 1), to, settled(l.p)));
    line.current = { from, to: heights, p: still() ? 1 : 0 };
  }
  useLayoutEffect(() => {
    if (line.current.p >= 1) return;
    let frame = 0;
    const began = performance.now();
    const step = (now: number) => {
      line.current.p = Math.min(1, Math.max(0, (now - began) / ms));
      draw((n) => n + 1);
      if (line.current.p < 1) frame = requestAnimationFrame(step);
    };
    frame = requestAnimationFrame(step);
    return () => cancelAnimationFrame(frame);
  }, [key]);
  const { from, p } = line.current;
  return (to, i, last) => (p >= 1 || from.length === 0 ? to : mix(alongAt(from, i, last), to, settled(p)));
}

const mix = (a: number, b: number, p: number) => a + (b - a) * p;
const settled = (p: number) => 1 - Math.pow(1 - p, 4);

/** How high a line stands as far along as point `i` is of `last`, between two of its points where it falls there. */
function alongAt(heights: number[], i: number, last: number): number {
  const at = last > 0 ? (i / last) * (heights.length - 1) : heights.length - 1;
  const a = Math.floor(at);
  return mix(heights[a], heights[Math.min(a + 1, heights.length - 1)], at - a);
}
