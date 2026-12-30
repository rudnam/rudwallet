// The app's icons: lines on its own controls, solid on what's the user's (a
// category, an account, a goal). Their outlines are in shapes.ts.
import type { CSSProperties } from 'react';
import type { Key } from '../i18n';
import { icons, solids } from './shapes';

export { icons };

/** An icon from its outline. */
export function Icon({ d, className = 'nav-icon' }: { d: string; className?: string }) {
  return (
    <svg className={className} viewBox="0 0 256 256" aria-hidden="true">
      <path d={d} />
    </svg>
  );
}

/**
 * Icons a category can wear. The key is what's stored in the category's
 * icon field (at most 8 characters, which the API allows).
 */
const glyphNames: Record<keyof typeof solids, Key> = {
  food: 'Food',
  grocery: 'Groceries',
  store: 'Convenience store',
  shopping: 'Shopping',
  transit: 'Transport',
  home: 'Home',
  bills: 'Bills',
  health: 'Health',
  fun: 'Entertainment',
  travel: 'Travel',
  other: 'Other',
  salary: 'Salary',
  money: 'Money',
  coffee: 'Coffee',
  gift: 'Gifts',
  school: 'Education',
  phone: 'Phone',
  car: 'Car',
  sport: 'Sport',
  beauty: 'Beauty',
  card: 'Card',
  bank: 'Bank',
  savings: 'Savings',
  kids: 'Kids',
  pet: 'Pets',
  clothes: 'Clothes',
  clean: 'Household',
  repeat: 'Subscriptions',
  shield: 'Insurance',
  tag: 'Sale',
  laptop: 'Work',
  delivery: 'Delivery',
  dining: 'Dining',
  sofa: 'Furniture',
  key: 'Key',
  building: 'Building',
  wrench: 'Repairs',
  bolt: 'Electricity',
  water: 'Water',
  route: 'Route',
  taxi: 'Taxi',
  medical: 'Medical',
  pill: 'Medicine',
  palette: 'Hobbies',
  ticket: 'Tickets',
  play: 'Streaming',
  luggage: 'Luggage',
  bed: 'Hotels',
  camera: 'Sightseeing',
  family: 'Family',
  care: 'Family support',
  cap: 'Graduation',
  pencil: 'Lessons',
  exam: 'Exams',
  envelope: 'Envelope',
  donate: 'Donations',
  percent: 'Percent',
  umbrella: 'Umbrella',
  growth: 'Growth',
  globe: 'World',
  swap: 'Exchange',
  lend: 'Lend',
  borrow: 'Borrow',
  'return': 'Return',
  split: 'Split',
  medal: 'Medal',
  receipt: 'Receipt',
  pie: 'Share',
};

export const glyphs: Record<string, { label: Key; d: string }> = Object.fromEntries(
  Object.entries(glyphNames).map(([key, label]) => [key, { label, d: solids[key as keyof typeof solids] }]),
);

// Categories made before the app had its own icons stored an emoji; show its closest glyph.
const fromEmoji: Record<string, string> = {
  '🍜': 'food', '🍔': 'food', '🍽': 'food', '🍱': 'food', '🍣': 'food', '🍕': 'food',
  '🛒': 'grocery', '🛍': 'shopping', '👕': 'clothes', '👗': 'clothes',
  '🚆': 'transit', '🚃': 'transit', '🚌': 'transit', '🚇': 'transit', '🚕': 'car', '🚗': 'car', '⛽': 'car',
  '🏠': 'home', '🏡': 'home', '💡': 'bills', '🧾': 'bills', '💊': 'health', '🏥': 'health', '❤': 'health',
  '🎬': 'fun', '🎮': 'fun', '🎵': 'fun', '✈': 'travel', '🧳': 'travel', '📦': 'other',
  '💼': 'salary', '💰': 'money', '💴': 'money', '💵': 'money', '☕': 'coffee', '🎁': 'gift',
  '📚': 'school', '🎓': 'school', '📱': 'phone', '🏋': 'sport', '⚽': 'sport', '💄': 'beauty',
  '💳': 'card', '🏦': 'bank', '🐷': 'savings', '👶': 'kids', '🐶': 'pet', '🐱': 'pet',
};

/** The glyph key for a stored icon, or undefined if there is none. */
export function glyphKey(icon: string | undefined): string | undefined {
  if (!icon) return undefined;
  if (glyphs[icon]) return icon;
  return fromEmoji[icon.replace(/[️‍]/g, '')];
}

/**
 * A category's mark: its icon (or its initial if it has none) in the
 * category's colour on a pale tile of it (docs/design). With no category, a question
 * mark, orange on a payment waiting for one.
 */
export function CategoryIcon({
  icon,
  name,
  color,
  size,
  payee,
  selected,
  waiting,
}: {
  icon?: string;
  name?: string;
  color?: string;
  size?: 'small';
  payee?: string;
  selected?: boolean;
  /** A payment to check: its question mark stands out. */
  waiting?: boolean;
}) {
  const key = glyphKey(icon);
  const hex = color && /^#[0-9a-f]{6}$/i.test(color) ? color : undefined;
  const style = hex ? ({ '--cc': hex } as CSSProperties) : undefined;
  const cls = [size === 'small' ? 'cat-icon small' : 'cat-icon', selected ? 'selected' : ''].filter(Boolean).join(' ');
  if (!key && !name && payee !== undefined) {
    return (
      <span className={`${cls} uncategorized${waiting ? ' waiting' : ''}`} aria-hidden="true">
        <Icon d={icons.question} className="glyph" />
      </span>
    );
  }
  return (
    <span className={cls} aria-hidden="true" style={style}>
      {key ? <Icon d={glyphs[key].d} className="glyph" /> : name ? <span className="initial">{name[0]}</span> : <Icon d={icons.dot} className="glyph" />}
    </span>
  );
}

/** The plus on the add buttons. */
export function Plus() {
  return <Icon d={icons.plus} className="glyph" />;
}

/** The app's mark: public/favicon.svg itself, so the logo and the app icon can't drift apart. Sized by CSS (.logo). */
export function Logo() {
  return <img className="logo" src="/favicon.svg" alt="" />;
}
