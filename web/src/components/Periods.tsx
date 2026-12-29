// A choice of period: words in a row, with a pill that slides to the chosen one.
import { useId, type CSSProperties } from 'react';

export function Periods<T extends string>({
  options,
  value,
  onChange,
  label,
}: {
  options: { value: T; label: string }[];
  value: T;
  onChange: (value: T) => void;
  label: string;
}) {
  const name = useId();
  const chosen = Math.max(0, options.findIndex((o) => o.value === value));
  return (
    <div className="periods" role="radiogroup" aria-label={label} style={{ '--i': chosen, '--n': options.length } as CSSProperties}>
      {options.map((o) => (
        <label key={o.value} className={o.value === value ? 'on' : undefined}>
          <input type="radio" name={name} value={o.value} checked={o.value === value} onChange={() => onChange(o.value)} />
          {o.label}
        </label>
      ))}
    </div>
  );
}
