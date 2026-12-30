// An amount set large: the digits after the point smaller than the rest, so
// the eye lands on the number. With an id it rolls: each digit turns, like a
// counter's, from the amount last shown under that id. Unchanged, it stays still.
import { useLayoutEffect, useRef, type CSSProperties } from 'react';
import type { Settings } from '../api';
import { moneyParts } from '../money';
import { ease, useMoving } from '../motion';
import { useWallet } from '../wallet';

interface Props {
  amount: number;
  signed?: boolean;
  id?: string;
}

export function Figure(props: Props) {
  const w = useWallet();
  if (w.hideAmounts) return <span className="figure">••••</span>;
  return <Rolling {...props} settings={w.settings} />;
}

/** The same, for where there's no wallet yet. */
export function Rolling({ amount, signed, id, settings }: Props & { settings: Pick<Settings, 'currency' | 'currency_exponent'> }) {
  return <Turning value={amount} id={id} partsOf={(n) => moneyParts(n, settings, signed)} />;
}

/** Any number that rolls, given how it's written. */
export function Turning({ value: amount, id, partsOf }: { value: number; id?: string; partsOf: (n: number) => Intl.NumberFormatPart[] }) {
  const { at, moving } = useMoving(id, amount, amount);
  // A 1 is narrower than a 0: each digit's room goes from the old one's to its own, so none runs into the next.
  const figure = useRef<HTMLSpanElement>(null);
  useLayoutEffect(() => {
    if (!moving || !figure.current) return;
    for (const el of figure.current.querySelectorAll<HTMLElement>('.digit')) {
      const probe = document.createElement('span');
      el.after(probe);
      probe.textContent = el.style.getPropertyValue('--d');
      const from = probe.getBoundingClientRect().width;
      probe.textContent = el.textContent;
      const to = probe.getBoundingClientRect().width;
      probe.remove();
      el.style.width = `${to}px`;
      const delay = Number(el.style.getPropertyValue('--i')) * 18;
      if (Math.abs(from - to) > 0.3) el.animate([{ width: `${from}px` }, { width: `${to}px` }], { duration: 500, delay, easing: ease, fill: 'backwards' });
    }
  }, [moving, amount]);
  const parts = partsOf(amount);
  if (!moving) {
    return (
      <span className="figure">
        {parts.map((p, i) => (isFraction(p.type) ? <span key={i} className="figure-frac">{p.value}</span> : p.value))}
      </span>
    );
  }
  // Digits are matched from the right, the ones place with the ones place.
  const digits = (n: number) =>
    partsOf(n)
      .filter((p) => p.type === 'integer' || p.type === 'fraction')
      .map((p) => p.value)
      .join('');
  const from = digits(at);
  let left = digits(amount).length;
  const roll = (text: string) =>
    Array.from(text, (d) => {
      left--;
      const was = Number(from[from.length - 1 - left] ?? 0);
      // The text is the amount itself throughout; the turning digits are drawn over it (styles.css .digit).
      return (
        <span key={left} className="digit" style={{ '--d': was, '--i': left } as CSSProperties}>
          {d}
        </span>
      );
    });
  return (
    <span ref={figure} className="figure">
      {parts.map((p, i) =>
        p.type === 'integer' ? (
          roll(p.value)
        ) : isFraction(p.type) ? (
          <span key={i} className="figure-frac">
            {p.type === 'fraction' ? roll(p.value) : p.value}
          </span>
        ) : (
          p.value
        ),
      )}
    </span>
  );
}

const isFraction = (type: string) => type === 'decimal' || type === 'fraction';
