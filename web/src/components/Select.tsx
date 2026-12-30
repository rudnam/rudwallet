// Accessible custom dropdown replacing native <select> elements.
import { useEffect, useId, useLayoutEffect, useRef, useState, type KeyboardEvent } from 'react';
import { Icon, icons } from './Icon';

export interface SelectOption {
  value: string;
  label: string;
  group?: string;
  disabled?: boolean;
}

export function Select({
  value,
  onChange,
  options,
  placeholder,
  ariaLabel,
  className,
  disabled,
  id,
}: {
  value: string;
  onChange: (value: string) => void;
  options: SelectOption[];
  placeholder?: string;
  ariaLabel?: string;
  className?: string;
  disabled?: boolean;
  id?: string;
}) {
  const [open, setOpen] = useState(false);
  const [up, setUp] = useState(false);
  const wrapRef = useRef<HTMLDivElement>(null);
  const triggerRef = useRef<HTMLButtonElement>(null);
  const menuRef = useRef<HTMLDivElement>(null);
  const listId = useId();

  const selected = options.find((o) => o.value === value);
  const shown = selected?.label ?? placeholder ?? '';
  const isPlaceholder = !selected || (selected.value === '' && !!placeholder);

  useEffect(() => {
    if (!open) return;
    const onPointerDown = (e: PointerEvent) => {
      if (!wrapRef.current?.contains(e.target as Node)) setOpen(false);
    };
    document.addEventListener('pointerdown', onPointerDown);
    return () => document.removeEventListener('pointerdown', onPointerDown);
  }, [open]);

  useLayoutEffect(() => {
    if (!open || !triggerRef.current) return;
    const rect = triggerRef.current.getBoundingClientRect();
    const spaceBelow = window.innerHeight - rect.bottom;
    setUp(spaceBelow < 220 && rect.top > spaceBelow);
  }, [open]);

  useEffect(() => {
    if (!open || !menuRef.current) return;
    const active = menuRef.current.querySelector<HTMLButtonElement>('[aria-selected="true"]:not(:disabled)');
    const first = menuRef.current.querySelector<HTMLButtonElement>('[role="option"]:not(:disabled)');
    (active ?? first)?.focus();
  }, [open]);

  function onTriggerKeyDown(e: KeyboardEvent<HTMLButtonElement>) {
    if (e.key === 'ArrowDown' || e.key === 'ArrowUp') {
      e.preventDefault();
      setOpen(true);
    }
  }

  function onMenuKeyDown(e: KeyboardEvent<HTMLDivElement>) {
    if (e.key === 'Escape') {
      e.preventDefault();
      setOpen(false);
      triggerRef.current?.focus();
      return;
    }
    if (e.key !== 'ArrowDown' && e.key !== 'ArrowUp') return;
    e.preventDefault();
    const items = Array.from(menuRef.current?.querySelectorAll<HTMLButtonElement>('[role="option"]:not(:disabled)') ?? []);
    if (items.length === 0) return;
    const idx = items.indexOf(document.activeElement as HTMLButtonElement);
    const next = e.key === 'ArrowDown' ? (idx + 1) % items.length : (idx - 1 + items.length) % items.length;
    items[next]?.focus();
  }

  const sections: { group?: string; items: SelectOption[] }[] = [];
  for (const opt of options) {
    const last = sections[sections.length - 1];
    if (last && last.group === opt.group) last.items.push(opt);
    else sections.push({ group: opt.group, items: [opt] });
  }

  function renderOption(opt: SelectOption) {
    const isSelected = opt.value === value;
    return (
      <button
        key={`${opt.group ?? ''}:${opt.value}`}
        type="button"
        role="option"
        aria-selected={isSelected}
        disabled={opt.disabled}
        className={isSelected ? 'select-option on' : 'select-option'}
        onClick={() => {
          onChange(opt.value);
          setOpen(false);
          triggerRef.current?.focus();
        }}
      >
        <span className="ellipsis grow">{opt.label}</span>
        {isSelected && <Icon d={icons.check} className="picker-tick" />}
      </button>
    );
  }

  return (
    <div ref={wrapRef} className={['custom-select', className].filter(Boolean).join(' ')}>
      <button
        ref={triggerRef}
        id={id}
        type="button"
        role="combobox"
        aria-expanded={open}
        aria-haspopup="listbox"
        aria-controls={listId}
        aria-label={ariaLabel}
        data-value={value}
        disabled={disabled}
        className={isPlaceholder ? 'select-trigger placeholder' : 'select-trigger'}
        onClick={() => setOpen((o) => !o)}
        onKeyDown={onTriggerKeyDown}
      >
        <span className="ellipsis grow">{shown}</span>
        <Icon d={icons.expand} className={open ? 'picker-caret open' : 'picker-caret'} />
      </button>
      {open && (
        <div
          ref={menuRef}
          id={listId}
          role="listbox"
          aria-label={ariaLabel}
          className={up ? 'select-menu up' : 'select-menu'}
          onKeyDown={onMenuKeyDown}
        >
          {sections.map((sec, idx) =>
            sec.group ? (
              <div key={`${sec.group}-${idx}`} role="group" aria-label={sec.group}>
                <div className="select-group-label" role="presentation">
                  {sec.group}
                </div>
                {sec.items.map(renderOption)}
              </div>
            ) : (
              sec.items.map(renderOption)
            ),
          )}
        </div>
      )}
    </div>
  );
}
