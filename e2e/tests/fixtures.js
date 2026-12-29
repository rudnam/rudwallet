// Shared fixtures. Import { test, expect } from here instead of from
// @playwright/test so every test gets them.
const base = require('@playwright/test');

const test = base.test.extend({
  // Fails the test if the page throws or logs a console error (which includes
  // Content-Security-Policy violations).
  page: async ({ page }, use) => {
    const errors = [];
    page.on('pageerror', (e) => errors.push('pageerror: ' + e.message));
    page.on('console', (m) => {
      // The browser logs every 4xx response as an error, but some are expected:
      // a 401 from /api/me means nobody is signed in, and a 400, 401, 403 or
      // 409 (e.g. a bad sign-in, a wrong password, or a refused change) is
      // shown in the form. Tests assert on what the user sees.
      // A test that takes the browser offline (context.setOffline) sees its requests fail.
      if (m.type() === 'error' && !/status of 40[0139] |ERR_INTERNET_DISCONNECTED/.test(m.text())) errors.push('console: ' + m.text());
    });
    await use(page);
    base.expect(errors, 'errors in the browser').toEqual([]);
  },
});

let n = 0;
/** A unique email per call, so parallel tests never share an account. */
function uniqueEmail() {
  return `user-${Date.now()}-${process.pid}-${n++}@example.com`;
}

const PASSWORD = 'a long password';

/**
 * Creates a fresh account through the API (the browser context gets its
 * session cookie) and opens the app signed in, its wallet in currency (yen,
 * as the tests' amounts are, unless they say). null leaves the wallet as
 * it's made, so the first screens come up.
 */
async function signUp(page, { currency = 'JPY' } = {}) {
  const email = uniqueEmail();
  const res = await page.request.post('/api/signup', { data: { email, password: PASSWORD } });
  base.expect(res.status(), await res.text()).toBe(201);
  // Open the emailed link, so screens look as they do for a settled account.
  await page.request.get(await confirmationLink(page.request, email));
  if (currency) {
    const { settings } = await (await page.request.get('/api/wallet')).json();
    const { auto_confirm, default_account_id } = settings;
    const set = await page.request.put('/api/settings', { data: { currency, auto_confirm, default_account_id } });
    base.expect(set.ok(), await set.text()).toBe(true);
  }
  await page.goto('/app/');
  if (currency) await base.expect(page.getByText('Net worth')).toBeVisible();
  return email;
}

/** Finds a category in the open picker and chooses it. */
async function pickCategory(page, name) {
  const picker = page.getByRole('dialog', { name: /^(Choose a category|Category)/ });
  if (name === 'No category') return picker.getByRole('button', { name, exact: true }).click();
  await picker.getByRole('searchbox', { name: 'Find a category' }).fill(name);
  await picker.getByRole('button', { name: new RegExp(`^${name}`) }).click();
}

/**
 * Adds a record the way a person does: what kind, how much, from which
 * account, what it says besides, and the category, which saves it.
 */
async function addRecord(page, { kind = 'Spent', amount, account, payee, note, tags = [], category = 'No category' }) {
  await page.getByRole('button', { name: 'Add record' }).click();
  const add = page.getByRole('dialog', { name: 'New record' });
  if (kind !== 'Spent') await add.getByText(kind, { exact: true }).click();
  await add.getByRole('textbox', { name: /^Amount/ }).fill(String(amount));
  if (account) {
    await add.getByRole('button', { name: /^Account:/ }).click();
    await page.getByRole('dialog', { name: 'Account' }).getByRole('button', { name: account }).click();
  }
  if (payee || note || tags.length) {
    await add.getByRole('button', { name: 'Shop, note and tags' }).click();
    const more = page.getByRole('dialog', { name: kind === 'Got' ? 'From whom' : 'Shop' });
    if (payee) await more.getByRole('combobox', { name: kind === 'Got' ? 'From whom' : 'Payee' }).fill(payee);
    if (note) await more.getByLabel('Note').fill(note);
    for (const tag of tags) {
      await more.getByRole('combobox', { name: 'Tags' }).fill(tag);
      await more.getByRole('combobox', { name: 'Tags' }).press('Enter');
    }
    await more.getByRole('button', { name: 'Done' }).click();
  }
  const quick = add.getByRole('group', { name: 'Category' }).getByRole('button', { name: category, exact: true });
  if (await quick.count()) await quick.click();
  else {
    await add.getByRole('group', { name: 'Category' }).getByRole('button', { name: 'All', exact: true }).click();
    await pickCategory(page, category);
  }
  await base.expect(add).toBeHidden();
}

/** Opens the record called name (as its row is labelled) and its form. */
async function openForm(page, name) {
  await page.getByRole('button', { name }).click();
  await page.getByRole('button', { name: 'Edit record' }).click();
  return page.getByRole('dialog', { name: 'Edit record' });
}

const MAIL_API = process.env.MAIL_API || 'http://mail:8025'; // the mail catcher in e2e/compose.yml

/** The link in the newest email to "to" that has one matching pattern, read from the mail catcher. */
async function emailedLink(request, to, pattern) {
  let link = null;
  await base
    .expect(async () => {
      const found = await (await request.get(`${MAIL_API}/api/v1/search?query=${encodeURIComponent(`to:"${to}"`)}`)).json();
      for (const m of found.messages) {
        const text = (await (await request.get(`${MAIL_API}/api/v1/message/${m.ID}`)).json()).Text;
        link = text.match(pattern);
        if (link) break;
      }
      base.expect(link, `no link like ${pattern} emailed to ${to}`).not.toBeNull();
    })
    .toPass({ timeout: 10_000 });
  return link[0];
}

/** The newest confirmation link the app emailed to "to". */
function confirmationLink(request, to) {
  return emailedLink(request, to, /https?:\/\/\S+\/api\/verify-email\?token=[\w-]+/);
}

/** The newest password reset link the app emailed to "to". */
function resetLink(request, to) {
  return emailedLink(request, to, /https?:\/\/\S+\/app\/#\/reset\?token=[\w-]+/);
}

const PAYPAY = 'jp.ne.paypay.android.app';

/**
 * A PayPay Card payment notification as the PayPay app words it, with
 * full-width colons and the time in Japan time. when is a Date.
 */
function payPayCard({ merchant, yen, when }) {
  const jst = new Date(when.getTime() + 9 * 3600_000);
  const stamp = `${jst.getUTCFullYear()}年${jst.getUTCMonth() + 1}月${jst.getUTCDate()}日 ${jst.getUTCHours()}:${String(jst.getUTCMinutes()).padStart(2, '0')}`;
  return { package: PAYPAY, when: when.getTime(), title: '支払いを受け付けました', text: `お店：${merchant}\n金額：${yen.toLocaleString('en-US')}円\n日時：${stamp}` };
}

/** Sends notifications as the Android app would, and returns what each became. */
async function sendNotifications(request, ...notifications) {
  const res = await request.post('/api/notifications', { data: { notifications } });
  base.expect(res.status(), await res.text()).toBe(200);
  return (await res.json()).notifications;
}

module.exports = { test, expect: base.expect, signUp, addRecord, pickCategory, openForm, uniqueEmail, PASSWORD, confirmationLink, resetLink, PAYPAY, payPayCard, sendNotifications };
