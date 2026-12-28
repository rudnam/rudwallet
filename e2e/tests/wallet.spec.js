const { test, expect, signUp } = require('./fixtures');

test('add, edit and delete a record', async ({ page }) => {
  await signUp(page);
  await expect(page.getByText('Total balance')).toBeVisible();
  await expect(page.getByText('No spending recorded this month yet.')).toBeVisible();

  await page.getByRole('button', { name: 'Add record' }).click();
  const dialog = page.getByRole('dialog', { name: 'New record' });
  // The amount has focus, so typing goes straight into it.
  await expect(dialog.getByLabel('Amount (JPY)')).toBeFocused();
  await page.keyboard.type('1,200');
  await expect(dialog.getByLabel('Amount (JPY)')).toHaveValue('1,200');
  // The account is a row of chips, with the only account chosen.
  await expect(dialog.getByRole('radiogroup', { name: 'Account' }).getByRole('radio', { name: 'Cash' })).toBeChecked();
  // The date is a chip, until it's tapped.
  await expect(dialog.getByRole('group', { name: 'Date' }).getByRole('button', { name: /^Today, / })).toBeVisible();
  // A transfer picks both accounts as chips.
  await dialog.getByRole('radio', { name: 'Transfer' }).check();
  await expect(dialog.getByRole('radiogroup', { name: 'From' }).getByRole('radio', { name: 'Cash' })).toBeChecked();
  await dialog.getByRole('radio', { name: 'Expense' }).check();
  await dialog.getByRole('group', { name: 'Category' }).getByRole('button').click();
  const picker = page.getByRole('dialog', { name: 'Choose a category' });
  await picker.getByRole('button', { name: /^Food & Drinks/ }).click();
  await picker.getByRole('button', { name: 'Food & Drinks (general)' }).click();
  await dialog.getByLabel('Payee').fill('Ramen Taro');
  await dialog.getByRole('button', { name: 'Save' }).click();
  await expect(dialog).toBeHidden();

  // Wallet updates: the balance and the latest records; Insights, where it went.
  await expect(page.locator('.hero-figure')).toHaveText(/−¥1,200/);
  const latest = page.getByRole('list', { name: 'Latest records' });
  await expect(latest).toContainText('Ramen Taro');

  // Edit it from the Records page.
  await page.getByRole('navigation', { name: 'Main' }).getByRole('link', { name: 'Activity' }).click();
  await expect(page.getByRole('heading', { name: 'Activity' })).toBeVisible();
  await page.getByRole('button', { name: /Ramen Taro/ }).click();
  const edit = page.getByRole('dialog', { name: 'Edit record' });
  await edit.getByLabel('Amount (JPY)').fill('980');
  await edit.getByLabel('Note').fill('Extra egg');
  await edit.getByRole('button', { name: 'Save' }).click();

  // It asks first, listing only what changes.
  const changes = page.getByRole('list', { name: 'Changes' });
  await expect(changes.getByRole('listitem')).toHaveCount(2);
  await expect(changes).toContainText('Amount¥1,200¥980');
  await expect(changes).toContainText('NoteNoneExtra egg');
  // Back returns to the form with the edits kept.
  await page.getByRole('button', { name: 'Back' }).click();
  await expect(edit.getByLabel('Amount (JPY)')).toHaveValue('980');
  await edit.getByRole('button', { name: 'Save' }).click();
  await page.getByRole('button', { name: 'Save changes' }).click();
  await expect(page.getByRole('button', { name: /Ramen Taro, −¥980/ })).toBeVisible();

  // Undo puts it back as it was.
  await page.getByRole('button', { name: 'Undo' }).click();
  await expect(page.getByText('Change undone')).toBeVisible();
  await expect(page.getByRole('button', { name: /Ramen Taro, −¥1,200/ })).toBeVisible();
  await page.getByRole('button', { name: /Ramen Taro/ }).click();
  await expect(edit.getByLabel('Note')).toHaveValue('');
  // Saving with nothing changed just closes.
  await edit.getByRole('button', { name: 'Save' }).click();
  await expect(edit).toBeHidden();
  await expect(page.getByRole('list', { name: 'Changes' })).toBeHidden();

  // Search, then delete.
  await page.getByRole('button', { name: 'Search', exact: true }).click();
  await page.getByLabel('Search records').fill('nothing like this');
  await page.getByLabel('Search records').press('Enter');
  await expect(page.getByText('No records match.')).toBeVisible();
  await page.getByLabel('Search records').fill('ramen');
  await page.getByLabel('Search records').press('Enter');
  page.on('dialog', (d) => d.accept());
  await page.getByRole('button', { name: /Ramen Taro/ }).click();
  await page.getByRole('dialog', { name: 'Edit record' }).getByRole('button', { name: 'Delete' }).click();
  await expect(page.getByText('No records match.')).toBeVisible();
  // Undo brings it back, note and all.
  await page.getByRole('button', { name: 'Undo' }).click();
  await expect(page.getByText('Record restored')).toBeVisible();
  await expect(page.getByRole('button', { name: /Ramen Taro, −¥1,200/ })).toBeVisible();
  await page.getByRole('button', { name: /Ramen Taro/ }).click();
  await expect(page.getByRole('dialog', { name: 'Edit record' }).getByLabel('Payee')).toHaveValue('Ramen Taro');
  await page.getByRole('dialog', { name: 'Edit record' }).getByRole('button', { name: 'Delete' }).click();
  await expect(page.getByText('No records match.')).toBeVisible();
});

test('a new account, a transfer, and a budget that runs over', async ({ page }) => {
  await signUp(page);
  await page.goto('/app/#/settings');
  await page.getByRole('link', { name: /Accounts/ }).click();
  await page.getByRole('button', { name: 'Add account' }).click();
  const acct = page.getByRole('dialog', { name: 'New account' });
  await acct.getByRole('radio', { name: 'Bank account' }).check();
  await acct.getByRole('button', { name: 'MUFG' }).click();
  await acct.getByLabel('Balance today (JPY)').fill('50000');
  await acct.getByRole('button', { name: 'Add account' }).click();
  await expect(page.getByRole('list', { name: 'Accounts' })).toContainText('MUFG');

  // Withdraw cash: a transfer changes both balances but not the total.
  await page.getByRole('button', { name: 'Add record' }).click();
  const rec = page.getByRole('dialog', { name: 'New record' });
  await rec.getByText('Transfer', { exact: true }).click();
  await rec.getByLabel('Amount (JPY)').fill('10000');
  await rec.getByRole('radiogroup', { name: 'From' }).getByRole('radio', { name: 'MUFG' }).check();
  await rec.getByRole('radiogroup', { name: 'To' }).getByRole('radio', { name: 'Cash' }).check();
  await rec.getByRole('button', { name: 'Save' }).click();
  await page.goto('/app/#/');
  const accounts = page.getByRole('list', { name: 'Accounts' });
  await expect(accounts.getByRole('listitem').filter({ hasText: 'MUFG' })).toContainText('¥40,000');
  await expect(accounts.getByRole('listitem').filter({ hasText: 'Cash' })).toContainText('¥10,000');
  await expect(page.locator('.hero-figure')).toHaveText('¥50,000');

  // A food budget of ¥1,000, then a ¥1,200 lunch.
  await page.getByRole('navigation', { name: 'Main' }).getByRole('link', { name: 'Insights' }).click();
  await page.getByRole('button', { name: 'Set a budget' }).click();
  const b = page.getByRole('dialog', { name: 'New budget' });
  await b.getByLabel('Category').click();
  const bPicker = page.getByRole('dialog', { name: 'Category' });
  await bPicker.getByRole('button', { name: /^Food & Drinks/ }).click();
  await bPicker.getByRole('button', { name: 'All of Food & Drinks' }).click();
  await b.getByLabel('Monthly limit (JPY)').fill('1000');
  await b.getByRole('button', { name: 'Save' }).click();
  await expect(page.getByRole('list', { name: 'Budgets' })).toContainText('¥1,000 left');

  await page.getByRole('button', { name: 'Add record' }).click();
  const lunch = page.getByRole('dialog', { name: 'New record' });
  await lunch.getByLabel('Amount (JPY)').fill('1200');
  await lunch.getByRole('group', { name: 'Category' }).getByRole('button').click();
  const picker = page.getByRole('dialog', { name: 'Choose a category' });
  await picker.getByRole('button', { name: /^Food & Drinks/ }).click();
  await picker.getByRole('button', { name: 'Food & Drinks (general)' }).click();
  await lunch.getByRole('button', { name: 'Save' }).click();
  await expect(page.getByRole('list', { name: 'Budgets' })).toContainText('¥200 over');
});

test('Stats says where the month is heading, and what budgets leave per day', async ({ page }) => {
  // The 10th of this month: ¥54,000 spent so far is ¥5,400 a day.
  const now = new Date();
  const y = now.getFullYear();
  const m = now.getMonth();
  await page.clock.setFixedTime(new Date(y, m, 10, 12));
  await signUp(page);
  const api = page.request;
  const overview = await (await api.get('/api/wallet')).json();
  const cat = (name) => overview.categories.find((c) => c.name === name).id;
  const records = [
    [m, 1, 50000, 'Housing'],
    [m, 2, 1500, 'Food & Drinks'],
    [m, 6, 2500, 'Food & Drinks'],
  ];
  for (const [month, d, amount, category] of records) {
    const r = { kind: 'expense', amount, account_id: overview.accounts[0].id, category_id: cat(category), occurred_at: new Date(y, month, d, 12).toISOString() };
    expect((await api.post('/api/transactions', { data: r })).status()).toBe(201);
  }
  expect((await api.post('/api/budgets', { data: { name: 'Eating out', category_id: cat('Food & Drinks'), amount: 10000 } })).status()).toBe(201);
  expect((await api.post('/api/budgets', { data: { name: 'Everything', category_id: null, amount: 50000 } })).status()).toBe(201);

  const yen = (n) => '¥' + n.toLocaleString('en-US');
  const len = new Date(y, m + 1, 0).getDate();
  const left = len - 9;
  await page.goto('/app/#/stats');
  await expect(page.locator('.heading-for')).toContainText(`is heading for about${yen(5400 * len)}`);
  const budgets = page.getByRole('list', { name: 'Budgets' });
  const eating = budgets.getByRole('listitem').filter({ hasText: 'Eating out' });
  // What's left, and the most a day that keeps within it.
  await expect(eating).toContainText('¥6,000 left');
  await expect(eating).toContainText(`${yen(Math.floor(6000 / left))} a day`);
  await expect(budgets.getByRole('listitem').filter({ hasText: 'Everything' })).toContainText('¥4,000 over');
  // A budget opens its records; Edit turns the taps into changes.
  await eating.getByRole('link').click();
  await expect(page.getByRole('heading', { name: 'Activity' })).toBeVisible();
  await expect(page.locator('.figs')).toContainText('¥4,000');
  await page.goto('/app/#/stats');
  await page.getByRole('button', { name: 'Edit', exact: true }).click();
  await page.getByRole('button', { name: 'Edit budget Eating out' }).click();
  await expect(page.getByRole('dialog', { name: 'Edit budget' })).toBeVisible();
  await page.keyboard.press('Escape');

  // Home says how the month stands against the budget for everything.
  await page.goto('/app/#/');
  await expect(page.locator('.month-now')).toContainText('¥54,000');
  await expect(page.locator('.month-now')).toContainText('spent of ¥50,000');
  await expect(page.locator('.month-now')).toContainText('¥4,000 over budget this month');
});

test('deleting an account says what goes with it, and offers to archive it', async ({ page }) => {
  await signUp(page);
  const api = page.request;
  const cash = (await (await api.get('/api/wallet')).json()).accounts[0].id;
  const card = await (await api.post('/api/accounts', { data: { name: 'Old card', kind: 'credit_card' } })).json();
  await api.post('/api/transactions', {
    data: { kind: 'transfer', amount: 3000, account_id: cash, to_account_id: card.id, occurred_at: new Date().toISOString() },
  });
  await page.goto('/app/#/settings?section=accounts');
  const edit = page.getByRole('dialog', { name: 'Edit account' });
  const ask = page.getByRole('dialog', { name: 'Delete “Old card”?' });
  const open = page.getByRole('button', { name: 'Edit account Old card' });

  // Archiving keeps its records, and the other account's balance.
  await open.click();
  await edit.getByRole('button', { name: 'Delete' }).click();
  await expect(ask).toContainText('transfers to and from it');
  await ask.getByRole('button', { name: 'Archive instead' }).click();
  await expect(edit).toBeHidden();
  const wallet = async () => (await (await api.get('/api/wallet')).json()).accounts;
  expect((await wallet()).map((a) => [a.name, a.balance, a.archived])).toEqual([['Cash', -3000, false], ['Old card', 3000, true]]);

  // One archived already is only deleted, or kept.
  await open.click();
  await edit.getByRole('button', { name: 'Delete' }).click();
  await expect(ask.getByRole('button', { name: 'Archive instead' })).toHaveCount(0);
  await ask.getByRole('button', { name: 'Cancel' }).click();
  await expect(ask).toBeHidden();
  await edit.getByRole('button', { name: 'Delete' }).click();
  await ask.getByRole('button', { name: 'Delete' }).click();
  await expect(edit).toBeHidden();
  expect((await wallet()).map((a) => [a.name, a.balance])).toEqual([['Cash', 0]]);
});

test('a comma can be the decimal mark', async ({ page }) => {
  await signUp(page, { currency: 'EUR' });
  await page.goto('/app/#/settings?section=accounts');
  for (const [name, typed, minor] of [['A', '12,50', 1250], ['B', '1.234,5', 123450], ['C', '1,250', 125000], ['D', '1,234.56', 123456]]) {
    await page.getByRole('button', { name: 'Add account' }).click();
    const acct = page.getByRole('dialog', { name: 'New account' });
    await acct.getByRole('radio', { name: 'Cash' }).check();
    await acct.getByLabel('Name', { exact: true }).fill(name);
    await acct.getByLabel('Balance today (EUR)').fill(typed);
    await acct.getByRole('button', { name: 'Add account' }).click();
    await expect(acct).toBeHidden();
    const { accounts } = await (await page.request.get('/api/wallet')).json();
    expect(accounts.find((a) => a.name === name).balance, typed).toBe(minor);
  }
});

test('the currency can change until there are records', async ({ page }) => {
  await signUp(page);
  await page.goto('/app/#/settings?section=general');
  await page.getByLabel('Main currency').selectOption('USD');
  await page.goto('/app/#/');
  await expect(page.locator('.hero-figure')).toHaveText('$0.00');
  await page.getByRole('button', { name: 'Add record' }).click();
  await page.getByRole('dialog', { name: 'New record' }).getByLabel('Amount (USD)').fill('12.50');
  await page.getByRole('dialog', { name: 'New record' }).getByRole('button', { name: 'Save' }).click();
  await expect(page.locator('.hero-figure')).toHaveText('−$12.50');
  await page.goto('/app/#/settings?section=general');
  await page.getByLabel('Main currency').selectOption('EUR');
  await expect(page.getByRole('alert')).toHaveText("the currency can't change once you have records");
});

test('a wallet outside yen is offered the imports that work for it', async ({ page }) => {
  await signUp(page, { currency: 'EUR' });
  await page.goto('/app/#/settings?section=import');
  await expect(page.getByRole('button', { name: /^BudgetBakers/ })).toBeVisible();
  await expect(page.getByRole('button', { name: /^PayPay/ })).toHaveCount(0);
  await expect(page.getByText('PayPay, MUFG, PayPay Bank, Vpass and transit IC cards are Japanese services in yen')).toBeVisible();
  // Its checklist names the payment app that works everywhere.
  await page.goto('/app/#/');
  await expect(page.getByLabel('Get set up')).toContainText('Google Wallet payments become records by themselves.');
});

test('import records exported from Wallet by BudgetBakers', async ({ page }) => {
  await signUp(page);
  await page.goto('/app/#/settings?section=import');
  await page.getByRole('button', { name: /^BudgetBakers/ }).click();
  const now = new Date();
  const p = (n) => String(n).padStart(2, '0');
  const today = `${now.getFullYear()}-${p(now.getMonth() + 1)}-${p(now.getDate())} 08:00:00`;
  const csv = [
    'account;category;currency;amount;ref_currency_amount;type;payment_type;payment_type_local;note;date;gps_latitude;gps_longitude;gps_accuracy_in_meters;warranty_in_month;transfer;payee;labels;envelope_id;custom_category',
    `Cash;Groceries;JPY;-2480.00;-2480.00;Expenses;CASH;Cash;;${today};;;;0;false;Aeon;;1000;false`,
    `Rakuten Bank;Salary;JPY;250000.00;250000.00;Income;TRANSFER;Transfer;;${today};;;;0;false;;;5000;false`,
    `Cash;Bar, cafe;JPY;-480.00;-480.00;Expenses;CASH;Cash;;${today};;;;0;false;Doutor;;1000;false`,
    `Cash;Coffee beans;JPY;-1500.00;-1500.00;Expenses;CASH;Cash;;${today};;;;0;false;Roastery;;1000;false`,
  ].join('\n');
  const file = { name: 'records.csv', mimeType: 'text/csv', buffer: Buffer.from(csv) };
  await page.getByLabel('CSV file', { exact: true }).setInputFiles(file);
  await expect(page.getByText(/^4 records/)).toBeVisible();
  await expect(page.getByLabel(/^Rakuten Bank/).locator('option:checked')).toHaveText('New account: Rakuten Bank');
  // The new account's name can be changed; one the user has is used as it is.
  await page.getByLabel('New account name').fill('Rakuten Savings');
  await expect(page.getByLabel(/^Rakuten Bank/).locator('option:checked')).toHaveText('New account: Rakuten Savings');
  await page.getByLabel('New account name').fill('cash');
  await expect(page.getByText('You already have an account named Cash; its records go there.')).toBeVisible();
  await page.getByLabel('New account name').fill('Rakuten Savings');
  // BudgetBakers' categories are matched to the closest of the user's.
  await expect(page.getByLabel('Category for Bar, cafe')).toHaveText('Eating out');
  await expect(page.getByLabel('Category for Salary')).toHaveText('Salary');
  await expect(page.getByLabel('Category for Coffee beans')).toHaveText('Coffee beans');

  // Several at once.
  await page.getByLabel('Choose Bar, cafe').check();
  await page.getByLabel('Choose Coffee beans').check();
  await expect(page.getByRole('region', { name: 'Chosen categories' })).toContainText('2 chosen');
  // Groceries is a subcategory under Food & Drinks.
  await page.getByLabel('Set category for chosen').click();
  const bulkPicker = page.getByRole('dialog', { name: 'Set category for chosen' });
  await bulkPicker.getByRole('button', { name: /^Food & Drinks/ }).click();
  await bulkPicker.getByRole('button', { name: 'Groceries' }).click();
  await expect(page.getByLabel('Category for Coffee beans')).toHaveText('Groceries');
  await expect(page.getByLabel('Category for Bar, cafe')).toHaveText('Groceries');
  await expect(page.getByLabel('Choose Bar, cafe')).not.toBeChecked();

  await page.getByRole('button', { name: 'Import 4 records' }).click();
  await expect(page.getByRole('status')).toContainText('Imported 4 records, created 1 account.');

  // The same file again adds nothing, and says so before anything is imported.
  await page.getByLabel('CSV file', { exact: true }).setInputFiles(file);
  await expect(page.getByText('Nothing new to add')).toBeVisible();
  await expect(page.getByText('4 are already here from an earlier import')).toBeVisible();
  await expect(page.getByRole('button', { name: 'Nothing to import' })).toBeDisabled();
  await page.getByRole('button', { name: 'Cancel' }).click();
  await page.getByRole('link', { name: 'Settings', exact: true }).first().click();
  await page.getByRole('link', { name: /Accounts/ }).click();
  await expect(page.getByRole('list', { name: 'Accounts' })).toContainText('Rakuten Savings');
  await expect(page.getByRole('list', { name: 'Accounts' })).not.toContainText('Rakuten Bank');

  await page.goto('/app/#/records');
  await expect(page.getByRole('button', { name: /Aeon, −¥2,480/ })).toBeVisible();
  const [roastery] = await (await page.request.get('/api/transactions?q=Roastery')).json();
  const { categories } = await (await page.request.get('/api/wallet')).json();
  expect(categories.find((c) => c.id === roastery.category_id)?.name).toBe('Groceries');
});

test('add a default category the user is missing', async ({ page }) => {
  await signUp(page);
  await page.goto('/app/#/settings?section=categories');
  // Deleting one says what goes with it.
  await page.getByRole('button', { name: /^Transport/ }).click();
  await page.getByRole('button', { name: 'Edit category Transport › Car' }).click();
  const confirm = page.waitForEvent('dialog');
  const deleting = page.getByRole('dialog', { name: 'Edit category' }).getByRole('button', { name: 'Delete' }).click();
  const d = await confirm;
  expect(d.message()).toBe('Delete "Car"? Its records become uncategorised, and its budgets and the shops filed under it are forgotten.');
  await d.accept();
  await deleting;
  // It's offered back under Transport.
  await page.getByRole('button', { name: /Match the new default categories/ }).click();
  const offer = page.getByRole('dialog', { name: 'Match the new default categories' });
  await expect(offer.getByRole('checkbox', { name: 'Transport › Car' })).toBeChecked();
  // With the icon it comes with.
  await expect(offer.locator('label.check', { hasText: 'Transport › Car' }).locator('.cat-icon svg')).toHaveCount(1);
  await offer.getByRole('button', { name: 'Apply' }).click();
  await expect(page.getByRole('button', { name: 'Edit category Transport › Car' })).toBeVisible();
  await expect(page.getByRole('button', { name: /Match the new default categories/ })).toHaveCount(0);
});

test('a new user is walked through setting up, and daily adding remembers things', async ({ page }) => {
  await signUp(page);
  const setup = page.getByLabel('Get set up');
  await expect(setup).toContainText('0 of 3');
  await expect(setup).toContainText('Amounts are in JPY');

  // Pick the kind, tap a suggested name, and say what's owed on the card.
  await setup.getByRole('button', { name: 'Add account' }).click();
  const acct = page.getByRole('dialog', { name: 'New account' });
  await expect(acct.getByLabel('Name', { exact: true })).toHaveCount(0); // asks the kind first
  await acct.getByRole('radio', { name: 'Credit card' }).check();
  await acct.getByRole('button', { name: 'PayPay Card' }).click();
  await expect(acct.getByLabel('Name', { exact: true })).toHaveValue('PayPay Card');
  await acct.getByLabel('Owed today (JPY)').fill('12000');
  await acct.getByRole('button', { name: 'Add account' }).click();
  await expect(page.getByText('Added PayPay Card')).toBeVisible();
  await expect(setup).toContainText('1 of 3');
  await expect(page.getByRole('list', { name: 'Accounts' })).toContainText('−¥12,000');

  // The first record, on the card.
  await page.getByRole('button', { name: 'Add record' }).click();
  let rec = page.getByRole('dialog', { name: 'New record' });
  await rec.getByLabel('Amount (JPY)').fill('640');
  await rec.getByRole('group', { name: 'Category' }).getByRole('button').click();
  const picker = page.getByRole('dialog', { name: 'Choose a category' });
  await picker.getByRole('button', { name: /^Food & Drinks/ }).click();
  await picker.getByRole('button', { name: 'Food & Drinks (general)' }).click();
  await rec.getByLabel('Payee').fill('Matsuya');
  await rec.getByRole('radiogroup', { name: 'Account' }).getByRole('radio', { name: 'PayPay Card' }).check();
  await rec.getByRole('button', { name: 'Save' }).click();
  await expect(page.getByText('Added ¥640')).toBeVisible();

  // Next time: the card is preselected, and the payee brings its category.
  await page.getByRole('button', { name: 'Add record' }).click();
  rec = page.getByRole('dialog', { name: 'New record' });
  await expect(rec.getByRole('radiogroup', { name: 'Account' }).getByRole('radio', { name: 'PayPay Card' })).toBeChecked();
  await rec.getByLabel('Amount (JPY)').fill('720');
  await expect(rec.locator('#payees option[value="Matsuya"]')).toHaveCount(1);
  await rec.getByLabel('Payee').fill('Matsuya');
  await expect(rec.getByRole('group', { name: 'Category' }).getByRole('button')).toContainText('Food & Drinks');

  // Hiding the checklist keeps it hidden.
  await page.keyboard.press('Escape');
  await setup.getByRole('button', { name: 'Hide' }).click();
  await page.reload();
  await expect(page.getByText('Total balance')).toBeVisible();
  await expect(page.getByLabel('Get set up')).toHaveCount(0);
});

test('categories wear line icons, and a new one can pick its own', async ({ page }) => {
  await signUp(page);
  await page.goto('/app/#/settings?section=categories');
  await page.getByRole('button', { name: 'Add category' }).click();
  const dialog = page.getByRole('dialog', { name: 'New category' });
  await dialog.getByLabel('Name').fill('Tea houses');
  await dialog.getByRole('radio', { name: 'Coffee' }).check();
  await dialog.getByRole('button', { name: 'Save' }).click();
  const chip = page.getByRole('button', { name: 'Edit category Tea houses' });
  await expect(chip.locator('svg')).toHaveCount(1);
  // No emoji anywhere on the page.
  expect(await page.locator('main').innerText()).not.toMatch(/\p{Extended_Pictographic}/u);
});

test('import PayPay transaction history', async ({ page }) => {
  await signUp(page);
  const card = await (await page.request.post('/api/accounts', { data: { name: 'PayPay Card', kind: 'credit_card' } })).json();
  const now = new Date();
  const p = (n) => String(n).padStart(2, '0');
  const day = `${now.getFullYear()}/${p(now.getMonth() + 1)}/${p(now.getDate())}`;
  // This one arrived by email already; the import must skip it.
  const emailed = { kind: 'expense', amount: 1280, account_id: card.id, occurred_at: `${day.replaceAll('/', '-')}T12:05:00+09:00`, payee: 'SEVEN-ELEVEN' };
  expect((await page.request.post('/api/transactions', { data: emailed })).status()).toBe(201);

  await page.goto('/app/#/settings?section=import');
  await page.getByRole('button', { name: /^PayPay(?! Bank)/ }).click();
  await page.getByLabel('PayPay CSV file').setInputFiles({ name: 'paypay.csv', mimeType: 'text/csv', buffer: Buffer.from(payPayCsv(day)) });
  await expect(page.getByText(/^3 payments/)).toBeVisible();
  await expect(page.getByLabel(/^PayPayカード/)).toHaveValue(String(card.id));
  await expect(page.getByLabel(/^PayPay残高/).locator('option:checked')).toHaveText('New account: PayPay');
  await expect(page.getByLabel(/^PayPay銀行/).locator('option:checked')).toHaveText('New account: PayPay銀行');
  await expect(page.getByLabel('Category for ローソン')).toHaveText('Convenience stores');
  // Before anything is recorded: what's new, and what's already there.
  await expect(page.getByText('2 new records to add')).toBeVisible();
  await expect(page.getByText('1 is already recorded another way (a notification, by hand, or another import)')).toBeVisible();
  await page.getByText('Already recorded another way · 1').click();
  await expect(page.getByRole('group').filter({ hasText: 'Already recorded another way' })).toContainText('PayPay Card−¥1,280');
  await page.screenshot({ path: test.info().outputPath('paypay-review.png'), fullPage: true });
  await page.getByRole('button', { name: 'Import 2 payments' }).click();
  await expect(page.getByRole('status')).toContainText('Imported 2 records, skipped 1 already recorded from notifications or by hand, created 2 accounts');
  await expect(page.getByRole('list').filter({ hasText: '2 added' })).toContainText('PayPay');

  // Undone at once, and brought back.
  await page.getByRole('button', { name: 'Undo import' }).click();
  await expect(page.getByRole('status').filter({ hasText: 'Undone: 2 records moved to the trash.' })).toBeVisible();
  await expect(page.getByText('Undone', { exact: true })).toBeVisible();
  await page.getByRole('button', { name: 'Bring them back' }).click();
  await expect(page.getByRole('button', { name: 'Undo import' })).toBeVisible();
  await page.screenshot({ path: test.info().outputPath('paypay-done.png'), fullPage: true });

  // The same file again: nothing new.
  await page.getByLabel('PayPay CSV file').setInputFiles({ name: 'paypay.csv', mimeType: 'text/csv', buffer: Buffer.from(payPayCsv(day)) });
  await expect(page.getByText('Nothing new to add')).toBeVisible();
  await expect(page.getByRole('button', { name: 'Nothing to import' })).toBeDisabled();
  await page.getByRole('button', { name: 'Cancel' }).click();

  await page.goto('/app/#/records');
  await expect(page.getByRole('button', { name: /ローソン, −¥1,200/ })).toBeVisible();
  await expect(page.getByRole('button', { name: /SEVEN-ELEVEN/ })).toHaveCount(1);
});

test('undo an import from the recent imports', async ({ page }) => {
  await signUp(page);
  const now = new Date();
  const p = (n) => String(n).padStart(2, '0');
  const day = `${now.getFullYear()}/${p(now.getMonth() + 1)}/${p(now.getDate())}`;
  const res = await page.request.post('/api/import/paypay', { data: { csv: payPayCsv(day), accounts: [] } });
  expect((await res.json()).imported).toBe(3);

  await page.goto('/app/#/settings?section=import');
  // Service search filters the importable services list.
  await page.getByRole('searchbox', { name: 'Find a service' }).fill('mufg');
  await expect(page.getByRole('list', { name: 'Import services' }).getByRole('listitem')).toHaveCount(1);
  await page.getByRole('searchbox', { name: 'Find a service' }).fill('');

  const recent = page.getByRole('list').filter({ hasText: '3 added' });
  await expect(recent).toContainText('PayPay');
  await page.screenshot({ path: test.info().outputPath('recent-imports.png'), fullPage: true });
  await recent.getByRole('button', { name: 'Undo' }).click();
  await expect(page.getByText('Import undone: 3 records moved to the trash')).toBeVisible();
  await expect(recent).toContainText('Undone');
  await page.goto('/app/#/records');
  await expect(page.getByRole('button', { name: /ローソン/ })).toHaveCount(0);
});

test('leave PayPay points out of an import, and remember it', async ({ page }) => {
  await signUp(page);
  await page.request.post('/api/accounts', { data: { name: 'PayPay Card', kind: 'credit_card' } });
  const now = new Date();
  const p = (n) => String(n).padStart(2, '0');
  const day = `${now.getFullYear()}/${p(now.getMonth() + 1)}/${p(now.getDate())}`;
  const csv = [
    '取引日,出金金額（円）,入金金額（円）,海外出金金額,通貨,変換レート（円）,利用国,取引内容,取引先,取引方法,支払い区分,利用者,取引番号',
    `${day} 12:00,"5,480",-,-,-,-,-,支払い,Yahoo!ショッピング,"PayPayポイント（686円）、PayPayカード（4,794円）",-,本人,pt-001`,
    `${day} 12:01,-,50,-,-,-,-,ポイント、残高の獲得,Yahoo!ショッピング,PayPayポイント,-,本人,pt-002`,
  ].join('\n');
  const upload = () => page.getByLabel('PayPay CSV file').setInputFiles({ name: 'paypay.csv', mimeType: 'text/csv', buffer: Buffer.from(csv) });

  await page.goto('/app/#/settings?section=import');
  await page.getByRole('button', { name: /^PayPay(?! Bank)/ }).click();
  await upload();
  await page.getByLabel(/^PayPayポイント ·/).selectOption({ label: "Don't import" });
  // Counted again for the choice: the points' rows are left out.
  await expect(page.getByText('2 are paid in ways you’re not importing')).toBeVisible();
  await page.screenshot({ path: test.info().outputPath('skip-points.png'), fullPage: true });
  await page.getByRole('button', { name: 'Import 1 payment' }).click();
  await expect(page.getByRole('status')).toContainText('Imported 1 record, left out 2 paid in ways not imported');

  // The next import suggests leaving points out again.
  await upload();
  await expect(page.getByLabel(/^PayPayポイント ·/).locator('option:checked')).toHaveText("Don't import");
  await page.getByRole('button', { name: 'Cancel' }).click();

  await page.goto('/app/#/records');
  await expect(page.getByRole('button', { name: /Yahoo!ショッピング, −¥4,794/ })).toBeVisible();
  await expect(page.getByRole('button', { name: /¥686/ })).toHaveCount(0);
});

/** A PayPay 取引履歴 export: a balance payment, a card payment, and a charge from the bank. */
function payPayCsv(day) {
  return [
    '取引日,出金金額（円）,入金金額（円）,海外出金金額,通貨,変換レート（円）,利用国,取引内容,取引先,取引方法,支払い区分,利用者,取引番号',
    `${day} 12:00,"1,200",-,-,-,-,-,支払い,ローソン,PayPay残高,-,本人,e2e-001`,
    `${day} 12:05,"1,280",-,-,-,-,-,支払い,お店,PayPayカード,一回払い,本人,e2e-002`,
    `${day} 09:00,-,"5,000",-,-,-,-,チャージ,PayPay銀行,PayPay銀行,-,本人,e2e-003`,
  ].join('\n');
}

test('paste or choose any statement, and the app tells whose it is', async ({ page }) => {
  await signUp(page);
  const now = new Date();
  const p = (n) => String(n).padStart(2, '0');
  const day = `${now.getFullYear()}/${p(now.getMonth() + 1)}/${p(now.getDate())}`;
  await page.goto('/app/#/settings?section=import');

  // Pasted rows of a PayPay history open PayPay's own import.
  await page.getByRole('button', { name: 'Paste', exact: true }).click();
  await page.getByLabel('The file’s rows').fill(payPayCsv(day));
  await page.screenshot({ path: test.info().outputPath('import-paste.png'), fullPage: true });
  await page.getByRole('button', { name: 'Read', exact: true }).click();
  await expect(page.getByRole('heading', { name: 'PayPay', exact: true })).toBeVisible();
  await expect(page.getByText(/^3 payments/)).toBeVisible();

  // So does a Vpass statement chosen as any file, in Shift_JIS as Vpass sends it.
  await page.getByRole('button', { name: 'All services' }).click();
  await page.getByLabel('Choose a file').setInputFiles({ name: '202612.csv', mimeType: 'text/csv', buffer: vpassStatement });
  await expect(page.getByRole('heading', { name: 'Vpass', exact: true })).toBeVisible();
  await expect(page.getByText(/^3 payments/)).toBeVisible();
});

/**
 * An MUFG 入出金明細 export, in Shift_JIS as the bank sends it: from ¥7 to
 * ¥134,409, with a PayPay charge, three ATM withdrawals, a fee, salary, the
 * cards' payments, cashback and two transfers between people.
 */
const mufgStatement = Buffer.from(
  'k/qVdCyTRZd2LJNFl3aT4JdlLI54laWCoovginosl2GCqYLoi+CKeiyNt4j4jmONgiyDgYOCLJaijpGL4Im7i+aVqiyT/JWli+aVqg0KIjIwMjYvMTAvMTMiLCKQVY2eglAiLCKDeYNDg3mDQyIsIiIsIjIwLDAwMCIsIjIwLDAwNyIsIiIsIiIsIiINCiIyMDI2LzEwLzE0IiwijPuNwJBVkdaCUiIsIoJxgnOCaoFAg3mDQ4N5g0MiLCIzLDAwMCIsIiIsIjE3LDAwNyIsIiIsIiIsIiINCiIyMDI2LzEwLzE0Iiwig0qBfINoIiwiIiwiNSwwMDAiLCIiLCIxMiwwMDciLCIiLCIiLCIiDQoiMjAyNi8xMC8xNCIsIoNKgVuDaCIsIiIsIjUsMDAwIiwiIiwiNywwMDciLCIiLCIiLCIiDQoiMjAyNi8xMC8xNSIsIoNKgVuDaIJiglAiLCIiLCIxLDAwMCIsIiIsIjYsMDA3IiwiIiwiIiwiIg0KIjIwMjYvMTAvMTUiLCKO6JCUl78iLCKCYIJzgmwiLCIxMTAiLCIiLCI1LDg5NyIsIiIsIiIsIiINCiIyMDI2LzEwLzI1IiwikFWNnoJQIiwig1aBW4NygVuDR4NYg2WDToNtgWmDSoFAIiwiIiwiMjUwLDAwMCIsIjI1NSw4OTciLCIiLCIiLCIiDQoiMjAyNi8xMC8yNyIsIoz7jcCQVZHWglMiLCKCb4JggniCb4JggniDSoFbg2giLCIxMDAsMDAwIiwiIiwiMTU1LDg5NyIsIiIsIiIsIiINCiIyMDI2LzEwLzI3IiwijPuNwJBVkdaCUSIsIoN+g2ODQ4NYg36DZ4OCg0qBfINoIiwiMjAsMDAwIiwiIiwiMTM1LDg5NyIsIiIsIiIsIiINCiIyMDI2LzEwLzI4IiwigmOMu4vgitKMsyIsIiIsIiIsIjEyIiwiMTM1LDkwOSIsIiIsIiIsIiINCiIyMDI2LzEwLzMwIiwikFWNnoJRIiwig4SDfYNfgUCDXoONg0UiLCIyLDUwMCIsIiIsIjEzMyw0MDkiLCIiLCIiLCIiDQoiMjAyNi8xMS8xIiwikFWNnoJQIiwig1iDWYNMgUCDboNpg1IiLCIiLCIxLDAwMCIsIjEzNCw0MDkiLCIiLCIiLCIiDQo=',
  'base64',
);

test('import an MUFG statement, then reconcile cash', async ({ page }) => {
  await signUp(page);
  const api = page.request;
  const account = async (name, kind) => (await (await api.post('/api/accounts', { data: { name, kind } })).json()).id;
  const mufg = await account('MUFG', 'bank');
  const mufg44 = await account('三菱ＵＦＪ銀行 *****44', 'bank');
  const payPay = await account('PayPay Balance', 'e_money');
  await account('PayPay Card', 'credit_card');
  // The ¥3,000 charge, recorded from PayPay in the other bank account.
  const charge = { kind: 'transfer', amount: 3000, account_id: mufg44, to_account_id: payPay, occurred_at: '2026-10-14T20:10:52+09:00' };
  expect((await api.post('/api/transactions', { data: charge })).status()).toBe(201);

  await page.goto('/app/#/settings?section=import');
  await page.getByRole('button', { name: /^MUFG/ }).click();
  await page.getByLabel('MUFG CSV file').setInputFiles({ name: 'meisai.csv', mimeType: 'text/csv', buffer: mufgStatement });
  await expect(page.getByText(/^12 rows/)).toBeVisible();
  await expect(page.getByLabel(/^The MUFG account this statement is for/)).toHaveValue(String(mufg));
  await expect(page.getByText('Also looks like this account: 三菱ＵＦＪ銀行 *****44')).toBeVisible();
  // Read from Shift_JIS: the rows' text, and the charge already recorded.
  const rows = page.getByRole('table', { name: 'Statement rows' });
  await expect(rows.getByRole('row').filter({ hasText: 'ＲＴＫ　ペイペイ' })).toContainText('Already recorded in 三菱ＵＦＪ銀行 *****44');
  await expect(rows.getByRole('row').filter({ hasText: 'ヤマダ　タロウ' })).toContainText('No rule: needs a category');
  await expect(page.getByText(/^Statement balance on .*: ¥134,409/)).toBeVisible();

  // The ¥7 MUFG started with goes into its starting balance; the ¥3,000
  // charge recorded in the other account has to be moved instead.
  await expect(page.getByText(/^Importing changes MUFG's starting balance by \+¥7, to ¥7/)).toBeVisible();
  await expect(page.getByText(/^Rows worth −¥3,000 are already recorded in another account/)).toBeVisible();
  await expect(page.getByLabel("Update the bank account's balance to match the statement")).toBeChecked();

  await page.getByLabel('Category for シービーエステクノ(カ').click();
  const salaryPicker = page.getByRole('dialog', { name: 'Category for シービーエステクノ(カ' });
  await salaryPicker.getByRole('button', { name: /^Salary/ }).click();
  await salaryPicker.getByRole('button', { name: 'Salary (general)' }).click();
  await page.getByRole('button', { name: 'Import 11 rows' }).click();
  await expect(page.getByText(/^Imported 11 records, skipped 1 already recorded/)).toBeVisible();
  await expect(page.getByText(/^MUFG's starting balance was changed by \+¥7, to ¥7/)).toBeVisible();

  await page.goto('/app/#/records?month=2026-10');
  await expect(page.getByRole('button', { name: /シービーエステクノ\(カ, \+¥250,000/ })).toBeVisible();

  // ¥11,000 withdrawn and nothing recorded as spent: ¥4,000 left in the wallet.
  await page.goto('/app/#/settings?section=accounts');
  await page.getByRole('button', { name: 'Edit account Cash' }).click();
  await page.getByLabel('What it really holds (JPY)').fill('4000');
  await page.getByRole('button', { name: 'Reconcile' }).click();
  await expect(page.getByText('Recorded ¥7,000 as untracked')).toBeVisible();
  await expect(page.getByRole('button', { name: 'Edit account Cash' })).toContainText('¥4,000');
});

/**
 * A Vpass ご利用明細 export, in Shift_JIS as Vpass sends it: the card's line,
 * three purchases in November 2026, and the bill's lines (a revolving
 * payment and the total), which aren't purchases.
 */
const vpassStatement = Buffer.from(
  'g4SDfYNfgUCDXoONg0WBQJdsLDUzMzQtOTEqKi0qKioqLSoqKiosgmCCjYKBgpqCj4KOg32DWINegVsNCjIwMjYvMTEvMDMsgmaCboJugmaCa4JkgUCCeIJugnSCc4J0gmGCZIJvgnGCZIJsgmiCdCwxMjgwLIJQLIJQLDEyODAsDQoyMDI2LzExLzA4LIJggmyCYIJ5gm6CbYFEgmKCboFEgmmCbywxNzk4LIJQLIJQLDE3OTgsDQoyMDI2LzExLzA5LIONgVuDXIOTLDU1MCyCUCyCUCw1NTAsDQosgaaDioN7laWCooKojniVpYKiinqBaZXZjc+L4IFqgaYsLCwsNTUyMyyOY42CgsiCx4LNgqiOeJWll1yS6Ja+jdeXk4LwgrKXl4Ktgr6Cs4KiDQosLCwsLDkxNTEsDQo=',
  'base64',
);

test('import a Vpass statement', async ({ page }) => {
  await signUp(page);
  const api = page.request;
  const amazon = (await (await api.post('/api/accounts', { data: { name: 'Amazon Mastercard', kind: 'credit_card' } })).json()).id;
  // The ¥1,798 purchase, recorded from its notification: the import must skip it.
  const notified = { kind: 'expense', amount: 1798, account_id: amazon, occurred_at: '2026-11-08T10:22:00+09:00', payee: 'AMAZON.CO.JP' };
  expect((await api.post('/api/transactions', { data: notified })).status()).toBe(201);

  await page.goto('/app/#/settings?section=import');
  await page.getByRole('button', { name: /^Vpass/ }).click();
  await page.getByLabel('Vpass CSV file').setInputFiles({ name: '202612.csv', mimeType: 'text/csv', buffer: vpassStatement });
  await expect(page.getByText(/^3 payments/)).toBeVisible();
  // The card, read from Shift_JIS, goes to the card account named like it.
  await expect(page.getByLabel(/^Amazonマスター/)).toHaveValue(String(amazon));
  await expect(page.getByText('2 new records to add')).toBeVisible();
  await expect(page.getByText('1 is already recorded another way (a notification, by hand, or another import)')).toBeVisible();
  await expect(page.getByLabel('Category for ローソン')).toHaveText('Convenience stores');
  // The statement gives days, not times: a row shows its day only.
  await expect(page.getByText('· Nov 9 · Amazon Mastercard')).toBeVisible();
  await page.screenshot({ path: test.info().outputPath('vpass-review.png'), fullPage: true });
  await page.getByRole('button', { name: 'Import 2 payments' }).click();
  await expect(page.getByRole('status')).toContainText('Imported 2 records, skipped 1 already recorded from notifications or by hand');
  await expect(page.getByRole('list').filter({ hasText: '2 added' })).toContainText('Vpass');

  // The same statement again: nothing new.
  await page.getByLabel('Vpass CSV file').setInputFiles({ name: '202612.csv', mimeType: 'text/csv', buffer: vpassStatement });
  await expect(page.getByText('Nothing new to add')).toBeVisible();
  await page.getByRole('button', { name: 'Cancel' }).click();

  await page.goto('/app/#/records?month=2026-11');
  await expect(page.getByRole('button', { name: /ローソン, −¥550/ })).toBeVisible();
  await expect(page.getByRole('button', { name: /AMAZON\.CO\.JP/ })).toHaveCount(1);
});

/**
 * A bank's statement RudWallet has no import of its own for: semicolons,
 * dates that could be day or month first, money out and in apart.
 */
const bankStatement = [
  'Booking date;Text;Debit;Credit;Balance',
  '03/11/2026;CORNER BAKERY;4,50;;995,50',
  '05/11/2026;SALARY ACME;;2.000,00;2.995,50',
  '07/11/2026;CITY TRANSIT;2,80;;2.992,70',
].join('\r\n');

test('import a file from any bank, set up once', async ({ page }) => {
  await signUp(page, { currency: 'EUR' });
  await page.goto('/app/#/settings?section=import');
  await page.getByRole('button', { name: /^Another bank or card/ }).click();
  await page.getByLabel('CSV file').setInputFiles({ name: 'statement.csv', mimeType: 'text/csv', buffer: Buffer.from(bankStatement) });

  // It reads the file by itself, and asks only what the file can't say.
  await expect(page.getByText('Does this match your file?')).toBeVisible();
  await expect(page.locator('.bank-read')).toContainText('CORNER BAKERY');
  // 03/11/2026: the day first is the guess; the other way round reads it again.
  await page.getByRole('radio', { name: 'March 11, 2026' }).check();
  await expect(page.locator('.bank-read li').first()).toContainText('March 11, 2026');
  await page.getByRole('radio', { name: 'November 3, 2026' }).check();
  await expect(page.locator('.bank-read li').first()).toContainText('November 3, 2026');
  await page.screenshot({ path: test.info().outputPath('bank-check.png'), fullPage: true });

  // Showing it where things are: one column at a time.
  await page.getByRole('button', { name: 'No, correct it' }).click();
  await expect(page.getByText('Tap the column with the dates.')).toBeVisible();
  await page.getByRole('button', { name: 'Booking date', exact: true }).click();
  await page.getByRole('button', { name: 'Money out and money in are in separate columns' }).click();
  await page.getByRole('button', { name: 'Debit', exact: true }).click();
  await page.getByRole('button', { name: 'Credit', exact: true }).click();
  await expect(page.getByText('Tap the column that says what each one was.')).toBeVisible();
  await page.screenshot({ path: test.info().outputPath('bank-setup.png'), fullPage: true });
  await page.getByRole('button', { name: 'Text', exact: true }).click();
  await expect(page.locator('.bank-read li').first()).toContainText('November 3, 2026');
  await page.getByRole('button', { name: 'Yes, that’s right' }).click();

  await expect(page.getByText('3 new records to add')).toBeVisible();
  await page.screenshot({ path: test.info().outputPath('bank-review.png'), fullPage: true });
  await page.getByRole('button', { name: 'Import 3 records' }).click();
  await expect(page.getByRole('status')).toContainText('Imported 3 records');
  await expect(page.getByRole('list').filter({ hasText: '3 added' })).toContainText('Bank or card file');

  // The next file like it goes straight to the review, and adds nothing twice.
  await page.getByLabel('CSV file').setInputFiles({ name: 'statement.csv', mimeType: 'text/csv', buffer: Buffer.from(bankStatement) });
  await expect(page.getByText('Nothing new to add')).toBeVisible();
  await page.getByRole('button', { name: 'Cancel' }).click();

  await page.goto('/app/#/records?month=2026-11');
  await expect(page.getByRole('button', { name: /SALARY ACME, \+?€2,000\.00/i })).toBeVisible();
  await expect(page.getByRole('button', { name: /CORNER BAKERY, −€4\.50/i })).toBeVisible();
});

test('choose records to recategorise, move and delete them together', async ({ page }) => {
  await signUp(page);
  const api = page.request;
  const overview = await (await api.get('/api/wallet')).json();
  const cash = overview.accounts[0].id;
  await api.post('/api/accounts', { data: { name: 'Bank', kind: 'bank' } });
  const at = new Date().toISOString();
  for (const [payee, kind] of [['Bakery', 'expense'], ['Cafe', 'expense'], ['Kiosk', 'expense'], ['Refund', 'income']])
    expect((await api.post('/api/transactions', { data: { kind, amount: 500, account_id: cash, occurred_at: at, payee } })).status()).toBe(201);

  await page.goto('/app/#/records');
  await page.getByRole('button', { name: 'Select' }).click();
  const bar = page.getByRole('region', { name: 'Chosen records' });
  await expect(bar).toContainText('Choose records');

  // An expense category fits the expenses; the refund stays as it was.
  await page.getByRole('checkbox', { name: /Bakery/ }).check();
  await page.getByRole('checkbox', { name: /Refund/ }).check();
  await expect(bar).toContainText('2 chosen');
  await bar.getByLabel('Set category').click();
  const recBulkPicker = page.getByRole('dialog', { name: 'Set category' });
  await recBulkPicker.getByRole('button', { name: /^Food & Drinks/ }).click();
  await recBulkPicker.getByRole('button', { name: 'Food & Drinks (general)' }).click();
  await expect(page.getByText('Recategorised 1 record. 1 didn’t fit and stayed as they were.')).toBeVisible();
  await expect(page.getByRole('checkbox', { name: /Bakery/ })).toBeChecked();

  // Move every record to the bank.
  await bar.getByRole('button', { name: 'Choose all 4' }).click();
  await bar.getByLabel('Move to account').selectOption({ label: 'Bank' });
  await expect(page.getByText('Moved 4 records.')).toBeVisible();
  await page.getByRole('button', { name: 'Done' }).click();
  await expect(page.getByRole('button', { name: /Bakery/ })).toContainText(/Food & Drinks.*Bank/);

  // Delete two.
  await page.getByRole('button', { name: 'Select' }).click();
  await page.getByRole('checkbox', { name: /Cafe/ }).check();
  await page.getByRole('checkbox', { name: /Kiosk/ }).check();
  page.once('dialog', (d) => d.accept());
  await bar.getByRole('button', { name: 'Delete' }).click();
  await expect(page.getByText('Deleted 2 records.')).toBeVisible();
  await expect(page.getByRole('checkbox', { name: /Cafe/ })).toHaveCount(0);
  await expect(page.getByRole('checkbox', { name: /Bakery/ })).toBeVisible();
  // Undo brings both back.
  await page.getByRole('button', { name: 'Undo' }).click();
  await expect(page.getByText('Restored 2 records.')).toBeVisible();
  await expect(page.getByRole('checkbox', { name: /Cafe/ })).toBeVisible();
  await expect(page.getByRole('checkbox', { name: /Kiosk/ })).toBeVisible();
});

test('a page seen before shows at once while it reloads, unless something changed', async ({ page }) => {
  await signUp(page);
  await page.getByRole('button', { name: 'Add record' }).click();
  const dialog = page.getByRole('dialog', { name: 'New record' });
  await dialog.getByLabel('Amount (JPY)').fill('1200');
  await dialog.getByLabel('Payee').fill('Ramen Taro');
  await dialog.getByRole('button', { name: 'Save' }).click();
  const latest = page.getByRole('list', { name: 'Latest records' });
  await expect(latest).toContainText('−¥1,200');

  // Hold back the records until told, to see what shows meanwhile.
  let gate = Promise.resolve();
  let release = () => {};
  const hold = () => (gate = new Promise((r) => (release = r)));
  await page.route('**/api/transactions?*', async (route) => {
    await gate;
    await route.continue();
  });
  const nav = page.getByRole('navigation', { name: 'Main' });

  // Back on Home, the records it showed before are there straight away.
  await nav.getByRole('link', { name: 'Activity' }).click();
  await expect(page.getByRole('button', { name: /Ramen Taro/ })).toBeVisible();
  hold();
  await nav.getByRole('link', { name: 'Home', exact: true }).click();
  await expect(latest).toContainText('−¥1,200');
  release();

  // A search seen before, then an edit made elsewhere: the search waits for
  // the new amount instead of showing the old one.
  await page.goto('/app/#/records?q=ramen');
  await expect(page.getByRole('button', { name: /Ramen Taro, −¥1,200/ })).toBeVisible();
  await nav.getByRole('link', { name: 'Home', exact: true }).click();
  await latest.getByRole('button', { name: /Ramen Taro/ }).click();
  const edit = page.getByRole('dialog', { name: 'Edit record' });
  await edit.getByLabel('Amount (JPY)').fill('980');
  await edit.getByRole('button', { name: 'Save' }).click();
  await page.getByRole('button', { name: 'Save changes' }).click();
  await expect(latest).toContainText('−¥980');
  hold();
  await page.goto('/app/#/records?q=ramen');
  await expect(page.getByText('Loading…')).toBeVisible();
  await expect(page.getByText('−¥1,200')).toHaveCount(0);
  release();
  await expect(page.getByRole('button', { name: /Ramen Taro, −¥980/ })).toBeVisible();
});

/** Holds back requests to url until the returned function is called. */
async function holdBack(page, url) {
  let answer = () => {};
  const held = new Promise((r) => (answer = r));
  await page.route(url, async (route) => {
    await held;
    await route.continue();
  });
  return answer;
}

/** Where the middle of the splash's logo is. */
async function logoCentre(page) {
  const box = await page.locator('.loading .logo').boundingBox();
  return { x: Math.round(box.x + box.width / 2), y: Math.round(box.y + box.height / 2) };
}

test('the splash stays in the middle of the screen while the app starts', async ({ page }) => {
  await signUp(page);
  await page.evaluate(() => localStorage.clear()); // a first launch: nothing kept yet
  const me = await holdBack(page, '**/api/me');
  const wallet = await holdBack(page, '**/api/wallet');
  const asked = page.waitForRequest('**/api/wallet');
  await page.goto('/app/');

  // Waiting for the session: the logo in the middle, and words after a moment.
  await expect(page.getByRole('status')).toContainText('Loading…');
  const viewport = page.viewportSize();
  const first = await logoCentre(page);
  expect(Math.abs(first.x - viewport.width / 2)).toBeLessThanOrEqual(2);
  expect(Math.abs(first.y - viewport.height / 2)).toBeLessThan(80);

  // Waiting for the wallet: the same splash, in the same place.
  me();
  await asked;
  await expect(page.getByRole('status')).toContainText('Loading…');
  expect(await logoCentre(page)).toEqual(first);

  wallet();
  await expect(page.getByText('Total balance')).toBeVisible();
  await expect(page.getByRole('status')).toHaveCount(0);
});

test('the app opens on the wallet it showed last time, before the server answers', async ({ page }) => {
  await signUp(page);
  const { accounts } = await (await page.request.get('/api/wallet')).json();
  const data = { kind: 'expense', amount: 1200, account_id: accounts[0].id, occurred_at: new Date().toISOString(), payee: 'Ramen Taro' };
  expect((await page.request.post('/api/transactions', { data })).status()).toBe(201);
  await page.reload();
  const latest = page.getByRole('list', { name: 'Latest records' });
  await expect(latest).toContainText('Ramen Taro');

  // The server is slow (or the phone offline): Home shows what it saw last time.
  const answer = await holdBack(page, '**/api/**');
  await page.reload();
  await expect(page.locator('.hero-figure')).toHaveText(/−¥1,200/);
  await expect(latest).toContainText('Ramen Taro');
  await expect(page.getByRole('status')).toHaveCount(0);
  answer();

  // Signing out forgets it: the next launch waits for the server, then asks to sign in.
  await page.goto('/app/#/settings');
  await page.getByRole('button', { name: 'Sign out' }).click();
  await expect(page.getByRole('heading', { name: 'Sign in' })).toBeVisible();
  expect(await page.evaluate(() => Object.keys(localStorage).filter((k) => k === 'wallet:me' || k === 'wallet:seen'))).toEqual([]);
});

test('a record added offline is kept on the phone and sent once back online', async ({ page, context }) => {
  await signUp(page);
  const latest = page.getByRole('list', { name: 'Latest records' });
  await context.setOffline(true);

  // Added without a connection: it shows, and counts, straight away.
  await page.getByRole('button', { name: 'Add record' }).click();
  const dialog = page.getByRole('dialog', { name: 'New record' });
  await dialog.getByLabel('Amount (JPY)').fill('1200');
  await dialog.getByLabel('Payee').fill('Ramen Taro');
  await dialog.getByRole('button', { name: 'Save' }).click();
  await expect(dialog).toBeHidden();
  await expect(page.getByText('Saved on this phone. It’s sent when you’re online.')).toBeVisible();
  await expect(latest).toContainText('Ramen Taro');
  await expect(latest).toContainText('Not sent yet');
  await expect(page.locator('.hero-figure')).toHaveText(/−¥1,200/);

  // It can still be changed before it goes.
  await latest.getByRole('button', { name: /Ramen Taro/ }).click();
  const edit = page.getByRole('dialog', { name: 'Edit record' });
  await expect(edit).toContainText('Saved on this phone.');
  await edit.getByLabel('Amount (JPY)').fill('980');
  await edit.getByRole('button', { name: 'Save' }).click();
  await page.getByRole('button', { name: 'Save changes' }).click();
  await expect(page.locator('.hero-figure')).toHaveText(/−¥980/);
  await page.screenshot({ path: test.info().outputPath('offline-home.png'), animations: 'disabled' });

  // Elsewhere in the app too, where the server would list it.
  await page.getByRole('navigation', { name: 'Main' }).getByRole('link', { name: 'Activity' }).click();
  await expect(page.getByRole('button', { name: /Ramen Taro, −¥980/ })).toBeVisible();

  // Back online: it's sent, as edited, once.
  await context.setOffline(false);
  await expect(page.getByText('Not sent yet')).toHaveCount(0);
  await expect(page.getByRole('button', { name: /Ramen Taro, −¥980/ })).toBeVisible();
  const saved = await (await page.request.get('/api/transactions')).json();
  expect(saved.map((t) => [t.payee, t.amount])).toEqual([['Ramen Taro', 980]]);
  expect(await page.evaluate(() => localStorage.getItem('wallet:outbox'))).toBeNull();
});

test('searching records looks through every month', async ({ page }) => {
  await signUp(page);
  const { accounts } = await (await page.request.get('/api/wallet')).json();
  const now = new Date();
  const earlier = new Date(now.getFullYear(), now.getMonth() - 3, 10, 12);
  for (const [when, amount] of [[now, 650], [earlier, 720]]) {
    const data = { kind: 'expense', amount, account_id: accounts[0].id, occurred_at: when.toISOString(), payee: 'Blue Bottle' };
    expect((await page.request.post('/api/transactions', { data })).status()).toBe(201);
  }
  await page.request.post('/api/transactions', { data: { kind: 'expense', amount: 300, account_id: accounts[0].id, occurred_at: earlier.toISOString(), payee: 'Lawson' } });

  await page.goto('/app/#/records');
  await expect(page.getByRole('button', { name: /Blue Bottle/ })).toHaveCount(1); // this month only
  await page.getByRole('button', { name: 'Search', exact: true }).click();
  await page.getByLabel('Search records').fill('blue bottle');
  await page.getByLabel('Search records').press('Enter');
  await expect(page.getByText('Results from every month')).toBeVisible();
  await expect(page.getByRole('button', { name: /Blue Bottle/ })).toHaveCount(2);
  await expect(page.getByRole('button', { name: /Lawson/ })).toHaveCount(0);
  await expect(page.locator('.summary')).toContainText('¥1,370');
  await page.screenshot({ path: test.info().outputPath('records-search.png'), fullPage: true });

  await page.getByRole('button', { name: /^Back to / }).click();
  await expect(page.getByLabel('Search records')).toHaveValue('');
  await expect(page.getByRole('button', { name: 'Previous month' })).toBeVisible();
  await expect(page.getByRole('button', { name: /Blue Bottle/ })).toHaveCount(1);
});

test('on a phone, the add record sheet drags down to close', async ({ page }) => {
  await page.setViewportSize({ width: 390, height: 844 });
  await signUp(page);
  await page.getByRole('button', { name: 'Add record' }).click();
  const dialog = page.getByRole('dialog', { name: 'New record' });
  await expect(dialog).toBeVisible();
  // Let the sheet finish rising, so the grabber is where it stays.
  await dialog.evaluate((d) => Promise.all(d.getAnimations().map((a) => a.finished)));
  const grab = dialog.locator('.dialog-grab');
  await expect(grab).toBeVisible();
  const box = await grab.boundingBox();
  const x = box.x + box.width / 2;
  const y = box.y + box.height / 2;

  // A short drag springs back, even a quick one, once the finger has stopped before letting go.
  await page.mouse.move(x, y);
  await page.mouse.down();
  await page.mouse.move(x, y + 40, { steps: 2 });
  await page.waitForTimeout(300);
  await page.mouse.up();
  await page.waitForTimeout(300);
  await expect(dialog).toBeVisible();
  await dialog.getByLabel('Amount (JPY)').fill('500');

  // So does a slow one.
  await page.mouse.move(x, y);
  await page.mouse.down();
  for (let dy = 5; dy <= 40; dy += 5) {
    await page.mouse.move(x, y + dy);
    await page.waitForTimeout(40);
  }
  await page.mouse.up();
  await page.waitForTimeout(300);
  await expect(dialog).toBeVisible();

  // A long one closes it.
  await page.mouse.move(x, y);
  await page.mouse.down();
  await page.mouse.move(x, y + 250, { steps: 15 });
  await page.mouse.up();
  await expect(dialog).toBeHidden();

  // A quick flick closes it too, short as it is. The events go in one go inside the page,
  // so they're a moment apart however fast this machine is.
  await page.getByRole('button', { name: 'Add record' }).click();
  await expect(dialog).toBeVisible();
  await dialog.evaluate((d) => Promise.all(d.getAnimations().map((a) => a.finished)));
  await grab.evaluate((el, [x, y]) => {
    const at = (dy) => ({ bubbles: true, pointerId: 1, pointerType: 'mouse', isPrimary: true, clientX: x, clientY: y + dy });
    el.dispatchEvent(new PointerEvent('pointerdown', { ...at(0), button: 0, buttons: 1 }));
    for (const dy of [20, 40, 60]) el.dispatchEvent(new PointerEvent('pointermove', { ...at(dy), buttons: 1 }));
    el.dispatchEvent(new PointerEvent('pointerup', at(60)));
  }, [x, y]);
  await expect(dialog).toBeHidden();
});

test('on a wide screen, the sidebar stays put while the page scrolls', async ({ page }) => {
  await page.setViewportSize({ width: 1280, height: 420 });
  await signUp(page);
  await expect(page.getByText('Total balance')).toBeVisible();
  await page.mouse.wheel(0, 2000);
  await expect.poll(() => page.evaluate(() => window.scrollY)).toBeGreaterThan(0);
  const nav = page.getByRole('navigation', { name: 'Main' });
  expect((await nav.boundingBox()).y).toBe(0);
  // The signed-in email sits at the bottom of the window, not partway up it.
  const foot = await nav.locator('.nav-foot').boundingBox();
  expect(foot.y + foot.height).toBeGreaterThan(420 - 40);
  expect(foot.y + foot.height).toBeLessThanOrEqual(420);
});

test.describe('on a touch screen', () => {
  test.use({ hasTouch: true, isMobile: true, viewport: { width: 390, height: 844 } });

  test('a record is tapped in with one thumb: amount on the number pad, category, Save', async ({ page }) => {
    await signUp(page);
    await page.getByRole('button', { name: 'Add record' }).click();
    const dialog = page.getByRole('dialog', { name: 'New record' });
    const pad = dialog.getByRole('group', { name: 'Number pad' });
    const amount = dialog.getByLabel('Amount (JPY)');
    // Leading zeros are ignored; 000 makes thousands.
    for (const key of ['0', '1', '000']) await pad.getByRole('button', { name: key, exact: true }).tap();
    await expect(amount).toHaveValue('1,000');
    await pad.getByRole('button', { name: 'Delete last digit' }).tap();
    await expect(amount).toHaveValue('100');
    await pad.getByRole('button', { name: '2', exact: true }).tap();
    await expect(amount).toHaveValue('1,002');
    // The pad sits at the bottom of the screen, where the thumb is.
    const box = await pad.boundingBox();
    expect(box.y + box.height).toBeGreaterThan(844 - 4);

    // Picking a category leaves the pad where it is.
    await dialog.getByRole('group', { name: 'Category' }).getByRole('button').tap();
    const picker = page.getByRole('dialog', { name: 'Choose a category' });
    await picker.getByRole('button', { name: /^Food & Drinks/ }).tap();
    await picker.getByRole('button', { name: 'Food & Drinks (general)' }).tap();
    await expect(pad).toBeVisible();
    expect((await pad.boundingBox()).y).toBe(box.y);
    await page.screenshot({ path: test.info().outputPath('phone-add-pad.png'), animations: 'disabled' });

    // The payee brings up the phone's keyboard, so the pad steps aside until it's done.
    await dialog.getByLabel('Payee').tap();
    await expect(pad).toBeHidden();
    await dialog.getByLabel('Payee').fill('Ramen Taro');
    await amount.tap();
    await expect(pad).toBeVisible();

    await pad.getByRole('button', { name: 'Save' }).tap();
    await expect(page.getByText('Added ¥1,002')).toBeVisible();
    await expect(page.locator('.hero-figure')).toHaveText('−¥1,002');
  });
});

test('holding a card on Wallet lifts it, and dragging it changes the order', async ({ page }) => {
  await signUp(page);
  for (const name of ['Bank', 'Card']) {
    expect((await page.request.post('/api/accounts', { data: { name, kind: 'bank' } })).status()).toBe(201);
  }
  await page.reload();
  const stack = page.getByRole('list', { name: 'Accounts' });
  const names = () => stack.getByRole('listitem').locator('.wallet-card-head > .ellipsis').allTextContents();
  // Back to front: the first account is in front.
  await expect.poll(names).toEqual(['Card', 'Bank', 'Cash']);

  // Hold the back card, then drag it down to the front.
  const back = await stack.getByRole('listitem').filter({ hasText: 'Card' }).boundingBox();
  await page.mouse.move(back.x + 40, back.y + 20);
  await page.mouse.down();
  await page.waitForTimeout(600);
  await expect(stack.locator('.wallet-card.lifted')).toHaveCount(1);
  for (let y = 1; y <= 6; y++) await page.mouse.move(back.x + 40, back.y + 20 + y * 20);
  // Letting go saves the order; the reload below waits for it to be saved.
  const saved = page.waitForResponse((r) => r.url().endsWith('/api/accounts/order') && r.request().method() === 'PUT');
  await page.mouse.up();
  expect((await saved).status()).toBe(204);
  await expect(stack.locator('.wallet-card.lifted')).toHaveCount(0);
  await expect.poll(names).toEqual(['Bank', 'Cash', 'Card']);
  // Dropping didn't open the card, and the order is kept.
  await expect(page.getByText('Total balance')).toBeVisible();
  await page.reload();
  await expect.poll(names).toEqual(['Bank', 'Cash', 'Card']);
  await expect(stack.locator('.wallet-card.front')).toContainText('Card');

  // A tap still opens the card.
  await stack.getByRole('listitem').first().click({ position: { x: 40, y: 20 } }); // Bank's edge, at the back now
  await expect(page.getByRole('heading', { level: 1, name: 'Bank' })).toBeVisible();
});

test('a card on Wallet opens its account, and cash can be counted', async ({ page }) => {
  await signUp(page);
  await page.getByRole('list', { name: 'Accounts' }).getByRole('listitem').filter({ hasText: 'Cash' }).click();
  await expect(page.getByRole('heading', { level: 1, name: 'Cash' })).toBeVisible();
  // What's in the wallet becomes the balance; the difference is recorded.
  await page.getByRole('button', { name: 'Count cash' }).click();
  const dialog = page.getByRole('dialog', { name: 'Count cash' });
  await dialog.getByLabel('Amount (JPY)').fill('5000');
  await dialog.getByRole('button', { name: 'Save' }).click();
  await expect(page.getByText('Counted: ¥5,000')).toBeVisible();
  await expect(page.locator('.wallet-card-big')).toHaveText('¥5,000');
  await expect(page.getByRole('list', { name: 'Records' })).toContainText('¥5,000');
  // Back to Wallet.
  await page.getByRole('link', { name: 'Home' }).first().click();
  await expect(page.locator('.hero-figure')).toHaveText('¥5,000');
});

test('appearance follows the phone, or stays light or dark as chosen', async ({ page }) => {
  await signUp(page);
  await page.getByRole('navigation', { name: 'Main' }).getByRole('link', { name: 'Settings' }).click();
  await page.getByRole('link', { name: /Appearance/ }).click();
  await expect(page.getByRole('radio', { name: /Automatic/ })).toBeChecked();
  await page.getByRole('radio', { name: 'Dark', exact: true }).check();
  await expect(page.locator('html')).toHaveAttribute('data-theme', 'dark');
  // Kept on this device.
  await page.reload();
  await expect(page.locator('html')).toHaveAttribute('data-theme', 'dark');
  await page.getByRole('radio', { name: /Automatic/ }).check();
  await expect(page.locator('html')).not.toHaveAttribute('data-theme', /./);
});

test('moving between pages slides the new page in quickly, and a card grows into its account and back', async ({ page }) => {
  await signUp(page);
  // Each move marks how it moved (router.ts), and is over quickly: a page in a
  // quarter of a second, a card in a third. (Bars and figures settle after that.)
  const moved = async (go, how) => {
    await page.evaluate(() => delete document.documentElement.dataset.nav);
    await go();
    await expect.poll(() => page.evaluate(() => document.documentElement.dataset.nav ?? null)).toBe(how);
    const longest = await page.evaluate(() => Math.max(0, ...document.getAnimations().filter((a) => a.effect.target?.matches('.page, .page-content, .wallet-card') && !(a instanceof CSSTransition)).map((a) => Number(a.effect.getComputedTiming().endTime))));
    expect(longest).toBeLessThanOrEqual(how.startsWith('card') ? 340 : 260);
  };
  const nav = page.getByRole('navigation', { name: 'Main' });
  await moved(() => nav.getByRole('link', { name: 'Activity' }).click(), 'next');
  await moved(() => nav.getByRole('link', { name: 'Home' }).first().click(), 'prev');
  await expect(page.locator('.hero-figure')).toBeVisible();
  await moved(() => page.getByRole('list', { name: 'Accounts' }).getByRole('listitem').first().click(), 'card');
  await expect(page.getByRole('heading', { level: 1, name: 'Cash' })).toBeVisible();
  // And shrinks back into its place on Wallet, whether by the back button or the page's own link.
  await moved(() => page.goBack(), 'card-back');
  await expect(page.locator('.hero-figure')).toBeVisible();
  await page.getByRole('list', { name: 'Accounts' }).getByRole('listitem').first().click();
  await expect(page.getByRole('heading', { level: 1, name: 'Cash' })).toBeVisible();
  await moved(() => page.getByRole('link', { name: 'Home' }).first().click(), 'card-back');
  await expect(page.locator('.hero-figure')).toBeVisible();
  await moved(() => nav.getByRole('link', { name: 'Settings' }).click(), 'next');
  await moved(() => page.goto('/app/#/settings?section=accounts'), 'forward');
});

test('two moves in quick succession end on the page the address names', async ({ page }) => {
  await signUp(page);
  await page.goto('/app/#/records');
  await expect(page.getByRole('heading', { name: 'Activity' })).toBeVisible();
  // Off to Insights and straight back, before the first move has drawn.
  await page.evaluate(() => {
    location.hash = '#/stats';
    setTimeout(() => (location.hash = '#/records'), 0);
  });
  await page.waitForTimeout(800);
  await expect(page).toHaveURL(/#\/records$/);
  await expect(page.getByRole('heading', { name: 'Activity' })).toBeVisible();
  await expect(page.getByRole('heading', { name: 'Insights' })).toHaveCount(0);
});

test.describe('with reduced motion', () => {
  test.use({ reducedMotion: 'reduce' });
  test('pages change without animating', async ({ page }) => {
    await signUp(page);
    await page.getByRole('navigation', { name: 'Main' }).getByRole('link', { name: 'Activity' }).click();
    await expect(page.getByRole('heading', { name: 'Activity' })).toBeVisible();
    expect(await page.evaluate(() => document.documentElement.dataset.nav ?? null)).toBeNull();
  });
});

test('with a mouse, every account chip on the record form is in reach', async ({ page }) => {
  await signUp(page);
  const names = ['Mizuho Everyday Banking', 'Rakuten Online Savings', 'Emergency Savings Account', 'Travel Fund'];
  const created = await Promise.all(names.map((name) => page.request.post('/api/accounts', { data: { name, kind: 'bank' } })));
  for (const res of created) expect(res.status()).toBe(201);
  await page.reload();
  await page.getByRole('button', { name: 'Add record' }).click();
  const pick = page.getByRole('dialog', { name: 'New record' }).getByRole('radiogroup', { name: 'Account' });
  // A mouse can't swipe the row sideways, so the chips wrap onto more lines rather than run off the edge.
  const row = await pick.boundingBox();
  const last = pick.locator('label').filter({ hasText: 'Travel Fund' });
  const chip = await last.boundingBox();
  expect(chip.x + chip.width).toBeLessThanOrEqual(row.x + row.width + 1);
  await last.click();
  await expect(pick.getByRole('radio', { name: 'Travel Fund' })).toBeChecked();
});

test('amounts can be hidden and shown with the toggle', async ({ page }) => {
  await signUp(page);
  const { accounts } = await (await page.request.get('/api/wallet')).json();
  expect((await page.request.post('/api/transactions', {
    data: { kind: 'expense', amount: 1200, account_id: accounts[0].id, occurred_at: new Date().toISOString(), payee: 'Bakery' },
  })).status()).toBe(201);
  await page.reload();
  await expect(page.locator('.hero-figure')).toHaveText(/−¥1,200/);

  await page.getByRole('button', { name: 'Hide amounts' }).first().click();
  await expect(page.locator('.hero-figure')).toHaveText('••••');
  await expect(page.getByRole('list', { name: 'Latest records' })).toContainText('••••');

  await page.reload();
  await expect(page.locator('.hero-figure')).toHaveText('••••');

  await page.getByRole('button', { name: 'Show amounts' }).first().click();
  await expect(page.locator('.hero-figure')).toHaveText(/−¥1,200/);
});

test('Activity month stepper and header icons stay aligned across months', async ({ page }) => {
  await signUp(page);
  const { accounts } = await (await page.request.get('/api/wallet')).json();
  expect((await page.request.post('/api/transactions', {
    data: { kind: 'expense', amount: 800, account_id: accounts[0].id, occurred_at: new Date().toISOString(), payee: 'Coffee' },
  })).status()).toBe(201);

  await page.goto('/app/#/records');
  const nextBtn = page.getByRole('button', { name: 'Next month' });
  const searchBtn = page.getByRole('button', { name: 'Search' });
  await expect(nextBtn).toBeVisible();
  await expect(page.getByRole('button', { name: 'Select' })).toBeVisible();
  await page.locator('main.page').evaluate((el) => Promise.all(el.getAnimations({ subtree: true }).map((a) => a.finished)));

  const x0 = (await nextBtn.boundingBox()).x;
  const sx0 = (await searchBtn.boundingBox()).x;

  // Step back across months of varying name lengths (including empty months where Select hides).
  for (let i = 0; i < 5; i++) {
    await page.getByRole('button', { name: 'Previous month' }).click();
    const x = (await nextBtn.boundingBox()).x;
    const sx = (await searchBtn.boundingBox()).x;
    expect(Math.abs(x - x0)).toBeLessThan(1);
    expect(Math.abs(sx - sx0)).toBeLessThan(1);
  }
});

/**
 * A PayPay Bank 入出金明細 export, in Shift_JIS as the bank sends it: money
 * from the PayPay balance, a charge back to it, a friend paying the user
 * back, and a fee, from nothing to ¥108,355.
 */
const payPayBankStatement = Buffer.from(
  'IpGAjeyT+iiUTikiLCKRgI3sk/oojI4pIiwikYCN7JP6KJP6KSIsIpGAjeyOno2PKI6eKSIsIpGAjeyOno2PKJWqKSIsIpGAjeyOno2PKJViKSIsIo7miPiPh5TUjYYiLCKTRZd2IiwigqiOeJWli+CKeiIsIoKol2GC6IvginoiLCKOY42CIiwig4GDgiINCiIyMDI2IiwiMTEiLCIyIiwiMTkiLCIxMCIsIjUiLCIwMDAwMTAxIiwikFWNniCCb4JggniCb4JggngiLCIiLCIzMDAwIiwiMzAwMCIsIiINCiIyMDI2IiwiMTEiLCIzIiwiOCIsIjQxIiwiMTIiLCIwMDAwMTAxIiwikFWNniBQYXlQYXmOY42CmEGMZyIsIiIsIjE1MDAiLCI0NTAwIiwiIg0KIjIwMjYiLCIxMSIsIjMiLCIxMiIsIjUiLCI0MCIsIjAwMDAyMDEiLCJQYXlQYXkgg2CDg4Fbg1ciLCIxMDAwIiwiIiwiMzUwMCIsIiINCiIyMDI2IiwiMTEiLCI1IiwiNyIsIjEyIiwiMzAiLCIwMDAwMTAxIiwikFWNniCCb4JggniCb4JggngiLCIiLCIyMDAwMCIsIjIzNTAwIiwiIg0KIjIwMjYiLCIxMSIsIjUiLCI3IiwiMTMiLCIyIiwiMDAwMDIwMSIsIpBVjZ4ggm+CYIJ4gm+CYIJ4IiwiIiwiODAwMDAiLCIxMDM1MDAiLCIiDQoiMjAyNiIsIjExIiwiNiIsIjEwIiwiMCIsIjAiLCIwMDAwMTAxIiwikFWNniCDhIN9g18gg16DjYNFIiwiIiwiNTAwMCIsIjEwODUwMCIsIoqEguiKqCINCiIyMDI2IiwiMTEiLCI2IiwiMTEiLCIwIiwiMCIsIjAwMDAyMDEiLCKQVY2ejuiQlJe/IiwiMTQ1IiwiIiwiMTA4MzU1IiwiIg0K',
  'base64',
);

test('a PayPay Bank statement is known by any statement, and its PayPay money is transfers', async ({ page }) => {
  await signUp(page);
  const api = page.request;
  const account = async (name, kind) => (await (await api.post('/api/accounts', { data: { name, kind } })).json()).id;
  const bank = await account('PayPay Bank', 'bank');
  const payPay = await account('PayPay Balance', 'e_money');
  // The ¥20,000 sent from PayPay, recorded from its notification.
  const sent = { kind: 'transfer', amount: 20000, account_id: payPay, to_account_id: bank, occurred_at: '2026-11-05T07:12:00+09:00' };
  expect((await api.post('/api/transactions', { data: sent })).status()).toBe(201);

  // Chosen as any statement, the file goes to PayPay Bank's import.
  await page.goto('/app/#/settings?section=import');
  await page.getByLabel('Choose a file').setInputFiles({ name: 'meisai.csv', mimeType: 'text/csv', buffer: payPayBankStatement });
  await expect(page.getByRole('heading', { name: 'PayPay Bank' })).toBeVisible();
  await expect(page.getByText(/^7 rows/)).toBeVisible();
  await expect(page.getByLabel(/^The PayPay Bank account this statement is for/)).toHaveValue(String(bank));
  await expect(page.getByLabel(/^PayPay balance/)).toHaveValue(String(payPay));
  const rows = page.getByRole('table', { name: 'Statement rows' });
  await expect(rows.getByRole('row').filter({ hasText: 'PayPay チャージ' })).toContainText('Transfer: PayPay Bank → PayPay Balance');
  await expect(rows.getByRole('row').filter({ hasText: '+¥80,000' })).toContainText('Transfer: PayPay Balance → PayPay Bank');
  // Matched where it went: the bank's side of the transfer.
  await expect(rows.getByRole('row').filter({ hasText: '+¥20,000' })).toContainText('Already recorded in PayPay Bank');
  await expect(rows.getByRole('row').filter({ hasText: 'ヤマダ タロウ' })).toContainText('No rule: needs a category');
  for (const [width, height, name] of [[390, 844, 'phone'], [1280, 900, 'desktop']]) {
    await page.setViewportSize({ width, height });
    await page.screenshot({ path: test.info().outputPath(`paypaybank-review-${name}.png`), fullPage: true });
  }

  await page.getByRole('button', { name: 'Import 6 rows' }).click();
  await expect(page.getByText(/^Imported 6 records, skipped 1 already recorded/)).toBeVisible();
  // Everything from the statement is in PayPay Bank now: it agrees with the bank.
  await expect(page.getByText(/^Statement balance on .*: ¥108,355\. The account in the app: ¥108,355\. They match\./)).toBeVisible();
});

test('opening an account card from Wallet does not flash Loading or shift layout', async ({ page }) => {
  await page.setViewportSize({ width: 1280, height: 720 });
  await signUp(page);
  const { accounts } = await (await page.request.get('/api/wallet')).json();
  const cashId = accounts[0].id;
  expect((await page.request.post('/api/accounts', { data: { name: 'Bank', kind: 'bank' } })).status()).toBe(201);
  const now = new Date();
  for (let i = 0; i < 12; i++) {
    const res = await page.request.post('/api/transactions', {
      data: {
        kind: 'expense',
        amount: 500 + i * 100,
        account_id: cashId,
        occurred_at: new Date(now.getFullYear(), now.getMonth(), Math.min(now.getDate(), 28), 12, i).toISOString(),
        payee: `Shop ${i + 1}`,
      },
    });
    expect(res.status()).toBe(201);
  }

  await page.reload();
  await expect(page.getByRole('list', { name: 'Latest records' })).toBeVisible();

  let releaseAccountFetch;
  const accountFetchDone = new Promise((resolve) => {
    releaseAccountFetch = resolve;
  });
  await page.route('**/api/transactions*account_id=*', async (route) => {
    await new Promise((r) => setTimeout(r, 350));
    await route.continue();
    releaseAccountFetch();
  });

  const measure = () =>
    page.evaluate(() => {
      const box = document.querySelector('main.page').getBoundingClientRect();
      return { x: box.x, width: box.width, clientWidth: document.documentElement.clientWidth };
    });

  const home = await measure();

  await page.getByRole('list', { name: 'Accounts' }).getByRole('listitem').filter({ hasText: 'Cash' }).click();
  await expect(page.getByRole('heading', { level: 1, name: 'Cash' })).toBeVisible();
  await expect(page.getByRole('list', { name: 'Records' })).toBeVisible();
  await expect(page.getByText('Loading…')).toHaveCount(0);
  expect(await page.evaluate(() => document.documentElement.scrollHeight > window.innerHeight)).toBe(true);

  const duringLoad = await measure();
  expect(Math.abs(duringLoad.x - home.x)).toBeLessThan(1);
  expect(Math.abs(duringLoad.width - home.width)).toBeLessThan(1);
  expect(duringLoad.clientWidth).toBe(home.clientWidth);

  await accountFetchDone;
  await page.locator('main.page').evaluate((el) => Promise.all(el.getAnimations({ subtree: true }).map((a) => a.finished)));
  const afterLoad = await measure();
  expect(Math.abs(afterLoad.x - home.x)).toBeLessThan(1);
  expect(Math.abs(afterLoad.width - home.width)).toBeLessThan(1);
  expect(afterLoad.clientWidth).toBe(home.clientWidth);
  await page.screenshot({ path: test.info().outputPath('account-card-open.png'), animations: 'disabled' });

  // An empty account (shorter than the viewport) also keeps the same horizontal position and clientWidth.
  await page.unroute('**/api/transactions*account_id=*');
  await page.getByRole('link', { name: 'Home' }).first().click();
  await expect(page.getByRole('list', { name: 'Latest records' })).toBeVisible();
  await page.getByRole('list', { name: 'Accounts' }).getByRole('listitem').filter({ hasText: 'Bank' }).click({ position: { x: 40, y: 20 } });
  await expect(page.getByRole('heading', { level: 1, name: 'Bank' })).toBeVisible();
  const emptyAccount = await measure();
  expect(Math.abs(emptyAccount.x - home.x)).toBeLessThan(1);
  expect(Math.abs(emptyAccount.width - home.width)).toBeLessThan(1);
  expect(emptyAccount.clientWidth).toBe(home.clientWidth);
});
