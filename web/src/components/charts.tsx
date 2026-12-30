// Small, dependency-free charts, all drawn at their real width so their text
// stays readable on a phone. Every value they show is also written out in
// words beside them.
import { useLayoutEffect, useRef, useState, type CSSProperties, type KeyboardEvent, type PointerEvent, type ReactNode } from 'react';
import { useBend, useMoving } from '../motion';
import { t } from '../i18n';

type Point = [x: number, y: number];

/** How wide the chart's box is, now and whenever it changes. */
export function useWidth(first: number) {
  const box = useRef<HTMLDivElement>(null);
  const [width, setWidth] = useState(first);
  useLayoutEffect(() => {
    const el = box.current;
    if (!el) return;
    setWidth(Math.max(200, Math.round(el.clientWidth || first)));
    const ro = new ResizeObserver(([e]) => setWidth(Math.max(200, Math.round(e.contentRect.width))));
    ro.observe(el);
    return () => ro.disconnect();
  }, [first]);
  return { box, width };
}

/** A smooth line through the points that never rises above or dips below them (a monotone cubic). */
export function curve(points: Point[]): string {
  const n = points.length;
  if (n === 0) return '';
  const f = (v: number) => v.toFixed(1);
  if (n === 1) return `M${f(points[0][0])},${f(points[0][1])}`;
  const slope = points.slice(1).map((p, i) => (p[1] - points[i][1]) / (p[0] - points[i][0]));
  const tangent = points.map((_, i) => {
    if (i === 0) return slope[0];
    if (i === n - 1) return slope[n - 2];
    const [a, b] = [slope[i - 1], slope[i]];
    return a * b <= 0 ? 0 : (2 * a * b) / (a + b);
  });
  let d = `M${f(points[0][0])},${f(points[0][1])}`;
  for (let i = 0; i < n - 1; i++) {
    const [x0, y0] = points[i];
    const [x1, y1] = points[i + 1];
    const third = (x1 - x0) / 3;
    d += `C${f(x0 + third)},${f(y0 + tangent[i] * third)} ${f(x1 - third)},${f(y1 - tangent[i + 1] * third)} ${f(x1)},${f(y1)}`;
  }
  return d;
}

/**
 * A value over time, up to now. Dragging along it (or the arrow keys, once
 * focused) points at one moment, and `onPoint` hears which, for the page to
 * write its day and value where the current ones stand.
 */
export function LineChart({
  values,
  against,
  ticks,
  onPoint,
  label,
}: {
  values: number[];
  /** A second, quieter line over the same days. */
  against?: number[];
  /** What to write under the line, and under which point. */
  ticks: { at: number; label: string }[];
  onPoint: (index: number | null) => void;
  /** What a screen reader hears. */
  label: string;
}) {
  const { box, width: W } = useWidth(360);
  const [at, setAt] = useState<number | null>(null);
  const H = W >= 520 ? 236 : 170;
  const top = 16;
  const floor = H - 25;
  const last = values.length - 1;
  const all = [...values, ...(against ?? [])];
  const low = Math.min(...all);
  const high = Math.max(...all);
  const x = (i: number) => (last > 0 ? 2 + (i * (W - 12)) / last : W / 2);
  // A value that never changes runs along the middle.
  const height = (v: number) => (high === low ? 0.5 : (v - low) / (high - low));
  const bend = useBend(values.map(height));
  const y = (v: number, i: number) => floor - 12 - bend(height(v), i, last) * (floor - 12 - top);
  const line = (list: number[]) => curve(list.map((v, i) => [x(i), y(v, i)]));

  function point(i: number | null) {
    if (i === at) return;
    setAt(i);
    onPoint(i);
  }
  function pointAt(e: PointerEvent<SVGSVGElement>) {
    const r = e.currentTarget.getBoundingClientRect();
    point(Math.min(last, Math.max(0, Math.round(((e.clientX - r.left - 2) / (r.width - 12)) * last))));
  }
  function keys(e: KeyboardEvent) {
    const from = at ?? last;
    const next = { ArrowLeft: from - 1, ArrowRight: from + 1, Home: 0, End: last }[e.key];
    if (next === undefined) return;
    e.preventDefault();
    point(Math.min(last, Math.max(0, next)));
  }

  const marked = at ?? last;
  return (
    <div className="line-chart" ref={box}>
      <svg
        width={W}
        height={H}
        role="img"
        aria-label={label}
        tabIndex={0}
        onMouseDown={(e) => e.preventDefault()}
        onPointerDown={pointAt}
        onPointerMove={(e) => (e.pointerType === 'mouse' || e.buttons > 0) && pointAt(e)}
        onPointerUp={(e) => e.pointerType !== 'mouse' && point(null)}
        onPointerCancel={() => point(null)}
        onPointerLeave={() => point(null)}
        onKeyDown={keys}
        onBlur={() => point(null)}
      >
        {[top, (top + floor) / 2, floor].map((v) => (
          <path key={v} className="grid" d={`M0 ${Math.round(v) + 0.5}H${W}`} />
        ))}
        <g className="draws-in">
          {against && <path className="against" d={line(against)} />}
          <path className="line" d={line(values)} />
        </g>
        {at !== null && <path className="pointer" d={`M${x(at).toFixed(1)} ${top}V${floor}`} />}
        <circle className="dot" cx={x(marked)} cy={y(values[marked] ?? low, marked)} r={6.5} />
        {ticks.map((tick) => (
          <text
            key={tick.at}
            x={x(tick.at)}
            y={H - 5}
            // Kept inside the chart at both ends.
            textAnchor={x(tick.at) < 24 ? 'start' : x(tick.at) > W - 28 ? 'end' : 'middle'}
          >
            {tick.label}
          </text>
        ))}
      </svg>
    </div>
  );
}

/**
 * Spending in each of a few periods, the one being looked at in orange. Each
 * bar opens its period.
 */
export function PeriodBars({
  bars,
  chosen,
  onChoose,
  label,
}: {
  bars: { key: string; label: string; amount: number; told: string }[];
  chosen: number;
  onChoose: (index: number) => void;
  label: string;
}) {
  const max = Math.max(1, ...bars.map((b) => b.amount));
  return (
    <div className="period-bars" role="group" aria-label={label}>
      {bars.map((b, i) => (
        <button key={b.key} type="button" className={i === chosen ? 'on' : undefined} aria-pressed={i === chosen} aria-label={b.told} onClick={() => onChoose(i)}>
          <span className="period-bar">
            <Bar name={`period:${b.key}`} share={b.amount / max} />
          </span>
          <span aria-hidden="true">{b.label}</span>
        </button>
      ))}
    </div>
  );
}

function Bar({ name, share }: { name: string; share: number }) {
  const { at } = useMoving(name, share);
  return <span style={{ '--p': at } as CSSProperties} />;
}

/** The same, small: only its shape. */
export function MiniBars({ name, amounts }: { name: string; amounts: number[] }) {
  const max = Math.max(1, ...amounts);
  return (
    <span className="mini-bars" aria-hidden="true">
      {amounts.map((a, i) => (
        <Bar key={i} name={`${name}:${amounts.length - i}`} share={a / max} />
      ))}
    </span>
  );
}

/** How full something is, as a ring; `name` lets it move on from where it last stood. */
export function Ring({ name, share, more, size, stroke, moves, children }: { name: string; share: number; /** Up to where it would reach. */ more?: number; size: number; stroke: number; moves?: string; children?: ReactNode }) {
  const { at } = useMoving(`ring:${name}`, Math.min(1, Math.max(0, share)));
  const r = (size - stroke) / 2;
  const round = 2 * Math.PI * r;
  return (
    <span className="ring" style={{ width: size, height: size }}>
      <svg width={size} height={size} viewBox={`0 0 ${size} ${size}`} aria-hidden="true" data-move={moves}>
        <circle className="ring-track" cx={size / 2} cy={size / 2} r={r} strokeWidth={stroke} />
        {more !== undefined && more > share && (
          <circle
            className="ring-more"
            cx={size / 2}
            cy={size / 2}
            r={r}
            strokeWidth={stroke}
            strokeDasharray={round}
            style={{ strokeDashoffset: round * (1 - Math.min(1, more) * (share > 0 ? at / share : 1)) }}
            transform={`rotate(-90 ${size / 2} ${size / 2})`}
          />
        )}
        {/* Nothing saved is an empty ring, not a dot. */}
        {at > 0 && (
          <circle
            className="ring-fill"
            cx={size / 2}
            cy={size / 2}
            r={r}
            strokeWidth={stroke}
            strokeDasharray={round}
            style={{ strokeDashoffset: round * (1 - at) }}
            transform={`rotate(-90 ${size / 2} ${size / 2})`}
          />
        )}
      </svg>
      {children && <span className="ring-inside">{children}</span>}
    </span>
  );
}

export interface LifeMark {
  key: number;
  label: string;
  /** Years from now. */
  years: number;
  value: number;
  /** Under the line: a year, or an age. */
  when: string;
}

/**
 * What the user had, then what they'll have as the years go by, with each
 * goal where it's reached. The near years take more room than the far ones,
 * and small sums more than large, so next year's goal and one 40 years away
 * are both plain to see.
 */
export function LifeChart({
  past,
  ahead,
  marks,
  today,
  label,
  compact,
}: {
  past: number[];
  ahead: { years: number; value: number }[];
  marks: LifeMark[];
  today: string;
  label: string;
  compact?: (n: number) => string;
}) {
  const { box, width: W } = useWidth(352);
  const H = W >= 520 ? 320 : 276;
  const axis = compact ? 48 : 0;
  const start = axis + (past.length > 1 ? Math.min(56, (W - axis) * 0.18) : 10);
  const right = W - 14;
  const floor = H - 28;
  const end = Math.max(1, ahead[ahead.length - 1]?.years ?? 1);
  const max = Math.max(1, ...past, ...ahead.map((a) => a.value), ...marks.map((m) => m.value));
  const x = (years: number) => start + (Math.asinh(years / 2) / Math.asinh(end / 2)) * (right - start);
  const y = (v: number) => floor - Math.pow(Math.max(0, v) / max, 0.34) * (floor - 40);
  const straight = (points: Point[]) => 'M' + points.map((p) => p.map((v) => v.toFixed(1)).join(' ')).join('L');
  const now = past[past.length - 1] ?? ahead[0]?.value ?? 0;

  const yTicks: number[] = [];
  if (compact) {
    const candidates: number[] = [];
    for (let p = 1; p <= max; p *= 10) {
      for (const m of [1, 2, 5]) {
        if (m * p <= max) candidates.push(m * p);
      }
    }
    if (candidates[candidates.length - 1] !== max && max > 1) candidates.push(max);
    let lastY = -Infinity;
    for (const v of candidates.reverse()) {
      const ty = y(v);
      if (ty - lastY >= 42 && floor - ty >= 36) {
        yTicks.push(v);
        lastY = ty;
      }
    }
    yTicks.push(0);
  }

  // Names over their marks, the furthest first; one that would run into another isn't written (the list under the chart has them all).
  const taken: { l: number; r: number; t: number; b: number }[] = [];
  const room = (box: { l: number; r: number; t: number; b: number }) => {
    if (box.l < axis || box.r > W || taken.some((o) => box.l < o.r + 8 && box.r > o.l - 8 && box.t < o.b && box.b > o.t)) return false;
    taken.push(box);
    return true;
  };
  const wide = (text: string, size: number) => Array.from(text).reduce((sum, c) => sum + (c.charCodeAt(0) > 0x2e80 ? size : size * 0.56), 0);
  const names = [...marks].reverse().flatMap((m) => {
    const cx = x(m.years);
    const cy = y(m.value);
    const w = wide(m.label, 15);
    for (const [l, ty] of [
      [cx - 12 - w, cy - 13],
      [cx - w / 2, cy - 15],
      [cx + 12, cy + 20],
    ]) {
      if (room({ l, r: l + w, t: ty - 14, b: ty + 4 })) return [{ ...m, l, ty }];
    }
    return [];
  });
  const unders = [{ key: -1, cx: start, text: today, now: true }, ...[...marks].reverse().map((m) => ({ key: m.key, cx: x(m.years), text: m.when, now: false }))].flatMap((u) => {
    const w = wide(u.text, 13);
    const l = Math.min(Math.max(axis, u.cx - w / 2), W - w);
    return room({ l, r: l + w, t: H - 18, b: H }) ? [{ ...u, l }] : [];
  });

  return (
    <div className="life-chart" ref={box}>
      <svg width={W} height={H} role="img" aria-label={label}>
        {compact &&
          yTicks.map((v) => {
            const ty = y(v);
            return (
              <g key={v}>
                <line className="life-grid" x1={axis} x2={right} y1={ty} y2={ty} />
                <text className="life-y" x={axis - 6} y={ty + 4}>
                  {compact(v)}
                </text>
              </g>
            );
          })}
        <g className="draws-in">
          {past.length > 1 && <path className="past" d={straight(past.map((v, i) => [axis + 4 + (i * (start - (axis + 4))) / (past.length - 1), y(v)]))} />}
          <path className="ahead" d={straight(ahead.map((a) => [x(a.years), y(a.value)]))} />
          {marks.map((m) => (
            <circle key={m.key} className="goal-mark" cx={x(m.years)} cy={y(m.value)} r={5.5} />
          ))}
          {names.map((m) => (
            <text key={m.key} className="goal-name" x={m.l} y={m.ty}>
              {m.label}
            </text>
          ))}
        </g>
        <circle className="now" cx={start} cy={y(now)} r={6} />
        {unders.map((u) => (
          <text key={u.key} className={u.now ? 'today' : undefined} x={u.l} y={H - 4}>
            {u.text}
          </text>
        ))}
      </svg>
    </div>
  );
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
  // Red once it's all gone, orange while it goes faster than the month, green otherwise.
  const pace = over ? ' over' : today !== undefined && spent > limit * today ? ' ahead' : '';
  return (
    <div
      className={`budget-bar${pace}`}
      role="meter"
      aria-label={t('Spent')}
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

/** A share of a whole, 0 to 1, as a bar in --bc. */
export function ShareLine({ id, share, color }: { id: string; share: number; color?: string }) {
  const { at } = useMoving(`share:${id}`, share);
  return (
    <span className="share-line" aria-hidden="true" style={{ '--p': at, '--cc': color } as CSSProperties}>
      <span />
    </span>
  );
}
