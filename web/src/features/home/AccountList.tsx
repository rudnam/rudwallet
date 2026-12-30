// The accounts and what's in each. A row opens its account; held, it can be
// moved to another place.
import { useEffect, useLayoutEffect, useRef, useState, type CSSProperties, type PointerEvent } from 'react';
import { api, type Account, type AccountKind } from '../../api';
import { accountKinds, AccountMark } from '../../components/AccountMark';
import { Figure } from '../../components/Figure';
import { Icon, icons } from '../../components/Icon';
import { t } from '../../i18n';
import { ease, still } from '../../motion';
import { href } from '../../router';
import { useWallet } from '../../wallet';

const holdMs = 400;

export function AccountList({ accounts }: { accounts: Account[] }) {
  const w = useWallet();
  // The order just dropped, shown until the wallet comes back with it.
  const [held, setHeld] = useState<number[] | null>(null);
  const [drag, setDrag] = useState<{ id: number; from: number; dy: number; row: number } | null>(null);
  const press = useRef<{ id: number; from: number; x: number; y: number; timer: number; pointer: number } | null>(null);
  const dragged = useRef(false); // a drag just ended: the click it makes doesn't open the account
  const list = useRef<HTMLUListElement>(null);
  const dropped = useRef<{ id: number; top: number } | null>(null);

  const current = accounts.map((a) => a.id);
  const ids = held && held.length === current.length && current.every((id) => held.includes(id)) ? held : current;
  const byId = new Map(accounts.map((a) => [a.id, a]));
  const to = drag ? Math.max(0, Math.min(ids.length - 1, Math.round(drag.from + drag.dy / drag.row))) : -1;

  // While a row is held, the finger moves it, not the page.
  useEffect(() => {
    const el = list.current;
    if (!el) return;
    const stop = (e: TouchEvent) => drag && e.preventDefault();
    el.addEventListener('touchmove', stop, { passive: false });
    return () => el.removeEventListener('touchmove', stop);
  }, [drag]);

  useEffect(() => {
    if (held && held.join() === current.join()) setHeld(null);
  }, [held, accounts]);

  // Let go, a row settles into its place from where the finger left it.
  useLayoutEffect(() => {
    const d = dropped.current;
    if (drag || !d) return;
    dropped.current = null;
    const el = list.current?.querySelector<HTMLElement>(`[data-id="${d.id}"]`);
    if (el && !still()) el.animate([{ transform: `translateY(${d.top - el.getBoundingClientRect().top}px)` }, { transform: 'none' }], { duration: 180, easing: ease });
  }, [drag]);

  function down(e: PointerEvent<HTMLElement>, id: number, from: number) {
    if (e.button !== 0 || ids.length < 2) return;
    const row = e.currentTarget.offsetHeight;
    const p = { id, from, x: e.clientX, y: e.clientY, pointer: e.pointerId, timer: 0 };
    p.timer = window.setTimeout(() => {
      list.current?.setPointerCapture(p.pointer);
      setDrag({ id, from, dy: 0, row });
    }, holdMs);
    press.current = p;
  }

  function moveTo(e: PointerEvent<HTMLElement>) {
    const p = press.current;
    if (!p) return;
    if (drag) setDrag({ ...drag, dy: e.clientY - p.y });
    // Moved before the hold: a scroll or a swipe, not a drag.
    else if (Math.hypot(e.clientX - p.x, e.clientY - p.y) > 8) cancel();
  }

  function up() {
    if (drag) {
      dragged.current = true;
      setTimeout(() => (dragged.current = false), 0);
      const el = list.current?.querySelector(`[data-id="${drag.id}"]`);
      if (el) dropped.current = { id: drag.id, top: el.getBoundingClientRect().top };
      if (to !== drag.from) {
        const order = ids.filter((id) => id !== drag.id);
        order.splice(to, 0, drag.id);
        setHeld(order);
        api.setAccountOrder(order).then(w.refresh, () => setHeld(null));
      }
    }
    cancel();
  }

  function cancel() {
    if (press.current) clearTimeout(press.current.timer);
    press.current = null;
    setDrag(null);
  }

  /** How far a row makes way for the one held, or goes with the finger. */
  function shift(i: number): number {
    if (!drag) return 0;
    if (i === drag.from) return drag.dy;
    if (drag.from < i && i <= to) return -drag.row;
    if (to <= i && i < drag.from) return drag.row;
    return 0;
  }

  return (
    <ul
      ref={list}
      className={drag ? 'list card flush account-list arranging' : 'list card flush account-list'}
      aria-label={t('Accounts')}
      onPointerMove={moveTo}
      onPointerUp={up}
      onPointerCancel={cancel}
    >
      {ids.map((id, i) => {
        const a = byId.get(id)!;
        return (
          <li key={id} data-id={id} className={drag?.id === id ? 'lifted' : undefined} style={{ '--dy': `${shift(i)}px` } as CSSProperties}>
            <a
              className="record"
              href={href('account', { id })}
              draggable={false}
              onPointerDown={(e) => down(e, id, i)}
              onContextMenu={(e) => e.preventDefault()}
              onClick={(e) => dragged.current && e.preventDefault()}
            >
              <AccountMark account={a} moves />
              <span className="grow account-name">{a.name}</span>
              <span className="amount" data-move={`account-${id}-amount`}>
                <Figure amount={a.balance} id={`account-${id}`} />
              </span>
            </a>
          </li>
        );
      })}
    </ul>
  );
}

/**
 * Accounts grouped by kind in a hairline list, each row showing the summed
 * balance. Tapping a multi-account kind expands its accounts underneath;
 * tapping a single-account kind opens it directly.
 */
export function GroupedAccountList({ accounts }: { accounts: Account[] }) {
  const [expanded, setExpanded] = useState<Record<string, boolean>>({});
  const byKind = new Map<AccountKind, Account[]>();
  for (const a of accounts) {
    const list = byKind.get(a.kind);
    if (list) list.push(a);
    else byKind.set(a.kind, [a]);
  }
  const groups = (Object.keys(accountKinds) as AccountKind[])
    .filter((k) => byKind.has(k))
    .map((kind) => {
      const items = byKind.get(kind)!;
      const total = items.reduce((s, a) => s + a.balance, 0);
      return { kind, items, total, meta: accountKinds[kind] };
    });

  const hasMulti = groups.some((g) => g.items.length > 1);

  return (
    <ul className="list card flush grouped-list" aria-label={t('Accounts')}>
      {groups.map(({ kind, items, total, meta }) => {
        const multi = items.length > 1;
        const open = multi && !!expanded[kind];
        if (!multi) {
          return (
            <li key={kind}>
              <a className="record" href={href('account', { id: items[0].id })}>
                <AccountMark account={items[0]} />
                <span className="grow account-name">{t(meta.label)}</span>
                <span className="amount">
                  <Figure amount={total} id={`group-${kind}`} />
                </span>
                {hasMulti && <span className="grouped-chevron-spacer" aria-hidden="true" />}
              </a>
            </li>
          );
        }
        return (
          <li key={kind}>
            <button
              type="button"
              className="record grouped-row"
              aria-expanded={open}
              onClick={() => setExpanded((e) => ({ ...e, [kind]: !e[kind] }))}
            >
              <AccountMark account={{ id: 0, color: meta.color, kind }} />
              <span className="grow account-name">
                {t(meta.label)}
                <span className="grouped-count"> · {items.length}</span>
              </span>
              <span className="amount">
                <Figure amount={total} id={`group-${kind}`} />
              </span>
              <Icon d={icons.chevron} className={open ? 'grouped-chevron open' : 'grouped-chevron'} />
            </button>
            {open && (
              <ul className="grouped-accounts">
                {items.map((a) => (
                  <li key={a.id}>
                    <a className="grouped-account" href={href('account', { id: a.id })}>
                      <AccountMark account={a} />
                      <span className="ellipsis grow">{a.name}</span>
                      <span className="amount">
                        <Figure amount={a.balance} id={`account-${a.id}`} />
                      </span>
                    </a>
                  </li>
                ))}
              </ul>
            )}
          </li>
        );
      })}
    </ul>
  );
}
