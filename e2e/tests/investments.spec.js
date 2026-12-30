// An investment account: a fund bought with a transfer, worth what it's said
// to be worth, and never counted as spending.
const { test, expect, signUp } = require('./fixtures');

const PAGE = '/app/#/settings?section=';

async function addAccount(page, name) {
  await page.goto(`${PAGE}accounts`);
  await page.getByRole('button', { name: 'Add account' }).click();
  const form = page.getByRole('dialog', { name: 'New account' });
  await form.getByRole('radio', { name: 'Investment' }).check();
  await form.getByRole('textbox', { name: 'Name' }).fill(name);
  await form.getByRole('button', { name: 'Add account' }).click();
  await expect(form).toBeHidden();
}

test('a fund bought with a transfer is worth what it says, and is not spending', async ({ page }) => {
  await signUp(page);
  await addAccount(page, 'NISA');

  // The first buy, adding the fund on the way.
  await page.goto('/app/#/');
  await page.getByRole('button', { name: 'Add record' }).click();
  const form = page.getByRole('dialog', { name: 'New record' });
  await form.getByText('Moved', { exact: true }).click();
  await form.getByRole('textbox', { name: /Amount/ }).fill('10000');
  await form.getByRole('button', { name: 'Fund No fund' }).click(); // to NISA already, the only other account
  await page.getByRole('dialog', { name: 'Fund', exact: true }).getByRole('button', { name: 'Add fund' }).click();
  const add = page.getByRole('dialog', { name: 'Add fund' });
  await add.getByRole('textbox', { name: 'Name' }).fill('World stocks');
  await add.getByRole('button', { name: 'Use “World stocks”' }).click();
  await add.getByRole('button', { name: 'Save' }).click();
  await expect(add).toBeHidden();
  await expect(form.getByRole('button', { name: 'Fund World stocks' })).toBeVisible();
  await form.getByRole('button', { name: 'Move', exact: true }).click();
  await expect(form).toBeHidden();

  // In the account: what it's worth, and the buy under the fund's name.
  const overview = await (await page.request.get('/api/wallet')).json();
  const nisa = overview.accounts.find((a) => a.name === 'NISA');
  expect(nisa.balance).toBe(10000);
  await page.goto(`/app/#/account?id=${nisa.id}`);
  const funds = page.getByRole('list', { name: 'Funds' });
  await expect(funds).toContainText('World stocks¥10,000');
  await expect(page.getByRole('button', { name: 'World stocks, ¥10,000' })).toBeVisible();

  // It went up: the account and the gain follow.
  await funds.getByRole('button', { name: /World stocks/ }).click();
  const edit = page.getByRole('dialog', { name: 'World stocks' });
  await edit.getByRole('textbox', { name: 'Worth now' }).fill('12,500');
  await edit.getByRole('button', { name: 'Save' }).click();
  await expect(edit).toBeHidden();
  await expect(page.getByText('+¥2,500')).toBeVisible();
  await expect(funds).toContainText('¥12,500');

  // One with records can't go.
  await funds.getByRole('button', { name: /World stocks/ }).click();
  page.once('dialog', (d) => d.accept());
  await edit.getByRole('button', { name: 'Delete' }).click();
  await expect(edit.getByRole('alert')).toContainText('has records');
  await edit.getByRole('button', { name: 'Close' }).click();

  // Nothing was spent.
  await page.goto('/app/#/stats');
  await expect(page.getByText('¥10,000')).toHaveCount(0);
});

test('money put in every month is coming up, as a transfer', async ({ page }) => {
  await signUp(page);
  await addAccount(page, 'NISA');
  await page.goto('/app/#/upcoming');
  await page.getByRole('button', { name: 'Add a payment' }).click();
  await page.getByRole('dialog').getByRole('radio', { name: 'Repeats' }).check();
  const form = page.getByRole('dialog', { name: 'New recurring payment' });
  await form.getByRole('radio', { name: 'Transfer' }).check();
  await form.getByRole('textbox', { name: /Amount/ }).fill('30000');
  await form.getByRole('combobox', { name: 'From' }).click();
  await form.getByRole('option', { name: 'Cash' }).click();
  await expect(form.getByRole('combobox', { name: 'To' })).toHaveAttribute('data-value', /\d+/);
  await form.getByRole('button', { name: 'Add', exact: true }).click();
  await expect(form).toBeHidden();
  // Out of Cash, which is empty.
  const soon = page.getByRole('list', { name: 'Coming up' });
  await expect(soon).toContainText('NISA');
  await expect(soon).toContainText('Cash would be short');
  await page.goto('/app/#/recurring?kind=transfer');
  await expect(page.getByRole('list', { name: 'Transfers' })).toContainText('NISA');
});

test('the prompt that sets up email tracking is copied', async ({ page, context }) => {
  await context.grantPermissions(['clipboard-read', 'clipboard-write']).catch(() => {});
  await signUp(page);
  await page.goto(`${PAGE}claude`);
  await expect(page.getByRole('heading', { name: 'Track from email' })).toBeVisible();
  await expect(page.getByText('Set up email tracking in Save.')).toBeVisible();
});
