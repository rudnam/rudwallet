// Goals: what the user saves toward, and the plan that says when each will be
// there. A goal follows the whole net worth, one account, or money set aside.
const { test, expect, signUp } = require('./fixtures');

/** The month n months from now, as a goal's page writes it. */
const monthIn = (n) => {
  const d = new Date();
  return new Date(d.getFullYear(), d.getMonth() + n, 1).toLocaleDateString('en-US', { year: 'numeric', month: 'short' });
};

test('a goal with money set aside: added by hand, ready, and done', async ({ page }) => {
  await signUp(page);
  // Home offers the first one.
  await page.getByRole('link', { name: /Set a goal/ }).click();
  const form = page.getByRole('dialog', { name: 'New goal' });
  await form.getByLabel('Name').fill('Okinawa');
  await form.getByLabel('Amount (JPY)').fill('100000');
  await form.getByRole('radio', { name: 'Set aside' }).check();
  await form.getByLabel('Each month (JPY)').fill('20000');
  await form.getByLabel('Added on').click();
  await form.getByRole('option', { name: 'By hand' }).click();
  await form.getByRole('button', { name: 'Add goal' }).click();
  await expect(form).toBeHidden();
  const goals = page.getByRole('list', { name: 'Goals' });
  await expect(goals).toContainText('Okinawa');

  await goals.getByRole('link', { name: /Okinawa/ }).click();
  await expect(page.getByRole('heading', { level: 1, name: 'Okinawa' })).toBeVisible();
  await expect(page.getByText('¥100,000 to go')).toBeVisible();
  const add = async (amount) => {
    await page.getByRole('button', { name: 'Add money' }).click();
    const dialog = page.getByRole('dialog', { name: 'Add money' });
    await dialog.getByLabel('Amount (JPY)').fill(amount);
    await dialog.getByRole('button', { name: 'Add', exact: true }).click();
    await expect(dialog).toBeHidden();
  };
  // Typed a digit at a time, the commas stay with the thousands.
  await page.getByRole('button', { name: 'Add money' }).click();
  const typing = page.getByRole('dialog', { name: 'Add money' }).getByLabel('Amount (JPY)');
  await typing.pressSequentially('5000000');
  await expect(typing).toHaveValue('5,000,000');
  await typing.press('Backspace');
  await expect(typing).toHaveValue('500,000');
  await page.keyboard.press('Escape');
  await add('30000');
  await expect(page.getByText('¥70,000 to go')).toBeVisible();
  // ¥20,000 a month from here: four more months.
  await expect(page.getByText(monthIn(4))).toBeVisible();
  await expect(page.getByRole('list', { name: 'Added' }).getByRole('listitem')).toHaveCount(1);

  // All there: marked as done, it's kept apart from the ones ahead.
  await add('70000');
  await page.getByRole('button', { name: 'Mark as done' }).click();
  await expect(page.getByText('Done', { exact: true }).first()).toBeVisible();
  const { goals: saved } = await (await page.request.get('/api/plan')).json();
  expect(saved[0]).toMatchObject({ name: 'Okinawa', saved: 100000 });
  expect(saved[0].done_at).toBeTruthy();
});

test('the plan: what is saved each month moves when the goals are ready', async ({ page }) => {
  await signUp(page);
  const api = page.request;
  const cash = (await (await api.get('/api/wallet')).json()).accounts[0].id;
  const pay = { kind: 'income', amount: 200000, account_id: cash, occurred_at: new Date().toISOString(), payee: 'Pay' };
  expect((await api.post('/api/transactions', { data: pay })).status()).toBe(201);
  expect((await api.put('/api/plan', { data: { monthly: 100000, growth: 0, birth_year: null } })).status()).toBe(204);
  expect((await api.post('/api/goals', { data: { name: 'First million', icon: 'savings', amount: 1000000, follows: 'worth' } })).status()).toBe(201);

  await page.goto('/app/#/goals');
  const goal = page.getByRole('list', { name: 'Goals' }).getByRole('listitem');
  await expect(goal).toContainText('First million');
  await expect(goal).toContainText(String(new Date(new Date().getFullYear(), new Date().getMonth() + 8, 1).getFullYear()));
  await expect(page.getByRole('img', { name: 'Net worth over the years, with each goal' })).toBeVisible();

  await page.getByRole('button', { name: /Saving ¥100,000 a month/ }).click();
  const plan = page.getByRole('dialog', { name: 'Saving each month' });
  const each = plan.getByLabel('Saved each month (JPY)');
  await expect(each).toHaveValue('100,000');
  // What it comes to is there before it's saved, whether slid or typed.
  await expect(plan).toContainText(`First million${monthIn(8)}`);
  await expect(plan).toContainText('In 10 years¥12,200,000');
  await plan.getByRole('slider', { name: 'Each month' }).fill('50000');
  await expect(each).toHaveValue('50,000');
  await expect(plan).toContainText(`First million${monthIn(16)}`);
  await each.fill('200000');
  await expect(plan).toContainText(`First million${monthIn(4)}`);
  await plan.getByLabel('Birth year').fill('2000');
  await plan.getByRole('button', { name: 'Save' }).click();
  await expect(plan).toBeHidden();
  await expect(page.getByRole('button', { name: /Saving ¥200,000 a month/ })).toBeVisible();
  const { settings, goals } = await (await api.get('/api/plan')).json();
  expect(settings).toMatchObject({ monthly: 200000, birth_year: 2000 });
  // ¥800,000 to go at ¥200,000 a month.
  const ready = new Date(new Date().getFullYear(), new Date().getMonth() + 4, 1);
  expect(goals[0].ready).toBe(`${ready.getFullYear()}-${String(ready.getMonth() + 1).padStart(2, '0')}`);

  // With growth, and a goal that spends what it saved up on the way, the date
  // under the slider is still the one the server comes to.
  const car = { name: 'Car', icon: 'car', amount: 300000, follows: 'set_aside', monthly: 60000, spends: true };
  expect((await api.post('/api/goals', { data: car })).status()).toBe(201);
  await page.reload();
  await page.getByRole('button', { name: /Saving ¥200,000 a month/ }).click();
  await plan.getByLabel('Growth a year (%)').fill('7.5');
  await each.fill('90000');
  const shown = await plan.getByRole('definition').first().textContent();
  await plan.getByRole('button', { name: 'Save' }).click();
  await expect(plan).toBeHidden();
  await expect(goal.filter({ hasText: 'First million' })).toContainText(shown);
  const after = (await (await api.get('/api/plan')).json()).goals.find((g) => g.name === 'First million');
  expect(new Date(`${after.ready}-01T00:00`).toLocaleDateString('en-US', { year: 'numeric', month: 'short' })).toBe(shown);

  // Deleting one asks first.
  await goal.filter({ hasText: 'First million' }).getByRole('link').click();
  await page.getByRole('button', { name: 'Edit First million' }).click();
  const edit = page.getByRole('dialog', { name: 'Edit goal' });
  await edit.getByRole('button', { name: 'Delete' }).click();
  await edit.getByRole('button', { name: 'Delete this goal?' }).click();
  await expect(page.getByText('Deleted First million')).toBeVisible();
  await expect(goal).toHaveCount(1);
});
