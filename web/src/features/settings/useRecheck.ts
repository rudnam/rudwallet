import { useEffect, useRef } from 'react';

/**
 * Asks for a preview again shortly after the choices in deps change (where
 * a way of paying or an account goes changes what's already recorded
 * there). ask returns how to apply its answer, which is dropped if newer
 * choices were made meanwhile. skipNext leaves out the change that loads a
 * preview's own suggestions.
 */
export function useRecheck(active: boolean, deps: unknown[], ask: () => Promise<() => void>) {
  const skip = useRef(false);
  const latest = useRef(0);
  const askRef = useRef(ask);
  askRef.current = ask;
  useEffect(() => {
    if (!active) return;
    if (skip.current) {
      skip.current = false;
      return;
    }
    const n = ++latest.current;
    const id = setTimeout(() => {
      askRef.current().then(
        (apply) => n === latest.current && apply(),
        () => {},
      );
    }, 400);
    return () => clearTimeout(id);
    // eslint-disable-next-line react-hooks/exhaustive-deps
  }, deps);
  return { skipNext: () => (skip.current = true) };
}
