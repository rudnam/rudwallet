// What moves, and how: the rules at the top of web/src/motion.ts, frame by frame.
const { test, expect, signUp } = require('./fixtures');

/** What look() says at each frame, from now until ms have passed; do() starts it. */
const frames = (page, ms, look, act) =>
  page.evaluate(
    ([ms, look, act]) =>
      new Promise((done) => {
        const see = new Function(`return (${look})()`);
        const seen = [];
        let began;
        const step = (now) => {
          began ??= now;
          seen.push(see());
          if (now - began < ms) requestAnimationFrame(step);
          else done(seen);
        };
        if (act) new Function(`return (${act})()`)();
        requestAnimationFrame(step);
      }),
    [ms, look.toString(), act?.toString()],
  );

/** On its way between two heights, not only at them. */
const between = (seen, a, b) => seen.filter((v) => v > Math.min(a, b) + 4 && v < Math.max(a, b) - 4).length;

async function goalWithMoney(page) {
  await signUp(page);
  const api = page.request;
  const res = await api.post('/api/goals', { data: { name: 'Okinawa', icon: 'savings', amount: 100000, follows: 'set_aside', monthly: 10000 } });
  expect(res.status()).toBe(201);
  const { id } = await res.json();
  for (const amount of [1000, 2000, 3000]) expect((await api.post(`/api/goals/${id}/deposits`, { data: { amount } })).status()).toBe(201);
  await page.goto(`/app/#/goal?id=${id}`);
  await page.reload(); // what was added behind the page's back
  const added = page.getByRole('list', { name: 'Added' });
  await expect(added.getByRole('listitem')).toHaveCount(3);
  // Settled: nothing left on its way in.
  await expect.poll(() => added.evaluate((el) => el.getAnimations({ subtree: true }).length)).toBe(0);
  return added;
}

const listHeight = () => document.querySelector('ul[aria-label="Added"]')?.offsetHeight ?? 0;
const deleteSecond = () => document.querySelectorAll('ul[aria-label="Added"] .quiet-icon')[1].click();

test('a row that goes closes up, and what is said goes back down', async ({ page }) => {
  const added = await goalWithMoney(page);
  const before = await page.evaluate(listHeight);
  const seen = await frames(page, 900, listHeight, deleteSecond);
  const after = seen.at(-1);
  expect(after).toBeLessThan(before - 40);
  expect(between(seen, before, after), `${seen}`).toBeGreaterThan(2);
  // Never taller again on the way.
  expect(seen.every((v, i) => i === 0 || v <= seen[i - 1] + 1), `${seen}`).toBe(true);
  await expect(added.getByRole('listitem')).toHaveCount(2);
  await expect(added.locator('[aria-hidden="true"].deposit')).toHaveCount(0);

  await expect(page.getByText('Deleted', { exact: true })).toBeVisible();
  const said = await frames(page, 2600, () => {
    const el = document.querySelector('.toast');
    return el.textContent ? Number(getComputedStyle(el).opacity) : null;
  });
  expect(said.at(-1)).toBe(null);
  expect(said.filter((v) => v !== null && v > 0.05 && v < 0.95).length, `${said.slice(-40)}`).toBeGreaterThan(2);
});

test('with less motion asked for, it is all simply there', async ({ page }) => {
  await page.emulateMedia({ reducedMotion: 'reduce' });
  await goalWithMoney(page);
  const before = await page.evaluate(listHeight);
  const seen = await frames(page, 900, listHeight, deleteSecond);
  expect(seen.at(-1)).toBeLessThan(before - 40);
  expect(between(seen, before, seen.at(-1)), `${seen}`).toBe(0);
});

test('a digit that rolls takes the room it needs on the way', async ({ page }) => {
  await goalWithMoney(page); // 6%
  await expect(page.locator('.ring-figure .digit')).toHaveCount(0); // its own roll is over
  await page.getByRole('button', { name: 'Add money' }).click();
  await page.getByRole('dialog').getByLabel('Amount (JPY)').fill('5000');
  const seen = await frames(
    page,
    1500,
    () => {
      const digits = [...document.querySelectorAll('.ring-figure .digit')].map((d) => d.getBoundingClientRect());
      return digits.length ? { width: digits.reduce((sum, r) => sum + r.width, 0), apart: digits.every((r, i) => i === 0 || r.left >= digits[i - 1].right - 1) } : null;
    },
    () => document.querySelector('dialog button[type=submit]').click(),
  );
  const rolling = seen.filter(Boolean);
  expect(rolling.length).toBeGreaterThan(5);
  expect(rolling.every((r) => r.apart)).toBe(true);
  // 06 to 11: two narrow digits, where two wide ones were.
  expect(rolling[0].width).toBeGreaterThan(rolling.at(-1).width + 8);
});

test("net worth's line bends from one period into the next", async ({ page }) => {
  await signUp(page);
  const cash = (await (await page.request.get('/api/wallet')).json()).accounts[0].id;
  const day = (n) => new Date(Date.now() - n * 86400e3).toISOString();
  for (const [ago, amount] of [[300, 500000], [200, 10000], [100, 300000], [20, 900000], [8, 20000]]) {
    const kind = amount < 100000 ? 'expense' : 'income';
    expect((await page.request.post('/api/transactions', { data: { kind, amount: kind === 'expense' ? amount * 15 : amount, account_id: cash, occurred_at: day(ago), payee: 'Any' } })).status()).toBe(201);
  }
  await page.reload();
  await expect(page.locator('.line-chart .line')).toBeVisible();
  // Drawn in already.
  await page.waitForFunction(() => document.querySelector('.line-chart .draws-in').getAnimations().every((a) => a.playState === 'finished'));
  /** How high the line stands halfway along. */
  const middle = () => {
    const line = document.querySelector('.line-chart .line');
    return line.getPointAtLength(line.getTotalLength() / 2).y;
  };
  const before = await page.evaluate(middle);
  const seen = await frames(page, 900, middle, () => document.querySelector('.periods input[value="1m"]').click());
  expect(new Set(seen.map((v) => v.toFixed(1))).size, `${seen}`).toBeGreaterThan(5);
  // It sets off from the line before, and it isn't drawn anew.
  expect(Math.abs(seen[0] - before)).toBeLessThan(40);
  expect(await page.evaluate(() => document.querySelector('.line-chart .draws-in').getAnimations().every((a) => a.playState === 'finished'))).toBe(true);
});

test.describe('on a phone', () => {
  test.use({ viewport: { width: 390, height: 844 }, hasTouch: true, isMobile: true });

  test('a digit more moves the others along', async ({ page }) => {
    await signUp(page);
    await page.goto('/app/#/');
    await page.getByRole('button', { name: 'Add record' }).click();
    const pad = page.getByRole('group', { name: 'Number pad' });
    await pad.getByRole('button', { name: '1', exact: true }).click();
    await pad.getByRole('button', { name: '2', exact: true }).click();
    await page.waitForTimeout(300); // eslint-disable-line -- the last digit has settled
    const left = () => document.querySelector('.amount-input [aria-hidden]').getBoundingClientRect().left;
    const before = await page.evaluate(left);
    const seen = await frames(page, 400, left, () => [...document.querySelectorAll('.number-pad .key')].find((k) => k.textContent === '3').click());
    const after = seen.at(-1);
    expect(after).toBeLessThan(before - 8);
    expect(seen.filter((v) => v < before - 1 && v > after + 1).length, `${seen}`).toBeGreaterThan(1);
  });
});
