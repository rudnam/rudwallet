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

  // From Home, Insights opens this month.
  await page.reload();
  await page.getByRole('navigation', { name: 'Main' }).getByRole('link', { name: 'Insights' }).click();
  const spent = page.getByRole('region', { name: 'Spent' });
  const heading = spent.getByRole('heading', { level: 2 });
  const figure = spent.locator('.spent-figure');
  const verdict = spent.locator('.verdict');
  const periods = page.getByRole('radiogroup', { name: 'Period' });
  const monthName = (ago) => new Date(now.getFullYear(), now.getMonth() - ago, 1).toLocaleDateString('en-US', { month: 'long' });
  await expect(heading).toContainText(monthName(0));
  await expect(periods.getByRole('radio', { name: 'Month' })).toBeChecked();
  await expect(figure).toHaveText('¥5,000');
  const height = (await heading.boundingBox()).height;

  await expect(verdict).toHaveText(/^¥3,000 more than usual/);
  await expect(page.getByRole('list', { name: 'Spending by category' }).getByRole('listitem')).toHaveText(/Food & Drinks.*¥5,000/);
  await expect(page.getByRole('list', { name: 'Income by category' })).toContainText('¥10,000');

  // Six bars, this month's chosen, each telling its month and what was spent.
  const bars = page.getByRole('group', { name: 'Spending by period' }).getByRole('button');
  await expect(bars).toHaveCount(6);
  await expect(bars.last()).toHaveAttribute('aria-pressed', 'true');
  await expect(bars.last()).toHaveAccessibleName(/, ¥5,000$/);
  await expect(bars.nth(4)).toHaveAccessibleName(/, ¥2,000$/);

  // The month before: about usual, compared with the months before it.
  // It was loaded ahead, so it shows at once even when the server is slow.
  await page.waitForLoadState('networkidle');
  await page.route('**/api/stats?*', async (route) => {
    await new Promise((r) => setTimeout(r, 5000));
    await route.continue().catch(() => {});
  });
  await page.getByRole('button', { name: 'Previous month' }).click();
  await expect(heading).toContainText(monthName(1));
  await expect(figure).toHaveText('¥2,000', { timeout: 1000 });
  await page.unroute('**/api/stats?*');
  await expect(verdict).toHaveText('About as much as usual');
  // A bar opens its period too.
  await bars.last().click();
  await expect(heading).toContainText(monthName(0));
  await expect(figure).toHaveText('¥5,000');

  // A year, by year.
  await periods.getByText('Year', { exact: true }).click();
  await expect(periods.getByRole('radio', { name: 'Year' })).toBeChecked();
  await expect(heading).toContainText(String(now.getFullYear()));
  await expect(bars.last()).toHaveAccessibleName(new RegExp(`^${now.getFullYear()}, `));
  expect(Math.abs((await heading.boundingBox()).height - height)).toBeLessThan(1);

  // A week, by week.
  await periods.getByText('Week', { exact: true }).click();
  await expect(periods.getByRole('radio', { name: 'Week' })).toBeChecked();
  await expect(page.getByRole('button', { name: 'Previous week' })).toBeVisible();
  await expect(bars).toHaveCount(6);
  expect(Math.abs((await heading.boundingBox()).height - height)).toBeLessThan(1);

  // Any range.
  await periods.getByText('Range', { exact: true }).click();
  await expect(periods.getByRole('radio', { name: 'Range' })).toBeChecked();
  const p = (n) => String(n).padStart(2, '0');
  const day = (d) => `${d.getFullYear()}-${p(d.getMonth() + 1)}-${p(d.getDate())}`;
  await page.getByLabel('From', { exact: true }).fill(day(new Date(now.getFullYear(), now.getMonth() - 3, 1)));
  await page.getByLabel('To', { exact: true }).fill(day(now));
  await expect(figure).toHaveText('¥11,000');
  await expect(page.getByRole('list', { name: 'Spending by category' })).toContainText('Food & Drinks');
});

test('insights expands a main category to show its subcategories and opens their records', async ({ page }) => {
  await signUp(page);
  const api = page.request;
  const overview = await (await api.get('/api/wallet')).json();
  const food = overview.categories.find((c) => c.name === 'Food & Drinks').id;
  const groceries = overview.categories.find((c) => c.name === 'Groceries').id;
  const eatingOut = overview.categories.find((c) => c.name === 'Eating out').id;
  const cash = overview.accounts[0].id;
  const now = new Date();
  const at = new Date(now.getFullYear(), now.getMonth(), 1, 10, 0).toISOString();

  for (const [category_id, amount, payee] of [
    [groceries, 3000, 'Supermarket'],
    [eatingOut, 1500, 'Ramen'],
    [food, 500, 'Snack'],
  ]) {
    expect((await api.post('/api/transactions', { data: { kind: 'expense', amount, account_id: cash, category_id, occurred_at: at, payee } })).status()).toBe(201);
  }

  await page.goto('/app/#/stats');
  const spending = page.getByRole('list', { name: 'Spending by category' });
  await expect(spending).toContainText(/Food & Drinks.*¥5,000/);

  // Subcategories are hidden until expanded.
  const expand = spending.getByRole('button', { name: 'Show subcategories of Food & Drinks' });
  await expect(expand).toHaveAttribute('aria-expanded', 'false');
  await expect(page.getByRole('list', { name: 'Food & Drinks subcategories' })).toHaveCount(0);

  await expand.click();
  const subs = page.getByRole('list', { name: 'Food & Drinks subcategories' });
  await expect(subs).toBeVisible();
  await expect(subs.getByRole('listitem')).toHaveText([
    /Groceries.*¥3,000/,
    /Eating out.*¥1,500/,
    /Food & Drinks \(general\).*¥500/,
  ]);

  // Clicking a subcategory opens Activity filtered to that subcategory only.
  await subs.getByRole('link', { name: /Groceries/ }).click();
  await expect(page.getByRole('button', { name: /Supermarket, −¥3,000/ })).toBeVisible();
  await expect(page.getByRole('button', { name: /Ramen/ })).toHaveCount(0);
});
