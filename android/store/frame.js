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

// In the order the listing shows them: what Save is, then what sets it apart.
const slides = {
  'en-US': [
    { shot: shots('wallet', 'wallet-store'), title: 'All your money,<br>at a glance' },
    { shot: shots('check', 'check-store'), title: 'Payments record<br>themselves' },
    { shot: shots('start', 'start-store'), title: 'Know when<br>you’ll have it' },
    { shot: shots('insights', 'insights-store'), title: 'See where<br>it goes' },
    { shot: shots('record', 'record-store'), title: 'Add one<br>in seconds' },
  ],
  'ja-JP': [
    { shot: shots('wallet', 'wallet-store-ja'), title: 'お金のすべてを<br>ひと目で' },
    { shot: shots('check', 'check-store-ja'), title: '支払いは<br>自動で記録' },
    { shot: shots('start', 'start-store-ja'), title: 'いつ貯まるかが<br>わかる' },
    { shot: shots('insights', 'insights-store-ja'), title: 'お金の行き先が<br>わかる' },
    { shot: shots('record', 'record-store-ja'), title: '数秒で<br>記録' },
  ],
};

const taglines = { 'en-US': 'All your money,<br>and what it’s for.', 'ja-JP': 'お金のすべてと、<br>その使いみち。' };

const dataUrl = (file, type) => `data:${type};base64,${fs.readFileSync(file).toString('base64')}`;

function fontFaces(fontsDir) {
  const faces = [
    `@font-face { font-family: Figtree; src: url(${dataUrl(path.join(web, 'src/fonts/figtree-latin.woff2'), 'font/woff2')}); font-weight: 300 900; }`,
  ];
  const jp = fontsDir && path.join(fontsDir, 'node_modules/@fontsource/noto-sans-jp/files');
  if (jp && fs.existsSync(jp)) {
    for (const weight of [400, 700]) {
      const file = path.join(jp, `noto-sans-jp-japanese-${weight}-normal.woff2`);
      faces.push(`@font-face { font-family: 'Noto Sans JP'; src: url(${dataUrl(file, 'font/woff2')}); font-weight: ${weight}; }`);
    }
  }
  return faces.join('\n');
}

const base = (faces) => `
  ${faces}
  * { box-sizing: border-box; margin: 0; }
  body { font-family: Figtree, 'Noto Sans JP', 'Noto Sans CJK JP', sans-serif; color: #171614; background: #f4f3f1; -webkit-font-smoothing: antialiased; }
`;

const phone = (shot) => `<div class="phone"><img src="${dataUrl(shot, 'image/png')}"></div>`;

function slideHtml(faces, { shot, title }) {
  return `<!doctype html><style>${base(faces)}
    body { width: 1080px; height: 1920px; overflow: hidden; position: relative; }
    h1 { position: absolute; top: 132px; left: 0; right: 0; text-align: center; font-size: 92px; font-weight: 680; letter-spacing: -0.03em; line-height: 1.12; }
    :lang(ja) h1 { font-weight: 700; letter-spacing: 0; font-size: 84px; line-height: 1.25; }
    .phone { position: absolute; left: 50%; top: 468px; width: 850px; transform: translateX(-50%); padding: 16px; border-radius: 88px; background: #171614; }
    .phone img { display: block; width: 100%; border-radius: 72px; }
  </style><h1>${title}</h1>${phone(shot)}`;
}

function graphicHtml(faces, locale) {
  const logo = dataUrl(path.join(web, 'public/favicon.svg'), 'image/svg+xml');
  return `<!doctype html><style>${base(faces)}
    body { width: 1024px; height: 500px; overflow: hidden; position: relative; }
    .brand { position: absolute; left: 84px; top: 0; bottom: 0; display: flex; flex-direction: column; justify-content: center; }
    .brand img { width: 112px; height: 112px; }
    h1 { margin-top: 26px; font-size: 76px; font-weight: 680; letter-spacing: -0.035em; line-height: 1; }
    p { margin-top: 20px; font-size: 30px; line-height: 1.32; color: #6d6a66; }
    .phone { position: absolute; right: 92px; top: 62px; width: 380px; padding: 8px; border-radius: 46px; background: #171614; }
    .phone img { display: block; width: 100%; border-radius: 38px; }
  </style>
  <div class="brand"><img src="${logo}"><h1>Save</h1><p>${taglines[locale]}</p></div>${phone(slides[locale][0].shot)}`;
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
      await page.setContent(slideHtml(faces, slide).replace('<!doctype html>', `<!doctype html><html lang="${locale.slice(0, 2)}">`), { waitUntil: 'load' });
      await page.evaluate(() => document.fonts.ready);
      await page.screenshot({ path: path.join(out, `phone-${i + 1}.png`) });
    }
    await page.setViewportSize({ width: 1024, height: 500 });
    await page.setContent(graphicHtml(faces, locale), { waitUntil: 'load' });
    await page.evaluate(() => document.fonts.ready);
    await page.screenshot({ path: path.join(out, 'feature-graphic.png') });
    await page.close();
    console.log(`${locale}: ${list.length} screenshots and the feature graphic`);
  }
  await browser.close();
})();
