// Where a waiting payment goes: the best guess first, then the next ones, and
// every other category. Against what the shop is known for, it asks whether
// that's for good, so a one-off doesn't move every later payment there.
import { useLayoutEffect, useRef, useState } from 'react';
import type { Category, Transaction } from '../../api';
import { CategoryPicker } from '../../components/CategoryPicker';
import { CategoryIcon } from '../../components/Icon';
import { OneOrAll } from '../../components/OneOrAll';
import { t } from '../../i18n';
import { useWallet } from '../../wallet';
import { nameOf } from './useWaiting';

export function Guesses({
  r,
  more,
  onFile,
}: {
  r: Transaction;
  /** How many guesses after the first. */
  more: number;
  onFile: (category: number, remember?: boolean) => void;
}) {
  const w = useWallet();
  const [picking, setPicking] = useState(false);
  const [asking, setAsking] = useState<Category | null>(null);
  const guesses = [r.category_id, r.suggested_category_id, ...(r.guessed_category_ids ?? [])];
  const list = [...new Set(guesses)].map((id) => w.category(id ?? null)).filter((c) => c !== undefined);
  const [best, ...rest] = list.slice(0, more + 1);
  // One line: a second guess that doesn't fit beside the first isn't offered (Other has it).
  const line = useRef<HTMLDivElement>(null);
  const [fits, setFits] = useState(true);
  useLayoutEffect(() => {
    const el = line.current;
    if (el && getComputedStyle(el).flexWrap === 'nowrap') setFits(el.scrollWidth <= el.clientWidth + 1);
  }, []);
  const pick = (c: Category) => (r.payee && r.category_id !== null && c.id !== r.category_id ? setAsking(c) : onFile(c.id));
  const under = (c: Category) => t('File {name} under {category}', { name: nameOf(r), category: c.name });
  return (
    <>
      <div className="guesses" ref={line}>
        {best && (
          <button type="button" className="best" aria-label={under(best)} onClick={() => pick(best)}>
            <CategoryIcon icon={best.icon} name={best.name} size="small" />
            <span className="ellipsis">{best.name}</span>
          </button>
        )}
        {(fits ? rest : []).map((c) => (
          <button key={c.id} type="button" aria-label={under(c)} onClick={() => pick(c)}>
            <span className="ellipsis">{c.name}</span>
          </button>
        ))}
        <button type="button" aria-haspopup="dialog" aria-label={t('Category for {name}', { name: nameOf(r) })} onClick={() => setPicking(true)}>
          {best ? t('Other') : t('Choose a category')}
        </button>
      </div>
      {picking && (
        <CategoryPicker
          categories={w.categories}
          kind={r.kind === 'transfer' ? undefined : r.kind}
          selected={r.category_id}
          title={t('Category for {name}', { name: nameOf(r) })}
          onPick={pick}
          onClose={() => setPicking(false)}
        />
      )}
      {asking && (
        <OneOrAll
          question={t('{category} from now on?', { category: asking.name })}
          payee={r.payee}
          onAnswer={(all) => onFile(asking.id, all)}
          onClose={() => setAsking(null)}
        />
      )}
    </>
  );
}
