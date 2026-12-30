// Writes the app's icons for both the website (web/src/components/shapes.ts) and the
// Android app (core/designsystem's icon/Shapes.kt) from Phosphor (MIT, phosphoricons.com),
// so the two can't drift apart. To add or change one, edit the tables below and run:
//
//   dir=$(mktemp -d) && (cd "$dir" && npm pack @phosphor-icons/core@2.1.1 --silent && tar xzf *.tgz)
//   node scripts/icons.mjs "$dir/package"
import { readFileSync, writeFileSync } from 'node:fs';
import { dirname, join } from 'node:path';
import { fileURLToPath } from 'node:url';

const root = join(dirname(fileURLToPath(import.meta.url)), '..');
const from = process.argv[2];
if (!from) throw new Error('usage: node scripts/icons.mjs <the unpacked @phosphor-icons/core package>');

// What the app's own controls wear, in lines. "name/fill" and "name/bold" take that weight instead.
const icons = {
  home: 'house',
  homeOn: 'house/fill',
  records: 'list-bullets',
  recordsOn: 'list-bullets/bold',
  stats: 'chart-bar',
  statsOn: 'chart-bar/fill',
  goals: 'flag',
  goalsOn: 'flag/fill',
  settings: 'gear-six',
  settingsOn: 'gear-six/fill',
  search: 'magnifying-glass',
  select: 'list-checks',
  chevron: 'caret-right',
  back: 'caret-left',
  expand: 'caret-down',
  level: 'arrow-right',
  plus: 'plus',
  minus: 'minus',
  check: 'check',
  close: 'x',
  more: 'dots-three/bold',
  dot: 'dot',
  question: 'question-mark/bold',
  edit: 'pencil-simple',
  copy: 'copy',
  backspace: 'backspace',
  calendar: 'calendar-blank',
  mail: 'envelope-simple',
  download: 'download-simple',
  link: 'link',
  globe: 'globe',
  appearance: 'circle-half',
  repeat: 'repeat',
  eye: 'eye',
  eyeOff: 'eye-slash',
  // These sit in a tile, like a category's.
  transfer: 'arrows-left-right/fill',
  budgets: 'chart-pie-slice/fill',
  warning: 'warning/fill',
  // Rows in Settings.
  bank: 'bank',
  categories: 'squares-four',
  shops: 'storefront',
  card: 'credit-card',
  money: 'money',
  phone: 'device-mobile',
};

// What a category, an account or a goal wears, solid. The key is what's stored in
// its icon field (at most 8 characters, which the API allows): never rename one.
const glyphs = {
  food: 'bowl-food',
  grocery: 'shopping-cart-simple',
  store: 'storefront',
  shopping: 'handbag',
  transit: 'train',
  home: 'house',
  bills: 'lightbulb',
  health: 'heart',
  fun: 'popcorn',
  travel: 'airplane-tilt',
  other: 'package',
  salary: 'briefcase',
  money: 'money',
  coffee: 'coffee',
  gift: 'gift',
  school: 'book-open',
  phone: 'device-mobile',
  car: 'car',
  sport: 'barbell',
  beauty: 'flower-lotus',
  card: 'credit-card',
  bank: 'bank',
  savings: 'piggy-bank',
  kids: 'baby',
  pet: 'paw-print',
  clothes: 't-shirt',
  clean: 'broom',
  repeat: 'repeat',
  shield: 'shield',
  tag: 'tag',
  laptop: 'laptop',
  delivery: 'truck',
  dining: 'fork-knife',
  sofa: 'couch',
  key: 'key',
  building: 'building',
  wrench: 'wrench',
  bolt: 'lightning',
  water: 'drop',
  route: 'path',
  taxi: 'taxi',
  medical: 'first-aid-kit',
  pill: 'pill',
  palette: 'palette',
  ticket: 'ticket',
  play: 'monitor-play',
  luggage: 'suitcase-rolling',
  bed: 'bed',
  camera: 'camera',
  family: 'users',
  care: 'hand-heart',
  cap: 'graduation-cap',
  pencil: 'pencil-simple',
  exam: 'exam',
  envelope: 'envelope-simple',
  donate: 'hands-praying',
  percent: 'percent',
  umbrella: 'umbrella',
  growth: 'trend-up',
  globe: 'globe-hemisphere-west',
  swap: 'arrows-left-right',
  lend: 'hand-coins',
  borrow: 'hand-deposit',
  'return': 'arrow-u-up-left',
  split: 'arrows-split',
  medal: 'medal',
  receipt: 'receipt',
  pie: 'chart-pie-slice',
};

/** An icon's outline, on Phosphor's 256-unit grid. */
function shape(name, weight) {
  const [file, own] = name.split('/');
  const w = own ?? weight;
  const svg = readFileSync(join(from, 'assets', w, `${file}${w === 'regular' ? '' : `-${w}`}.svg`), 'utf8');
  const inside = svg.replace(/^<svg[^>]*>|<\/svg>\s*$/g, '');
  const paths = [...inside.matchAll(/<path d="([^"]+)"\/>/g)];
  if (paths.length === 0 || paths.map((p) => p[0]).join('') !== inside) throw new Error(`${file}: not only paths`);
  return paths.map((p) => p[1]).join('');
}
const drawn = (table, weight) => Object.entries(table).map(([key, name]) => [key, shape(name, weight)]);
const lines = drawn(icons, 'regular');
const solids = drawn(glyphs, 'fill');

const note = 'Written by scripts/icons.mjs from Phosphor Icons (MIT, see web/src/components/Phosphor-LICENSE.txt). Do not edit.';
const quoted = (key) => (key === 'return' ? `'${key}'` : key);
writeFileSync(
  join(root, 'web/src/components/shapes.ts'),
  `// ${note}\n
export const icons = {\n${lines.map(([k, d]) => `  ${k}: '${d}',\n`).join('')}};\n
export const solids = {\n${solids.map(([k, d]) => `  ${quoted(k)}: '${d}',\n`).join('')}};\n`,
);
writeFileSync(
  join(root, 'android/core/designsystem/src/main/kotlin/com/rudnam/wallet/core/designsystem/icon/Shapes.kt'),
  `// ${note}
package com.rudnam.wallet.core.designsystem.icon

/** The outlines of the app's icons, on a 256-unit grid. */
internal object Shapes {
${lines.map(([k, d]) => `    const val ${k} = "${d}"\n`).join('')}
    val glyphs: Map<String, String> = mapOf(
${solids.map(([k, d]) => `        "${k}" to "${d}",\n`).join('')}    )
}
`,
);
writeFileSync(join(root, 'web/src/components/Phosphor-LICENSE.txt'), readFileSync(join(from, 'LICENSE')));
