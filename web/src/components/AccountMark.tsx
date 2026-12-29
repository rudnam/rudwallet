// An account's mark: a small card in its colour, with its kind's icon.
import type { CSSProperties } from 'react';
import type { Account, AccountKind } from '../api';
import type { Key } from '../i18n';
import { glyphs, Icon } from './Icon';

/** Each kind of account: what to call it, its icon and colour, and names people often use (pass both through t). */
export const accountKinds: Record<AccountKind, { label: Key; glyph: string; color: string; names: Key[] }> = {
  bank: { label: 'Bank account', glyph: 'bank', color: '#3b6ea8', names: ['MUFG', 'SMBC', 'Mizuho', 'Rakuten Bank', 'Japan Post Bank'] },
  credit_card: { label: 'Credit card', glyph: 'card', color: '#c8463d', names: ['PayPay Card', 'Rakuten Card', 'Amex', 'SMBC Card'] },
  e_money: { label: 'E-money', glyph: 'phone', color: '#d4553f', names: ['PayPay', 'Suica', 'PASMO', 'ICOCA', 'nanaco'] },
  cash: { label: 'Cash', glyph: 'money', color: '#4f8a4c', names: ['Cash'] },
  savings: { label: 'Savings', glyph: 'savings', color: '#b08a3e', names: ['Savings', 'Emergency fund'] },
  investment: { label: 'Investment', glyph: 'growth', color: '#5b4a8a', names: ['PayPay Securities', 'SBI Securities', 'Rakuten Securities', 'NISA'] },
  other: { label: 'Other', glyph: 'other', color: '#6f6c63', names: [] },
};

export function AccountMark({ account, moves }: { account: Pick<Account, 'id' | 'color' | 'kind'>; moves?: boolean }) {
  const glyph = glyphs[(accountKinds[account.kind] ?? accountKinds.other).glyph].d;
  return (
    <span
      className={`account-mark ${inkOn(account.color)}`}
      style={{ '--c': account.color } as CSSProperties}
      data-move={moves ? `account-${account.id}` : undefined}
      aria-hidden="true"
    >
      <Icon d={glyph} className="glyph" />
    </span>
  );
}

/** Ink for what's on an account's colour: light on dark colours, dark on light ones. */
export function inkOn(color: string): 'ink-light' | 'ink-dark' {
  const m = /^#([0-9a-f]{2})([0-9a-f]{2})([0-9a-f]{2})$/i.exec(color);
  if (!m) return 'ink-light';
  const [r, g, b] = m.slice(1).map((h) => {
    const c = parseInt(h, 16) / 255;
    return c <= 0.04045 ? c / 12.92 : ((c + 0.055) / 1.055) ** 2.4;
  });
  const l = 0.2126 * r + 0.7152 * g + 0.0722 * b;
  // White unless the colour is too light for it (3:1 is enough at this size).
  return 1.05 / (l + 0.05) >= 3 ? 'ink-light' : 'ink-dark';
}
