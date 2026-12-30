// Payment notifications from the Android app. The listener itself is native
// (android/…/notify); here the phone's requests are sent through the API,
// and the browser checks what the user sees.
const { test, expect, signUp, pickCategory, PAYPAY, payPayCard, sendNotifications } = require('./fixtures');

const googleWallet = 'com.google.android.apps.walletnfcrel';

test('a Google Wallet payment waits for review, once', async ({ page }) => {
  await signUp(page);
  const api = page.request;
  const when = Date.now() - 60_000;
  const tap = { package: googleWallet, when, title: 'Lawson', text: '¥550 with Visa •••• 1234' };
  const send = (...notifications) => sendNotifications(api, ...notifications);
  // Nothing has come yet: where to turn it on.
  const turnOn = page.getByText('Turn it on in the Android app.');
  await page.goto('/app/#/settings?section=notifications');
  await expect(turnOn).toBeVisible();
  const [first, other] = await send(tap, { package: googleWallet, when: when + 1, title: 'Card added', text: 'Visa •••• 1234 is ready' });
  expect(first.status).toBe('payment');
  expect(other.status).toBe('ignored');
  // Sent again (the phone retrying): nothing new.
  expect((await send(tap))[0].duplicate).toBe(true);

  await page.goto('/app/');
  await expect(page.getByRole('navigation', { name: 'Main' }).getByLabel('1 to review')).toBeVisible();
  await page.goto('/app/#/review');
  const check = page.getByRole('dialog', { name: 'Payments to check' });
  await expect(check).toContainText('Lawson');
  await expect(check).toContainText(/Google Wallet.*Visa ••1234/);

  await page.goto('/app/#/settings');
  await page.getByRole('link', { name: /Payment notifications/ }).click();
  const list = page.getByRole('list', { name: 'Recent notifications' });
  await expect(list.getByRole('listitem')).toHaveCount(2);
  await expect(turnOn).toHaveCount(0);
  await expect(list.getByRole('listitem').filter({ hasText: 'Lawson' })).toContainText('Recorded');
  await expect(list.getByRole('listitem').filter({ hasText: 'Card added' })).toContainText('Not a payment');
});

test('PayPay payments wait for review, and an offer is skipped', async ({ page }) => {
  await signUp(page);
  const api = page.request;
  const when = new Date(Date.now() - 60_000);
  const [card, balance, offer] = await sendNotifications(
    api,
    payPayCard({ merchant: 'ベルマート豊橋店', yen: 1291, when }),
    { package: PAYPAY, when: when.getTime() + 1000, title: 'PayPay', text: '取引が完了しました。\n金額：1,550円\n取引番号：05093837355250737154\n店舗名：GOアプリ' },
    { package: PAYPAY, when: when.getTime() + 2000, title: 'PayPay', text: '今だけ最大10%戻ってくる！' },
  );
  expect([card.status, balance.status, offer.status]).toEqual(['payment', 'payment', 'ignored']);

  await page.goto('/app/#/review');
  const check = page.getByRole('dialog', { name: 'Payments to check' });
  await expect(check).toContainText('2 left');
  await expect(check.getByRole('heading', { name: 'GOアプリ' })).toBeVisible();
  await check.getByRole('button', { name: "Don't record" }).click();
  await expect(check.getByRole('heading', { name: 'ベルマート豊橋店' })).toBeVisible();
  await expect(check).toContainText('PayPay Card');

  await page.goto('/app/#/settings?section=notifications');
  const list = page.getByRole('list', { name: 'Recent notifications' });
  await expect(list.getByRole('listitem')).toHaveCount(3);
  await expect(list.getByRole('listitem').filter({ hasText: '今だけ' })).toContainText('Not a payment');
  // Where payments go, and auto-confirm, are set here.
  await expect(page.getByLabel('Payments go to')).toBeVisible();
  await expect(page.getByLabel(/Confirm known shops/)).toBeVisible();
});

test('a possible duplicate is set aside automatically, and can be brought back', async ({ page }) => {
  await signUp(page);
  const api = page.request;
  const overview = await (await api.get('/api/wallet')).json();
  const when = new Date(Date.now() - 60_000);
  const added = await api.post('/api/transactions', {
    data: { kind: 'expense', amount: 1820, account_id: overview.accounts[0].id, occurred_at: new Date(when.getTime() - 3600_000).toISOString(), payee: 'Lunch' },
  });
  expect(added.status()).toBe(201);
  const [n] = await sendNotifications(api, payPayCard({ merchant: '大戸屋', yen: 1820, when }));
  expect(n.status).toBe('matched');
  expect(n.transaction_id).toBeNull();

  // Nothing to check: Activity says what was caught instead.
  await page.goto('/app/#/records');
  await expect(page.getByRole('region', { name: 'Payments to check' })).toHaveCount(0);
  await expect(page.getByText('1 possible duplicate')).toBeVisible();
  await page.getByRole('link', { name: 'Review', exact: true }).click();
  await expect(page.getByRole('heading', { name: 'Caught duplicates' })).toBeVisible();
  const card = page.getByRole('listitem', { name: '大戸屋' });
  await expect(card.getByRole('status')).toContainText(/Lunch.*−¥1,820/);

  // Not a duplicate after all: back to review, no longer flagged.
  await card.getByRole('button', { name: 'Not a duplicate' }).click();
  await expect(page.getByText('大戸屋 is back in review')).toBeVisible();
  await expect(card).toHaveCount(0);
  await expect(page.getByText('No duplicates caught lately.')).toBeVisible();
  await page.goto('/app/#/review');
  const check = page.getByRole('dialog', { name: 'Payments to check' });
  await expect(check.getByRole('heading', { name: '大戸屋' })).toBeVisible();
  await expect(check.getByRole('status')).toHaveCount(0);
  await check.getByRole('button', { name: 'Category for 大戸屋' }).click();
  await pickCategory(page, 'Eating out');
  // It was the last: what it went to, and what that comes to this month.
  await expect(check.getByRole('heading', { name: 'All checked' })).toBeVisible();
  await expect(check.getByRole('listitem').filter({ hasText: 'Eating out' })).toContainText('¥1,820');
  await check.getByRole('button', { name: 'Done' }).click();
  await expect(check).toBeHidden();
});

test('a payment to check is filed with one tap, or under another category, and undone', async ({ page }) => {
  await signUp(page);
  const when = new Date(Date.now() - 60_000);
  await sendNotifications(page.request, payPayCard({ merchant: '謎の店', yen: 1280, when }), payPayCard({ merchant: 'IKEAオンライン', yen: 4994, when: new Date(when.getTime() + 1000) }));

  await page.goto('/app/#/records');
  const section = page.getByRole('region', { name: 'Payments to check' });
  await expect(section.getByRole('heading')).toHaveText('2 to check');
  for (const [width, height, name] of [[390, 844, 'phone'], [1280, 900, 'desktop']]) {
    await page.setViewportSize({ width, height });
    await section.screenshot({ path: test.info().outputPath(`to-check-${name}.png`) });
  }

  // The newest is known: its likely category is a tap away.
  const file = section.getByRole('button', { name: 'File IKEAオンライン under Furniture & home' });
  await file.click();
  await expect(page.getByText('IKEAオンライン is under Furniture & home')).toBeVisible();
  await expect(section.getByRole('heading')).toHaveText('1 to check');
  // Filed, it joins the month's records at once.
  await expect(page.getByRole('button', { name: /^IKEAオンライン, / })).toBeVisible();
  // Undone, it waits again, and nothing was learned from the tap.
  await page.getByRole('button', { name: 'Undo' }).click();
  await expect(section.getByRole('heading')).toHaveText('2 to check');
  await expect(file).toBeVisible();
  expect((await (await page.request.get('/api/rules')).json()).payees).toEqual([]);

  // Other picks another category, which files it there.
  await section.getByRole('button', { name: 'Category for IKEAオンライン' }).click();
  await pickCategory(page, 'Daily goods');
  await expect(page.getByText('IKEAオンライン is under Daily goods')).toBeVisible();
  await expect(section.getByRole('heading')).toHaveText('1 to check');
});

test('payments are checked one after another, and a shop only moves for good when asked', async ({ page }) => {
  await signUp(page);
  const { categories } = await (await page.request.get('/api/wallet')).json();
  const cat = (name) => categories.find((c) => c.name === name).id;
  expect((await page.request.put('/api/rules/payees', { data: { payee: 'Amazon.co.jp', category_id: cat('Shopping') } })).status()).toBe(200);
  const when = Date.now() - 60_000;
  await sendNotifications(
    page.request,
    payPayCard({ merchant: '謎の店', yen: 1280, when: new Date(when) }),
    payPayCard({ merchant: 'Amazon.co.jp', yen: 2980, when: new Date(when + 1000) }),
    payPayCard({ merchant: 'IKEAオンライン', yen: 4994, when: new Date(when + 2000) }),
  );
  await page.goto('/app/');
  await page.getByRole('button', { name: 'Check all 3' }).click();
  const check = page.getByRole('dialog', { name: 'Payments to check' });
  await expect(check).toContainText('3 left');
  await check.getByRole('button', { name: 'File IKEAオンライン under Furniture & home' }).click();
  await expect(check).toContainText('2 left');

  // Amazon is known for shopping: going against that asks.
  await check.getByRole('button', { name: 'Category for Amazon.co.jp' }).click();
  await pickCategory(page, 'Health');
  await page.getByRole('dialog', { name: 'Health from now on?' }).getByRole('button', { name: 'Only this one' }).click();
  await expect(check).toContainText('1 left');
  const { payees } = await (await page.request.get('/api/rules')).json();
  expect(payees.find((r) => r.payee === 'Amazon.co.jp').category_id).toBe(cat('Shopping'));

  await check.getByRole('button', { name: "Don't record" }).click();
  await expect(check.getByRole('heading', { name: 'All checked' })).toBeVisible();
  await expect(check.getByRole('listitem')).toHaveCount(2);
});

test('a payment to check can be discarded without recording, and undone', async ({ page }) => {
  await signUp(page);
  const when = new Date(Date.now() - 60_000);
  await sendNotifications(page.request, payPayCard({ merchant: 'IKEAオンライン', yen: 4994, when }), payPayCard({ merchant: 'Amazon.co.jp', yen: 1280, when: new Date(when.getTime() + 1000) }));

  await page.goto('/app/#/records');
  await page.getByRole('button', { name: 'Check all 2' }).click();
  const check = page.getByRole('dialog', { name: 'Payments to check' });
  await expect(check.getByRole('heading', { name: 'Amazon.co.jp' })).toBeVisible();
  await check.getByRole('button', { name: "Don't record" }).click();
  await expect(page.getByText("Didn't record Amazon.co.jp")).toBeVisible();
  await expect(check).toContainText('1 left');
  await expect(check.getByRole('heading', { name: 'IKEAオンライン' })).toBeVisible();
  expect((await (await page.request.get('/api/transactions')).json()).map((r) => r.payee)).not.toContain('Amazon.co.jp');

  await page.getByRole('button', { name: 'Undo' }).click();
  await expect(check).toContainText('2 left');
  await expect(check.getByRole('heading', { name: 'Amazon.co.jp' })).toBeVisible();
});
