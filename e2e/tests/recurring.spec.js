const { test, expect, signUp } = require('./fixtures');

test('recurring payments: suggested from the records, added, and counted in the month ahead', async ({ page }) => {
  await signUp(page);
  const api = page.request;
  const overview = await (await api.get('/api/wallet')).json();
  const cat = (name) => overview.categories.find((c) => c.name === name).id;
  const cash = overview.accounts[0].id;
  const now = new Date();
  // Today's day of each of the last four months, or the month's last day if
  // it's shorter (so on the 29th to 31st the next payment is still due today).
  const dayIn = (n) => Math.min(now.getDate(), new Date(now.getFullYear(), now.getMonth() - n + 1, 0).getDate());
  const monthsAgo = (n) => new Date(now.getFullYear(), now.getMonth() - n, dayIn(n), 9).toISOString();
  // After a shorter month (May 31 after April 30), last month's payment was
  // due again yesterday: it's late, not still to come.
  const dueToday = dayIn(1) === now.getDate();
  for (let n = 1; n <= 4; n++) {
    for (const [payee, amount] of [
      ['Netflix - ネットフリックス', 1590],
      ['Spotify', 980],
    ]) {
      const r = { kind: 'expense', amount, account_id: cash, category_id: cat('Entertainment'), occurred_at: monthsAgo(n), payee };
      expect((await api.post('/api/transactions', { data: r })).status()).toBe(201);
    }
  }

  // Both are found in the records.
  await page.goto('/app/#/recurring');
  const found = page.getByRole('list', { name: 'Suggestions' });
  await expect(found.getByRole('listitem')).toHaveCount(2);
  await expect(found).toContainText('Netflix');
  await expect(found).toContainText('a month');
  await expect(found).toContainText('4 payments');
  await expect(found).toContainText('¥1,590');

  // One isn't recurring after all; the other is added with a tap.
  await found.getByRole('listitem').filter({ hasText: 'Spotify' }).getByRole('button', { name: 'Not a subscription' }).click();
  await expect(found.getByRole('listitem')).toHaveCount(1);
  await page.getByRole('button', { name: 'Add Netflix' }).click();
  await expect(page.getByRole('list', { name: 'Suggestions' })).toBeHidden();
  const subscriptions = page.getByRole('list', { name: 'Subscriptions' });
  await expect(subscriptions).toContainText('Netflix');
  if (dueToday) {
    await expect(subscriptions).toContainText(/Next /);
    // Due a month after the last payment: coming up.
    await page.goto('/app/#/upcoming');
    await expect(page.getByRole('list', { name: 'Coming up' })).toContainText('Netflix');
    await page.goto('/app/#/recurring');
  } else {
    await expect(subscriptions).toContainText('Was due');
  }

  // Its records are listed when it's opened; stopped, it's no longer expected.
  await subscriptions.getByRole('button', { name: 'Edit Netflix' }).click();
  const edit = page.getByRole('dialog', { name: 'Edit recurring payment' });
  await expect(edit.getByRole('list', { name: 'Its records' }).getByRole('listitem')).toHaveCount(4);
  await edit.getByText('Stopped (cancelled, or paid off)').click();
  await edit.getByRole('button', { name: 'Save' }).click();
  await expect(edit).toBeHidden();
  await expect(page.getByRole('list', { name: 'Stopped' })).toContainText('Netflix');

  // A bill added by hand, due today.
  await page.goto('/app/#/upcoming');
  await page.getByRole('button', { name: 'Add a payment' }).click();
  await page.getByRole('dialog', { name: 'New upcoming payment' }).getByText('Repeats', { exact: true }).click();
  const add = page.getByRole('dialog', { name: 'New recurring payment' });
  await add.getByText('Bill', { exact: true }).click();
  await add.getByLabel('Name', { exact: true }).fill('Water');
  await add.getByLabel('About how much (JPY)').fill('2000');
  await add.getByText('Every 2 months', { exact: true }).click();
  await add.getByRole('button', { name: 'Add' }).click();
  await expect(add).toBeHidden();
  await expect(page.getByRole('list', { name: 'Coming up' })).toContainText('Water');
  await expect(page.getByRole('list', { name: 'Coming up' })).toContainText('¥2,000');
  // Insights lists it under what comes back every month, at half its price a month.
  await page.goto('/app/#/stats');
  await page.getByRole('region', { name: 'Every month' }).getByRole('link', { name: /Bills and utilities.*1 active.*¥1,000/ }).click();
  await expect(page.getByRole('list', { name: 'Bills and utilities' })).toContainText('Water');

  // Insights counts it in where the month is heading. (On a month's last
  // day the month isn't still going, so there's nothing ahead to show.)
  const last = new Date(now.getFullYear(), now.getMonth() + 1, 0).getDate();
  if (now.getDate() < last) {
    await page.goto('/app/#/stats');
    await expect(page.locator('.heading-for')).toHaveText(/ is heading for about ¥2,000$/);
  }
});

test('upcoming payments: a card bill, the balance after it, and the next ones on Home', async ({ page }) => {
  await signUp(page);
  const api = page.request;
  const bank = await (await api.post('/api/accounts', { data: { name: 'Bank', kind: 'bank' } })).json();
  const card = await (await api.post('/api/accounts', { data: { name: 'Card', kind: 'credit_card' } })).json();
  const pay = { kind: 'income', amount: 50000, account_id: bank.id, payee: 'Salary', occurred_at: new Date().toISOString() };
  expect((await api.post('/api/transactions', { data: pay })).status()).toBe(201);

  // Nothing is due: Home leaves it out, and its page says so.
  await page.goto('/app/');
  await expect(page.getByRole('list', { name: 'Latest records' })).toContainText('Salary');
  const soon = page.getByRole('region', { name: 'Coming up' });
  await expect(soon).toHaveCount(0);

  // The card's bill, paid from the bank in a few days.
  const due = new Date(Date.now() + 3 * 864e5);
  const day = `${due.getFullYear()}-${String(due.getMonth() + 1).padStart(2, '0')}-${String(due.getDate()).padStart(2, '0')}`;
  await page.goto('/app/#/upcoming');
  await expect(page.getByText('Nothing coming up yet')).toBeVisible();
  await page.getByRole('button', { name: 'Add a payment' }).click();
  const add = page.getByRole('dialog', { name: 'New upcoming payment' });
  await add.getByLabel('Amount (JPY)').fill('30000');
  await add.getByLabel('Due').fill(day);
  await add.getByRole('combobox', { name: /^From/ }).click();
  await add.getByRole('option', { name: 'Bank' }).click();
  await add.getByRole('combobox', { name: /^To/ }).click();
  await add.getByRole('option', { name: 'Card' }).click();
  await add.getByRole('button', { name: 'Add' }).click();
  await expect(add).toBeHidden();
  const list = page.getByRole('list', { name: 'Coming up' });
  await expect(list).toContainText('Card');
  await expect(list).toContainText('Bank → Card');
  await expect(list).toContainText('¥20,000 left');

  // Home shows when, what and how much, and warns once the bank can't cover it.
  await page.goto('/app/');
  const next = soon.getByRole('listitem');
  await expect(next).toHaveCount(1);
  await expect(next).toContainText(due.toLocaleDateString('en-US', { month: 'short', day: 'numeric' }));
  await expect(next).toContainText('Card');
  await expect(next).toContainText('¥30,000');
  await soon.getByRole('link', { name: 'Everything coming up' }).click();
  await expect(page.getByRole('heading', { level: 1, name: 'Coming up' })).toBeVisible();
  await page.getByRole('button', { name: 'Edit Card' }).click();
  const edit = page.getByRole('dialog', { name: 'Edit upcoming payment' });
  await edit.getByLabel('Amount (JPY)').fill('80000');
  await edit.getByRole('button', { name: 'Save' }).click();
  await expect(list).toContainText('Bank would be short');
  await expect(list).toContainText(/.¥30,000 left/);
  await page.goto('/app/');
  await expect(soon.locator('.short')).toContainText('Bank won’t cover what’s coming up');
});
