// Screenshots of the main screens at phone and desktop width. They land in
// e2e/test-results/ (and in CI's artifacts), so you can look at a change
// without running anything. Add your own screens here.
const { test, expect, signUp, pickCategory, payPayCard, sendNotifications } = require('./fixtures');

/** Fills a fresh account with a believable month, through the API. */
async function seed(page) {
  const api = page.request;
  const overview = await (await api.get('/api/wallet')).json();
  const cat = (name) => overview.categories.find((c) => c.name === name).id;
  const cash = overview.accounts[0].id;
  const card = await (await api.post('/api/accounts', { data: { name: 'PayPay Card', kind: 'credit_card', color: '#d9534f' } })).json();
  const bank = await (await api.post('/api/accounts', { data: { name: 'MUFG', kind: 'bank', initial_balance: 182000, color: '#3b82c4' } })).json();
  const now = new Date();
  const day = (d, h = 12) => new Date(now.getFullYear(), now.getMonth(), Math.min(d, now.getDate()), h).toISOString();
  const records = [
    { kind: 'income', amount: 280000, account_id: bank.id, category_id: cat('Salary'), occurred_at: day(1, 9), payee: 'Employer' },
    { kind: 'expense', amount: 68000, account_id: bank.id, category_id: cat('Housing'), occurred_at: day(1, 10), payee: 'Rent' },
    { kind: 'expense', amount: 4373, account_id: card.id, category_id: cat('Groceries'), occurred_at: day(3, 17), payee: 'アピタ知立店' },
    { kind: 'expense', amount: 1820, account_id: card.id, category_id: cat('Food & Drinks'), occurred_at: day(6, 19), payee: '大戸屋 知立店', note: 'Tap to pay', tags: ['Date night'] },
    { kind: 'expense', amount: 429, account_id: card.id, category_id: cat('Food & Drinks'), occurred_at: day(7, 7), payee: 'セブン－イレブン' },
    { kind: 'expense', amount: 1430, account_id: cash, category_id: cat('Food & Drinks'), occurred_at: day(8, 20), payee: 'コメダ珈琲店', tags: ['Work', 'Date night'] },
    { kind: 'expense', amount: 6800, account_id: card.id, category_id: cat('Bills & Utilities'), occurred_at: day(9, 9), payee: 'Chubu Electric' },
    { kind: 'expense', amount: 1025, account_id: card.id, category_id: cat('Health'), occurred_at: day(10, 20), payee: 'スギ薬局 大曽根店' },
    { kind: 'transfer', amount: 20000, account_id: bank.id, to_account_id: cash, occurred_at: day(2, 11) },
    // Typed in by hand an hour before its notification: a possible duplicate, set aside.
    { kind: 'expense', amount: 4994, account_id: cash, category_id: cat('Shopping'), occurred_at: new Date(Date.now() - 3600_000).toISOString(), payee: 'IKEA' },
  ];
  for (const r of records) expect((await api.post('/api/transactions', { data: r })).status()).toBe(201);
  // The card's bill, paid from the bank in a few days: Wallet's line and Upcoming show it.
  const billDay = new Date(Date.now() + 5 * 864e5);
  const due = `${billDay.getFullYear()}-${String(billDay.getMonth() + 1).padStart(2, '0')}-${String(billDay.getDate()).padStart(2, '0')}`;
  const bill = { amount: 21877, due_date: due, account_id: bank.id, to_account_id: card.id };
  expect((await api.post('/api/upcoming', { data: bill })).status()).toBe(201);
  // Earlier months, for what's usual on Insights.
  const earlier = [1, 2, 3].flatMap((ago) => {
    const at = (d, h) => new Date(now.getFullYear(), now.getMonth() - ago, Math.min(d, now.getDate()), h).toISOString();
    return [
      { kind: 'income', amount: 280000, account_id: bank.id, category_id: cat('Salary'), occurred_at: at(1, 9), payee: 'Employer' },
      { kind: 'expense', amount: 68000, account_id: bank.id, category_id: cat('Housing'), occurred_at: at(1, 10), payee: 'Rent' },
      { kind: 'expense', amount: 3000 + ago * 900, account_id: card.id, category_id: cat('Groceries'), occurred_at: at(3, 17), payee: 'アピタ知立店' },
      { kind: 'expense', amount: 1200 * ago, account_id: card.id, category_id: cat('Food & Drinks'), occurred_at: at(6, 19), payee: '大戸屋 知立店' },
      { kind: 'expense', amount: 6800, account_id: card.id, category_id: cat('Bills & Utilities'), occurred_at: at(9, 9), payee: 'Chubu Electric' },
    ];
  });
  for (const res of await Promise.all(earlier.map((r) => api.post('/api/transactions', { data: r })))) expect(res.status()).toBe(201);
  await api.post('/api/budgets', { data: { name: 'Eating out', category_id: cat('Food & Drinks'), amount: 5000 } });
  await api.post('/api/budgets', { data: { name: 'Everything', category_id: null, amount: 120000 } });
  // Payments from PayPay's notifications: one confirmed earlier, which taught
  // its shop and card; two at shops with a rule, waiting for review; and one
  // that may duplicate a record typed in by hand, set aside automatically.
  const paid = async (merchant, yen, ago = 0) =>
    (await sendNotifications(api, payPayCard({ merchant, yen, when: new Date(Date.now() - ago) })))[0];
  const amazon = await paid('Amazon.co.jp', 2980, 86400_000);
  const r = (await (await api.get('/api/transactions?status=review')).json()).find((t) => t.id === amazon.transaction_id);
  const confirmed = await api.put(`/api/transactions/${r.id}`, {
    data: { kind: r.kind, amount: r.amount, account_id: card.id, to_account_id: null, category_id: cat('Shopping'), occurred_at: r.occurred_at, payee: r.payee, note: r.note, status: 'confirmed' },
  });
  expect(confirmed.status(), await confirmed.text()).toBe(200);
  for (const [payee, category] of [['セブン－イレブン', 'Food & Drinks'], ['スギ薬局', 'Health']]) {
    expect((await api.put('/api/rules/payees', { data: { payee, category_id: cat(category) } })).status()).toBe(200);
  }
  await paid('セブン－イレブン', 612, 7200_000);
  await paid('スギ薬局 大曽根店', 1280, 5400_000);
  await paid('IKEAオンライン', 4994);
  // A Google Wallet notification that isn't a payment.
  await sendNotifications(api, { package: 'com.google.android.apps.walletnfcrel', when: Date.now() - 3600_000, title: 'Google Wallet', text: 'Visa •••• 1234 is ready to use' });
}

for (const [name, viewport] of [
  ['phone', { width: 390, height: 844 }],
  ['desktop', { width: 1280, height: 800 }],
]) {
  test(`screens at ${name} width`, async ({ page }) => {
    test.slow(); // every main screen, twice over
    await page.setViewportSize(viewport);
    const shot = async (label) => {
      // Nothing may overflow sideways.
      const overflow = await page.evaluate(() => document.documentElement.scrollWidth - window.innerWidth);
      expect(overflow, `${label} overflows sideways`).toBeLessThanOrEqual(0);
      // Animations off, so a dialog isn't caught halfway through opening.
      await page.screenshot({ path: test.info().outputPath(`${name}-${label}.png`), fullPage: true, animations: 'disabled' });
    };

    await page.goto('/');
    await expect(page.getByRole('list', { name: 'Where records come from' })).toBeVisible();
    // Sections fade in as they're scrolled to: scroll through, so the
    // picture of the whole page has them all.
    for (let y = 0; y < (await page.evaluate(() => document.body.scrollHeight)); y += 400) {
      await page.evaluate((y) => window.scrollTo(0, y), y);
      await page.waitForTimeout(60);
    }
    await page.waitForTimeout(1500);
    await page.evaluate(() => window.scrollTo(0, 0));
    await shot('0-landing');

    // Starting up, while the server takes its time.
    let answer = () => {};
    const held = new Promise((r) => (answer = r));
    await page.route('**/api/me', async (route) => {
      await held;
      await route.continue();
    });
    await page.goto('/app/');
    await expect(page.getByRole('status')).toContainText('Loading…');
    await shot('1-loading');
    answer();

    await expect(page.getByRole('heading', { name: 'Sign in' })).toBeVisible();
    await expect(page.getByRole('link', { name: 'Continue with Google' })).toBeVisible();
    await shot('1-sign-in');

    // The first screens, before there's an account.
    await page.goto('/app/#/start');
    await expect(page.getByRole('heading', { name: 'What are you saving for?' })).toBeVisible();
    await shot('2-start-1-what');
    await page.getByRole('button', { name: 'Car' }).click();
    await page.getByRole('button', { name: 'Currency: USD' }).click();
    await page.getByRole('searchbox', { name: 'Find a currency' }).fill('peso');
    await expect(page.getByRole('radio', { name: /PHP/ })).toBeVisible();
    await shot('2-start-currency');
    await page.getByRole('searchbox', { name: 'Find a currency' }).fill('yen');
    await page.getByRole('radio', { name: /JPY/ }).click();
    await page.getByLabel('How much is it?').fill('1200000');
    await shot('2-start-2-amount');
    await page.getByRole('button', { name: 'Next' }).click();
    await page.getByRole('button', { name: /^Bank/ }).click();
    await page.getByRole('dialog').getByRole('textbox').fill('917170');
    await shot('2-start-3-bank');
    await page.getByRole('dialog').getByRole('button', { name: 'Done' }).click();
    await expect(page.locator('.big-figure')).toHaveText('¥917,170');
    await expect(page.locator('.big-figure .digit')).toHaveCount(0); // done rolling
    await shot('2-start-3-have');
    await page.getByRole('button', { name: 'Next' }).click();
    await expect(page.getByRole('button', { name: 'Save this plan' })).toBeVisible();
    await page.waitForTimeout(900); // the road draws itself
    await shot('2-start-4-plan');
    await page.getByRole('button', { name: 'Save this plan' }).click();
    await expect(page.getByLabel('Email')).toBeVisible();
    await shot('2-start-5-sign-up');

    await page.evaluate(() => localStorage.clear()); // not that plan: a wallet of its own
    await signUp(page);
    await shot('2-home-empty');
    await page.goto('/app/#/settings?section=accounts');
    await page.getByRole('button', { name: 'Add account' }).click();
    await page.getByRole('dialog', { name: 'New account' }).getByRole('radio', { name: 'Credit card' }).check();
    await page.getByRole('dialog', { name: 'New account' }).getByRole('button', { name: 'PayPay Card' }).click();
    await shot('2-new-account');
    await page.keyboard.press('Escape');
    await page.goto('/app/#/home');

    await seed(page);
    await page.reload();
    await expect(page.getByRole('navigation', { name: 'Main' }).getByLabel('2 to review')).toBeVisible();
    await expect(page.getByRole('list', { name: 'Accounts' })).toBeVisible();
    if (name === 'desktop') {
      // Search stays clear of New record.
      const search = await page.getByRole('link', { name: 'Search records' }).boundingBox();
      const add = await page.getByRole('button', { name: 'Add record' }).boundingBox();
      expect(search.x + search.width).toBeLessThanOrEqual(add.x);
    }
    await shot('2-overview');

    await page.goto('/app/#/stats');
    await expect(page.getByRole('list', { name: 'Spending by category' })).toBeVisible();
    await expect(page.getByRole('list', { name: 'Budgets' })).toBeVisible();
    await shot('2-stats');
    await page.getByText('Year', { exact: true }).click();
    await expect(page.getByRole('button', { name: 'Previous year' })).toBeVisible();
    await shot('2-stats-year');

    await page.goto('/app/#/review');
    const check = page.getByRole('dialog', { name: 'Payments to check' });
    await expect(check).toContainText('2 left');
    await expect(check.getByRole('button', { name: 'Confirm all 2' })).toBeVisible();
    await shot('3-check');
    // A category other than the shop's own asks whether to keep it.
    await check.getByRole('button', { name: /^Category for / }).click();
    await pickCategory(page, 'Entertainment');
    await expect(page.getByRole('dialog', { name: 'Entertainment from now on?' })).toBeVisible();
    await shot('3-check-from-now-on');
    await page.keyboard.press('Escape');
    await expect(page.getByRole('dialog', { name: 'Entertainment from now on?' })).toBeHidden();
    await page.keyboard.press('Escape');
    await expect(check).toBeHidden();

    await page.goto('/app/#/duplicates');
    await expect(page.getByRole('listitem', { name: 'IKEAオンライン' }).getByRole('button', { name: 'Not a duplicate' })).toBeVisible();
    await shot('3-duplicates');

    await page.goto('/app/#/records');
    await expect(page.getByRole('button', { name: /Rent/ })).toBeVisible();
    await expect(page.getByText('1 possible duplicate')).toBeVisible();
    // The icon, not the edge of the button round it, ends where the page does.
    const recordsGap = await page.locator('.page-head').getByRole('button', { name: 'Search' }).evaluate((el) => {
      const head = el.closest('.page-head');
      return Math.abs(head.getBoundingClientRect().right - parseFloat(getComputedStyle(head).paddingRight) - el.querySelector('svg').getBoundingClientRect().right);
    });
    expect(recordsGap).toBeLessThanOrEqual(1);
    await shot('4-records');
    await page.getByRole('button', { name: 'Select' }).click();
    await page.getByRole('checkbox', { name: /Rent/ }).check();
    await page.getByRole('checkbox', { name: /Chubu Electric/ }).check();
    await shot('4-records-select');
    await page.getByRole('button', { name: 'Done' }).click();
    // Editing a record shows what changes before saving, then offers an undo.
    await page.getByRole('button', { name: /^Chubu Electric/ }).click();
    await expect(page.getByRole('region', { name: /^Here in / })).toBeVisible();
    await page.waitForTimeout(900); // the months rise
    await shot('4-payment');
    await page.getByRole('button', { name: /^Category:/ }).click();
    await expect(page.getByRole('dialog', { name: 'Change to' })).toBeVisible();
    await shot('4-payment-change');
    await page.keyboard.press('Escape');
    await expect(page.getByRole('dialog', { name: 'Change to' })).toBeHidden();
    await page.keyboard.press('Escape');
    await expect(page.getByRole('dialog')).toHaveCount(0);
    await page.getByRole('button', { name: /コメダ珈琲店/ }).click();
    await page.getByRole('button', { name: 'Edit record' }).click();
    const edit = page.getByRole('dialog', { name: 'Edit record' });
    await edit.getByLabel('Amount (JPY)').fill('1680');
    await edit.getByLabel('Note').fill('With Aya');
    await edit.getByRole('button', { name: 'Save' }).click();
    await expect(page.getByRole('list', { name: 'Changes' })).toBeVisible();
    await shot('4-records-edit-confirm');
    await page.getByRole('button', { name: 'Save changes' }).click();
    await expect(page.getByRole('button', { name: 'Undo' })).toBeVisible();
    await shot('4-records-edit-undo');
    await page.getByRole('button', { name: 'Undo' }).click();
    await expect(page.getByRole('button', { name: /コメダ珈琲店, −¥1,430/ })).toBeVisible();

    await page.getByRole('button', { name: 'Search', exact: true }).click();
    await page.getByRole('list', { name: 'Filter by tag' }).getByRole('button', { name: /Date night/ }).click();
    await expect(page.getByText('#Date night in every month')).toBeVisible();
    await shot('4-records-tag');

    await page.getByRole('button', { name: 'Add record' }).click();
    const add = page.getByRole('dialog', { name: 'New record' });
    await expect(add).toBeVisible();
    await shot('5-new-record');
    await add.getByLabel('Amount (JPY)').fill('850');
    await shot('5-new-record-typed');
    await add.getByRole('button', { name: 'Shop, note and tags' }).click();
    const more = page.getByRole('dialog', { name: 'Shop' });
    await more.getByRole('combobox', { name: 'Tags' }).fill('Date night,');
    await more.getByRole('combobox', { name: 'Tags' }).fill('Birthday');
    await more.getByRole('combobox', { name: 'Tags' }).press('Enter');
    await shot('5-new-record-more');
    await more.getByRole('button', { name: 'Done' }).click();
    // All: every category, main ones and their subcategories. Travel opens its own page.
    await add.getByRole('button', { name: 'All', exact: true }).click();
    const picker = page.getByRole('dialog', { name: 'Choose a category' });
    await picker.getByRole('button', { name: /^Travel/ }).click();
    await expect(picker.getByRole('list', { name: 'Travel' }).getByRole('button', { name: 'Trip transport' })).toBeVisible();
    await shot('5-new-record-all-categories');
    await picker.getByRole('button', { name: 'Close' }).click();
    await add.getByText('Moved', { exact: true }).click();
    await shot('5-new-record-moved');
    await page.keyboard.press('Escape');
    await expect(add).toBeHidden();

    await page.goto('/app/#/budgets');
    await expect(page.getByRole('list', { name: 'Budgets' })).toBeVisible();
    await shot('6-budgets');

    // Rent and the electricity bill come back each month: suggested, then added.
    await page.goto('/app/#/recurring?kind=bill');
    await expect(page.getByRole('list', { name: 'Suggestions' })).toBeVisible();
    await shot('6-recurring-suggested');
    await page.getByRole('button', { name: 'Add all' }).click();
    await expect(page.getByRole('list', { name: 'Suggestions' })).toBeHidden();
    await shot('6-recurring');
    await page.goto('/app/#/upcoming');
    await expect(page.getByRole('list', { name: 'Coming up' })).toContainText('Rent');
    await shot('6-upcoming');

    // Goals: one that follows the net worth, one set aside, and when they'll be there.
    await page.goto('/app/#/goals');
    await expect(page.getByRole('button', { name: 'New goal' })).toBeVisible();
    await shot('6-goals-none');
    expect((await page.request.put('/api/plan', { data: { monthly: 80000, growth: 300, birth_year: 2000 } })).status()).toBe(204);
    const trip = await page.request.post('/api/goals', { data: { name: 'Okinawa', icon: 'travel', amount: 200000, follows: 'set_aside', monthly: 20000, spends: true } });
    expect(trip.status(), await trip.text()).toBe(201);
    const { id: tripId } = await trip.json();
    expect((await page.request.post(`/api/goals/${tripId}/deposits`, { data: { amount: 90000 } })).status()).toBe(201);
    for (const [goal, icon, amount] of [['A home', 'home', 8000000], ['Retire', 'palette', 60000000]]) {
      expect((await page.request.post('/api/goals', { data: { name: goal, icon, amount, follows: 'worth' } })).status()).toBe(201);
    }
    await page.goto('/app/#/');
    await page.goto('/app/#/goals');
    await expect(page.getByRole('list', { name: 'Goals' })).toContainText('Okinawa');
    await page.waitForTimeout(900); // the lines draw themselves in
    await shot('6-goals');
    await page.goto(`/app/#/goal?id=${tripId}`);
    await expect(page.getByText('¥110,000 to go')).toBeVisible();
    await page.waitForTimeout(900);
    await shot('6-goal');
    await page.goto('/app/#/goals');
    await page.getByRole('button', { name: 'New goal' }).click();
    await expect(page.getByRole('dialog', { name: 'New goal' })).toBeVisible();
    await shot('6-new-goal');
    await page.emulateMedia({ colorScheme: 'dark' });
    await shot('6-new-goal-dark');
    await page.keyboard.press('Escape');
    await page.getByRole('button', { name: /^Saving / }).click();
    await expect(page.getByRole('dialog', { name: 'Saving each month' })).toBeVisible();
    await shot('6-plan-dark');
    await page.emulateMedia({ colorScheme: 'light' });
    await shot('6-plan');
    await page.keyboard.press('Escape');

    await page.goto('/app/#/settings');
    await expect(page.getByRole('navigation', { name: 'Settings sections' })).toBeVisible();
    await shot('7-settings');

    await page.goto('/app/#/settings?section=rules');
    await expect(page.getByRole('list', { name: 'Shops' }).getByRole('listitem', { name: 'Amazon.co.jp' })).toBeVisible();
    await shot('8-settings-rules');

    await page.goto('/app/#/settings?section=accounts');
    await page.getByRole('button', { name: 'Edit account PayPay Card' }).click();
    await expect(page.getByRole('dialog', { name: 'Edit account' })).toBeVisible();
    await shot('9-edit-account');
    await page.getByRole('dialog', { name: 'Edit account' }).getByRole('button', { name: 'Delete' }).click();
    await expect(page.getByRole('dialog', { name: 'Delete “PayPay Card”?' })).toBeVisible();
    await shot('9-delete-account');
    await page.keyboard.press('Escape');
    await expect(page.getByRole('dialog', { name: 'Delete “PayPay Card”?' })).toBeHidden();
    await page.keyboard.press('Escape');

    await page.goto('/app/#/settings?section=import');
    const p = (n) => String(n).padStart(2, '0');
    const now = new Date();
    const csv = [
      '取引日,出金金額（円）,入金金額（円）,海外出金金額,通貨,変換レート（円）,利用国,取引内容,取引先,取引方法,支払い区分,利用者,取引番号',
      `${now.getFullYear()}/${p(now.getMonth() + 1)}/01 12:00,"1,200",-,-,-,-,-,支払い,ローソン,PayPay残高,-,本人,s-001`,
      `${now.getFullYear()}/${p(now.getMonth() + 1)}/01 12:05,"1,280",-,-,-,-,-,支払い,お店,PayPayカード,一回払い,本人,s-002`,
      `${now.getFullYear()}/${p(now.getMonth() + 1)}/01 09:00,-,"5,000",-,-,-,-,チャージ,MUFG,三菱UFJ銀行,-,本人,s-003`,
    ].join('\n');
    await page.getByRole('button', { name: /^PayPay(?! Bank)/ }).click();
    await page.getByLabel('PayPay CSV file').setInputFiles({ name: 'paypay.csv', mimeType: 'text/csv', buffer: Buffer.from(csv) });
    await expect(page.getByRole('button', { name: 'Import 3 payments' })).toBeVisible();
    await shot('10-import-paypay');
    await page.getByRole('button', { name: 'Cancel' }).click();
    await page.getByRole('button', { name: 'All services' }).click();

    const mufg = [
      '日付,摘要,摘要内容,支払い金額,預かり金額,差引残高,メモ,未資金化区分,入払区分',
      `"${now.getFullYear()}/${now.getMonth() + 1}/1","カ－ド","","10,000","","52,007","","",""`,
      `"${now.getFullYear()}/${now.getMonth() + 1}/1","手数料","ＡＴＭ","110","","51,897","","",""`,
      `"${now.getFullYear()}/${now.getMonth() + 1}/2","口座振替４","ＰＡＹＰＡＹカード","30,000","","21,897","","",""`,
      `"${now.getFullYear()}/${now.getMonth() + 1}/3","振込２","ヤマダ　タロウ","2,500","","19,397","","",""`,
    ].join('\n');
    await page.getByRole('button', { name: /^MUFG/ }).click();
    await page.getByLabel('MUFG CSV file').setInputFiles({ name: 'meisai.csv', mimeType: 'text/csv', buffer: Buffer.from(mufg) });
    await expect(page.getByRole('button', { name: 'Import 4 rows' })).toBeVisible();
    await page.getByRole('table', { name: 'Statement rows' }).scrollIntoViewIfNeeded();
    await shot('10-import-mufg');
    await page.getByRole('button', { name: 'Cancel' }).click();
    await page.getByRole('button', { name: 'All services' }).click();

    const vpassDay = (d) => `${now.getFullYear()}/${p(now.getMonth() + 1)}/${p(d)}`;
    const vpass = [
      'ヤマダ　タロウ　様,5334-91**-****-****,Ａｍａｚｏｎマスター',
      `${vpassDay(1)},ＡＭＡＺＯＮ．ＣＯ．ＪＰ,1798,１,１,1798,`,
      `${vpassDay(2)},ＧＯＯＧＬＥ　ＹＯＵＴＵＢＥＰＲＥＭＩＵ,1280,１,１,1280,`,
      `${vpassDay(3)},ローソン,550,１,１,550,`,
      ',,,,,3628,',
    ].join('\r\n');
    await page.getByRole('button', { name: /^Vpass/ }).click();
    await page.getByLabel('Vpass CSV file').setInputFiles({ name: 'vpass.csv', mimeType: 'text/csv', buffer: Buffer.from(vpass) });
    await expect(page.getByRole('button', { name: 'Import 3 payments' })).toBeVisible();
    await shot('10-import-vpass');
    await page.getByRole('button', { name: 'Cancel' }).click();
    await page.getByRole('button', { name: 'All services' }).click();

    const bbDay = `${now.getFullYear()}-${p(now.getMonth() + 1)}-02 08:00:00`;
    const bb = [
      'account;category;currency;amount;ref_currency_amount;type;payment_type;note;date;transfer;payee;labels',
      ...[
        ['Restaurant, fast-food', 1200], ['Bar, cafe', 480], ['Groceries', 2480], ['Phone, cell phone', 5200], ['Public transport', 980],
        ['Coffee beans', 1500], ['Fuel', 4200], ['Charges, Fees', 220],
      ].map(([cat, n]) => `Wallet;${cat};JPY;${n};${n};Expense;Cash;;${bbDay};false;;`),
      `Bank;Wage, invoices;JPY;300000;300000;Income;Transfer;;${bbDay};false;;`,
    ].join('\n');
    await page.getByRole('button', { name: /^BudgetBakers/ }).click();
    await page.getByLabel('CSV file', { exact: true }).setInputFiles({ name: 'records.csv', mimeType: 'text/csv', buffer: Buffer.from(bb) });
    await expect(page.getByRole('button', { name: 'Import 9 records' })).toBeVisible();
    await page.getByLabel('Choose Bar, cafe').check();
    await page.getByLabel('Choose Coffee beans').check();
    await page.getByLabel('Category for Bar, cafe').scrollIntoViewIfNeeded();
    await shot('10-import-budgetbakers');

    await page.goto('/app/#/settings?section=widgets');
    await expect(page.getByRole('list', { name: 'Widgets' })).toBeVisible();
    await shot('10-settings-widgets');

    await page.goto('/app/#/settings?section=notifications');
    await expect(page.getByRole('list', { name: 'Recent notifications' })).toBeVisible();
    await shot('10-settings-notifications');
    // Claude: connect an app.
    await page.goto('/app/#/settings?section=claude');
    await expect(page.getByTestId('mcp-url')).toBeVisible();
    await shot('12-settings-claude');
    await page.getByText('Connect with a token').click();
    await page.getByLabel('Name', { exact: true }).fill('Claude Desktop');
    await page.getByRole('button', { name: 'Make a token' }).click();
    await expect(page.getByTestId('mcp-token')).toBeVisible();
    await shot('13-settings-claude-connected');
    // A Claude connector asks to connect.
    const reg = await (await page.request.post('/oauth/register', { data: { client_name: 'Claude', redirect_uris: ['https://claude.ai/api/mcp/auth_callback'] } })).json();
    const authorize = new URLSearchParams({ response_type: 'code', client_id: reg.client_id, redirect_uri: 'https://claude.ai/api/mcp/auth_callback', code_challenge: 'E9Melhoa2OwvFrEMTJguCHaoeK1t8URWbuGJSstw-cM', code_challenge_method: 'S256' });
    await page.goto(`/oauth/authorize?${authorize}`);
    await expect(page.getByRole('heading', { name: 'Connect Claude' })).toBeVisible();
    await shot('13-connect-claude');

    // An investment account: half a year of buys, and what they came to.
    const api = page.request;
    const { accounts } = await (await api.get('/api/wallet')).json();
    const bank = accounts.find((a) => a.name === 'MUFG').id;
    const nisa = await (await api.post('/api/accounts', { data: { name: 'NISA', kind: 'investment', color: '#5b4a8a' } })).json();
    const fund = await (await api.post(`/api/accounts/${nisa.id}/funds`, { data: { name: 'World stocks' } })).json();
    for (let ago = 5, worth = 0; ago >= 0; ago--) {
      const at = new Date(Date.now() - (ago * 30 + 1) * 864e5);
      const buy = { kind: 'transfer', amount: 30000, account_id: bank, to_account_id: nisa.id, fund_id: fund.id, occurred_at: at.toISOString() };
      expect((await api.post('/api/transactions', { data: buy })).status()).toBe(201);
      worth = Math.round((worth + 30000) * 1.02);
      const said = await api.put(`/api/funds/${fund.id}/value`, { data: { value: worth, at: new Date(at.getTime() + 36e5).toISOString() } });
      expect(said.status(), await said.text()).toBe(200);
    }
    await page.goto('/app/#/'); // off the consent page, so the app starts afresh
    await page.goto(`/app/#/account?id=${nisa.id}`);
    await expect(page.getByRole('list', { name: 'Funds' })).toContainText('World stocks');
    await shot('14-investment');
    await page.getByRole('list', { name: 'Funds' }).getByRole('button', { name: /World stocks/ }).click();
    await expect(page.getByRole('dialog', { name: 'World stocks' })).toBeVisible();
    await shot('14-investment-fund');
    await page.keyboard.press('Escape');
    await page.goto('/app/#/');
    await page.getByRole('button', { name: 'Add record' }).click();
    const buying = page.getByRole('dialog', { name: 'New record' });
    await buying.getByText('Moved', { exact: true }).click();
    await buying.getByRole('button', { name: /^To / }).click();
    await page.getByRole('dialog', { name: 'To' }).getByRole('button', { name: /NISA/ }).click();
    await expect(buying.getByRole('button', { name: 'Fund World stocks' })).toBeVisible();
    await shot('14-investment-buy');
    await page.keyboard.press('Escape');

    // Settings › Categories: matching default categories, including removing a non-default one.
    const extraCat = await (await api.post('/api/categories', { data: { name: 'Subscriptions', kind: 'expense', icon: 'bills', color: '#6d6fc4' } })).json();
    expect((await api.post('/api/transactions', {
      data: { kind: 'expense', amount: 1200, account_id: bank, category_id: extraCat.id, occurred_at: new Date().toISOString() },
    })).status()).toBe(201);
    await page.goto('/app/#/settings?section=categories');
    await page.getByRole('button', { name: /Match the new default categories/ }).click();
    await expect(page.getByRole('dialog', { name: 'Match the new default categories' })).toBeVisible();
    await shot('10-settings-categories-defaults');
    await page.keyboard.press('Escape');

    await page.goto('/app/#/settings');
    await page.getByRole('button', { name: 'Delete account' }).click();
    await expect(page.getByRole('dialog', { name: 'Delete account' })).toBeVisible();
    await shot('11-delete-account');
  });
}
