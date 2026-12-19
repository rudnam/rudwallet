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
else {
  translate();
  document.querySelector('#language-toggle')?.addEventListener('click', () => {
    setLanguage(language() === 'ja' ? 'en' : 'ja');
    translate();
  });
  const still = matchMedia('(prefers-reduced-motion: reduce)').matches;
  frostBar();
  followStory();
  if (!still) {
    revealOnScroll();
    playPayments();
  }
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
  // The switch names the other language, in that language.
  const toggle = document.querySelector<HTMLElement>('#language-toggle');
  if (toggle) toggle.lang = ja ? 'en' : 'ja';
}

// The bar frosts once the page has moved under it.
function frostBar() {
  const bar = document.querySelector('.landing-bar');
  if (!bar) return;
  const update = () => bar.classList.toggle('scrolled', scrollY > 8);
  addEventListener('scroll', update, { passive: true });
  update();
}

// Sections rise in as they come into view, once each. Without
// IntersectionObserver (or with reduced motion) nothing is hidden.
function revealOnScroll() {
  if (!('IntersectionObserver' in window)) return;
  document.documentElement.classList.add('motion');
  const seen = new IntersectionObserver(
    (entries) => {
      for (const e of entries) {
        if (!e.isIntersecting) continue;
        e.target.classList.add('in');
        seen.unobserve(e.target);
      }
    },
    { rootMargin: '0px 0px -12% 0px' },
  );
  document.querySelectorAll('.reveal').forEach((el) => seen.observe(el));
}

// How it works: the step nearest the middle of the screen is the one its
// picture shows. Works with reduced motion too; only the fades go.
function followStory() {
  const steps = [...document.querySelectorAll<HTMLElement>('.story-step')];
  const panels = [...document.querySelectorAll<HTMLElement>('.stage-panel')];
  if (!steps.length || steps.length !== panels.length) return;
  let current = 0;
  let queued = false;
  const update = () => {
    queued = false;
    const middle = innerHeight / 2;
    let best = 0;
    let bestDistance = Infinity;
    steps.forEach((step, i) => {
      const r = step.getBoundingClientRect();
      const distance = Math.abs(r.top + r.height / 2 - middle);
      if (distance < bestDistance) [best, bestDistance] = [i, distance];
    });
    if (best === current) return;
    current = best;
    steps.forEach((s, i) => s.classList.toggle('on', i === best));
    panels.forEach((p, i) => p.classList.toggle('on', i === best));
  };
  addEventListener('scroll', () => {
    if (!queued) requestAnimationFrame(update);
    queued = true;
  }, { passive: true });
  update();
}

// The hero: each payment arrives as a notification, which then becomes its
// record at the top of today's list, and the figures roll up. Loops while
// the hero is on screen. Without this, the list simply shows the day.
function playPayments() {
  const screen = document.querySelector<HTMLElement>('.screen');
  const records = [...document.querySelectorAll<HTMLElement>('.feed .record')];
  const notices = [...document.querySelectorAll<HTMLElement>('.heads .notice')];
  const monthEl = document.querySelector<HTMLElement>('#month-total');
  const netEl = document.querySelector<HTMLElement>('#day-net');
  if (!screen || !monthEl || !netEl || records.length !== notices.length) return;
  const amounts = records.map((r) => Number(r.dataset.amount));
  const before = 86034 - amounts.reduce((a, b) => a + b, 0); // the month before today's payments
  const yen = (n: number) => '¥' + n.toLocaleString('en-US');

  let shown = 0;
  let roll = 0;
  const figures = (today: number) => {
    cancelAnimationFrame(roll);
    const from = shown;
    const start = performance.now();
    const step = (now: number) => {
      const t = Math.min(1, (now - start) / 700);
      shown = Math.round(from + (today - from) * (1 - (1 - t) ** 4));
      monthEl.textContent = yen(before + shown);
      netEl.textContent = shown ? '-' + yen(shown) : '';
      if (t < 1) roll = requestAnimationFrame(step);
    };
    roll = requestAnimationFrame(step);
  };

  // Ticks: 2i shows payment i's notification, 2i+1 files it; 10 clears.
  const last = 2 * records.length - 1;
  let tick = -1;
  const draw = () => {
    const filed = records.map((_, i) => tick >= 2 * i + 1 && tick <= last + 3);
    const count = filed.filter(Boolean).length;
    records.forEach((r, i) => {
      r.classList.toggle('out', !filed[i]);
      r.classList.toggle('first', i === count - 1);
      if (filed[i]) r.style.setProperty('--y', `${(count - 1 - i) * 72}px`);
      else r.style.removeProperty('--y');
    });
    notices.forEach((n, i) => {
      n.classList.toggle('show', tick === 2 * i);
      n.classList.toggle('gone', tick > 2 * i);
    });
    figures(amounts.reduce((sum, a, i) => sum + (filed[i] ? a : 0), 0));
  };
  let timer = 0;
  const run = () => {
    if (timer) return;
    timer = window.setInterval(() => {
      tick = (tick + 1) % (last + 5);
      draw();
    }, 1150);
  };
  const pause = () => {
    clearInterval(timer);
    timer = 0;
  };

  // Start from an empty day, then play only while the hero can be seen.
  draw();
  const visible = new IntersectionObserver(([e]) => (e.isIntersecting && !document.hidden ? run() : pause()));
  visible.observe(screen);
  document.addEventListener('visibilitychange', () => {
    if (document.hidden) pause();
    else if (screen.getBoundingClientRect().top < innerHeight) run();
  });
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
