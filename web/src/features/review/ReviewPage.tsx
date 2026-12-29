// Payments read from the phone's notifications, waiting for the user, above
// Activity's records: file each with one tap (which teaches the app the shop's
// category and the card's account), confirm the ones it knew all at once, or
// fix them. A possible duplicate shows the record it matches, and can be
// deleted in one tap.
import { useEffect, useRef, useState, type CSSProperties, type PointerEvent } from 'react';
import { api, errorMessage, type Transaction } from '../../api';
import { CategoryPicker } from '../../components/CategoryPicker';
import { TransactionForm } from '../../components/TransactionForm';
import { formatDay, formatTime } from '../../money';
import { slideAway } from '../../motion';
import { useRecords } from '../../useRecords';
import { CategoryIcon, Icon, icons } from '../../components/Icon';
import { useToast } from '../../toast';
import { useWallet } from '../../wallet';
import { t, t as tr, tn } from '../../i18n';

/** The payments waiting for a check: "N to check", or nothing at all when nothing is waiting. */
export function ReviewPage({
  onChanged,
}: {
  /** After a payment here is confirmed, changed or deleted: Activity reloads its records. */
  onChanged: () => void;
}) {
  const w = useWallet();
  const { records, reload: reloadReview } = useRecords({ status: 'review' });
  // A payment confirmed, deleted or edited here leaves "to check" and joins
  // (or leaves) the records.
  const reload = async () => {
    await reloadReview();
    onChanged();
  };
  const [open, setOpen] = useState<Transaction | null>(null);
  const [error, setError] = useState('');
  // Categories picked here but not confirmed yet, by record.
  const [picked, setPicked] = useState<Record<number, number | null>>({});
  const [confirmingAll, setConfirmingAll] = useState(false);
  const toast = useToast();
  // Records that possible duplicates match, by ID.
  const [matches, setMatches] = useState<Map<number, Transaction>>(new Map());

  // A duplicate is flagged when it's within a day of the record it matches:
  // fetch the days around the flagged ones, with a day to spare in case the
  // match was moved since.
  useEffect(() => {
    const times = (records ?? []).filter((t) => t.duplicate_of_id).map((t) => new Date(t.occurred_at).getTime());
    if (times.length === 0) return;
    const day = 86_400_000;
    api.transactions({ from: new Date(Math.min(...times) - 2 * day), to: new Date(Math.max(...times) + 2 * day) }).then(
      (list) => setMatches(new Map(list.map((t) => [t.id, t]))),
      () => {},
    );
  }, [records]);

  const categoryOf = (t: Transaction) => (t.id in picked ? picked[t.id] : t.category_id);
  // What "Confirm all" confirms: what the server's bulk confirm accepts.
  const ready = (records ?? []).filter((t) => t.amount > 0 && !t.duplicate_of_id && t.kind !== 'transfer' && categoryOf(t) !== null);

  async function confirmAll() {
    setConfirmingAll(true);
    setError('');
    try {
      // Categories picked here first, one request per category.
      const changed = new Map<number, number[]>();
      for (const t of ready) {
        const c = categoryOf(t)!;
        if (c !== t.category_id) changed.set(c, [...(changed.get(c) ?? []), t.id]);
      }
      for (const [category_id, ids] of changed) await api.bulkTransactions({ ids, action: 'categorize', category_id });
      const { changed: n } = await api.bulkTransactions({ ids: ready.map((t) => t.id), action: 'confirm' });
      toast(tn(n, 'Confirmed {n} payment', 'Confirmed {n} payments'));
      setPicked({});
      await Promise.all([reload(), w.refresh()]);
    } catch (err) {
      setError(errorMessage(err));
    } finally {
      setConfirmingAll(false);
    }
  }

  if (records === null || records.length === 0) return null;
  // What the payments waiting add up to: spending less refunds.
  const waiting = records.reduce((sum, t) => sum + (t.kind === 'income' ? t.amount : t.kind === 'expense' ? -t.amount : 0), 0);
  return (
    <section className="to-check" aria-label={t('Payments to review')}>
      <div className="to-check-head">
        <h2>{t('{n} to check', { n: records.length })}</h2>
        {waiting !== 0 && <span className="to-check-total">{w.money(waiting, true)}</span>}
      </div>
      {error && (
        <p role="alert" className="error">
          {error}
        </p>
      )}
      {ready.length > 1 && (
        <button type="button" className="confirm-all" disabled={confirmingAll} onClick={confirmAll}>
          {ready.length === records.length ? t('Confirm all {n}', { n: ready.length }) : t('Confirm {n} with a category', { n: ready.length })}
        </button>
      )}
      <ul className="review-list">
        {records.map((t) => (
          <ReviewItem
            key={t.id}
            t={t}
            categoryId={categoryOf(t)}
            match={t.duplicate_of_id ? matches.get(t.duplicate_of_id) : undefined}
            onPick={(id) => setPicked((p) => ({ ...p, [t.id]: id }))}
            onEdit={() => setOpen(t)}
            onDone={reload}
          />
        ))}
      </ul>
      {open && <TransactionForm record={open} onClose={() => setOpen(null)} onSaved={reload} />}
    </section>
  );
}

/**
 * One payment. The button is the category it goes under: what's learned for
 * the shop, else the server's suggestion, and a tap files it there. Other
 * picks another, which files it too, unless that goes against what the shop's
 * rule filled in: then it first asks whether to keep the new one for the
 * shop, so a one-off doesn't change every later payment there. A possible
 * duplicate shows the record it matches and can be deleted here.
 */
function ReviewItem({
  t,
  categoryId,
  match,
  onPick,
  onEdit,
  onDone,
}: {
  t: Transaction;
  categoryId: number | null;
  /** The record this may duplicate, once it's loaded. */
  match?: Transaction;
  onPick: (id: number | null) => void;
  onEdit: () => void;
  onDone: () => void;
}) {
  const w = useWallet();
  const toast = useToast();
  const [remember, setRemember] = useState(false);
  const [error, setError] = useState('');
  const overriding = t.payee !== '' && t.category_id !== null && categoryId !== null && categoryId !== t.category_id;
  // What the button files it under.
  const offered = categoryId ?? (t.suggested_category_id && w.category(t.suggested_category_id) ? t.suggested_category_id : null);
  const [busy, setBusy] = useState(false);
  const [picking, setPicking] = useState(false);
  const when = new Date(t.occurred_at);
  const title = t.payee || tr('Payment');

  const row = useRef<HTMLLIElement>(null);

  async function confirm(category = offered) {
    if (t.amount <= 0) {
      onEdit();
      return;
    }
    const record = {
      kind: t.kind,
      amount: t.amount,
      account_id: t.account_id,
      to_account_id: null,
      occurred_at: t.occurred_at,
      payee: t.payee,
      note: t.note,
    };
    setBusy(true);
    try {
      await api.updateTransaction(t.id, { ...record, category_id: category, status: 'confirmed', ...(overriding ? { remember } : {}) });
      const name = w.category(category)?.name;
      toast(name ? tr('{payee} is under {category}', { payee: title, category: name }) : tr('Confirmed {payee}', { payee: title }), {
        label: tr('Undo'),
        run: async () => {
          try {
            await api.updateTransaction(t.id, { ...record, category_id: t.category_id, status: 'review' });
            // What this tap taught about the shop goes too.
            if (t.payee && t.category_id === null) await api.deletePayeeRule(t.payee).catch(() => {});
            await w.refresh();
            onDone();
          } catch (err) {
            toast(errorMessage(err));
          }
        },
      });
      await Promise.all([slideAway(row.current), w.refresh()]);
      onDone();
    } catch (err) {
      setError(errorMessage(err));
      setBusy(false);
    }
  }

  // No question first here either: the toast's Undo brings it back.
  async function remove(kind: 'duplicate' | 'discard' = 'duplicate') {
    setBusy(true);
    try {
      await api.deleteTransaction(t.id);
      toast(
        kind === 'discard' ? tr("Didn't record {payee}", { payee: title }) : tr('Deleted {payee}', { payee: title }),
        { label: tr('Undo'), run: restore },
      );
      await Promise.all([slideAway(row.current, -1), w.refresh()]);
      onDone();
    } catch (err) {
      setError(errorMessage(err));
      setBusy(false);
    }
  }

  async function restore() {
    try {
      await api.restoreTransactions([t.id]);
      await w.refresh();
      toast(tr('Record restored'));
      onDone();
    } catch (err) {
      toast(tr("Couldn't restore: {error}", { error: errorMessage(err) }));
    }
  }

  const matchedAt = match && new Date(match.occurred_at);
  const cat = w.category(offered);
  const canConfirm = t.amount > 0 && !t.duplicate_of_id;
  // Filing needs a category (a transfer has none): without one, only Choose.
  const needsCategory = t.kind !== 'transfer' && offered === null;
  // The card that paid, where it says more than the account's name (an email's sender doesn't).
  const account = w.account(t.account_id);
  const paidWith = t.source_label && t.source_label !== account?.name && !t.source_label.includes('@') ? t.source_label : account?.name;
  const swipe = useSwipe(
    canConfirm && !needsCategory && !busy ? () => confirm() : undefined,
    !t.duplicate_of_id && !busy ? () => remove('discard') : undefined,
  );
  return (
    <li className="review-item" aria-label={title} ref={row}>
      <div className="review-swipe">
        <span
          className={swipe.dx < 0 ? 'review-behind dismiss' : 'review-behind'}
          aria-hidden="true"
          style={{ opacity: swipe.reveal }}
        >
          {swipe.dx < 0 ? (
            <>
              {tr("Don't record")}
              <Icon d={icons.close} className="glyph" />
            </>
          ) : (
            <>
              <Icon d={icons.check} className="glyph" />
              {tr('Confirm')}
            </>
          )}
        </span>
        <div className="review-row" {...swipe.handlers} style={swipe.style}>
          <div className="review-what">
            <div className="review-main">
              <button type="button" className="review-title" onClick={onEdit}>
                {title}
              </button>
              <span className="muted small">
                {formatDay(when)} {formatTime(when)}
              </span>
            </div>
            <span className="record-side">
              <strong className={`amount ${t.kind}`}>
                {t.amount > 0 ? w.money(t.kind === 'income' ? t.amount : -t.amount, true) : tr('Amount?')}
              </strong>
              <span className="muted small">
                {account && <span className="mini-card" style={{ '--c': account.color } as CSSProperties} aria-hidden="true" />}
                {paidWith}
              </span>
            </span>
          </div>
          <div className="review-actions">
            {!needsCategory && (
              <button
                type="button"
                className="pick"
                disabled={busy}
                aria-label={cat ? tr('File {name} under {category}', { name: title, category: cat.name }) : undefined}
                onClick={() => confirm()}
              >
                {cat && <CategoryIcon icon={cat.icon} name={cat.name} color={cat.color} size="small" />}
                <span className="ellipsis">{cat ? cat.name : tr('Confirm')}</span>
              </button>
            )}
            {t.kind !== 'transfer' && (
              <button
                type="button"
                className="pick"
                disabled={busy}
                aria-label={tr('Category for {name}', { name: title })}
                aria-haspopup="dialog"
                onClick={() => setPicking(true)}
              >
                {needsCategory ? tr('Choose a category') : tr('Other')}
              </button>
            )}
            {!t.duplicate_of_id && (
              <button type="button" className="link review-dismiss" disabled={busy} onClick={() => remove('discard')}>
                {tr("Don't record")}
              </button>
            )}
          </div>
        </div>
      </div>
      {t.note && <span className="small muted review-note">{t.note}</span>}
      {t.duplicate_of_id && (
        <div className="notice warn small duplicate" role="status">
          <span className="grow">
            {match && matchedAt ? (
              <>
                {tr('Possible duplicate of a record you already have:')}
                <span className="block">
                  <strong>{match.payee || tr('Payment')}</strong> · {w.money(match.kind === 'income' ? match.amount : -match.amount, true)} ·{' '}
                  {formatDay(matchedAt)} {formatTime(matchedAt)} · {w.account(match.account_id)?.name}
                </span>
              </>
            ) : (
              tr('Possible duplicate: you already have a record of this amount around this time.')
            )}
          </span>
          <button type="button" className="secondary" disabled={busy} onClick={() => remove('duplicate')}>
            {tr('Delete duplicate')}
          </button>
        </div>
      )}
      {overriding && (
        <label className="check small review-note">
          {/* Short on screen: the category is on the button above, and the shop is the row's title. */}
          <input
            type="checkbox"
            checked={remember}
            onChange={(e) => setRemember(e.target.checked)}
            aria-label={tr('Use {category} for {payee} from now on, instead of {old}', {
              category: w.category(categoryId)?.name ?? '',
              payee: t.payee,
              old: w.category(t.category_id)?.name ?? '',
            })}
          />
          {tr('Remember for this shop')}
        </label>
      )}
      {error && (
        <p role="alert" className="error review-note">
          {error}
        </p>
      )}
      {picking && (
        <CategoryPicker
          categories={w.categories}
          kind={t.kind === 'transfer' ? undefined : t.kind}
          selected={categoryId}
          title={tr('Category for {name}', { name: title })}
          onPick={(c) => (t.category_id !== null && t.payee !== '' && c.id !== t.category_id ? onPick(c.id) : confirm(c.id))}
          onClose={() => setPicking(false)}
        />
      )}
    </li>
  );
}

/**
 * Swipe a row right to confirm it or left not to record it (touch only: a
 * mouse and keyboard use the buttons). Past the point where letting go acts,
 * the row slides out and acts; short of it, the row springs back.
 */
function useSwipe(onConfirm: (() => void) | undefined, onDismiss?: (() => void) | undefined) {
  const [dx, setDx] = useState(0);
  const [dragging, setDragging] = useState(false);
  const start = useRef<{ x: number; y: number; id: number; horizontal: boolean | null } | null>(null);
  const past = useRef(false);
  const dir = useRef<'confirm' | 'dismiss' | null>(null);
  const threshold = 96;

  const handlers =
    onConfirm || onDismiss
      ? {
          onPointerDown: (e: PointerEvent) => {
            if (e.pointerType !== 'touch') return;
            start.current = { x: e.clientX, y: e.clientY, id: e.pointerId, horizontal: null };
            past.current = false;
            dir.current = null;
          },
          onPointerMove: (e: PointerEvent) => {
            const s = start.current;
            if (!s || s.id !== e.pointerId) return;
            const x = e.clientX - s.x;
            const y = e.clientY - s.y;
            // Decide once whether this is a swipe or a scroll.
            if (s.horizontal === null && Math.abs(x) + Math.abs(y) > 8) s.horizontal = Math.abs(x) > Math.abs(y);
            if (!s.horizontal) return;
            setDragging(true);
            let d = 0;
            if (x > 0 && onConfirm) {
              d = x;
              dir.current = 'confirm';
            } else if (x < 0 && onDismiss) {
              d = x;
              dir.current = 'dismiss';
            } else {
              dir.current = null;
            }
            setDx(d);
            const crossed = Math.abs(d) >= threshold;
            if (crossed !== past.current) past.current = crossed;
          },
          onPointerUp: () => {
            const go = past.current ? dir.current : null;
            start.current = null;
            dir.current = null;
            setDragging(false);
            if (go === 'confirm') {
              setDx(480);
              onConfirm?.();
            } else if (go === 'dismiss') {
              setDx(-480);
              onDismiss?.();
            } else {
              setDx(0);
            }
          },
          onPointerCancel: () => {
            start.current = null;
            dir.current = null;
            setDragging(false);
            setDx(0);
          },
        }
      : {};
  return {
    handlers,
    dx,
    reveal: Math.min(Math.abs(dx) / threshold, 1),
    style: {
      transform: dx ? `translateX(${dx}px)` : undefined,
      transition: dragging ? 'none' : 'transform 0.25s cubic-bezier(0.2, 0.8, 0.2, 1)',
    } as CSSProperties,
  };
}
