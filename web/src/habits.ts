// What the user did lately, from their records: the shops they pay (and what
// they did there last time), the categories they use, and the funds they buy.
import { useEffect, useState } from 'react';
import { api, type Category, type CategoryKind, type Transaction, type TransactionKind } from './api';

export interface Habits {
  /** The last record at each payee, the latest payee first. */
  payees: Map<string, { category_id: number | null; account_id: number; kind: TransactionKind }>;
  /** How many records each category has. */
  uses: Map<number, number>;
  /** The fund last bought in each investment account. */
  funds: Map<number, number>;
}

/** The last ones worked out, for the next form: they're there at once. */
let known: Habits = { payees: new Map(), uses: new Map(), funds: new Map() };

function habitsOf(list: Transaction[]): Habits {
  const h: Habits = { payees: new Map(), uses: new Map(), funds: new Map() };
  for (const t of list) {
    if (t.payee && !h.payees.has(t.payee)) h.payees.set(t.payee, t);
    if (t.category_id !== null) h.uses.set(t.category_id, (h.uses.get(t.category_id) ?? 0) + 1);
    if (t.fund_id && t.to_account_id && !h.funds.has(t.to_account_id)) h.funds.set(t.to_account_id, t.fund_id);
  }
  return h;
}

/** Another person's wallet starts afresh. */
export function forgetHabits() {
  known = habitsOf([]);
}

export function useHabits(): Habits {
  const [habits, setHabits] = useState(known);
  useEffect(() => {
    // From the start of a day, so every opening that day asks for the same
    // thing: the answer kept on the device is replaced, not added to (a new
    // one each time pushed out the months the Records page opens on).
    const from = new Date();
    from.setHours(0, 0, 0, 0);
    from.setDate(from.getDate() - 120);
    api.transactions({ from, status: 'confirmed' }).then((list) => setHabits((known = habitsOf(list))), () => {});
  }, []);
  return habits;
}

/** The categories to offer first: `first`, if any, then the most used, then the main ones in their order. */
export function likelyCategories(categories: Category[], kind: CategoryKind, uses: Map<number, number>, n: number, first: (number | null | undefined)[] = []): Category[] {
  const all = categories.filter((c) => c.kind === kind);
  const used = all.filter((c) => uses.has(c.id)).sort((a, b) => uses.get(b.id)! - uses.get(a.id)!);
  const lead = first.map((id) => all.find((c) => c.id === id)).filter((c) => c !== undefined);
  return [...new Set([...lead, ...used, ...all.filter((c) => !c.parent_id)])].slice(0, n);
}
