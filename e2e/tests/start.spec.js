// The first screens: what someone saves for, what they have, when they'd get
// there, and only then an account.
const { test, expect, signUp, uniqueEmail, PASSWORD } = require('./fixtures');

test('a plan is made before the account, and is there after signing up', async ({ page }) => {
  await page.goto('/app/#/start');
  await page.getByRole('button', { name: 'Car' }).click();

  // The amount, in the browser's currency (en-US here) until another is chosen.
  await expect(page.getByRole('button', { name: '$20,000.00' })).toBeVisible();
  await page.getByRole('button', { name: 'Currency: USD' }).click();
  const currencies = page.getByRole('dialog', { name: 'Currency' });
  await currencies.getByRole('searchbox', { name: 'Find a currency' }).fill('peso');
  await expect(currencies.getByRole('radio', { name: /PHP/ })).toBeVisible();
  await currencies.getByRole('searchbox', { name: 'Find a currency' }).fill('yen');
  await currencies.getByRole('radio', { name: /JPY/ }).click();
  await expect(page.getByRole('button', { name: 'Next' })).toBeDisabled();
  await page.getByLabel('How much is it?').fill('1200000');
  await expect(page.getByLabel('How much is it?')).toHaveValue('1,200,000');
  await page.getByRole('button', { name: 'Next' }).click();

  // What's there now: a card's is what's owed.
  const have = async (row, amount) => {
    await page.getByRole('button', { name: row }).click();
    await page.getByRole('dialog').getByRole('textbox').fill(amount);
    await page.getByRole('dialog').getByRole('button', { name: 'Done' }).click();
  };
  await have(/^Bank/, '900000');
  await have(/^Credit card/, '50000');
  await expect(page.locator('.big-figure')).toHaveText('¥850,000');
  await page.getByRole('button', { name: 'Next' }).click();

  // The plan: more a month, or already saved, brings it closer.
  await expect(page.getByRole('heading', { name: /^Your car in / })).toBeVisible();
  const each = page.getByRole('slider', { name: 'Each month' });
  await expect(each).toHaveValue('100000');
  await have(/^Already saved/, '600000');
  await expect(each).toHaveValue('50000');
  // The browser's own Back goes a screen back, with the answers kept.
  await page.goBack();
  await expect(page.locator('.big-figure')).toHaveText('¥850,000');
  await page.getByRole('button', { name: 'Next' }).click();
  await page.getByRole('button', { name: 'Save this plan' }).click();

  await page.getByLabel('Email').fill(uniqueEmail());
  await page.getByLabel('Password').fill(PASSWORD);
  await page.getByRole('button', { name: 'Create account' }).click();
  await expect(page.locator('.net-worth .big-figure')).toHaveText('¥850,000');
  await expect(page.getByRole('list', { name: 'Accounts' })).toContainText('−¥50,000');
  await page.goto('/app/#/goals');
  await expect(page.getByRole('list', { name: 'Goals' })).toContainText('Car');
  const { goals } = await (await page.request.get('/api/plan?tz=Asia/Tokyo')).json();
  expect(goals.map((g) => [g.name, g.amount, g.saved, g.monthly])).toEqual([['Car', 1200000, 600000, 50000]]);

  // It's asked once.
  await page.reload();
  await expect(page.getByRole('list', { name: 'Goals' })).toContainText('Car');
});

test('something else gets its own name, and a reload starts over', async ({ page }) => {
  await page.goto('/app/#/start');
  await page.getByRole('button', { name: 'Something else' }).click();
  await expect(page.getByRole('button', { name: 'Next' })).toBeDisabled();
  await page.getByLabel('Name').fill('Piano');
  await page.getByRole('button', { name: 'Next' }).click();
  await expect(page.locator('.flow-title')).toHaveText('Piano');
  await page.getByRole('button', { name: '$1,000.00' }).click();
  await page.getByRole('button', { name: 'Next' }).click();
  await page.getByRole('button', { name: 'Next' }).click();
  await expect(page.getByRole('button', { name: 'Save this plan' })).toBeVisible();
  await page.reload();
  await expect(page.getByRole('heading', { name: 'What are you saving for?' })).toBeVisible();
});

test('someone already in, whose wallet is new, sees them once and can skip them', async ({ page }) => {
  await signUp(page, { currency: null });
  await expect(page.getByRole('heading', { name: 'What are you saving for?' })).toBeVisible();
  await page.getByRole('button', { name: 'Skip' }).click();
  await expect(page.locator('.net-worth .big-figure')).toHaveText('$0.00');
  await page.reload();
  await expect(page.getByText('Net worth')).toBeVisible();
  await expect(page.getByRole('heading', { name: 'What are you saving for?' })).toHaveCount(0);
});
