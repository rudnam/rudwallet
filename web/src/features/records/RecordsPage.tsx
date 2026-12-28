// All records, a month at a time, with filters; a search, or a tag, looks
// through every month. Records can be chosen to delete, categorise, move or
// tag many at once.
import { useEffect, useId, useRef, useState, type ReactNode } from 'react';
import { categoryPath } from '../../categories';
import { api, errorMessage, type BulkChange, type CategoryKind, type Tag, type Transaction, type TransactionFilter } from '../../api';
import { CategoryPicker } from '../../components/CategoryPicker';
import { Icon, icons } from '../../components/Icon';
import { cleanTag } from '../../components/TagField';
import { TransactionForm } from '../../components/TransactionForm';
import { TransactionList } from '../../components/TransactionList';
import { addMonths, formatMonth, monthStart } from '../../money';
import { navigate, type Route } from '../../router';
import { useToast } from '../../toast';
import { useRecords } from '../../useRecords';
import { useWallet } from '../../wallet';
import { t, tn } from '../../i18n';

/** The most records the server sends at once (maxList in internal/wallet). */
const maxRecords = 2000;

export function RecordsPage({
  route,
  title = t('Records'),
  above,
  hideReview = false,
}: {
  route: Route;
  title?: string;
  /**
   * Shown under the filters, above the summary: Activity's "to check". It gets
   * reload, to call when it changes records, so a payment confirmed there joins
   * the list at once.
   */
  above?: (reload: () => void) => ReactNode;
  /** Leave out records waiting for review (Activity shows them in "to check"). */
  hideReview?: boolean;
}) {
  const w = useWallet();
  const p = route.params;
  const monthParam = p.get('month'); // YYYY-MM
  const month = monthParam ? new Date(Number(monthParam.slice(0, 4)), Number(monthParam.slice(5, 7)) - 1, 1) : monthStart(new Date());
  const account = Number(p.get('account')) || undefined;
  const categoryParam = p.get('category');
  const category = categoryParam === 'none' ? 'none' : Number(categoryParam) || undefined;
  const search = p.get('q') ?? '';
  const tag = p.get('tag') ?? '';
  const everyMonth = !!(search || tag);
  const [tags, setTags] = useState<Tag[]>(() => api.seen.tags() ?? []);
  const [q, setQ] = useState(search);
  const [open, setOpen] = useState<Transaction | null>(null);
  const [pickingFilter, setPickingFilter] = useState(false);
  const [showSearch, setShowSearch] = useState(() => !!(search || p.has('search')));
  const [showFilters, setShowFilters] = useState(() => !!(account || category !== undefined || tag));
  const filterValId = useId();
  // While choosing records: the chosen IDs.
  const [selected, setSelected] = useState<Set<number> | null>(null);
  const hasActiveFilter = !!(account || category !== undefined || tag);

  const filterKey = p.toString();
  const filter: TransactionFilter = {
    account_id: account,
    category_id: category,
    // A main category lists its subcategories' records too.
    with_subcategories: typeof category === 'number' || undefined,
    q: search || undefined,
    tag: tag || undefined,
  };
  const { records, error, loading, reload } = useRecords({
    from: everyMonth ? undefined : month,
    to: everyMonth ? undefined : addMonths(month, 1),
    ...filter,
  });

  // Once a month is in, the months either side load too, so stepping to them is instant.
  const loaded = records !== null;
  useEffect(() => {
    if (!loaded || everyMonth) return;
    for (const m of [addMonths(month, -1), addMonths(month, 1)])
      if (m <= new Date()) api.prefetch.transactions({ from: m, to: addMonths(m, 1), ...filter });
    // filterKey holds the month and the filter.
  }, [loaded, filterKey]);

  // The tags to filter by; they change as records are tagged.
  useEffect(() => {
    api.tags().then(setTags, () => {});
  }, [records]);

  // A different month or filter starts the choice afresh.
  useEffect(() => setSelected((s) => (s ? new Set() : s)), [filterKey]);
  // Records that leave the list (moved to an account not shown) leave the choice.
  useEffect(() => setSelected((s) => (s && records ? new Set(records.filter((t) => s.has(t.id)).map((t) => t.id)) : s)), [records]);

  function set(changes: Record<string, string | number | undefined>) {
    const next: Record<string, string | number> = {};
    for (const [k, v] of p.entries()) next[k] = v;
    for (const [k, v] of Object.entries(changes)) {
      if (v === undefined || v === '') delete next[k];
      else next[k] = v;
    }
    navigate('records', next);
  }
  const ym = (d: Date) => `${d.getFullYear()}-${String(d.getMonth() + 1).padStart(2, '0')}`;
  const currentYm = ym(month);
  const isCurrentMonth = !everyMonth && currentYm === ym(monthStart(new Date()));
  const nonMonthKey = `${account ?? ''}|${category ?? ''}|${search}|${tag}`;
  const viewKey = `${currentYm}-${nonMonthKey}`;
  const [shownMeta, setShownMeta] = useState(() => ({ key: viewKey, ym: currentYm, filter: nonMonthKey }));
  if (!loading && shownMeta.key !== viewKey) {
    setShownMeta({ key: viewKey, ym: currentYm, filter: nonMonthKey });
  }
  const prevTitleRef = useRef<{ ym: string; filter: string } | null>(null);
  const titleStepClass = (() => {
    const prev = prevTitleRef.current;
    if (!prev || (prev.ym === currentYm && prev.filter === nonMonthKey)) return '';
    if (prev.filter === nonMonthKey) return currentYm > prev.ym ? 'step-in-right' : 'step-in-left';
    return 'step-in-fade';
  })();
  useEffect(() => {
    prevTitleRef.current = { ym: currentYm, filter: nonMonthKey };
  }, [currentYm, nonMonthKey]);

  const prevStepRef = useRef<{ key: string; ym: string; filter: string } | null>(null);
  const stepClass = (() => {
    const prev = prevStepRef.current;
    if (!prev || prev.key === shownMeta.key) return '';
    if (prev.filter === shownMeta.filter) return shownMeta.ym > prev.ym ? 'step-in-right' : 'step-in-left';
    return 'step-in-fade';
  })();
  useEffect(() => {
    prevStepRef.current = shownMeta;
  }, [shownMeta]);

  const confirmed = (records ?? []).filter((t) => t.status === 'confirmed');
  const shown = records && hideReview ? records.filter((t) => t.status !== 'review') : records;
  const out = confirmed.filter((t) => t.kind === 'expense').reduce((s, t) => s + t.amount, 0);
  const inc = confirmed.filter((t) => t.kind === 'income').reduce((s, t) => s + t.amount, 0);

  const figures = (
    <p className="figs">
      <span>
        <span className="muted small">{t('Spent')}</span>
        <strong>{w.money(out)}</strong>
      </span>
      {inc > 0 && (
        <>
          <span>
            <span className="muted small">{t('Income')}</span>
            <strong className="income">{w.money(inc)}</strong>
          </span>
          <span>
            <span className="muted small">{t('Net')}</span>
            <strong>{w.money(inc - out, true)}</strong>
          </span>
        </>
      )}
    </p>
  );

  return (
    <section className="stack wide">
      <header className="page-head">
        <h1>{title}</h1>
        <div className="tools">
          <button
            type="button"
            className={showSearch ? 'icon-button on' : 'icon-button'}
            aria-label={t('Search')}
            aria-expanded={showSearch}
            onClick={() => setShowSearch((s) => !s)}
          >
            <Icon d={icons.search} />
          </button>
          <button
            type="button"
            className={showFilters ? 'icon-button on' : 'icon-button'}
            aria-label={t('Filters')}
            aria-expanded={showFilters}
            onClick={() => setShowFilters((s) => !s)}
          >
            <Icon d={icons.filter} />
            {hasActiveFilter && !showFilters && <span className="icon-button-dot" aria-hidden="true" />}
          </button>
          <button
            type="button"
            className={records && records.length > 0 ? 'text-button select-toggle' : 'text-button select-toggle invisible'}
            tabIndex={records && records.length > 0 ? undefined : -1}
            aria-hidden={records && records.length > 0 ? undefined : true}
            onClick={() => records && records.length > 0 && setSelected(selected ? null : new Set())}
          >
            {selected ? t('Done') : t('Select')}
          </button>
        </div>
      </header>
      {(showSearch || search) && (
        <form
          className="search-bar panel-reveal"
          role="search"
          onSubmit={(e) => {
            e.preventDefault();
            set({ q });
          }}
        >
          <input type="search" aria-label={t('Search records')} placeholder={t('Search')} value={q} onChange={(e) => setQ(e.target.value)} />
        </form>
      )}
      {(showFilters || hasActiveFilter) && (
        <div className="stack panel-reveal">
          <div className="filters two">
            <select aria-label={t('Account')} className={account ? 'set' : undefined} value={account ?? ''} onChange={(e) => set({ account: e.target.value })}>
              <option value="">{t('Account')}</option>
              {w.accounts.map((a) => (
                <option key={a.id} value={a.id}>
                  {a.name}
                </option>
              ))}
            </select>
            <button
              type="button"
              aria-label={t('Category')}
              aria-haspopup="dialog"
              aria-describedby={filterValId}
              className={category ? 'filter-trigger set' : 'filter-trigger'}
              onClick={() => setPickingFilter(true)}
            >
              <span id={filterValId} className="ellipsis">
                {category === undefined ? t('Category') : category === 'none' ? t('No category') : (categoryPath(category, w.categories) ?? t('Category'))}
              </span>
            </button>
            {pickingFilter && (
              <CategoryPicker
                categories={w.categories}
                selected={typeof category === 'number' ? category : null}
                title={t('Category')}
                mainTakesInSubs
                extras={[
                  { label: t('All categories'), selected: category === undefined, onPick: () => set({ category: undefined }) },
                  { label: t('No category'), selected: category === 'none', onPick: () => set({ category: 'none' }) },
                ]}
                onPick={(c) => set({ category: c.id })}
                onClose={() => setPickingFilter(false)}
              />
            )}
          </div>
          {(tags.length > 0 || tag) && (
            <ul className="tag-filter" aria-label={t('Filter by tag')}>
              {tags.map((x) => {
                const on = x.name.toLowerCase() === tag.toLowerCase();
                return (
                  <li key={x.name}>
                    <button type="button" className={on ? 'chip on' : 'chip'} aria-pressed={on} onClick={() => set({ tag: on ? undefined : x.name })}>
                      #{x.name} <span className="muted">{x.count}</span>
                    </button>
                  </li>
                );
              })}
            </ul>
          )}
        </div>
      )}
      <div className="columns">
        <div>
          <div className="stack tight">
            {everyMonth ? (
              <div className="month-picker">
                <h2>{search ? t('Results from every month') : t('#{tag} in every month', { tag })}</h2>
                <button
                  type="button"
                  className="link"
                  onClick={() => {
                    setQ('');
                    set({ q: undefined, tag: undefined });
                  }}
                >
                  {t('Back to {month}', { month: formatMonth(month) })}
                </button>
              </div>
            ) : (
              <div className="month-picker">
                <h2 key={currentYm} className={titleStepClass || undefined}>
                  {formatMonth(month)}
                </h2>
                <StepButtons
                  previous={t('Previous month')}
                  next={t('Next month')}
                  onPrevious={() => set({ month: ym(addMonths(month, -1)) })}
                  onNext={() => set({ month: ym(addMonths(month, 1)) })}
                />
              </div>
            )}
            {figures}
          </div>
          {isCurrentMonth && above?.(reload)}
        </div>
        <div key={shownMeta.key} className={['stack records-column', stepClass, loading && shown !== null ? 'loading-stale' : ''].filter(Boolean).join(' ')}>
          {error && (
            <p role="alert" className="error">
              {error}
            </p>
          )}
          {shown === null ? (
            <p className="muted">{t('Loading…')}</p>
          ) : shown.length === 0 ? (
            <div className="stack empty">
              <p className="muted">{t('No records match.')}</p>
            </div>
          ) : (
            <>
              {(records?.length ?? 0) >= maxRecords && (
                <p className="muted small">{t('Showing the newest {n} matches. Add words or a filter to narrow the search.', { n: maxRecords.toLocaleString() })}</p>
              )}
              {selected && (
                <BulkBar
                  records={shown}
                  tags={tags}
                  selected={selected}
                  onSelect={setSelected}
                  onChanged={reload}
                />
              )}
              <TransactionList
                key={shownMeta.key}
                records={shown}
                onOpen={setOpen}
                selected={selected ?? undefined}
                onToggle={(t) => {
                  const next = new Set(selected);
                  if (!next.delete(t.id)) next.add(t.id);
                  setSelected(next);
                }}
              />
            </>
          )}
        </div>
      </div>
      {open && <TransactionForm record={open} onClose={() => setOpen(null)} onSaved={reload} />}
    </section>
  );
}

/** ‹ and ›, to the period before and after. */
export function StepButtons({
  previous,
  next,
  onPrevious,
  onNext,
  last = false,
}: {
  previous: string;
  next: string;
  onPrevious: () => void;
  onNext: () => void;
  /** There's nothing after this one. */
  last?: boolean;
}) {
  return (
    <span className="steps-buttons">
      <button type="button" className="icon-button step" aria-label={previous} onClick={onPrevious}>
        <Icon d={icons.back} />
      </button>
      <button type="button" className="icon-button step" aria-label={next} disabled={last} onClick={onNext}>
        <Icon d={icons.chevron} />
      </button>
    </span>
  );
}

/** What to do with the chosen records: change their category or account, or delete them. */
function BulkBar({
  records,
  tags,
  selected,
  onSelect,
  onChanged,
}: {
  records: Transaction[];
  tags: Tag[];
  selected: Set<number>;
  onSelect: (s: Set<number>) => void;
  onChanged: () => Promise<void>;
}) {
  const w = useWallet();
  const toast = useToast();
  const [busy, setBusy] = useState(false);
  const [pickingCategory, setPickingCategory] = useState(false);
  const [error, setError] = useState('');
  const n = selected.size;
  const all = n === records.length;
  async function apply(change: BulkChange) {
    setBusy(true);
    setError('');
    try {
      const res = await api.bulkTransactions(change);
      const done =
        change.action === 'delete'
          ? tn(res.changed, 'Deleted {n} record.', 'Deleted {n} records.')
          : change.action === 'move'
            ? tn(res.changed, 'Moved {n} record.', 'Moved {n} records.')
            : change.action === 'tag'
              ? tn(res.changed, 'Tagged {n} record #{tag}.', 'Tagged {n} records #{tag}.', { tag: change.tag })
              : change.action === 'untag'
                ? tn(res.changed, 'Took #{tag} off {n} record.', 'Took #{tag} off {n} records.', { tag: change.tag })
                : tn(res.changed, 'Recategorised {n} record.', 'Recategorised {n} records.');
      toast(
        res.skipped > 0 ? `${done} ${t('{n} didn’t fit and stayed as they were.', { n: res.skipped })}` : done,
        change.action === 'delete' && res.changed > 0 ? { label: t('Undo'), run: () => restore(change.ids) } : undefined,
      );
      if (change.action === 'delete') onSelect(new Set());
      await Promise.all([onChanged(), w.refresh()]);
    } catch (err) {
      setError(errorMessage(err));
    } finally {
      setBusy(false);
    }
  }

  // Brings back the records just deleted.
  async function restore(deleted: number[]) {
    try {
      const res = await api.restoreTransactions(deleted);
      toast(tn(res.restored, 'Restored {n} record.', 'Restored {n} records.'));
      await Promise.all([onChanged(), w.refresh()]);
    } catch (err) {
      toast(t("Couldn't restore: {error}", { error: errorMessage(err) }));
    }
  }

  const ids = [...selected];
  // Tags on the chosen records, to take off.
  const chosenTags = [
    ...new Map(records.filter((r) => selected.has(r.id)).flatMap((r) => r.tags ?? []).map((x) => [x.toLowerCase(), x])).values(),
  ];

  function changeTag(v: string) {
    if (v === 'new') {
      const typed = cleanTag(prompt(t('Tag the chosen records with:')) ?? '');
      if (typed) apply({ ids, action: 'tag', tag: typed });
    } else if (v.startsWith('add:')) apply({ ids, action: 'tag', tag: v.slice(4) });
    else if (v.startsWith('remove:')) apply({ ids, action: 'untag', tag: v.slice(7) });
  }
  const chosenKinds = new Set(records.filter((r) => selected.has(r.id)).map((r) => r.kind));
  const bulkKind: CategoryKind | undefined =
    chosenKinds.size === 1 && (chosenKinds.has('expense') || chosenKinds.has('income'))
      ? ([...chosenKinds][0] as CategoryKind)
      : undefined;

  return (
    <div className="bulk-bar" role="region" aria-label={t('Chosen records')}>
      <span className="bulk-count grow" aria-live="polite">
        {n === 0 ? t('Choose records') : t('{n} chosen', { n })}
      </span>
      <button type="button" className="link" onClick={() => onSelect(all ? new Set() : new Set(records.map((t) => t.id)))}>
        {all ? t('Choose none') : t('Choose all {n}', { n: records.length })}
      </button>
      {n > 0 && (
        <div className="bulk-actions">
          <button
            type="button"
            className="picker-trigger"
            aria-label={t('Set category')}
            aria-haspopup="dialog"
            disabled={busy}
            onClick={() => setPickingCategory(true)}
          >
            <span className="ellipsis grow">{t('Category…')}</span>
            <Icon d={icons.expand} className="picker-caret" />
          </button>
          <select
            aria-label={t('Move to account')}
            value=""
            disabled={busy}
            onChange={(e) => e.target.value && apply({ ids, action: 'move', account_id: Number(e.target.value) })}
          >
            <option value="">{t('Account…')}</option>
            {w.accounts
              .filter((a) => !a.archived)
              .map((a) => (
                <option key={a.id} value={a.id}>
                  {a.name}
                </option>
              ))}
          </select>
          <select aria-label={t('Tag records')} value="" disabled={busy} onChange={(e) => changeTag(e.target.value)}>
            <option value="">{t('Tag…')}</option>
            <optgroup label={t('Add tag')}>
              <option value="new">{t('New tag…')}</option>
              {tags.map((x) => (
                <option key={x.name} value={`add:${x.name}`}>
                  #{x.name}
                </option>
              ))}
            </optgroup>
            {chosenTags.length > 0 && (
              <optgroup label={t('Remove tag')}>
                {chosenTags.map((x) => (
                  <option key={x} value={`remove:${x}`}>
                    #{x}
                  </option>
                ))}
              </optgroup>
            )}
          </select>
          <button
            type="button"
            className="link danger"
            disabled={busy}
            onClick={() => confirm(tn(n, 'Delete {n} record?', 'Delete {n} records?')) && apply({ ids, action: 'delete' })}
          >
            {t('Delete')}
          </button>
        </div>
      )}
      {error && (
        <p role="alert" className="error small">
          {error}
        </p>
      )}
      {pickingCategory && (
        <CategoryPicker
          categories={w.categories}
          kind={bulkKind}
          selected={null}
          title={t('Set category')}
          extras={[{ label: t('No category'), selected: false, onPick: () => apply({ ids, action: 'categorize', category_id: null }) }]}
          onPick={(c) => apply({ ids, action: 'categorize', category_id: c.id })}
          onClose={() => setPickingCategory(false)}
        />
      )}
    </div>
  );
}
