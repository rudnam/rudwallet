// Payday and the month's end: the two moments Home asks something.
const { test, expect, signUp } = require('./fixtures');

const day = (d) => `${d.getFullYear()}-${String(d.getMonth() + 1).padStart(2, '0')}-${String(d.getDate()).padStart(2, '0')}`;

/** A wallet with a car to save for (¥40,000 a month) and a trip with a date, paid on this day each month. */
async function paidToday(page) {
  await signUp(page);
  const api = page.request;
  const { accounts, categories } = await (await api.get('/api/wallet')).json();
  const now = new Date();
  for (const ago of [2, 1, 0]) {
    // The month before may be too short for this day: its last one, then.
    const at = new Date(now.getFullYear(), now.getMonth() - ago, 1, 9);
    at.setDate(Math.min(now.getDate(), new Date(now.getFullYear(), now.getMonth() - ago + 1, 0).getDate()));
    if (ago === 0) at.setTime(now.getTime() - 60_000);
    const data = { kind: 'income', amount: 280000, account_id: accounts[0].id, category_id: categories.find((c) => c.name === 'Salary').id, occurred_at: at.toISOString(), payee: 'Employer' };
    expect((await api.post('/api/transactions', { data })).status()).toBe(201);
  }
  const tomorrow = new Date(now.getFullYear(), now.getMonth(), now.getDate() + 1);
  const rent = await api.post('/api/recurring', { data: { name: 'Rent', kind: 'bill', matches: ['Rent'], amount: 72000, months: 1, start_date: day(tomorrow), category_id: null, account_id: null, active: true } });
  expect(rent.status(), await rent.text()).toBe(201);
  const goal = await api.post('/api/goals', { data: { name: 'Car', icon: 'car', amount: 1200000, follows: 'set_aside', monthly: 40000, spends: true } });
  expect(goal.status(), await goal.text()).toBe(201);
  await page.goto('/app/#/home');
  await page.reload();
  return (await goal.json()).id;
}

test('the pay is shared out between the bills, the goals and what’s left', async ({ page }) => {
  await paidToday(page);
  const card = page.getByRole('region', { name: 'Payday' });
  await expect(card).toContainText('¥280,000');
  await card.getByRole('button', { name: 'Share it out' }).click();
  const flow = page.getByRole('dialog', { name: 'Payday' });
  const left = flow.locator('.payday-left');
  await expect(flow.getByRole('link', { name: /^Bills/ })).toContainText('¥72,000');
  await expect(left).toContainText('¥168,000'); // 280,000 − 72,000 − 40,000

  // A step at a time, or typed.
  await flow.getByRole('button', { name: 'More for Car' }).click();
  await expect(flow.getByRole('button', { name: 'Set aside ¥50,000' })).toBeVisible();
  await expect(left).toContainText('¥158,000');
  await flow.getByRole('button', { name: 'Car: ¥50,000' }).click();
  const sheet = page.getByRole('dialog', { name: 'Car' });
  await sheet.getByRole('textbox').fill('60000');
  await sheet.getByRole('button', { name: 'Done' }).click();
  await flow.getByRole('button', { name: 'Set aside ¥60,000' }).click();
  await expect(flow).toBeHidden();

  // Home follows what's left until the next payday, and the car has it.
  await expect(card).toHaveCount(0);
  await expect(page.locator('.tiles')).toContainText('¥148,000');
  await page.goto('/app/#/goals');
  await expect(page.getByRole('list', { name: 'Goals' })).toContainText('5%');
});

test('a month that ended is looked back on, and what’s left over goes to a goal', async ({ page }) => {
  const goal = await paidToday(page);
  // It's asked in a month's first days only: here, whatever the date.
  const now = new Date();
  const month = day(new Date(now.getFullYear(), now.getMonth() - 1, 1)).slice(0, 7);
  const { categories } = await (await page.request.get('/api/wallet')).json();
  const food = categories.find((c) => c.name === 'Food & Drinks').id;
  let closed;
  await page.route('**/api/payday*', (route) => route.fulfill({ json: { payday: null } }));
  await page.route('**/api/month-end*', async (route) => {
    if (route.request().method() === 'POST') {
      closed = route.request().postDataJSON();
      return route.fulfill({ status: 204 });
    }
    return route.fulfill({ json: { month_end: closed ? null : { month, income: 291000, spent: 136800, set_aside: 100000, left_over: 54200, changed: [{ category_id: food, spent: 18400, usual: 27600 }], goal_id: goal } } });
  });
  await page.reload();
  await page.getByRole('button', { name: 'Look back' }).click();
  const flow = page.getByRole('dialog', { name: / is over$/ });
  await expect(flow).toContainText('You kept¥154,200');
  await expect(flow).toContainText('Left over¥54,200');
  await expect(flow.getByRole('listitem').filter({ hasText: 'Food & Drinks' })).toContainText('¥9,200 less');
  await flow.getByRole('button', { name: 'Next' }).click();
  await expect(flow.getByRole('heading', { name: 'Put ¥54,200 toward Car?' })).toBeVisible();
  await flow.getByRole('button', { name: 'Put it in' }).click();
  await expect(flow).toBeHidden();
  expect(closed).toEqual({ month, goal: { id: goal, amount: 54200 } });
  await expect(page).toHaveURL(/#\/goals$/);
  await page.goto('/app/#/home');
  await expect(page.getByText('Net worth')).toBeVisible();
  await expect(page.getByRole('button', { name: 'Look back' })).toHaveCount(0);
});
