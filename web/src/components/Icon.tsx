// Line icons, all drawn on a 24-unit grid with the same round 1.7px stroke,
// so they read as one set. "h.01" segments render as dots.
import type { CSSProperties } from 'react';
import type { Key } from '../i18n';

/** A line icon from a path. */
export function Icon({ d, className = 'nav-icon' }: { d: string; className?: string }) {
  return (
    <svg className={className} viewBox="0 0 24 24" aria-hidden="true">
      <path d={d} />
    </svg>
  );
}

export const icons = {
  home: 'M3 11l9-7 9 7M5 9.5V20h5v-6h4v6h5V9.5',
  search: 'M11 4.5a6.5 6.5 0 1 0 0 13 6.5 6.5 0 1 0 0-13M20 20l-4.4-4.4',
  filter: 'M4 8h16M8 5v6M4 16h16M16 13v6',
  chevron: 'M9 6l6 6-6 6',
  expand: 'M6 9l6 6 6-6',
  back: 'M15 6l-6 6 6 6',
  appearance: 'M12 3.5a8.5 8.5 0 1 0 0 17 8.5 8.5 0 1 0 0-17M12 3.5v17',
  question: 'M9.5 9a2.5 2.5 0 1 1 3.5 2.3c-.6.3-1 .9-1 1.6V14M12 17.5h.01',
  edit: 'M4 20h4L19 9l-4-4L4 16z',
  count: 'M4 7h16M4 12h16M4 17h16',
  records: 'M4 6.5h16M4 12h16M4 17.5h10',
  stats: 'M5 20v-7M12 20V5M19 20v-10',
  goals: 'M6 21V4M6 5h11.5l-2.5 4 2.5 4H6',
  // The chosen tab's, filled in.
  homeOn: 'M12 2.9l9 7.6V19.3a1.7 1.7 0 0 1-1.7 1.7H14.6v-6.2H9.4V21H4.7A1.7 1.7 0 0 1 3 19.3v-8.8z',
  goalsOn: 'M6 21V4M6 5h11.5l-2.5 4 2.5 4H6z',
  plus: 'M12 5v14M5 12h14',
  minus: 'M5 12h14',
  select: 'M4 6.5l1.6 1.6L8.5 5M4 16.5l1.6 1.6 2.9-3.1M12.5 6.5H20M12.5 17H20',
  level: 'M4 12h16M15 7l5 5-5 5',
  review: 'M4 13l2.5-8h11L20 13v6H4zM4 13h4.5l1 2h5l1-2H20',
  budgets: 'M12 3a9 9 0 1 0 9 9h-9zM15 3.5A9 9 0 0 1 20.5 9H15z',
  settings: 'M4 8h9M17 8h3M4 16h3M11 16h9M15 5.8a2.2 2.2 0 1 0 0 4.4 2.2 2.2 0 0 0 0-4.4M9 13.8a2.2 2.2 0 1 0 0 4.4 2.2 2.2 0 0 0 0-4.4',
  check: 'M5 12.5l4.5 4.5L19 7',
  close: 'M6 6l12 12M18 6L6 18',
  backspace: 'M21 5H9l-6 7 6 7h12a1 1 0 0 0 1-1V6a1 1 0 0 0-1-1zM12 9l6 6M18 9l-6 6',
  copy: 'M9 9h11v11H9zM5 15H4V4h11v1',
  mail: 'M3 6h18v12H3zM3 7l9 6 9-6',
  download: 'M12 4v11M7 10.5l5 5 5-5M5 20h14',
  warning: 'M12 4l9.5 16h-19zM12 10v4M12 17h.01',
  transfer: 'M4 8h15l-3.5-3.5M20 16H5l3.5 3.5',
  dot: 'M12 12h.01',
  more: 'M6 12h.01M12 12h.01M18 12h.01',
  globe: 'M12 3a9 9 0 1 0 0 18 9 9 0 1 0 0-18M3.5 9h17M3.5 15h17M12 3c-2.4 2.6-3.6 5.6-3.6 9s1.2 6.4 3.6 9M12 3c2.4 2.6 3.6 5.6 3.6 9s-1.2 6.4-3.6 9',
  repeat: 'M17 2.5l3 3-3 3M4 11.5v-2a4 4 0 0 1 4-4h12M7 21.5l-3-3 3-3M20 12.5v2a4 4 0 0 1-4 4H4',
  link: 'M10 14a4.2 4.2 0 0 0 6 0l3-3a4.2 4.2 0 0 0-6-6l-1.2 1.2M14 10a4.2 4.2 0 0 0-6 0l-3 3a4.2 4.2 0 0 0 6 6l1.2-1.2',
  eye: 'M2.5 12S6 5.5 12 5.5 21.5 12 21.5 12 18 18.5 12 18.5 2.5 12 2.5 12zM12 9a3 3 0 1 0 0 6 3 3 0 1 0 0-6',
  eyeOff: 'M4 4l16 16M9.9 5.7A9.6 9.6 0 0 1 12 5.5c6 0 9.5 6.5 9.5 6.5a17 17 0 0 1-2.6 3.4M6.3 7.4C3.9 9.2 2.5 12 2.5 12S6 18.5 12 18.5c1.6 0 3-.4 4.2-1.1M10 10a3 3 0 0 0 4 4',
};

/**
 * Icons a category can wear. The key is what's stored in the category's
 * icon field (at most 8 characters, which the API allows).
 */
export const glyphs: Record<string, { label: Key; d: string }> = {
  food: { label: 'Food', d: 'M4 12h16a8 8 0 0 1-16 0zM9 20.5h6M13 4l-2.5 8M18.5 5L14 12' },
  grocery: { label: 'Groceries', d: 'M3 4h2.5l2.2 11h10.6L20.5 8H6.4M9 19.5h.01M17 19.5h.01' },
  store: { label: 'Convenience store', d: 'M4.5 10.5V20h15v-9.5M3.5 4h17l-1 4.2a2.4 2.4 0 0 1-4.6 0 2.4 2.4 0 0 1-4.8 0 2.4 2.4 0 0 1-4.8 0 2.4 2.4 0 0 1-4.6 0zM10 20v-5.5h4V20' },
  shopping: { label: 'Shopping', d: 'M5 8h14l-1 12.5H6zM9 10V6.5a3 3 0 0 1 6 0V10' },
  transit: { label: 'Transport', d: 'M6 4h12v11a2 2 0 0 1-2 2H8a2 2 0 0 1-2-2zM6 11h12M9 14h.01M15 14h.01M9 21l1.5-4M15 21l-1.5-4' },
  home: { label: 'Home', d: icons.home },
  bills: {
    label: 'Bills',
    d: 'M9 18h6M10 21h4M12 3a6 6 0 0 0-3.6 10.8c.7.6 1.1 1.3 1.1 2.2h5c0-.9.4-1.6 1.1-2.2A6 6 0 0 0 12 3z',
  },
  health: { label: 'Health', d: 'M12 20s-7.5-4.6-7.5-10.2A4.2 4.2 0 0 1 12 7.2a4.2 4.2 0 0 1 7.5 2.6C19.5 15.4 12 20 12 20z' },
  fun: { label: 'Entertainment', d: 'M4 9h16v10H4zM4 9l1.6-4h12.8L20 9M9.5 5l-1.5 4M15 5l-1.5 4' },
  travel: { label: 'Travel', d: 'M21 3L3 10.5l7.5 3L13.5 21zM10.5 13.5L21 3' },
  other: { label: 'Other', d: 'M4 8l8-4 8 4v8.5l-8 4-8-4zM4 8l8 4 8-4M12 12v8.5' },
  salary: { label: 'Salary', d: 'M3.5 8h17v11.5h-17zM9 8V5h6v3M3.5 13h17' },
  money: { label: 'Money', d: 'M3 7h18v10H3zM12 9.5a2.5 2.5 0 1 0 0 5 2.5 2.5 0 1 0 0-5M6.5 12h.01M17.5 12h.01' },
  coffee: { label: 'Coffee', d: 'M5 9h11v5a5 5 0 0 1-5 5h-1a5 5 0 0 1-5-5zM16 10.5h1.5a2.5 2.5 0 0 1 0 5H16M9 3.5v2.5M12.5 3.5v2.5' },
  gift: { label: 'Gifts', d: 'M4 9h16v4H4zM5.5 13h13v7.5h-13zM12 9v11.5M12 9C10 5 6.5 5 6.5 7.5S12 9 12 9zm0 0c2-4 5.5-4 5.5-1.5S12 9 12 9z' },
  school: { label: 'Education', d: 'M4 19.5V5a2 2 0 0 1 2-2h14v15H6a2 2 0 0 0-2 2 2 2 0 0 0 2 2h14' },
  phone: { label: 'Phone', d: 'M7.5 3h9v18h-9zM11 18h2' },
  car: { label: 'Car', d: 'M4 16v-4l2-5h12l2 5v4zM4 12h16M5 16v2.5h2.5V16M16.5 16v2.5H19V16M7.5 14h.01M16.5 14h.01' },
  sport: { label: 'Sport', d: 'M6.5 7v10M3.5 9.5v5M17.5 7v10M20.5 9.5v5M6.5 12h11' },
  beauty: { label: 'Beauty', d: 'M9 11V6l6-2.5V11M7.5 11h9v3.5h-9zM6.5 14.5h11V20a1 1 0 0 1-1 1h-9a1 1 0 0 1-1-1z' },
  card: { label: 'Card', d: 'M3 6h18v12H3zM3 10h18M6.5 14.5h4' },
  bank: { label: 'Bank', d: 'M3 9.5L12 4l9 5.5M5 10v8M9.5 10v8M14.5 10v8M19 10v8M3 20.5h18' },
  savings: { label: 'Savings', d: 'M9 3.5h6M7 6.5h10l1 3V19a2 2 0 0 1-2 2H8a2 2 0 0 1-2-2V9.5zM10 13.5h4' },
  kids: { label: 'Kids', d: 'M12 4a3 3 0 1 0 0 6 3 3 0 1 0 0-6M6 21v-3a6 6 0 0 1 12 0v3' },
  pet: { label: 'Pets', d: 'M5 14.5a7 5 0 0 0 14 0c0-2.5-3-5-7-5s-7 2.5-7 5zM6 8h.01M10 5h.01M14 5h.01M18 8h.01' },
  clothes: { label: 'Clothes', d: 'M9 3.5L4 6l-1.5 4.5 3 1.2v8.8h13v-8.8l3-1.2L20 6l-5-2.5a3 3 0 0 1-6 0z' },
  clean: { label: 'Household', d: 'M8.5 9h6l1.5 3v8.5H7V12zM10 9V5.5h4.5M14.5 5.5L17 4M18 7h2.5M17.5 9.5l1.8 1.2' },
  repeat: { label: 'Subscriptions', d: 'M4 11V9.5A3.5 3.5 0 0 1 7.5 6H19M16 3l3 3-3 3M20 13v1.5a3.5 3.5 0 0 1-3.5 3.5H5M8 21l-3-3 3-3' },
  shield: { label: 'Insurance', d: 'M12 3l7.5 3v5.5c0 4.6-3.2 8.2-7.5 9.5-4.3-1.3-7.5-4.9-7.5-9.5V6z' },
  tag: { label: 'Sale', d: 'M3.5 12.5V4h8.5l8.5 8.5-8.5 8.5zM8 8.5h.01' },
  laptop: { label: 'Work', d: 'M5 5.5h14v10H5zM2.5 18.5h19' },
  delivery: {
    label: 'Delivery',
    d: 'M2.5 16.5V7h12v9.5M2.5 16.5H5M9 16.5h7M14.5 10h4l3 3.5v3H20M7 14.5a2 2 0 1 0 0 4 2 2 0 1 0 0-4M18 14.5a2 2 0 1 0 0 4 2 2 0 1 0 0-4',
  },
  dining: { label: 'Dining', d: 'M6 3v5a2.5 2.5 0 0 0 5 0V3M8.5 3v18M17.5 21V3c-2 1.5-3 4-3 7v3h3' },
  sofa: { label: 'Furniture', d: 'M5 10V7.5A2.5 2.5 0 0 1 7.5 5h9A2.5 2.5 0 0 1 19 7.5V10M3 12a2 2 0 0 1 4 0v2h10v-2a2 2 0 0 1 4 0v5H3zM5 17v2.5M19 17v2.5' },
  key: { label: 'Key', d: 'M8 10a4.5 4.5 0 1 0 0 9 4.5 4.5 0 0 0 0-9M11.2 11.3L20 3M16.5 6.5l2.5 2.5M14 9l2 2' },
  building: { label: 'Building', d: 'M5 21V4h10v17M15 9h4v12M3 21h18M8.5 7.5h.01M11.5 7.5h.01M8.5 11h.01M11.5 11h.01M8.5 14.5h.01M11.5 14.5h.01M10 21v-3' },
  wrench: { label: 'Repairs', d: 'M14.5 4a4.5 4.5 0 0 0-4.2 6.1L3.8 16.6a1.9 1.9 0 0 0 2.7 2.7l6.5-6.5A4.5 4.5 0 0 0 19.4 8.9l-2.8 2.8-2.6-.7-.7-2.6 2.8-2.8A4.5 4.5 0 0 0 14.5 4z' },
  bolt: { label: 'Electricity', d: 'M13 2.5L4.5 13.5H12l-1 8L19.5 10.5H12z' },
  water: { label: 'Water', d: 'M12 3s6.5 7 6.5 11.5a6.5 6.5 0 0 1-13 0C5.5 10 12 3 12 3z' },
  route: { label: 'Route', d: 'M6 15.5a2.5 2.5 0 1 0 0 5 2.5 2.5 0 0 0 0-5M18 3.5a2.5 2.5 0 1 0 0 5 2.5 2.5 0 0 0 0-5M8.5 18h7a3 3 0 0 0 0-6h-7a3 3 0 0 1 0-6h7' },
  taxi: { label: 'Taxi', d: 'M4 16v-4l2-5h12l2 5v4zM4 12h16M5 16v2.5h2.5V16M16.5 16v2.5H19V16M7.5 14h.01M16.5 14h.01M10 7V4.5h4V7' },
  medical: { label: 'Medical', d: 'M4 7h16v13H4zM9 7V4.5h6V7M12 10.5v6M9 13.5h6' },
  pill: { label: 'Medicine', d: 'M10.5 20.5l10-10a4.95 4.95 0 1 0-7-7l-10 10a4.95 4.95 0 1 0 7 7zM8.5 8.5l7 7' },
  palette: { label: 'Hobbies', d: 'M12 3a9 9 0 0 0 0 18c1.4 0 2-1 2-2 0-1.5-1.5-1.8-1.5-3s1-2 2.5-2H18a3 3 0 0 0 3-3c0-4.4-4-8-9-8zM7.5 11h.01M9.5 7h.01M14.5 7h.01M17.5 10h.01' },
  ticket: { label: 'Tickets', d: 'M3 7h18v3a2 2 0 0 0 0 4v3H3v-3a2 2 0 0 0 0-4zM14 7v2M14 11v2M14 15v2' },
  play: { label: 'Streaming', d: 'M3.5 5h17v14h-17zM10 9v6l5-3z' },
  luggage: { label: 'Luggage', d: 'M6 7h12v13H6zM9.5 7V4h5v3M10 11v5M14 11v5M8 20v1.5M16 20v1.5' },
  bed: { label: 'Hotels', d: 'M3 6v13M21 19v-7a3 3 0 0 0-3-3h-7v6M3 15h18M7 10a1.5 1.5 0 1 0 0 3 1.5 1.5 0 0 0 0-3' },
  camera: { label: 'Sightseeing', d: 'M3.5 8h4l1.5-2.5h6L16.5 8h4v11.5h-17zM12 10.5a3.5 3.5 0 1 0 0 7 3.5 3.5 0 0 0 0-7' },
  family: { label: 'Family', d: 'M9 4.5a2.5 2.5 0 1 0 0 5 2.5 2.5 0 0 0 0-5M3.5 20v-1.5a5.5 5.5 0 0 1 11 0V20M17 9a2 2 0 1 0 0 4 2 2 0 0 0 0-4M16 15.2a4 4 0 0 1 5 3.8V20' },
  care: { label: 'Family support', d: 'M3 11l9-7 9 7M5 9.5V20h14V9.5M12 17.5s-3-1.8-3-3.9a1.6 1.6 0 0 1 3-.8 1.6 1.6 0 0 1 3 .8c0 2.1-3 3.9-3 3.9z' },
  cap: { label: 'Graduation', d: 'M12 4.5L2.5 9l9.5 4.5L21.5 9zM6.5 11v4.5c0 1.5 2.5 3 5.5 3s5.5-1.5 5.5-3V11M21.5 9v5' },
  pencil: { label: 'Lessons', d: 'M4 20h4L19 9l-4-4L4 16zM13 7l4 4' },
  exam: { label: 'Exams', d: 'M7 4.5H5.5v16h13v-16H17M9 3h6v3H9zM9 13l2 2 4-4' },
  envelope: { label: 'Envelope', d: 'M3 6h18v12H3zM3 7l9 6 9-6' },
  donate: { label: 'Donations', d: 'M12 9.5s-3.5-2-3.5-4.5a1.9 1.9 0 0 1 3.5-1 1.9 1.9 0 0 1 3.5 1c0 2.5-3.5 4.5-3.5 4.5zM3 13.5h3l3.5 1.5H13a1.5 1.5 0 0 1 0 3H9.5M14.4 17.8l4.1-1.9a1.6 1.6 0 0 1 1.5 2.8L14.5 21H6l-3-1.5' },
  percent: { label: 'Percent', d: 'M18.5 5.5l-13 13M7 5a2 2 0 1 0 0 4 2 2 0 0 0 0-4M17 15a2 2 0 1 0 0 4 2 2 0 0 0 0-4' },
  umbrella: { label: 'Umbrella', d: 'M2.5 12a9.5 9.5 0 0 1 19 0zM12 12v6.5a2 2 0 0 1-4 0' },
  growth: { label: 'Growth', d: 'M4 17l6-6 4 4 6-7M15 8h5v5M4 20.5h16' },
  globe: { label: 'World', d: 'M12 3a9 9 0 1 0 0 18 9 9 0 1 0 0-18M3.5 9h17M3.5 15h17M12 3c-2.4 2.6-3.6 5.6-3.6 9s1.2 6.4 3.6 9M12 3c2.4 2.6 3.6 5.6 3.6 9s-1.2 6.4-3.6 9' },
  swap: { label: 'Exchange', d: 'M4 8h14M14.5 4.5L18 8l-3.5 3.5M20 16H6M9.5 12.5L6 16l3.5 3.5' },
  lend: { label: 'Lend', d: 'M9 7a5 5 0 1 0 0 10 5 5 0 0 0 0-10M15.5 12h6M18.5 9l3 3-3 3' },
  borrow: { label: 'Borrow', d: 'M15 7a5 5 0 1 0 0 10 5 5 0 0 0 0-10M2.5 12h6M5.5 9l3 3-3 3' },
  'return': { label: 'Return', d: 'M9 14L4 9l5-5M4 9h10.5a5.5 5.5 0 0 1 0 11H11' },
  split: { label: 'Split', d: 'M12 21v-8M12 13L5 6M5 6h4.5M5 6v4.5M12 13l7-7M19 6h-4.5M19 6v4.5' },
  medal: { label: 'Medal', d: 'M12 12.5a4.5 4.5 0 1 0 0 9 4.5 4.5 0 0 0 0-9M9 13.5L6 3h4l2 5.5L14 3h4l-3 10.5' },
  receipt: { label: 'Receipt', d: 'M6 3h12v18l-2-1.5-2 1.5-2-1.5-2 1.5-2-1.5L6 21zM9 8h6M9 12h6M9 16h3' },
  pie: { label: 'Share', d: 'M12 3a9 9 0 1 0 9 9h-9zM15 3.5A9 9 0 0 1 20.5 9H15z' },
};

// Categories made before line icons stored an emoji; show its closest glyph.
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
 * A category's mark: its icon (or its initial if it has none) in white on a
 * circle of the category's colour (docs/design). With no category, a question
 * mark in an outline, orange on a payment waiting for one.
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
  return (
    <svg viewBox="0 0 24 24" aria-hidden="true">
      <path d="M12 5v14M5 12h14" />
    </svg>
  );
}

/** The app's mark: public/favicon.svg itself, so the logo and the app icon can't drift apart. Sized by CSS (.logo). */
export function Logo() {
  return <img className="logo" src="/favicon.svg" alt="" />;
}
