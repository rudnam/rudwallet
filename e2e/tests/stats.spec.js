const { test, expect, signUp } = require('./fixtures');

test('stats over other periods, and how spending compares with usual', async ({ page }) => {
  await signUp(page);
  const api = page.request;
  const overview = await (await api.get('/api/wallet')).json();
  const food = overview.categories.find((c) => c.name === 'Food & Drinks').id;
  const cash = overview.accounts[0].id;
  const now = new Date();
  // The first of each month, early, so it is "by this point" whatever today is.
  const first = (monthsAgo) => new Date(now.getFullYear(), now.getMonth() - monthsAgo, 1, 0, 5).toISOString();
  for (const [ago, amount] of [[3, 2000], [2, 2000], [1, 2000], [0, 5000]]) {
    const r = { kind: 'expense', amount, account_id: cash, category_id: food, occurred_at: first(ago), payee: `Lunch ${ago}` };
    expect((await api.post('/api/transactions', { data: r })).status()).toBe(201);
  }
  await api.post('/api/transactions', {
    data: { kind: 'income', amount: 10000, account_id: cash, occurred_at: first(0), payee: 'Pay' },
  });

  // From Wallet, Insights opens this month.
  await page.reload();
  await page.getByRole('navigation', { name: 'Main' }).getByRole('link', { name: 'Insights' }).click();
  const month = now.toLocaleDateString(undefined, { year: 'numeric', month: 'long' });
  await expect(page.locator('.month-picker h2').filter({ hasText: month })).toBeVisible();
  await expect(page.locator('.tabs .on')).toHaveText('Month');
  const pickerHeight = (await page.locator('.month-picker').boundingBox()).height;
  await expect(page.locator('.hero-figure')).toHaveText('¥5,000');

  const verdict = page.locator('.verdict');
  await expect(verdict).toHaveText(/^150% more than usual/);
  // Where it went says what each category usually comes to, and the difference.
  const went = page.getByRole('list', { name: 'Spending by category' });
  await expect(went.getByRole('listitem')).toHaveText(/Food & Drinks.*Usually ¥2,000.*¥5,000.*\+¥3,000/);
  await expect(page.getByRole('list', { name: 'Income by category' })).toContainText('¥10,000');

  // The chart adds spending up day by day, against the months before added up the same way:
  // focused, it tells today's, which is the verdict's usual.
  const chart = page.getByRole('img', { name: /Spending added up day by day, against the usual pace/ });
  await expect(page.getByText('Usual, last 3 months')).toBeVisible();
  await chart.focus();
  await expect(page.locator('.pace-keys')).toContainText('¥5,000, usually ¥2,000');
  await chart.press('Home');
  await expect(page.locator('.pace-keys')).toContainText('¥5,000, usually ¥2,000');

  // The month before: about usual, compared with the months before it.
  // It was loaded ahead, so it shows at once even when the server is slow.
  await page.waitForLoadState('networkidle');
  await page.route('**/api/stats?*', async (route) => {
    await new Promise((r) => setTimeout(r, 5000));
    await route.continue().catch(() => {});
  });
  await page.getByRole('button', { name: 'Previous month' }).click();
  const last = new Date(now.getFullYear(), now.getMonth() - 1, 1).toLocaleDateString(undefined, { year: 'numeric', month: 'long' });
  await expect(page.locator('.month-picker h2').filter({ hasText: last })).toBeVisible();
  await expect(page.locator('.hero-figure')).toHaveText('¥2,000', { timeout: 1000 });
  await page.unroute('**/api/stats?*');
  await expect(verdict).toHaveText('About as much as usual');

  // A year, by month.
  await page.getByText('Year', { exact: true }).click();
  await expect(page.locator('.tabs .on')).toHaveText('Year');
  expect(Math.abs((await page.locator('.month-picker').boundingBox()).height - pickerHeight)).toBeLessThan(1);
  await expect(page.locator('.month-picker h2').filter({ hasText: String(new Date(now.getFullYear(), now.getMonth() - 1, 1).getFullYear()) })).toBeVisible();
  await expect(page.getByRole('img', { name: /Spending added up day by day/ })).toBeVisible();
  // The seeded months reach back three months before the one shown.
  if (new Date(now.getFullYear(), now.getMonth() - 4, 1).getFullYear() === new Date(now.getFullYear(), now.getMonth() - 1, 1).getFullYear())
    await expect(page.getByText('Nothing earlier to compare with yet')).toBeVisible();

  // A week, by day.
  await page.getByText('Week', { exact: true }).click();
  await expect(page.locator('.tabs .on')).toHaveText('Week');
  expect(Math.abs((await page.locator('.month-picker').boundingBox()).height - pickerHeight)).toBeLessThan(1);
  await expect(page.getByRole('img', { name: /Spending added up day by day/ })).toBeVisible();

  // Any range.
  await page.getByText('Range', { exact: true }).click();
  await expect(page.locator('.tabs .on')).toHaveText('Range');
  const p = (n) => String(n).padStart(2, '0');
  const day = (d) => `${d.getFullYear()}-${p(d.getMonth() + 1)}-${p(d.getDate())}`;
  await page.getByLabel('From', { exact: true }).fill(day(new Date(now.getFullYear(), now.getMonth() - 3, 1)));
  await page.getByLabel('To', { exact: true }).fill(day(now));
  await expect(page.locator('.hero-figure')).toHaveText('¥11,000');
  await expect(page.getByRole('list', { name: 'Spending by category' })).toContainText('Food & Drinks');
});
