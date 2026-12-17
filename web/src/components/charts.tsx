// Small, dependency-free charts in one validated chart colour (--chart): the
// pace chart's second line, the usual, is dashed and muted, and named in its
// legend. Status colours appear only in meters, always with an icon and
// words. Values are written out in text, so nothing is colour-only.
import { useEffect, useLayoutEffect, useRef, useState, type KeyboardEvent, type ReactNode } from 'react';
import { Icon, icons } from './Icon';
import { t } from '../i18n';

export interface BarItem {
  key: string | number;
  label: string;
  icon: ReactNode;
  amount: number;
}

/** Spending by category: a ranked bar list, value at each bar's tip. */
export function CategoryBars({
  items,
  format,
  onSelect,
  label = t('Spending by category'),
}: {
  items: BarItem[];
  format: (n: number) => string;
  onSelect?: (key: BarItem['key']) => void;
  label?: string;
}) {
  const max = Math.max(...items.map((i) => i.amount), 1);
  const total = items.reduce((s, i) => s + i.amount, 0);
  return (
    <ul className="bars" aria-label={label}>
      {items.map((i) => {
        const share = total ? Math.round((i.amount / total) * 100) : 0;
        const content = (
          <>
            <span className="bar-label">
              {i.icon} {i.label}
            </span>
            <span className="bar-track" aria-hidden="true">
              <span className="bar-fill" style={{ width: `${Math.max((i.amount / max) * 100, 1)}%` }} />
            </span>
            <span className="bar-value">
              {format(i.amount)} <span className="muted small">{share}%</span>
            </span>
          </>
        );
        return (
          <li key={i.key} title={t('{label}: {amount} ({share}% of the total)', { label: i.label, amount: format(i.amount), share })}>
            {onSelect ? (
              <button type="button" className="bar-row" onClick={() => onSelect(i.key)}>
                {content}
              </button>
            ) : (
              <span className="bar-row">{content}</span>
            )}
          </li>
        );
      })}
    </ul>
  );
}

/**
 * Spending added up day by day, a solid line to today, against the usual
 * pace, a dashed one to the period's end. A big day is a step up, never a
 * column off the scale. Pointing at a day (or the arrow keys once focused)
 * writes what was spent by then, and usually by then, under it.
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
  const H = 180;
  const left = 44;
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
      : hover <= last
        ? u !== null
          ? t('{amount}, usually {before}', { amount: format(spent[hover]), before: format(u) })
          : format(spent[hover])
        : u !== null
          ? t('Usually {amount} by then', { amount: format(u) })
          : '';

  return (
    <div className="pace" ref={box}>
      {usual && (
        <p className="pace-keys small muted" aria-hidden="true">
          <span>
            <svg width="16" height="8"><line className="spent" x1="0" x2="16" y1="4" y2="4" /></svg>
            {spentKey}
          </span>
          <span>
            <svg width="16" height="8"><line className="usual" x1="0" x2="16" y1="4" y2="4" /></svg>
            {usualKey}
          </span>
        </p>
      )}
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
            <path className="area" d={`${line(spent)} L${x(last)},${y(0)} L${x(0)},${y(0)} Z`} />
            <path className="spent" d={line(spent)} />
            {last < days - 1 && <circle className="end" cx={x(last)} cy={y(spent[last])} r={3.5} />}
          </>
        )}
        {hover !== null && (
          <g className="pointed">
            <line className="grid" x1={x(hover)} x2={x(hover)} y1={top} y2={y(0)} />
            {u !== null && <circle className="usual-dot" cx={x(hover)} cy={y(u)} r={4} />}
            {hover <= last && <circle className="spent-dot" cx={x(hover)} cy={y(spent[hover])} r={4} />}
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
      <p className="tooltip" aria-live="polite">
        {hover !== null ? (
          <>
            <strong>{labelFor(hover)}</strong> {told}
          </>
        ) : (
          <span className="muted">{hint}</span>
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

/** A budget meter: the fill turns warning at 80% and critical past 100%. */
export function Meter({ spent, limit, format }: { spent: number; limit: number; format: (n: number) => string }) {
  const pct = limit > 0 ? spent / limit : 0;
  const state = pct > 1 ? 'over' : pct >= 0.8 ? 'warn' : 'ok';
  const status =
    state === 'over' ? (
      <>
        <Icon d={icons.stop} className="inline-icon" /> {t('Over by {amount}', { amount: format(spent - limit) })}
      </>
    ) : state === 'warn' ? (
      <>
        <Icon d={icons.warning} className="inline-icon" /> {t('{amount} left', { amount: format(limit - spent) })}
      </>
    ) : (
      t('{amount} left', { amount: format(limit - spent) })
    );
  return (
    <div className={`meter ${state}`}>
      <div
        className="meter-track"
        role="meter"
        aria-valuemin={0}
        aria-valuemax={limit}
        aria-valuenow={Math.min(spent, limit)}
        aria-valuetext={t('{spent} of {limit}', { spent: format(spent), limit: format(limit) })}
      >
        <span className="meter-fill" style={{ width: `${Math.min(pct, 1) * 100}%` }} />
      </div>
      <div className="row small">
        <span className="grow">
          {t('{spent} of {limit}', { spent: format(spent), limit: format(limit) })}
        </span>
        <span className="meter-status">{status}</span>
      </div>
    </div>
  );
}
