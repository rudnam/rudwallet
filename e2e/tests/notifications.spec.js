// Payment notifications from the Android app. The listener itself is native
// (android/…/notify); here the phone's requests are sent through the API,
// and the browser checks what the user sees.
const { test, expect, signUp, PAYPAY, payPayCard, sendNotifications } = require('./fixtures');

const googleWallet = 'com.google.android.apps.walletnfcrel';

test('a Google Wallet payment waits for review, once', async ({ page }) => {
  await signUp(page);
  const api = page.request;
  const when = Date.now() - 60_000;
  const tap = { package: googleWallet, when, title: 'Lawson', text: '¥550 with Visa •••• 1234' };
  const send = (...notifications) => sendNotifications(api, ...notifications);
  const [first, other] = await send(tap, { package: googleWallet, when: when + 1, title: 'Card added', text: 'Visa •••• 1234 is ready' });
  expect(first.status).toBe('payment');
  expect(other.status).toBe('ignored');
  // Sent again (the phone retrying): nothing new.
  expect((await send(tap))[0].duplicate).toBe(true);

  await page.goto('/app/');
  await expect(page.getByRole('navigation', { name: 'Main' }).getByLabel('1 to review')).toBeVisible();
  await page.goto('/app/#/review');
  await expect(page.getByRole('listitem', { name: 'Lawson' })).toContainText('Google Wallet · Visa ••1234');

  await page.goto('/app/#/settings');
  await page.getByRole('link', { name: /Payment notifications/ }).click();
  await expect(page.getByText('This works in the Android app')).toBeVisible();
  const list = page.getByRole('list', { name: 'Recent notifications' });
  await expect(list.getByRole('listitem')).toHaveCount(2);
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
  await expect(page.getByRole('listitem', { name: 'ベルマート豊橋店' })).toContainText('PayPay Card');
  await expect(page.getByRole('listitem', { name: 'GOアプリ' })).toContainText('PayPay');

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
  await expect(page.getByRole('region', { name: 'Payments to review' })).toHaveCount(0);
  await expect(page.getByText('1 possible duplicate was set aside automatically.')).toBeVisible();
  await page.getByRole('link', { name: 'Review', exact: true }).click();
  await expect(page.getByRole('heading', { name: 'Caught duplicates' })).toBeVisible();
  const card = page.getByRole('listitem', { name: '大戸屋' });
  await expect(card.getByRole('status')).toContainText('Looked like this record you already have:');
  await expect(card.getByRole('status')).toContainText(/Lunch · −¥1,820/);

  // Not a duplicate after all: back to review, no longer flagged.
  await card.getByRole('button', { name: 'Not a duplicate' }).click();
  await expect(page.getByText('大戸屋 is back in review')).toBeVisible();
  await expect(card).toHaveCount(0);
  await expect(page.getByText('No duplicates caught lately.')).toBeVisible();
  await page.goto('/app/#/review');
  const back = page.getByRole('listitem', { name: '大戸屋' });
  await expect(back.getByRole('status')).toHaveCount(0);
  await back.getByLabel('Category for 大戸屋').click();
  const picker = page.getByRole('dialog', { name: 'Category for 大戸屋' });
  await picker.getByRole('button', { name: /^Food & Drinks/ }).click();
  await picker.getByRole('button', { name: 'Eating out' }).click();
  await expect(page.getByText('大戸屋 is under Eating out')).toBeVisible();
  await expect(back).toHaveCount(0);
});

test('a payment to check is filed with one tap, or under another category, and undone', async ({ page }) => {
  await signUp(page);
  const when = new Date(Date.now() - 60_000);
  await sendNotifications(page.request, payPayCard({ merchant: 'IKEAオンライン', yen: 4994, when }), payPayCard({ merchant: '謎の店', yen: 1280, when: new Date(when.getTime() + 1000) }));

  await page.goto('/app/#/records');
  const section = page.getByRole('region', { name: 'Payments to review' });
  // What the payments add up to, beside how many there are.
  await expect(section.getByRole('heading')).toHaveText('2 to check');
  await expect(section.locator('.to-check-total')).toHaveText('−¥6,274');
  const ikea = section.getByRole('listitem', { name: 'IKEAオンライン' });
  // Nothing is known of the second shop: a category has to be chosen.
  const unknown = section.getByRole('listitem', { name: '謎の店' });
  await expect(unknown.getByLabel('Category for 謎の店')).toHaveText('Choose a category');
  await expect(unknown.getByRole('button', { name: /^File/ })).toHaveCount(0);
  for (const [width, height, name] of [[390, 844, 'phone'], [1280, 900, 'desktop']]) {
    await page.setViewportSize({ width, height });
    await section.screenshot({ path: test.info().outputPath(`to-check-${name}.png`) });
  }

  // IKEA is known: its likely category is a tap away.
  const file = ikea.getByRole('button', { name: 'File IKEAオンライン under Furniture & home' });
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
  await ikea.getByLabel('Category for IKEAオンライン').click();
  const picker = page.getByRole('dialog', { name: 'Category for IKEAオンライン' });
  await picker.getByRole('button', { name: /^Shopping/ }).click();
  await picker.getByRole('button', { name: 'Daily goods' }).click();
  await expect(page.getByText('IKEAオンライン is under Daily goods')).toBeVisible();
  await expect(section.getByRole('heading')).toHaveText('1 to check');
});

test('a payment to check can be discarded without recording, and undone', async ({ page }) => {
  await signUp(page);
  const when = new Date(Date.now() - 60_000);
  await sendNotifications(page.request, payPayCard({ merchant: 'IKEAオンライン', yen: 4994, when }), payPayCard({ merchant: 'Amazon.co.jp', yen: 1280, when: new Date(when.getTime() + 1000) }));

  await page.goto('/app/#/records');
  const section = page.getByRole('region', { name: 'Payments to review' });
  await expect(section.getByRole('heading')).toHaveText('2 to check');

  const amazon = section.getByRole('listitem', { name: 'Amazon.co.jp' });
  await amazon.getByRole('button', { name: "Don't record" }).click();
  await expect(page.getByText("Didn't record Amazon.co.jp")).toBeVisible();
  await expect(section.getByRole('heading')).toHaveText('1 to check');
  await expect(section.getByRole('listitem', { name: 'Amazon.co.jp' })).toHaveCount(0);
  // Not recorded in the month's records below.
  await expect(page.getByRole('button', { name: /^Amazon\.co\.jp, / })).toHaveCount(0);

  await page.getByRole('button', { name: 'Undo' }).click();
  await expect(section.getByRole('heading')).toHaveText('2 to check');
  await expect(section.getByRole('listitem', { name: 'Amazon.co.jp' })).toBeVisible();
});
