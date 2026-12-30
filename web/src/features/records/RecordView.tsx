// A record, opened: what it was, what else the user spent there, and the few
// things to do with it. Editing the rest of it is behind the pencil.
import { useEffect, useState, type CSSProperties, type FormEvent } from 'react';
import { api, errorMessage, type Category, type Shop, type Transaction, type TransactionInput } from '../../api';
import { CategoryGrid } from '../../components/CategoryGrid';
import { Dialog } from '../../components/Dialog';
import { Flow, FlowLayout } from '../../components/Flow';
import { CategoryIcon, Icon, icons } from '../../components/Icon';
import { OneOrAll } from '../../components/OneOrAll';
import { TransactionForm } from '../../components/TransactionForm';
import { useHabits } from '../../habits';
import { t, tn } from '../../i18n';
import { locale } from '../../language';
import { formatDay, formatMonthShort, formatTime, parseDay } from '../../money';
import { useMoving } from '../../motion';
import { useToast } from '../../toast';
import { useWallet } from '../../wallet';

interface Props {
  record: Transaction;
  onClose: () => void;
  /** After it changed or went, so the page can reload. */
  onSaved: () => void;
}

/** A record the way it's opened: one still to check, or not sent yet, straight to its form. */
export function RecordView(props: Props) {
  if (props.record.status === 'review' || props.record.unsent) return <TransactionForm {...props} />;
  return <Opened {...props} />;
}

const inputOf = (r: Transaction): TransactionInput => ({
  kind: r.kind,
  amount: r.amount,
  account_id: r.account_id,
  to_account_id: r.to_account_id,
  category_id: r.category_id,
  occurred_at: r.occurred_at,
  payee: r.payee,
  note: r.note,
  status: r.status,
});

function Opened({ record, onClose, onSaved }: Props) {
  const w = useWallet();
  const toast = useToast();
  const habits = useHabits();
  const [r, setR] = useState(record);
  const [open, setOpen] = useState<'edit' | 'category' | 'note' | null>(null);
  // Changed here, and the shop's other records aren't there.
  const [asking, setAsking] = useState<{ to: Category; others: number } | null>(null);
  const shop = useShop(r);
  const cat = w.category(r.category_id);
  const fund = r.fund_id ? w.funds?.find((f) => f.id === r.fund_id) : undefined;
  const from = w.account(r.account_id);
  const at = new Date(r.occurred_at);
  const title = fund?.name ?? (r.kind === 'transfer' ? t('To {account}', { account: w.account(r.to_account_id)?.name ?? '?' }) : r.payee || cat?.name || (r.kind === 'income' ? t('Income') : t('Expense')));

  async function save(change: Partial<TransactionInput>) {
    const saved = await api.updateTransaction(r.id, { ...inputOf(r), ...change });
    setR(saved);
    await w.refresh();
    onSaved();
  }

  async function changeCategory(c: Category | null) {
    setOpen(null);
    const others = shop && c ? shop.records - 1 - (shop.categories.find((x) => x.category_id === c.id)?.count ?? 0) : 0;
    const before = r.category_id;
    try {
      // The shop's rule changes only once they've said so, or when this is all there is.
      await save({ category_id: c?.id ?? null, ...(others > 0 ? { remember: false } : {}) });
      if (c && others > 0) setAsking({ to: c, others });
      else toast(t('Saved'), { label: t('Undo'), run: () => save({ category_id: before, remember: false }).catch((err) => toast(errorMessage(err))) });
    } catch (err) {
      toast(errorMessage(err));
    }
  }

  async function changeAll(c: Category) {
    try {
      const { changed } = await api.fileShop(r.payee, c.id);
      await w.refresh();
      onSaved();
      toast(tn(changed + 1, '{n} payment under {category}', '{n} payments under {category}', { category: c.name }));
    } catch (err) {
      toast(errorMessage(err));
    }
  }

  return (
    <Flow label={title} onClose={onClose}>
      {(close) => (
        <FlowLayout
          onBack={close}
          action={
            <button type="button" className="round" aria-label={t('Edit record')} onClick={() => setOpen('edit')}>
              <Icon d={icons.edit} />
            </button>
          }
        >
          <div className="payment">
            {r.kind === 'transfer' ? (
              <span className="cat-icon transfer large" aria-hidden="true">
                <Icon d={icons.transfer} className="glyph" />
              </span>
            ) : (
              <span className="cat-large">
                <CategoryIcon icon={cat?.icon} name={cat?.name} color={cat?.color} payee={r.payee} />
              </span>
            )}
            <h1>{title}</h1>
            <strong className={`check-amount ${r.kind}`}>{w.money(r.amount, r.kind === 'income')}</strong>
            <span className="muted">{[`${formatDay(at)} ${formatTime(at)}`, from?.name].filter(Boolean).join(', ')}</span>
            {r.tags.length > 0 && (
              <span className="record-tags" aria-label={t('Tags')}>
                {r.tags.map((tag) => (
                  <span key={tag} className="tag-label">
                    #{tag}
                  </span>
                ))}
              </span>
            )}
            <div className="add-chips">
              {r.kind !== 'transfer' && (
                <button type="button" className="pill" aria-haspopup="dialog" aria-label={t('Category: {name}', { name: cat?.name ?? t('None') })} onClick={() => setOpen('category')}>
                  <span className="ellipsis">{cat?.name ?? t('Choose a category')}</span>
                  <Icon d={icons.expand} className="inline-icon" />
                </button>
              )}
              <button type="button" className="pill" aria-haspopup="dialog" aria-label={r.note ? t('Note: {note}', { note: r.note }) : undefined} onClick={() => setOpen('note')}>
                <span className="ellipsis">{r.note || t('Add a note')}</span>
              </button>
            </div>
          </div>
          {shop && shop.records > 1 && <AtShop key={shop.payee} shop={shop} r={r} color={cat?.color} onOpen={setR} />}
          {open === 'edit' && (
            <TransactionForm
              record={r}
              onClose={() => setOpen(null)}
              onSaved={() => {
                onSaved();
                close();
              }}
            />
          )}
          {open === 'note' && <NoteSheet note={r.note} onSave={(note) => save({ note })} onClose={() => setOpen(null)} />}
          {open === 'category' && r.kind !== 'transfer' && (
            <Dialog title={t('Change to')} className="change-to" onClose={() => setOpen(null)}>
              <CategoryGrid kind={r.kind} habits={habits} without={r.category_id} none onPick={changeCategory} />
            </Dialog>
          )}
          {asking && (
            <OneOrAll
              question={tn(asking.others, '{category} for the other one too?', '{category} for the other {n} too?', { category: asking.to.name })}
              payee={r.payee}
              onAnswer={(all) => all && changeAll(asking.to)}
              onClose={() => setAsking(null)}
            />
          )}
        </FlowLayout>
      )}
    </Flow>
  );
}

function useShop(r: Transaction): Shop | null {
  const [shop, setShop] = useState<Shop | null>(null);
  const { payee, kind, category_id } = r;
  useEffect(() => {
    if (!payee || kind === 'transfer') return setShop(null);
    let stale = false;
    api.shop(payee, kind).then((s) => !stale && setShop(s), () => {});
    return () => {
      stale = true;
    };
  }, [payee, kind, category_id]);
  return shop;
}

/** This month at the shop, beside the five before it, and the recent times there. */
function AtShop({ shop, r, color, onOpen }: { shop: Shop; r: Transaction; color?: string; onOpen: (r: Transaction) => void }) {
  const w = useWallet();
  const initial = () => {
    const d = new Date(r.occurred_at);
    const ym = `${d.getFullYear()}-${String(d.getMonth() + 1).padStart(2, '0')}`;
    const found = shop.months.findIndex((m) => m.month === ym);
    return found >= 0 ? found : shop.months.length - 1;
  };
  const [chosen, setChosen] = useState(initial);
  useEffect(() => {
    setChosen(initial());
  }, [r.id, shop.months]);
  const selected = shop.months[chosen] ?? shop.months[shop.months.length - 1];
  const most = Math.max(...shop.months.map((m) => m.amount), 1);
  const monthOf = (m: string) => parseDay(`${m}-01`);
  const { at } = useMoving('shop', 1, 0, 600);
  const month = monthOf(selected.month).toLocaleDateString(locale(), { month: 'long' });
  return (
    <>
      <section className="card at-shop" aria-label={r.kind === 'income' ? month : t('Here in {month}', { month })}>
        <div className="at-shop-head">
          <span>
            <strong className="block">{r.kind === 'income' ? month : t('Here in {month}', { month })}</strong>
            <span className="at-shop-sum">{w.money(selected.amount)}</span>
          </span>
          <span className="muted">{tn(selected.count, '{n} payment', '{n} payments')}</span>
        </div>
        <ul className="month-bars" style={{ '--cc': color } as CSSProperties}>
          {shop.months.map((m, i) => {
            const on = i === chosen;
            return (
              <li key={m.month} className={on ? 'on' : ''}>
                <button
                  type="button"
                  aria-pressed={on}
                  aria-label={`${monthOf(m.month).toLocaleDateString(locale(), { month: 'long' })}: ${w.money(m.amount)}`}
                  onClick={() => setChosen(i)}
                >
                  <span className="month-bar">
                    <span style={{ height: `max(4px, ${(m.amount / most) * 100}%)`, transform: `scaleY(${at})`, transitionDelay: `${i * 30}ms` }} />
                  </span>
                  <span aria-hidden="true">{formatMonthShort(monthOf(m.month))}</span>
                </button>
              </li>
            );
          })}
        </ul>
      </section>
      {shop.latest.length > 0 && (
        <ul className="list card flush plain-rows visits" style={{ '--cc': color } as CSSProperties} aria-label={t('Times here')}>
          {shop.latest.map((x) => {
            const current = x.id === r.id;
            return (
              <li key={x.id}>
                <button type="button" className={current ? 'record current' : 'record'} aria-current={current ? 'true' : undefined} onClick={() => !current && onOpen(x)}>
                  <span className="grow visit-day">
                    {current && <span className="visit-now" aria-hidden="true" />}
                    {formatDay(new Date(x.occurred_at))}
                  </span>
                  <span className={`amount ${x.kind}`}>{w.money(x.amount, x.kind === 'income')}</span>
                </button>
              </li>
            );
          })}
        </ul>
      )}
    </>
  );
}

function NoteSheet({ note, onSave, onClose }: { note: string; onSave: (note: string) => Promise<void>; onClose: () => void }) {
  const [text, setText] = useState(note);
  const [error, setError] = useState('');
  async function save(e: FormEvent) {
    e.preventDefault();
    try {
      if (text.trim() !== note) await onSave(text.trim());
      onClose();
    } catch (err) {
      setError(errorMessage(err));
    }
  }
  return (
    <Dialog title={t('Note')} onClose={onClose}>
      <form className="stack" onSubmit={save}>
        <input value={text} maxLength={500} data-autofocus aria-label={t('Note')} onChange={(e) => setText(e.target.value)} />
        {error && (
          <p role="alert" className="error">
            {error}
          </p>
        )}
        <button type="submit" className="cta">
          {t('Save')}
        </button>
      </form>
    </Dialog>
  );
}
