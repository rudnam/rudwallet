// The payments waiting for the user, and what can be done with one. Each goes
// as soon as it's answered, while the server hears about it; it's back if that
// fails, or with the toast's Undo.
import { useCallback, useEffect, useState } from 'react';
import { api, errorMessage, type Transaction } from '../../api';
import { t } from '../../i18n';
import { useToast } from '../../toast';
import { useRecords } from '../../useRecords';
import { useWallet } from '../../wallet';

export interface Waiting {
  /** Newest first; null until they're loaded. */
  list: Transaction[] | null;
  /** The record a possible duplicate looks like, once it's loaded. */
  twin: (r: Transaction) => Transaction | undefined;
  /** Confirms it under a category (none for a transfer). remember: whether the shop's others go there from now on. */
  file: (r: Transaction, category: number | null, remember?: boolean) => Promise<boolean>;
  /** Doesn't record it. */
  drop: (r: Transaction) => Promise<boolean>;
  /** Confirms every one that has a category. */
  fileAll: () => Promise<Transaction[]>;
  /** Those fileAll confirms. */
  ready: Transaction[];
  reload: () => Promise<void>;
}

export const nameOf = (r: Transaction) => r.payee || t('Payment');

export function useWaiting(onChanged: () => void): Waiting {
  const w = useWallet();
  const toast = useToast();
  const { records, reload: load } = useRecords({ status: 'review' });
  const [gone, setGone] = useState<number[]>([]);
  const list = records?.filter((r) => !gone.includes(r.id)) ?? null;

  const reload = useCallback(async () => {
    await Promise.all([load(), w.refresh()]);
    onChanged();
  }, [load, w.refresh, onChanged]);

  // Possible duplicates show the record they match: the days around them,
  // with some to spare in case the match was moved since.
  const [matches, setMatches] = useState<Map<number, Transaction>>(new Map());
  const flagged = (records ?? []).filter((r) => r.duplicate_of_id).map((r) => new Date(r.occurred_at).getTime());
  const [from, to] = [Math.min(...flagged), Math.max(...flagged)];
  useEffect(() => {
    if (!Number.isFinite(from)) return;
    const day = 86_400_000;
    api.transactions({ from: new Date(from - 2 * day), to: new Date(to + 2 * day) }).then(
      (all) => setMatches(new Map(all.map((r) => [r.id, r]))),
      () => {},
    );
  }, [from, to]);

  /** Takes r away, does what, and offers the way back. */
  async function answer(r: Transaction, what: () => Promise<unknown>, said: string, undo: () => Promise<unknown>) {
    const back = () => setGone((ids) => ids.filter((id) => id !== r.id));
    setGone((ids) => [...ids, r.id]);
    try {
      await what();
    } catch (err) {
      back();
      toast(errorMessage(err));
      return false;
    }
    toast(said, {
      label: t('Undo'),
      run: async () => {
        try {
          await undo();
          await reload();
          back();
        } catch (err) {
          toast(errorMessage(err));
        }
      },
    });
    void reload();
    return true;
  }

  const input = (r: Transaction) => ({
    kind: r.kind,
    amount: r.amount,
    account_id: r.account_id,
    to_account_id: r.to_account_id,
    occurred_at: r.occurred_at,
    payee: r.payee,
    note: r.note,
  });

  const file: Waiting['file'] = (r, category, remember) => {
    const name = w.category(category)?.name;
    return answer(
      r,
      () => api.updateTransaction(r.id, { ...input(r), category_id: category, status: 'confirmed', ...(remember === undefined ? {} : { remember }) }),
      name ? t('{payee} is under {category}', { payee: nameOf(r), category: name }) : t('Confirmed {payee}', { payee: nameOf(r) }),
      async () => {
        await api.updateTransaction(r.id, { ...input(r), category_id: r.category_id, status: 'review' });
        // What the answer taught about the shop goes too.
        if (r.payee && r.category_id === null) await api.deletePayeeRule(r.payee).catch(() => {});
        else if (r.payee && r.category_id !== null && remember) await api.setPayeeRule(r.payee, r.category_id);
      },
    );
  };

  const drop: Waiting['drop'] = (r) =>
    answer(
      r,
      () => api.deleteTransaction(r.id),
      r.duplicate_of_id ? t('Deleted {payee}', { payee: nameOf(r) }) : t("Didn't record {payee}", { payee: nameOf(r) }),
      () => api.restoreTransactions([r.id]),
    );

  const ready = (list ?? []).filter((r) => r.amount > 0 && !r.duplicate_of_id && r.kind !== 'transfer' && r.category_id !== null);
  async function fileAll() {
    const all = ready;
    try {
      await api.bulkTransactions({ ids: all.map((r) => r.id), action: 'confirm' });
    } catch (err) {
      toast(errorMessage(err));
      return [];
    }
    setGone((ids) => [...ids, ...all.map((r) => r.id)]);
    void reload();
    return all;
  }

  return { list, twin: (r) => (r.duplicate_of_id ? matches.get(r.duplicate_of_id) : undefined), file, drop, fileAll, ready, reload };
}
