// Small, dependency-free charts in one colour (--chart): the pace chart's second
// line, the usual, is dashed and muted, and named under it. Values are written
// out in text, so nothing is colour-only.
import { useLayoutEffect, useRef, useState, type CSSProperties, type KeyboardEvent } from 'react';
import { useMoving } from '../motion';
import { t } from '../i18n';

/** Where spending went, as one bar in the categories' colours. The list under it says the same in words. */
export function ShareBar({ parts }: { parts: { key: string; color?: string; amount: number }[] }) {
  return (
    <div className="share-bar" aria-hidden="true">
      {parts.map((p) => (
        <span key={p.key} style={{ '--n': p.amount, '--cc': p.color } as CSSProperties} />
      ))}
    </div>
  );
}

/**
 * Spending added up day by day, a solid line to today, against the usual
 * pace, a dashed one to the period's end. A big day is a step up, never a
 * column off the scale. Pointing at a day (or the arrow keys once focused)
 * writes what was spent by then, and usually by then, where the lines' names were.
 */
export function PaceChart({
  spent,
  usual,
  labelFor,
  tick,
  format,
  compact,
  spentKey,
  usualKey,
  label,
  hint,
  tell,
}: {
  /** Spent by the end of each day so far. */
  spent: number[];
  /** Usually spent by the end of each day of the period; null without history. */
  usual: number[] | null;
  labelFor: (index: number) => string;
  /** The axis label under day i, or null for none; step is the width of a day. */
  tick: (index: number, step: number) => string | null;
  format: (n: number) => string;
  compact: (n: number) => string;
  spentKey: string;
  usualKey: string;
  label: string;
  hint: string;
  /** What to write for a day pointed at, if it isn't spending. */
  tell?: (index: number) => string;
}) {
  const days = Math.max(usual?.length ?? 0, spent.length);
  const [hover, setHover] = useState<number | null>(null);
  // Drawn at its real width, so text stays readable on a phone.
  const box = useRef<HTMLDivElement>(null);
  const [W, setW] = useState(640);
  useLayoutEffect(() => {
    const el = box.current;
    if (!el) return;
    const measure = () => setW(Math.max(240, Math.round(el.clientWidth || 640)));
    measure();
    const ro = new ResizeObserver(([e]) => setW(Math.max(240, Math.round(e.contentRect.width))));
    ro.observe(el);
    return () => ro.disconnect();
  }, []);
  const H = 190;
  const left = 48;
  const pad = 6;
  const bottom = 20;
  const top = 12;
  const max = niceMax(Math.max(0, ...spent, ...(usual ?? [])));
  const step = days > 1 ? (W - left - 2 * pad) / (days - 1) : 0;
  const x = (i: number) => (days > 1 ? left + pad + i * step : (left + W) / 2);
  const y = (v: number) => top + (H - top - bottom) * (1 - v / max);
  const line = (values: number[]) => values.map((v, i) => `${i === 0 ? 'M' : 'L'}${x(i).toFixed(1)},${y(v).toFixed(1)}`).join(' ');
  const last = spent.length - 1;

  function at(clientX: number, svg: SVGSVGElement): number | null {
    const r = svg.getBoundingClientRect();
    const px = ((clientX - r.left) / r.width) * W;
    if (days === 0 || px < left) return null;
    if (days === 1) return 0;
    return Math.min(days - 1, Math.max(0, Math.round((px - left - pad) / step)));
  }

  function keys(e: KeyboardEvent) {
    const from = hover ?? Math.max(last, 0);
    const next = { ArrowLeft: from - 1, ArrowRight: from + 1, Home: 0, End: days - 1 }[e.key];
    if (next === undefined) return;
    e.preventDefault();
    setHover(Math.min(days - 1, Math.max(0, next)));
  }

  const u = hover !== null && usual ? usual[hover] : null;
  const told =
    hover === null
      ? null
      : tell
        ? tell(hover)
        : hover <= last
          ? u !== null
            ? t('{amount}, usually {before}', { amount: format(spent[hover]), before: format(u) })
            : format(spent[hover])
          : u !== null
            ? t('Usually {amount} by then', { amount: format(u) })
            : '';

  return (
    <div className="pace" ref={box}>
      <svg
        viewBox={`0 0 ${W} ${H}`}
        role="img"
        aria-label={`${label}. ${hint}`}
        tabIndex={0}
        onPointerMove={(e) => setHover(at(e.clientX, e.currentTarget))}
        onPointerDown={(e) => setHover(at(e.clientX, e.currentTarget))}
        onPointerLeave={(e) => e.pointerType === 'mouse' && setHover(null)}
        onKeyDown={keys}
        onFocus={() => setHover((h) => h ?? Math.max(last, 0))}
        onBlur={() => setHover(null)}
      >
        {[0, max / 2, max].map((v) => (
          <g key={v}>
            <line className="grid" x1={left} x2={W} y1={y(v)} y2={y(v)} />
            <text className="tick" x={left - 6} y={y(v) + 4} textAnchor="end">
              {compact(v)}
            </text>
          </g>
        ))}
        {usual && <path className="usual" d={line(usual)} />}
        {last >= 0 && (
          <>
            <g className="so-far">
              <path className="area" d={`${line(spent)} L${x(last)},${y(0)} L${x(0)},${y(0)} Z`} />
              <path className="spent" d={line(spent)} />
            </g>
            {/* Where it stands today; a period that's over has no today. */}
            {(last < days - 1 || tell) && <circle className="end" cx={x(last)} cy={y(spent[last])} r={4.5} />}
          </>
        )}
        {hover !== null && (
          <g className="pointed">
            <line className="grid" x1={x(hover)} x2={x(hover)} y1={top} y2={y(0)} />
            {u !== null && <circle className="usual-dot" cx={x(hover)} cy={y(u)} r={4} />}
            {hover <= last && <circle className="spent-dot" cx={x(hover)} cy={y(spent[hover])} r={4.5} />}
          </g>
        )}
        {Array.from({ length: days }, (_, i) => {
          const label = tick(i, step);
          if (label === null) return null;
          // Kept inside the chart at both ends.
          const tx = Math.min(Math.max(x(i), left + label.length * 3.5), W - label.length * 3.5);
          return (
            <text key={i} className="tick" x={tx} y={H - 4} textAnchor="middle">
              {label}
            </text>
          );
        })}
      </svg>
      {/* One line, whichever it shows, so pointing at a day moves nothing. */}
      <p className="pace-keys" aria-live="polite">
        {hover !== null ? (
          <span>
            <strong>{labelFor(hover)}</strong> {told}
          </span>
        ) : (
          usual && (
            <>
              <span>
                <svg width="16" height="8" aria-hidden="true"><line className="spent" x1="0" x2="16" y1="4" y2="4" /></svg>
                {spentKey}
              </span>
              <span>
                <svg width="16" height="8" aria-hidden="true"><line className="usual" x1="0" x2="16" y1="4" y2="4" /></svg>
                {usualKey}
              </span>
            </>
          )
        )}
      </p>
    </div>
  );
}

function niceMax(v: number): number {
  if (v <= 0) return 1;
  const p = 10 ** Math.floor(Math.log10(v));
  for (const m of [1, 2, 2.5, 5, 10]) if (v <= m * p) return m * p;
  return 10 * p;
}

/**
 * How much of a budget is spent; over it, in red. The mark is how far along
 * the month is (today, 0 to 1): short of it, spending is behind the days.
 */
export function BudgetBar({
  id,
  spent,
  limit,
  format,
  today,
}: {
  /** Names the bar, so it moves from where it last stood. */
  id: string;
  spent: number;
  limit: number;
  format: (n: number) => string;
  today?: number;
}) {
  const share = limit > 0 ? Math.min(spent / limit, 1) * 100 : 0;
  const { at } = useMoving(`bar:${id}`, share);
  const over = spent > limit;
  return (
    <div
      className={over ? 'budget-bar over' : 'budget-bar'}
      role="meter"
      aria-valuemin={0}
      aria-valuemax={limit}
      aria-valuenow={Math.min(spent, limit)}
      aria-valuetext={t('{spent} of {limit}', { spent: format(spent), limit: format(limit) })}
      style={{ '--p': at, '--t': (today ?? 0) * 100 } as CSSProperties}
    >
      <span className="track">
        <span className="fill" />
      </span>
      {today !== undefined && !over && <span className="today" />}
    </div>
  );
}
