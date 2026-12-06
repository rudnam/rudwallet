// Draws the Play Store listing's images from the app's screenshot tests:
// each screenshot in a phone under a caption (1080×1920), and the feature
// graphic (1024×500), in English and Japanese, into android/store/<locale>/.
//
//   cd android
//   ./gradlew testDebugUnitTest --tests '*store*' -Proborazzi.test.record=true
//   node store/frame.js [fonts]
//
// [fonts] is a folder holding @fontsource/noto-sans-jp (npm i @fontsource/noto-sans-jp
// there) for the Japanese captions; without it the system's Japanese font is used.
// Uses the Playwright that ./verify.sh's browser tests use (require('playwright')).

const fs = require('fs');
const path = require('path');
const { chromium } = require('playwright');

const android = path.resolve(__dirname, '..');
const web = path.resolve(android, '../web');
const shots = (module, name) => path.join(android, 'feature', module, 'build/outputs/roborazzi', `${name}.png`);

// In the order the listing shows them: what RudWallet is, then what sets it apart.
const slides = {
  'en-US': [
    { shot: shots('wallet', 'wallet-store'), title: 'All your money, one glance', sub: 'Bank, cards, e-wallets and cash, as a stack of cards' },
    { shot: shots('activity', 'activity-store'), title: 'Payments record themselves', sub: 'From Google Wallet’s notifications, ready to check' },
    { shot: shots('record', 'record-store'), title: 'Add a record in seconds', sub: 'Your usual shops and categories come first' },
    { shot: shots('insights', 'insights-store'), title: 'See where it goes', sub: 'Budgets that tell you what a day can take' },
    { shot: shots('settings', 'settings-store-welcome'), title: 'In your currency', sub: 'Any of the world’s currencies, from day one' },
  ],
  'ja-JP': [
    { shot: shots('wallet', 'wallet-store-ja'), title: 'お金のすべてをひと目で', sub: '銀行・カード・電子マネー・現金をカードの束に' },
    { shot: shots('activity', 'activity-store-ja'), title: '支払いが自動で記録される', sub: 'PayPay・Vpass・Googleウォレットの通知から' },
    { shot: shots('record', 'record-store-ja'), title: '数秒で記録', sub: 'いつものお店とカテゴリが先に並びます' },
    { shot: shots('insights', 'insights-store-ja'), title: 'お金の行き先がわかる', sub: '1日あといくら使えるかを予算が教えてくれます' },
    { shot: shots('settings', 'settings-store-welcome-ja'), title: 'どの通貨でも', sub: '世界中の通貨で使えます' },
  ],
};

const graphic = {
  'en-US': {
    tagline: 'Every account, every payment, in your currency.',
    cards: [['Checking', '#3b6ea8', '$10,017.80'], ['Credit card', '#c8463d', '−$467.70'], ['Cash', '#4f8a4c', '$264.50']],
  },
  'ja-JP': {
    tagline: '口座も支払いも、<br>ひとつのウォレットに。',
    cards: [['銀行', '#3b6ea8', '¥1,001,780'], ['クレジットカード', '#c8463d', '−¥46,770'], ['現金', '#4f8a4c', '¥26,450']],
  },
};

const dataUrl = (file, type) => `data:${type};base64,${fs.readFileSync(file).toString('base64')}`;

function fontFaces(fontsDir) {
  const faces = [
    `@font-face { font-family: Inter; src: url(${dataUrl(path.join(web, 'src/fonts/inter-latin.woff2'), 'font/woff2')}); font-weight: 100 900; }`,
  ];
  const jp = fontsDir && path.join(fontsDir, 'node_modules/@fontsource/noto-sans-jp/files');
  if (jp && fs.existsSync(jp)) {
    for (const weight of [400, 700, 800]) {
      const file = path.join(jp, `noto-sans-jp-japanese-${weight}-normal.woff2`);
      faces.push(`@font-face { font-family: 'Noto Sans JP'; src: url(${dataUrl(file, 'font/woff2')}); font-weight: ${weight}; }`);
    }
  }
  return faces.join('\n');
}

const base = (faces) => `
  ${faces}
  * { box-sizing: border-box; margin: 0; }
  body { font-family: Inter, 'Noto Sans JP', 'IPAGothic', sans-serif; color: #111214; -webkit-font-smoothing: antialiased; }
`;

function slideHtml(faces, { shot, title, sub }, i) {
  // A light wash of the app's card colours, a different one on each slide.
  const tints = ['#3b6ea8', '#d4553f', '#4f8a4c', '#b08a3e', '#5b4a8a'];
  return `<!doctype html><style>${base(faces)}
    body { width: 1080px; height: 1920px; overflow: hidden; position: relative;
      background: radial-gradient(1200px 900px at 50% 1500px, color-mix(in srgb, ${tints[i % tints.length]} 22%, #f5f5f3), #f5f5f3); }
    .caption { position: absolute; top: 150px; left: 80px; right: 80px; text-align: center; }
    h1 { font-size: 78px; font-weight: 800; letter-spacing: -0.035em; line-height: 1.08; }
    p { margin-top: 26px; font-size: 38px; color: #4e525a; line-height: 1.3; letter-spacing: -0.01em; }
    .phone { position: absolute; left: 50%; top: 520px; width: 860px; transform: translateX(-50%);
      padding: 18px; border-radius: 84px; background: #111214;
      box-shadow: 0 40px 90px rgb(17 18 20 / 0.28), 0 8px 20px rgb(17 18 20 / 0.18); }
    .phone img { display: block; width: 100%; border-radius: 66px; }
  </style>
  <div class="caption"><h1>${title}</h1><p>${sub}</p></div>
  <div class="phone"><img src="${dataUrl(shot, 'image/png')}"></div>`;
}

function graphicHtml(faces, { tagline, cards }) {
  const logo = dataUrl(path.join(web, 'public/favicon.svg'), 'image/svg+xml');
  const stack = cards
    .map(([name, color, amount], i) => `<div class="card" style="--c:${color}; top:${i * 58}px; z-index:${i}">
        <span>${name}</span>${i === cards.length - 1 ? `<b>${amount}</b>` : `<span>${amount}</span>`}</div>`)
    .join('');
  return `<!doctype html><style>${base(faces)}
    body { width: 1024px; height: 500px; overflow: hidden; position: relative;
      background: radial-gradient(700px 500px at 85% 60%, #e6ebf2, #f5f5f3); }
    .brand { position: absolute; left: 72px; top: 0; bottom: 0; width: 470px; display: flex; flex-direction: column; justify-content: center; }
    .brand img { width: 104px; height: 104px; border-radius: 28px; box-shadow: 0 10px 26px rgb(17 18 20 / 0.18); }
    h1 { margin-top: 28px; font-size: 64px; font-weight: 800; letter-spacing: -0.04em; }
    p { margin-top: 14px; font-size: 27px; line-height: 1.3; color: #4e525a; letter-spacing: -0.01em; }
    .stack { position: absolute; right: 64px; top: 92px; width: 400px; height: 330px; transform: rotate(-6deg); }
    .card { position: absolute; left: 0; right: 0; height: 210px; border-radius: 22px; padding: 20px 24px; color: #fff;
      background: var(--c); display: flex; justify-content: space-between; align-items: flex-start; font-size: 21px; font-weight: 600;
      box-shadow: inset 0 1px 0 rgb(255 255 255 / 0.18), 0 -6px 16px rgb(17 18 20 / 0.12); }
    .card:last-child { flex-direction: column; justify-content: space-between; box-shadow: 0 24px 50px rgb(17 18 20 / 0.28); }
    .card b { font-size: 46px; letter-spacing: -0.035em; }
  </style>
  <div class="brand"><img src="${logo}"><h1>RudWallet</h1><p>${tagline}</p></div>
  <div class="stack">${stack}</div>`;
}

(async () => {
  const faces = fontFaces(process.argv[2]);
  const browser = await chromium.launch();
  for (const [locale, list] of Object.entries(slides)) {
    const out = path.join(__dirname, locale);
    fs.mkdirSync(out, { recursive: true });
    const page = await browser.newPage({ viewport: { width: 1080, height: 1920 } });
    for (const [i, slide] of list.entries()) {
      if (!fs.existsSync(slide.shot)) throw new Error(`${slide.shot} is missing: run the store screenshot tests first`);
      await page.setContent(slideHtml(faces, slide, i), { waitUntil: 'load' });
      await page.evaluate(() => document.fonts.ready);
      await page.screenshot({ path: path.join(out, `phone-${i + 1}.png`) });
    }
    await page.setViewportSize({ width: 1024, height: 500 });
    await page.setContent(graphicHtml(faces, graphic[locale]), { waitUntil: 'load' });
    await page.evaluate(() => document.fonts.ready);
    await page.screenshot({ path: path.join(out, 'feature-graphic.png') });
    await page.close();
    console.log(`${locale}: ${list.length} screenshots and the feature graphic`);
  }
  await browser.close();
})();
