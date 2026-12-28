// An amount set large: the digits after the point smaller than the rest, so
// the eye lands on the number. With an id it rolls: each digit turns, like a
// counter's, from the amount last shown under that id. Unchanged, it stays still.
import type { CSSProperties } from 'react';
import { moneyParts } from '../money';
import { useMoving } from '../motion';
import { useWallet } from '../wallet';

export function Figure({ amount, signed, id }: { amount: number; signed?: boolean; id?: string }) {
  const w = useWallet();
  const { at, moving } = useMoving(id, amount, amount);
  if (w.hideAmounts) return <span className="figure">••••</span>;

  const parts = moneyParts(amount, w.settings, signed);
  if (!moving) {
    return (
      <span className="figure">
        {parts.map((p, i) => (isFraction(p.type) ? <span key={i} className="figure-frac">{p.value}</span> : p.value))}
      </span>
    );
  }
  // Digits are matched from the right, the ones place with the ones place.
  const digits = (n: number) =>
    moneyParts(n, w.settings, signed)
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
    <span className="figure">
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
