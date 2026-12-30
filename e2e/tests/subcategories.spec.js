const { test, expect, signUp, addRecord, openForm } = require('./fixtures');

// A new wallet's categories come as main ones with subcategories, and more
// can be made: the add form offers them once their main category is picked,
// and the main category's budget and records take them in.
test('a subcategory is made in Settings, picked under its main category, and counted in it', async ({ page }) => {
  await signUp(page);
  await page.goto('/app/#/settings?section=categories');
  await page.getByRole('button', { name: 'Add category' }).click();
  const dialog = page.getByRole('dialog', { name: 'New category' });
  await dialog.getByLabel('Name').fill('Bakeries');
  await dialog.getByLabel('Under').click();
  await dialog.getByRole('option', { name: 'Food & Drinks' }).click();
  await dialog.getByRole('radio', { name: 'Groceries' }).check();
  await dialog.getByRole('button', { name: 'Save' }).click();
  // Food & Drinks is one row, naming its subcategories small; it opens to show them.
  const foodGroup = page.getByRole('button', { name: /^Food & Drinks/ });
  await expect(foodGroup).toContainText('Bakeries');
  await expect(page.getByRole('button', { name: 'Edit category Food & Drinks › Bakeries' })).toHaveCount(0);
  await foodGroup.click();
  await expect(foodGroup).toHaveAttribute('aria-expanded', 'true');
  await expect(page.getByRole('button', { name: 'Edit category Food & Drinks › Bakeries' })).toBeVisible();

  // It wears Food & Drinks' colour, whatever it was saved with, and its form says so.
  const { categories: before } = await (await page.request.get('/api/wallet')).json();
  const red = before.find((c) => c.name === 'Food & Drinks').color;
  const bakery = before.find((c) => c.name === 'Bakeries');
  expect((await page.request.put(`/api/categories/${bakery.id}`, { data: { name: 'Bakeries', kind: 'expense', icon: bakery.icon, color: '#123456' } })).status()).toBe(200);
  await page.reload();
  await page.getByRole('button', { name: /^Food & Drinks/ }).click();
  const bakeries = page.getByRole('button', { name: 'Edit category Food & Drinks › Bakeries' });
  await expect(bakeries.locator('.cat-icon')).toHaveAttribute('style', new RegExp(red, 'i'));
  await bakeries.click();
  const sub = page.getByRole('dialog', { name: 'Edit category' });
  await expect(sub.getByLabel('Colour')).toHaveCount(0);
  await sub.getByRole('button', { name: 'Close' }).click();

  // Food & Drinks has a subcategory now, so it stays a main category.
  await page.getByRole('button', { name: 'Edit category Food & Drinks', exact: true }).click();
  const food = page.getByRole('dialog', { name: 'Edit category' });
  await expect(food.getByLabel('Under')).toHaveCount(0);
  await food.getByRole('button', { name: 'Close' }).click();

  const { categories } = await (await page.request.get('/api/wallet')).json();
  const foodId = categories.find((c) => c.name === 'Food & Drinks').id;
  const cafes = categories.find((c) => c.name === 'Bakeries');
  expect(cafes.parent_id).toBe(foodId);
  expect((await page.request.post('/api/budgets', { data: { name: 'Eating out', category_id: foodId, amount: 1000 } })).status()).toBe(201);

  // All opens the picker: main categories, each naming its subcategories small.
  await page.goto('/app/#/');
  await page.getByRole('button', { name: 'Add record' }).click();
  const rec = page.getByRole('dialog', { name: 'New record' });
  await rec.getByLabel('Amount (JPY)').fill('600');
  await rec.getByRole('button', { name: 'Shop, note and tags' }).click();
  await page.getByRole('dialog', { name: 'Shop' }).getByRole('combobox', { name: 'Payee' }).fill('Doutor');
  await page.getByRole('dialog', { name: 'Shop' }).getByRole('button', { name: 'Done' }).click();
  await rec.getByRole('button', { name: 'All', exact: true }).click();
  const picker = page.getByRole('dialog', { name: 'Choose a category' });
  const foodRow = picker.getByRole('button', { name: /^Food & Drinks/ });
  await expect(foodRow).toContainText('Groceries, Eating out, Convenience stores, Delivery, Bakeries');
  // A row without subcategories picks; Food & Drinks, with a chevron, opens its own page:
  // it in general first, then its subcategories, every row the same shape.
  await foodRow.click();
  const page1 = picker.getByRole('list', { name: 'Food & Drinks' });
  await expect(page1.getByRole('button')).toHaveText(['Food & Drinks (general)', 'Groceries', 'Eating out', 'Convenience stores', 'Delivery', 'Bakeries']);
  // Back, and Escape, return to the main categories without closing the picker.
  await picker.getByRole('button', { name: 'Back' }).click();
  await expect(foodRow).toBeVisible();
  await foodRow.click();
  await page.keyboard.press('Escape');
  await expect(picker).toBeVisible();
  await expect(foodRow).toBeVisible();
  // Searching lists every match directly, subcategories too.
  await picker.getByRole('searchbox', { name: 'Find a category' }).fill('bake');
  await expect(picker.getByRole('listitem')).toHaveCount(1);
  await picker.getByRole('button', { name: /Bakeries/ }).click();
  // Picking it saves the record.
  await expect(page.getByText('¥600 under Bakeries')).toBeVisible();
  await expect(rec).toBeHidden();
  const list = await (await page.request.get('/api/transactions')).json();
  expect(list.find((t) => t.payee === 'Doutor').category_id).toBe(cafes.id);

  // The Food & Drinks budget counts it.
  await page.goto('/app/#/stats');
  await expect(page.getByRole('list', { name: 'Budgets' })).toContainText('¥400 left');

  // Records filtered by Food & Drinks list it.
  await page.goto(`/app/#/records?category=${foodId}`);
  await expect(page.getByRole('button', { name: /Doutor, −¥600/ })).toBeVisible();
});

// A wallet from before a default was renamed or given a new icon is
// offered the name and icon a new one has.
test('an old wallet gets the names and icons of the new defaults', async ({ page }) => {
  await signUp(page);
  const { categories } = await (await page.request.get('/api/wallet')).json();
  // As an older wallet has them: Eating out still Restaurants, Water a light bulb.
  for (const [name, old] of [['Eating out', { name: 'Restaurants' }], ['Water', { icon: 'bills' }]]) {
    const c = categories.find((x) => x.name === name);
    expect((await page.request.put(`/api/categories/${c.id}`, { data: { name: c.name, kind: c.kind, icon: c.icon, color: c.color, ...old } })).status()).toBe(200);
  }
  await page.goto('/app/#/settings?section=categories');
  await page.getByRole('button', { name: /Match the new default categories/ }).click();
  const offer = page.getByRole('dialog', { name: 'Match the new default categories' });
  await expect(offer.getByRole('checkbox', { name: 'Restaurants renamed Eating out' })).toBeChecked();
  await expect(offer.getByRole('checkbox', { name: 'Water' })).toBeChecked();
  await offer.getByRole('button', { name: 'Apply' }).click();
  await expect(offer).toBeHidden();
  await expect(page.getByRole('button', { name: /Match the new default categories/ })).toHaveCount(0);
  const after = (await (await page.request.get('/api/wallet')).json()).categories;
  expect(after.find((x) => x.name === 'Eating out').icon).toBe('dining');
  expect(after.find((x) => x.name === 'Water').icon).toBe('water');
});

// A wallet from before the defaults had subcategories is offered to group
// them like a new one's.
test('an old wallet groups its categories like a new one', async ({ page }) => {
  await signUp(page);
  // As an older wallet might have them: Groceries a main category, Electronics
  // under Entertainment, and (made up) Other under Food & Drinks.
  const { categories } = await (await page.request.get('/api/wallet')).json();
  const id = (name) => categories.find((x) => x.name === name).id;
  for (const [name, parent] of [['Groceries', null], ['Electronics', id('Entertainment')], ['Other', id('Food & Drinks')]]) {
    const c = categories.find((x) => x.name === name);
    expect((await page.request.put(`/api/categories/${c.id}`, { data: { name: c.name, kind: c.kind, icon: c.icon, color: c.color, parent_id: parent } })).status()).toBe(200);
  }
  await page.goto('/app/#/settings?section=categories');
  await page.getByRole('button', { name: /Match the new default categories/ }).click();
  const offer = page.getByRole('dialog', { name: 'Match the new default categories' });
  await expect(offer.getByRole('checkbox', { name: 'Groceries under Food & Drinks' })).toBeChecked();
  await expect(offer.getByRole('checkbox', { name: 'Electronics under Shopping' })).toBeChecked();
  await expect(offer.getByRole('checkbox', { name: 'Other as a main category' })).toBeChecked();
  // Each with its icon.
  await expect(offer.locator('label.check .cat-icon')).toHaveCount(await offer.locator('label.check').count());
  await offer.getByRole('button', { name: 'Apply' }).click();
  await expect(offer).toBeHidden();
  await expect(page.getByRole('button', { name: /Match the new default categories/ })).toHaveCount(0);
  await page.getByRole('button', { name: /^Food & Drinks/ }).click();
  await expect(page.getByRole('button', { name: 'Edit category Food & Drinks › Groceries' })).toBeVisible();
  // One opens at a time.
  await page.getByRole('button', { name: /^Shopping/ }).click();
  await expect(page.getByRole('button', { name: 'Edit category Shopping › Electronics' })).toBeVisible();
  await expect(page.getByRole('button', { name: 'Edit category Food & Drinks › Groceries' })).toHaveCount(0);
  await expect(page.getByRole('button', { name: 'Edit category Other', exact: true })).toBeVisible();
});

// Non-default categories are offered for removal (unticked by default),
// showing record counts when used; ticking and applying removes them.
test('an old wallet can remove non-default categories', async ({ page }) => {
  await signUp(page);
  const { accounts } = await (await page.request.get('/api/wallet')).json();
  const subsRes = await page.request.post('/api/categories', {
    data: { name: 'Subscriptions', kind: 'expense', icon: 'bills', color: '#6d6fc4' },
  });
  expect(subsRes.status()).toBe(201);
  const subs = await subsRes.json();
  const coffeeRes = await page.request.post('/api/categories', {
    data: { name: 'Coffee shops', kind: 'expense', icon: 'food', color: '#2aa198' },
  });
  expect(coffeeRes.status()).toBe(201);
  for (let i = 0; i < 2; i++) {
    expect((await page.request.post('/api/transactions', {
      data: { kind: 'expense', amount: 500, account_id: accounts[0].id, category_id: subs.id, occurred_at: '2026-04-01T12:00:00Z' },
    })).status()).toBe(201);
  }
  await page.goto('/app/#/settings?section=categories');
  await page.getByRole('button', { name: /Match the new default categories/ }).click();
  const offer = page.getByRole('dialog', { name: 'Match the new default categories' });
  const subsBox = offer.getByRole('checkbox', { name: /Subscriptions.*2 records/ });
  const coffeeBox = offer.getByRole('checkbox', { name: 'Coffee shops' });
  await expect(subsBox).not.toBeChecked();
  await expect(coffeeBox).not.toBeChecked();
  await expect(offer.getByRole('button', { name: 'Apply' })).toBeDisabled();
  await subsBox.check();
  await offer.getByRole('button', { name: 'Apply' }).click();
  await expect(offer).toBeHidden();
  const after = (await (await page.request.get('/api/wallet')).json()).categories;
  expect(after.find((x) => x.name === 'Subscriptions')).toBeUndefined();
  expect(after.find((x) => x.name === 'Coffee shops')).toBeDefined();
});

// No category tiles: the Category row opens the picker directly, can clear back to None,
// and the form details appear in priority order: Category, Account, Date, Note, Payee, Tags.
test('a record’s form names its category, and can take it off', async ({ page }) => {
  await signUp(page);
  await addRecord(page, { amount: 900, payee: 'Loft', category: 'Shopping' });
  const form = await openForm(page, /Loft/);
  const labels = await form.locator('.details > .detail > :first-child').allInnerTexts();
  expect(labels).toEqual(['Category', 'Account', 'Date', 'Note', 'Payee', 'Tags']);
  const category = form.getByRole('group', { name: 'Category' }).getByRole('button');
  await expect(category).toHaveText('Shopping');
  await category.click();
  await page.getByRole('dialog', { name: 'Choose a category' }).getByRole('button', { name: 'None', exact: true }).click();
  await expect(category).toHaveText('Choose a category');
});

// The same CategoryPicker is used across Records filter, Recurring payments, and Settings › Shops and cards.
test('the category picker works consistently across filters, recurring payments, and shop rules', async ({ page }) => {
  await signUp(page);
  const api = page.request;
  const { accounts, categories } = await (await api.get('/api/wallet')).json();
  const cash = accounts[0].id;
  const groceries = categories.find((c) => c.name === 'Groceries');
  const eatingOut = categories.find((c) => c.name === 'Eating out');
  const now = new Date().toISOString();
  for (const [payee, category_id] of [['Supermarket', groceries.id], ['Diner', eatingOut.id], ['Mystery', null]]) {
    expect((await api.post('/api/transactions', { data: { kind: 'expense', amount: 500, account_id: cash, category_id, occurred_at: now, payee } })).status()).toBe(201);
  }

  // 1. Records filter: All categories, No category, All of Food & Drinks, and a subcategory.
  await page.goto('/app/#/records');
  await expect(page.getByRole('button', { name: /Supermarket/ })).toBeVisible();
  await page.getByRole('button', { name: 'Search', exact: true }).click();
  await page.getByRole('button', { name: 'Category' }).click();
  let picker = page.getByRole('dialog', { name: 'Category' });
  await picker.getByRole('button', { name: 'No category' }).click();
  await expect(page.getByRole('button', { name: /Mystery/ })).toBeVisible();
  await expect(page.getByRole('button', { name: /Supermarket/ })).toHaveCount(0);

  await page.getByRole('button', { name: 'Category' }).click();
  picker = page.getByRole('dialog', { name: 'Category' });
  await picker.getByRole('button', { name: /^Food & Drinks/ }).click();
  // Subpage header shows the main category's name beside Back.
  await expect(picker.locator('.picker-subhead-title')).toHaveText('Food & Drinks');
  await picker.getByRole('button', { name: 'All of Food & Drinks' }).click();
  await expect(page.getByRole('button', { name: /Supermarket/ })).toBeVisible();
  await expect(page.getByRole('button', { name: /Diner/ })).toBeVisible();
  await expect(page.getByRole('button', { name: /Mystery/ })).toHaveCount(0);

  await page.getByRole('button', { name: 'Category' }).click();
  picker = page.getByRole('dialog', { name: 'Category' });
  await picker.getByRole('button', { name: /^Food & Drinks/ }).click();
  await picker.getByRole('button', { name: 'Groceries' }).click();
  await expect(page.getByRole('button', { name: /Supermarket/ })).toBeVisible();
  await expect(page.getByRole('button', { name: /Diner/ })).toHaveCount(0);

  await page.getByRole('button', { name: 'Category' }).click();
  picker = page.getByRole('dialog', { name: 'Category' });
  await picker.getByRole('button', { name: 'All categories' }).click();
  await expect(page.getByRole('button', { name: /Mystery/ })).toBeVisible();

  // 2. Recurring payment form: No category extra and Food & Drinks (general).
  await page.goto('/app/#/recurring');
  await page.getByRole('button', { name: 'Add', exact: true }).click();
  const recDialog = page.getByRole('dialog', { name: 'New recurring payment' });
  await recDialog.getByLabel('Category').click();
  picker = page.getByRole('dialog', { name: 'Category' });
  await picker.getByRole('button', { name: /^Food & Drinks/ }).click();
  await picker.getByRole('button', { name: 'Food & Drinks (general)' }).click();
  await expect(recDialog.getByLabel('Category')).toHaveText('Food & Drinks');
  await recDialog.getByLabel('Category').click();
  picker = page.getByRole('dialog', { name: 'Category' });
  await picker.getByRole('button', { name: 'No category' }).click();
  await expect(recDialog.getByLabel('Category')).toHaveText('No category');
  await recDialog.getByRole('button', { name: 'Close' }).click();

  // 3. Settings › Shops and cards: add a shop and change its category with CategoryPicker.
  await page.goto('/app/#/settings?section=rules');
  await page.getByLabel('Shop name').fill('Komeda');
  await page.getByLabel('Category for the new shop').click();
  picker = page.getByRole('dialog', { name: 'Category for the new shop' });
  await picker.getByRole('button', { name: /^Food & Drinks/ }).click();
  await picker.getByRole('button', { name: 'Eating out' }).click();
  await expect(page.getByLabel('Category for the new shop')).toHaveText('Food & Drinks › Eating out');
  await page.getByRole('button', { name: 'Add', exact: true }).click();
  await expect(page.getByLabel('Category for Komeda')).toHaveText('Food & Drinks › Eating out');

  await page.getByLabel('Category for Komeda').click();
  picker = page.getByRole('dialog', { name: 'Category for Komeda' });
  await picker.getByRole('button', { name: /^Food & Drinks/ }).click();
  await picker.getByRole('button', { name: 'Groceries' }).click();
  await expect(page.getByLabel('Category for Komeda')).toHaveText('Food & Drinks › Groceries');
});
