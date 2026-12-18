// Payments read from the phone's notifications, waiting for the user:
// confirm them one by one or all at once (which teaches the app the shop's
// category and the card's account), or fix them. A possible duplicate shows
// the record it matches, and can be deleted in one tap.
import { useEffect, useId, useRef, useState, type CSSProperties, type PointerEvent } from 'react';
import { api, errorMessage, type Transaction } from '../../api';
import { CategoryPicker } from '../../components/CategoryPicker';
import { TransactionForm } from '../../components/TransactionForm';
import { formatDay, formatTime } from '../../money';
import { href } from '../../router';
import { useRecords } from '../../useRecords';
import { CategoryIcon, Icon, icons } from '../../components/Icon';
import { useToast } from '../../toast';
import { useWallet } from '../../wallet';
import { t, t as tr, tn, tx } from '../../i18n';

/**
 * The payments waiting for a check. On its own (compact unset) it's a page;
 * in Activity (compact) it's the "N to check" section above the records,
 * and nothing at all when nothing is waiting.
 */
export function ReviewPage({
  compact = false,
  onChanged,
}: {
  compact?: boolean;
  /** After a payment here is confirmed, changed or deleted: Activity reloads its records. */
  onChanged?: () => void;
}) {
  const w = useWallet();
  const { records, reload: reloadReview } = useRecords({ status: 'review' });
  // A payment confirmed, deleted or edited here leaves "to check" and, in
  // Activity, joins (or leaves) the records below.
  const reload = async () => {
    await reloadReview();
    onChanged?.();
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

  const empty = records !== null && records.length === 0;
  // What the payments waiting add up to: spending less refunds.
  const waiting = (records ?? []).reduce((sum, t) => sum + (t.kind === 'income' ? t.amount : t.kind === 'expense' ? -t.amount : 0), 0);
  if (compact && (records === null || empty)) return null;
  return (
    <section className={compact ? 'stack to-check' : 'stack loose'} aria-label={compact ? t('Payments to review') : undefined}>
      {!compact && (
        <header className="stack tight">
          <h1>{t('To review')}</h1>
          <p className="muted lede">
            {t("Payments read from your phone's notifications. Pick a category and confirm; next time it's remembered.")}
          </p>
        </header>
      )}
      {error && (
        <p role="alert" className="error">
          {error}
        </p>
      )}
      {empty && (
        <div className="card stack empty">
          <span className="empty-mark" aria-hidden="true">
            <Icon d={icons.check} className="glyph" />
          </span>
          <h2>{t('All caught up.')}</h2>
          <p className="muted small">
            {tx('Payments from PayPay and Google Wallet appear here. Set up {notifications}.', {
              notifications: <a href={href('settings', { section: 'notifications' })}>{t('payment notifications')}</a>,
            })}
          </p>
        </div>
      )}

      {records && records.length > 0 && (
        <div className={compact ? 'card flush to-check-panel' : 'stack'}>
          {compact && (
            <h2 className="to-check-head">
              <span className="attention-dot" aria-hidden="true" />
              {t('{n} to check', { n: records.length })}
              {waiting !== 0 && <span className="to-check-total muted">{w.money(waiting, true)}</span>}
            </h2>
          )}
          {ready.length > 1 && (
            <div className="row wrap confirm-all">
              <span className="grow muted small">
                {ready.length === records.length
                  ? t('Every payment here has a category.')
                  : t('{ready} of {total} payments have a category. The rest stay for you.', { ready: ready.length, total: records.length })}
              </span>
              <button type="button" disabled={confirmingAll} onClick={confirmAll}>
                {t('Confirm {n} with a category', { n: ready.length })}
              </button>
            </div>
          )}
          <ul className={compact ? 'list review-list' : 'list card flush review-list'} aria-label={compact ? undefined : t('Payments to review')}>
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
        </div>
      )}

      {open && <TransactionForm record={open} onClose={() => setOpen(null)} onSaved={reload} />}
    </section>
  );
}

/**
 * One payment: pick a category and confirm in place, or open it to edit. A
 * possible duplicate shows the record it matches and can be deleted here.
 * Changing a category the shop's rule filled in asks whether to keep the new
 * one for the shop, so a one-off doesn't change every later payment there.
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
  const [busy, setBusy] = useState(false);
  const [picking, setPicking] = useState(false);
  const catValId = useId();
  const when = new Date(t.occurred_at);
  const title = t.payee || tr('Payment');

  async function confirm() {
    if (t.amount <= 0) {
      onEdit();
      return;
    }
    setBusy(true);
    try {
      await api.updateTransaction(t.id, {
        kind: t.kind,
        amount: t.amount,
        account_id: t.account_id,
        to_account_id: null,
        category_id: categoryId,
        occurred_at: t.occurred_at,
        payee: t.payee,
        note: t.note,
        status: 'confirmed',
        ...(overriding ? { remember } : {}),
      });
      await w.refresh();
      toast(tr('Confirmed {payee}', { payee: title }));
      onDone();
    } catch (err) {
      setError(errorMessage(err));
      setBusy(false);
    }
  }

  // No question first: the toast's Undo brings it back.
  async function remove(kind: 'duplicate' | 'discard' = 'duplicate') {
    setBusy(true);
    try {
      await api.deleteTransaction(t.id);
      await w.refresh();
      toast(
        kind === 'discard' ? tr("Didn't record {payee}", { payee: title }) : tr('Deleted {payee}', { payee: title }),
        { label: tr('Undo'), run: restore },
      );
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
  const cat = w.category(categoryId);
  const canConfirm = t.amount > 0 && !t.duplicate_of_id;
  // Confirming needs a category (a transfer has none): the button waits
  // for one, as swiping and "Confirm all" do.
  const needsCategory = t.kind !== 'transfer' && categoryId === null;
  // The card that paid, where it says more than the account's name.
  const paidWith = t.source_label && t.source_label !== w.account(t.account_id)?.name ? t.source_label : w.account(t.account_id)?.name;
  const swipe = useSwipe(
    canConfirm && !needsCategory && !busy ? () => confirm() : undefined,
    !t.duplicate_of_id && !busy ? () => remove('discard') : undefined,
  );
  return (
    <li className="review-item" aria-label={title}>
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
        <div className="review-row with-actions" {...swipe.handlers} style={swipe.style}>
          {needsCategory ? (
            // The shop's initial, so the row is recognisable before it has a category.
            <span className="cat-icon review-initial" aria-hidden="true">
              <span className="initial">{Array.from(title)[0]?.toUpperCase()}</span>
            </span>
          ) : (
            <CategoryIcon icon={cat?.icon} name={cat?.name} color={cat?.color} payee={cat ? undefined : t.payee} />
          )}
          <div className="grow review-main">
            <button type="button" className="review-title" onClick={onEdit}>
              {title}
            </button>
            <span className="review-when muted small">
              {formatDay(when)} {formatTime(when)}
            </span>
          </div>
          <span className="record-side">
            <strong className={`amount ${t.kind}`}>
              {t.amount > 0 ? w.money(t.kind === 'income' ? t.amount : -t.amount, true) : tr('Amount?')}
            </strong>
            <span className="muted small">{paidWith}</span>
          </span>
          <span className="review-actions">
            <button
              type="button"
              className={needsCategory ? 'chip-select attention' : 'chip-select'}
              aria-label={tr('Category for {name}', { name: title })}
              aria-haspopup="dialog"
              aria-describedby={catValId}
              onClick={() => setPicking(true)}
            >
              <span id={catValId} className="ellipsis">
                {cat ? cat.name : tr('Category')}
              </span>
            </button>
            {!needsCategory && (
              <button type="button" className="small-button" disabled={busy} onClick={() => confirm()}>
                {tr('Confirm')}
              </button>
            )}
            {!t.duplicate_of_id && (
              <button type="button" className="link review-dismiss" disabled={busy} onClick={() => remove('discard')}>
                {tr("Don't record")}
              </button>
            )}
          </span>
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
          onPick={(c) => onPick(c.id)}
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
