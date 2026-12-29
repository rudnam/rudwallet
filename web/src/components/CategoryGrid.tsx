// The likeliest categories, eight to a hand: a tap picks one, and All opens every other.
import { useState } from 'react';
import type { Category, CategoryKind } from '../api';
import { likelyCategories, type Habits } from '../habits';
import { t } from '../i18n';
import { useWallet } from '../wallet';
import { CategoryPicker } from './CategoryPicker';
import { CategoryIcon, Icon, icons } from './Icon';

export function CategoryGrid({
  kind,
  habits,
  first,
  without,
  none,
  disabled,
  onPick,
}: {
  kind: CategoryKind;
  habits: Habits;
  /** The ones to put in front, likeliest first. */
  first?: (number | null | undefined)[];
  /** Left out: the one it's under now. */
  without?: number | null;
  /** All offers no category too. */
  none?: boolean;
  disabled?: boolean;
  onPick: (c: Category | null) => void;
}) {
  const w = useWallet();
  const [all, setAll] = useState(false);
  const list = likelyCategories(w.categories.filter((c) => c.id !== without), kind, habits.uses, 7, first);
  return (
    <>
      <div className="cat-grid" role="group" aria-label={t('Category')}>
        {list.map((c) => (
          <button key={c.id} type="button" disabled={disabled} onClick={() => onPick(c)}>
            <CategoryIcon icon={c.icon} name={c.name} color={c.color} />
            <span>{c.name}</span>
          </button>
        ))}
        <button type="button" disabled={disabled} aria-haspopup="dialog" onClick={() => setAll(true)}>
          <span className="cat-icon rest" aria-hidden="true">
            <Icon d={icons.more} className="glyph" />
          </span>
          <span>{t('All')}</span>
        </button>
      </div>
      {all && (
        <CategoryPicker
          categories={w.categories}
          kind={kind}
          selected={without ?? null}
          extras={none ? [{ label: t('No category'), onPick: () => onPick(null) }] : []}
          onPick={onPick}
          onClose={() => setAll(false)}
        />
      )}
    </>
  );
}
