// An amount on a slider, with what it stands for and how much it is over it.
import { useId, type CSSProperties } from 'react';
import { useWallet } from '../wallet';

interface Props {
  label: string;
  value: number;
  max: number;
  step: number;
  onMove: (value: number) => void;
  /** Once it's let go. */
  onDone?: (value: number) => void;
}

export function MoneySlider(props: Props) {
  const w = useWallet();
  return <Slider {...props} text={w.money(props.value)} />;
}

/** The same, for where there's no wallet yet. */
export function Slider({ label, value, max, step, onMove, onDone, text }: Props & { text: string }) {
  const id = useId();
  return (
    <div className="card monthly">
      <label htmlFor={id}>
        <span>{label}</span>
        <strong>{text}</strong>
      </label>
      <Slide id={id} value={value} max={max} step={step} text={text} onMove={onMove} onDone={onDone} />
    </div>
  );
}

/** Only what's slid, under a figure of its own. */
export function Slide({ id, label, value, max, step, onMove, onDone, text }: Omit<Props, 'label'> & { id?: string; label?: string; text: string }) {
  return (
    <input
      id={id}
      type="range"
      min={0}
      max={max}
      step={step}
      value={value}
      className="slide"
      aria-label={label}
      aria-valuetext={text}
      style={{ '--q': `${max > 0 ? (Math.min(value, max) / max) * 100 : 0}%` } as CSSProperties}
      onChange={(e) => onMove(Math.min(max, Number(e.target.value)))}
      onPointerUp={(e) => onDone?.(Number(e.currentTarget.value))}
      onKeyUp={(e) => onDone?.(Number(e.currentTarget.value))}
      onBlur={(e) => onDone?.(Number(e.currentTarget.value))}
    />
  );
}

/** A slider that reaches this far, in round steps. */
export function roundScale(reach: number): { max: number; step: number } {
  const step = roundStep(Math.max(reach, 40) / 50);
  return { max: Math.ceil(Math.max(reach, 40) / step) * step, step };
}

/** The round number (1, 2 or 5 and noughts) no less than this. */
export function roundStep(least: number): number {
  const ten = 10 ** Math.floor(Math.log10(Math.max(least, 1)));
  return [1, 2, 5, 10].map((n) => n * ten).find((s) => s >= least)!;
}
