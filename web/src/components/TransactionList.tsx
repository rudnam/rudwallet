// Records grouped by day, newest first.
import { useEffect, useRef, type CSSProperties } from 'react';
import type { Transaction } from '../api';
import { comeIn } from '../motion';
import { t as tr } from '../i18n';
import { dayKey, formatDay, formatTime } from '../money';
import { useWallet } from '../wallet';
import { CategoryIcon, Icon, icons } from './Icon';

export function TransactionList({
  records,
  onOpen,
  label = tr('Records'),
  selected,
  onToggle,
  detail,
  totals = true,
}: {
  records: Transaction[];
  onOpen: (t: Transaction) => void;
  label?: string;
  /** While choosing records: the chosen IDs. Rows become checkboxes. */
  selected?: Set<number>;
  onToggle?: (t: Transaction) => void;
  /** Under each amount: the account (the default), the time on an account's own page, or nothing on an investment account's. */
  detail?: 'account' | 'time' | 'fund';
  /** Beside each day, what it came to. */
  totals?: boolean;
}) {
  const w = useWallet();
  // Records this list didn't show last time come in; on first draw, none do.
  const shown = useRef<Set<number> | null>(null);
  const added = shown.current === null ? [] : records.filter((t) => !shown.current!.has(t.id));
  // One or two: a record just added or filed. More is another list.
  const fresh = (id: number) => added.length <= 2 && added.some((t) => t.id === id);
  useEffect(() => {
    shown.current = new Set(records.map((t) => t.id));
  }, [records]);
  const days: { key: string; date: Date; items: Transaction[] }[] = [];
  for (const t of records) {
    const date = new Date(t.occurred_at);
    const key = dayKey(date);
    const last = days[days.length - 1];
    if (last?.key === key) last.items.push(t);
    else days.push({ key, date, items: [t] });
  }

  return (
    <div className="stack days" aria-label={label} role="list">
      {days.map((day) => {
        const net = day.items.reduce((sum, t) => sum + signed(t), 0);
        return (
          // A day new with its record comes in whole.
          <section
            key={day.key}
            className="day"
            role="listitem"
            aria-label={formatDay(day.date)}
            ref={day.items.every((t) => fresh(t.id)) ? comeInOnce : undefined}
          >
            <div className="day-head">
              <span>{formatDay(day.date)}</span>
              {/* Nothing confirmed yet that day: no total, rather than ¥0. */}
              {totals && net !== 0 && <span>{w.money(net, true)}</span>}
            </div>
            <ul className="list flush card">
              {day.items.map((t) => (
                <Row key={t.id} t={t} onOpen={onOpen} selected={selected?.has(t.id)} onToggle={selected && onToggle} fresh={fresh(t.id) && !day.items.every((o) => fresh(o.id))} detail={detail} />
              ))}
            </ul>
          </section>
        );
      })}
    </div>
  );
}

// What has come in already: a redraw in the middle of it doesn't start it again.
const cameIn = new WeakSet<HTMLElement>();
function comeInOnce(el: HTMLElement | null) {
  if (!el || cameIn.has(el)) return;
  cameIn.add(el);
  comeIn(el);
}

/** The record's effect on the user's total: transfers move money, not change it. */
export function signed(t: Transaction): number {
  if (t.status !== 'confirmed' || t.kind === 'transfer') return 0;
  return t.kind === 'income' ? t.amount : -t.amount;
}

function Row({
  t,
  onOpen,
  selected,
  onToggle,
  fresh,
  detail = 'account',
}: {
  t: Transaction;
  onOpen: (t: Transaction) => void;
  selected?: boolean;
  onToggle?: (t: Transaction) => void;
  /** Just arrived: the list opens for it. */
  fresh?: boolean;
  detail?: 'account' | 'time' | 'fund';
}) {
  const w = useWallet();
  const cat = w.category(t.category_id);
  const account = w.account(t.account_id);
  const fund = t.fund_id ? w.funds?.find((f) => f.id === t.fund_id) : undefined;
  const sold = fund !== undefined && fund.account_id === t.account_id;
  const title =
    fund?.name ??
    (t.kind === 'transfer'
      ? tr('Transfer to {account}', { account: w.account(t.to_account_id)?.name ?? '?' })
      : t.payee || cat?.name || (t.kind === 'income' ? tr('Income') : tr('Expense')));
  // Under the name, what it was; under the amount, where it was paid from
  // (or, on an account's own page, when).
  const waiting = t.status === 'review' && t.kind !== 'transfer' && !cat;
  const sub =
    t.kind === 'transfer'
      ? sold
        ? tr('Sold')
        : fund && detail === 'fund'
          ? ''
          : tr('from {account}', { account: account?.name ?? '?' })
      : waiting
        ? tr('Choose a category')
        : (cat?.name ?? tr('No category'));
  const side = detail === 'fund' ? '' : detail === 'time' ? formatTime(new Date(t.occurred_at)) : account?.name;
  const amount =
    t.kind === 'transfer' ? w.money(t.amount) : w.money(t.kind === 'income' ? t.amount : -t.amount, true);

  const content = (
    <>
        {t.kind === 'transfer' ? (
          <span className="cat-icon" aria-hidden="true">
            <Icon d={icons.transfer} className="glyph" />
          </span>
        ) : (
          <CategoryIcon icon={cat?.icon} name={cat?.name} color={cat?.color} payee={t.payee} waiting={waiting} />
        )}
        <span className="grow">
          <span className="record-title">
            {title}
            {t.unsent &&
              (t.unsent.error ? (
                <span className="badge refused">{tr('Couldn’t send')}</span>
              ) : (
                <span className="badge quiet" title={tr('Saved on this phone; it’s sent when you’re online.')}>
                  {tr('Not sent yet')}
                </span>
              ))}
          </span>
          {sub && <span className={waiting ? 'small attention' : 'muted small'}>{sub}</span>}
          {t.tags?.length ? (
            <span className="record-tags" aria-label={tr('Tags')}>
              {t.tags.map((tag) => (
                <span key={tag} className="tag-label">
                  #{tag}
                </span>
              ))}
            </span>
          ) : null}
        </span>
        <span className="record-side">
          <span className={`amount ${t.kind}`}>{t.amount === 0 && t.status === 'review' ? tr('Amount?') : amount}</span>
          {side && (
            <span className="muted small">
              {detail === 'account' && account && <span className="mini-card" style={{ '--c': account.color } as CSSProperties} aria-hidden="true" />}
              {side}
            </span>
          )}
        </span>
    </>
  );

  return (
    <li ref={fresh ? comeInOnce : undefined}>
      {onToggle ? (
        <label className={selected ? 'record selectable on' : 'record selectable'}>
          <input type="checkbox" checked={!!selected} onChange={() => onToggle(t)} aria-label={`${title}, ${amount}`} />
          {content}
        </label>
      ) : (
        <button type="button" className="record" onClick={() => onOpen(t)} aria-label={`${title}, ${amount}`}>
          {content}
        </button>
      )}
    </li>
  );
}
