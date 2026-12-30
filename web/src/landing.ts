// The introduction page at /. The app moved from / to /app/, so anything
// still meant for the app is sent on there: links to its pages (/#/records),
// the notices older servers redirect to (/?email=confirmed), and the app
// installed from / before the move, which still opens at /.
import './styles.css';
import './landing.css';
import { language, setLanguage } from './language';

const forApp =
  location.hash.startsWith('#/') ||
  /[?&](email|signin_error)=/.test(location.search) ||
  matchMedia('(display-mode: standalone)').matches;
if (forApp) location.replace('/app/' + location.search + location.hash);
else init();

function init() {
  const still = matchMedia('(prefers-reduced-motion: reduce)').matches;
  if (!still) document.documentElement.classList.add('motion');

  const updateLife = setupGoals();
  const renderMonth = setupSpending(still);
  setupNetWorth(still);
  setupAccounts();
  frostBar(still);
  revealOnScroll();

  const applyLang = () => {
    translate();
    updateLife();
    renderMonth(false);
  };
  applyLang();
  document.querySelector('#language-toggle')?.addEventListener('click', () => {
    setLanguage(language() === 'ja' ? 'en' : 'ja');
    applyLang();
  });
  offerDemo();
}

// The page is written in English; each text's Japanese is in its data-ja
// (HTML, ours). The English is kept in data-en to switch back.
function translate() {
  const ja = language() === 'ja';
  document.querySelectorAll<HTMLElement>('[data-ja]').forEach((el) => {
    el.dataset.en ??= el.innerHTML;
    el.innerHTML = ja ? el.dataset.ja! : el.dataset.en;
  });
  const description = document.querySelector<HTMLMetaElement>('meta[data-ja-content]');
  if (description) {
    description.dataset.en ??= description.content;
    description.content = ja ? description.dataset.jaContent! : description.dataset.en;
  }
  const toggle = document.querySelector<HTMLElement>('#language-toggle');
  if (toggle) toggle.lang = ja ? 'en' : 'ja';
}

// The bar frosts once the page has moved under it; showcase gains subtle depth.
function frostBar(still: boolean) {
  const bar = document.querySelector('.landing-bar');
  const showcase = document.querySelector<HTMLElement>('.showcase');
  const update = () => {
    bar?.classList.toggle('scrolled', scrollY > 8);
    if (!still && showcase && innerWidth > 880) {
      const p = Math.min(1, scrollY / 420);
      showcase.style.transform = `translateY(${-p * 12}px) scale(${1 + p * 0.012})`;
    }
  };
  addEventListener('scroll', update, { passive: true });
  update();
}

function revealOnScroll() {
  const els = document.querySelectorAll<HTMLElement>('[data-reveal]');
  const io = new IntersectionObserver(
    (entries) => {
      for (const e of entries) {
        if (e.isIntersecting) {
          e.target.classList.add('in');
          io.unobserve(e.target);
        }
      }
    },
    { threshold: 0.14 },
  );
  els.forEach((el) => io.observe(el));
}

function tweenNumber(el: HTMLElement, from: number, to: number, format: (n: number) => string, still: boolean, duration = 420) {
  if (still) {
    el.textContent = format(to);
    return;
  }
  const start = performance.now();
  const step = (now: number) => {
    const t = Math.min(1, (now - start) / duration);
    const v = Math.round(from + (to - from) * (1 - (1 - t) ** 3));
    el.textContent = format(v);
    if (t < 1) requestAnimationFrame(step);
  };
  requestAnimationFrame(step);
}

// Expandable By type accounts in the hero showcase.
function setupAccounts() {
  document.querySelectorAll<HTMLButtonElement>('#acc-list button.acc-row').forEach((btn) => {
    btn.addEventListener('click', () => {
      const item = btn.closest('.acc-item');
      if (!item) return;
      const open = item.classList.toggle('open');
      btn.setAttribute('aria-expanded', String(open));
    });
  });
}

// Interactive Net worth scrub in the hero showcase.
function setupNetWorth(still: boolean) {
  const points = [
    { label: 'May', val: 3668100, x: 4, y: 106 },
    { label: 'Jun', val: 3732000, x: 44, y: 100 },
    { label: 'Jul', val: 3789400, x: 84, y: 95 },
    { label: 'Aug', val: 3860200, x: 124, y: 88 },
    { label: 'Sep', val: 3812500, x: 164, y: 92 },
    { label: 'Oct', val: 3948000, x: 204, y: 79 },
    { label: 'Nov', val: 4012000, x: 244, y: 72 },
    { label: 'Dec', val: 4088500, x: 284, y: 64 },
    { label: 'Jan', val: 4145000, x: 324, y: 55 },
    { label: 'Feb', val: 4192000, x: 364, y: 46 },
    { label: 'Mar', val: 4240100, x: 404, y: 34 },
    { label: 'Apr', val: 4280500, x: 436, y: 22 },
  ];
  const chart = document.getElementById('nw-chart');
  const svg = chart?.querySelector('svg');
  const valEl = document.getElementById('nw-val');
  const deltaEl = document.getElementById('nw-delta');
  const guide = document.getElementById('nw-guide');
  const dot = document.getElementById('nw-dot');
  if (!chart || !svg || !valEl || !deltaEl || !guide || !dot) return;

  if (!still) tweenNumber(valEl, 3668100, 4280500, (n) => '¥' + n.toLocaleString('en-US'), false, 900);

  const resetDelta = () => {
    deltaEl.textContent = '';
    const strong = document.createElement('strong');
    strong.textContent = '+¥612,400';
    const span = document.createElement('span');
    span.className = 'muted';
    span.textContent = language() === 'ja' ? ' 過去1年' : ' in a year';
    deltaEl.append(strong, span);
  };

  svg.addEventListener('pointermove', (e) => {
    const r = svg.getBoundingClientRect();
    const rel = ((e.clientX - r.left) / r.width) * 440;
    let best = points[0];
    for (const p of points) if (Math.abs(p.x - rel) < Math.abs(best.x - rel)) best = p;
    chart.classList.add('scrubbing');
    valEl.textContent = '¥' + best.val.toLocaleString('en-US');
    deltaEl.textContent = '';
    const span = document.createElement('span');
    span.className = 'muted';
    span.textContent = best.label;
    deltaEl.append(span);
    guide.setAttribute('x1', String(best.x));
    guide.setAttribute('x2', String(best.x));
    dot.setAttribute('cx', String(best.x));
    dot.setAttribute('cy', String(best.y));
  });

  svg.addEventListener('pointerleave', () => {
    chart.classList.remove('scrubbing');
    valEl.textContent = '¥4,280,500';
    resetDelta();
  });
}

// Interactive Goals LifeChart + monthly savings slider.
function setupGoals(): () => void {
  const slider = document.getElementById('save-slider') as HTMLInputElement | null;
  const lifeSaving = document.getElementById('life-saving');
  const lifeTarget = document.getElementById('life-target');
  const lifeAhead = document.getElementById('life-ahead');
  const lifeDot = document.getElementById('life-dot');
  const lifeRing = document.getElementById('life-ring');
  const lifeYear = document.getElementById('life-year');
  const g1When = document.getElementById('g1-when');
  const g2When = document.getElementById('g2-when');
  const monthsShort = ['Jan', 'Feb', 'Mar', 'Apr', 'May', 'Jun', 'Jul', 'Aug', 'Sep', 'Oct', 'Nov', 'Dec'];

  const update = () => {
    if (!slider || !lifeSaving || !lifeTarget || !lifeAhead || !lifeDot || !lifeRing || !lifeYear || !g1When || !g2When) return;
    const ja = language() === 'ja';
    const monthly = Number(slider.value);
    const fmt = '¥' + monthly.toLocaleString('en-US');
    lifeSaving.textContent = ja ? `毎月 ${fmt} の積立` : `Saving ${fmt} a month`;
    const m1 = Math.max(4, Math.round(690000 / monthly));
    const m2 = Math.max(18, Math.round(6900000 / (monthly * 1.15)));
    const fmtDate = (ahead: number) => {
      const d = new Date(2026, 3 + ahead, 1);
      return ja ? `${d.getFullYear()}年${d.getMonth() + 1}月` : `${monthsShort[d.getMonth()]} ${d.getFullYear()}`;
    };
    const targetYear = new Date(2026, 3 + m2, 1).getFullYear();
    lifeTarget.textContent = ja ? `${targetYear}年に ¥10M` : `¥10M by ${targetYear}`;
    lifeYear.textContent = String(targetYear);
    g1When.textContent = (ja ? '達成予定 ' : 'Ready ') + fmtDate(m1);
    g2When.textContent = (ja ? '達成予定 ' : 'Ready ') + fmtDate(m2);
    const endX = Math.round(Math.min(346, Math.max(200, 180 + (m2 / 140) * 165)));
    const mid1 = Math.round(108 + (endX - 108) * 0.36);
    const mid2 = Math.round(108 + (endX - 108) * 0.72);
    lifeAhead.setAttribute('d', `M 108 92 C ${mid1} 74, ${mid2} 46, ${endX} 22`);
    lifeDot.setAttribute('cx', String(endX));
    lifeRing.setAttribute('cx', String(endX));
    lifeYear.setAttribute('x', String(endX));
  };

  slider?.addEventListener('input', update);
  return update;
}

// Interactive 6-month Spending explorer matching Save's .period-bars.
function setupSpending(still: boolean): (animate?: boolean) => void {
  const monthsData: { key: string; ja: string; full: string; total: number; diff: number; cats: [string, string, number, string][] }[] = [
    { key: 'Nov', ja: '11月', full: 'November', total: 142300, diff: -61544, cats: [['Food & Drinks', '食費・飲食', 62400, 'c-food'], ['Shopping', '買い物', 41200, 'c-shop'], ['Bills & Utilities', '光熱費・通信', 24100, 'c-bill'], ['Travel', '交通・旅行', 14600, 'c-trip']] },
    { key: 'Dec', ja: '12月', full: 'December', total: 198400, diff: -5444, cats: [['Food & Drinks', '食費・飲食', 74200, 'c-food'], ['Shopping', '買い物', 68900, 'c-shop'], ['Bills & Utilities', '光熱費・通信', 28300, 'c-bill'], ['Travel', '交通・旅行', 27000, 'c-trip']] },
    { key: 'Jan', ja: '1月', full: 'January', total: 241800, diff: 37956, cats: [['Food & Drinks', '食費・飲食', 84100, 'c-food'], ['Shopping', '買い物', 92400, 'c-shop'], ['Travel', '交通・旅行', 41200, 'c-trip'], ['Bills & Utilities', '光熱費・通信', 24100, 'c-bill']] },
    { key: 'Feb', ja: '2月', full: 'February', total: 164900, diff: -38944, cats: [['Food & Drinks', '食費・飲食', 69500, 'c-food'], ['Shopping', '買い物', 48300, 'c-shop'], ['Bills & Utilities', '光熱費・通信', 26900, 'c-bill'], ['Travel', '交通・旅行', 20200, 'c-trip']] },
    { key: 'Mar', ja: '3月', full: 'March', total: 212400, diff: 8556, cats: [['Food & Drinks', '食費・飲食', 82100, 'c-food'], ['Shopping', '買い物', 69400, 'c-shop'], ['Bills & Utilities', '光熱費・通信', 34900, 'c-bill'], ['Travel', '交通・旅行', 26000, 'c-trip']] },
    { key: 'Apr', ja: '4月', full: 'April', total: 186570, diff: -17274, cats: [['Food & Drinks', '食費・飲食', 87838, 'c-food'], ['Shopping', '買い物', 55592, 'c-shop'], ['Bills & Utilities', '光熱費・通信', 27634, 'c-bill'], ['Travel', '交通・旅行', 15506, 'c-trip']] },
  ];
  let active = 5;
  let shownTotal = monthsData[5].total;
  const maxM = Math.max(...monthsData.map((m) => m.total));

  const mbarsEl = document.getElementById('mbars');
  const spTitle = document.getElementById('sp-title');
  const spTotal = document.getElementById('sp-total');
  const spVerdict = document.getElementById('sp-verdict');
  const spBudget = document.getElementById('sp-budget');
  const spPaceFill = document.getElementById('sp-pace-fill');
  const spCats = document.getElementById('sp-cats');
  const spPrev = document.getElementById('sp-prev') as HTMLButtonElement | null;
  const spNext = document.getElementById('sp-next') as HTMLButtonElement | null;

  const render = (animate = true) => {
    if (!mbarsEl || !spTitle || !spTotal || !spVerdict || !spBudget || !spPaceFill || !spCats || !spPrev || !spNext) return;
    const ja = language() === 'ja';
    const prevTotal = shownTotal;
    const m = monthsData[active];
    shownTotal = m.total;
    spPrev.disabled = active === 0;
    spNext.disabled = active === monthsData.length - 1;

    mbarsEl.textContent = '';
    monthsData.forEach((d, i) => {
      const btn = document.createElement('button');
      btn.type = 'button';
      btn.className = i === active ? 'mbar on' : 'mbar';
      const wrap = document.createElement('span');
      wrap.className = 'mbar-wrap';
      const col = document.createElement('span');
      col.className = 'mbar-col';
      col.style.setProperty('--h', `${Math.max(8, Math.round((d.total / maxM) * 114))}px`);
      wrap.append(col);
      const label = document.createElement('span');
      label.textContent = ja ? d.ja : d.key;
      btn.append(wrap, label);
      btn.addEventListener('click', () => {
        active = i;
        render(true);
      });
      mbarsEl.append(btn);
    });

    spTitle.textContent = ja ? `${m.ja}の支出` : `Spent in ${m.full}`;
    if (animate) tweenNumber(spTotal, prevTotal, m.total, (n) => '¥' + n.toLocaleString('en-US'), still, 380);
    else spTotal.textContent = '¥' + m.total.toLocaleString('en-US');

    const absDiff = '¥' + Math.abs(m.diff).toLocaleString('en-US');
    spVerdict.classList.toggle('less', m.diff <= 0);
    spVerdict.classList.toggle('over', m.diff > 0);
    spVerdict.textContent = m.diff <= 0
      ? (ja ? `いつもより ${absDiff} 少ない` : `${absDiff} less than usual`)
      : (ja ? `いつもより ${absDiff} 多い` : `${absDiff} more than usual`);

    const budget = 220000;
    const pct = Math.min(100, Math.round((m.total / budget) * 100));
    spBudget.textContent = ja ? `¥${m.total.toLocaleString('en-US')} / ¥220,000` : `¥${m.total.toLocaleString('en-US')} of ¥220,000`;
    spPaceFill.style.width = `${pct}%`;
    spPaceFill.classList.toggle('ahead', pct > 62);

    const topCat = m.cats[0][2];
    spCats.textContent = '';
    for (const [en, jn, val, cls] of m.cats) {
      const row = document.createElement('div');
      const top = document.createElement('div');
      top.className = 'cat-bar-top';
      const name = document.createElement('span');
      name.textContent = ja ? jn : en;
      const amt = document.createElement('span');
      amt.className = 'num muted';
      amt.textContent = '¥' + val.toLocaleString('en-US');
      top.append(name, amt);
      const track = document.createElement('span');
      track.className = 'cat-bar-track';
      const fill = document.createElement('span');
      fill.className = cls;
      fill.style.width = `${Math.round((val / topCat) * 100)}%`;
      track.append(fill);
      row.append(top, track);
      spCats.append(row);
    }
  };

  spPrev?.addEventListener('click', () => {
    if (active > 0) {
      active -= 1;
      render(true);
    }
  });
  spNext?.addEventListener('click', () => {
    if (active < monthsData.length - 1) {
      active += 1;
      render(true);
    }
  });
  return render;
}

// "Try the demo" shows only when the server offers demos.
async function offerDemo() {
  try {
    const res = await fetch('/api/auth/options');
    if (!res.ok) return;
    const { demo } = (await res.json()) as { demo?: boolean };
    if (demo) document.querySelectorAll<HTMLElement>('[data-demo-hidden]').forEach((el) => (el.hidden = false));
  } catch {
    // Offline or an older server: just don't offer it.
  }
}
