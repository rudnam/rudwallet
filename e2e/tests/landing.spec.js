// The introduction page at /, and the app at /app/.
const { test, expect } = require('./fixtures');

test('the introduction page leads to the app', async ({ page }) => {
  await page.goto('/');
  await expect(page.getByRole('heading', { name: /Finances,\s*made simple\./ })).toBeVisible();
  const sources = page.getByRole('list', { name: 'Where records come from' });
  await expect(sources).toContainText('Your inbox, via AI');
  await expect(sources).toContainText('Transit IC cards');
  await page.getByRole('link', { name: 'Get started' }).first().click();
  await expect(page).toHaveURL(/\/app\/#\/start$/);
  await expect(page.getByRole('heading', { name: 'What are you saving for?' })).toBeVisible();
  await page.getByRole('link', { name: 'Sign in' }).click();
  await expect(page.getByRole('heading', { name: 'Sign in' })).toBeVisible();
});

test('interactive showcase, goals slider, and spending bars work at phone and desktop widths', async ({ page }) => {
  for (const [, size] of [['phone', { width: 390, height: 844 }], ['desktop', { width: 1280, height: 800 }]]) {
    await page.setViewportSize(size);
    await page.goto('/');

    // Hero By type accounts accordion expands and collapses cleanly.
    const bankBtn = page.getByRole('button', { name: /Bank account/ });
    await expect(bankBtn).toHaveAttribute('aria-expanded', 'false');
    await bankBtn.click();
    await expect(bankBtn).toHaveAttribute('aria-expanded', 'true');
    await expect(page.locator('#acc-list').getByText('MUFG', { exact: true })).toBeVisible();

    // Goals slider recalculates monthly savings label and projected year.
    const slider = page.locator('#save-slider');
    await slider.scrollIntoViewIfNeeded();
    await slider.fill('140000');
    await expect(page.locator('#life-saving')).toHaveText('Saving ¥140,000 a month');

    // Spending month bars switch active month and update heading.
    const janBar = page.locator('#mbars .mbar', { hasText: 'Jan' });
    await janBar.scrollIntoViewIfNeeded();
    await janBar.click();
    await expect(page.locator('#sp-title')).toHaveText('Spent in January');
    await expect(janBar).toHaveClass(/\bon\b/);

    const close = page.getByRole('heading', { name: /What are you\s*saving for\?/ });
    await close.scrollIntoViewIfNeeded();
    await expect(close).toBeVisible();
  }
});

test('with reduced motion nothing waits to be revealed', async ({ page }) => {
  await page.emulateMedia({ reducedMotion: 'reduce' });
  await page.goto('/');
  await expect(page.locator('html')).not.toHaveClass(/motion/);
  await expect(page.locator('.landing-close h2')).toHaveCSS('opacity', '1');
});

test('the demo is offered only when the server has demos', async ({ page }) => {
  await page.route('**/api/auth/options', (route) => route.fulfill({ json: { demo: false } }));
  await page.goto('/');
  await expect(page.getByRole('link', { name: 'Get started' }).first()).toBeVisible();
  await expect(page.getByRole('link', { name: 'Try the demo' })).toHaveCount(0);
});

test('the Android app is offered on Google Play, with how to join its test', async ({ page }) => {
  await page.goto('/');
  await page.getByRole('navigation', { name: 'Site' }).getByRole('link', { name: 'Android app' }).click();
  const play = page.getByRole('link', { name: 'Get it on Google Play' });
  await expect(play).toBeInViewport();
  await expect(play).toHaveAttribute('href', 'https://play.google.com/store/apps/details?id=com.rudnam.wallet');
  await expect(page.getByRole('link', { name: 'Join the group' })).toHaveAttribute('href', 'https://groups.google.com/g/rudwallet-testers');
  await expect(page.getByRole('link', { name: 'Join the test' })).toHaveAttribute('href', 'https://play.google.com/apps/testing/com.rudnam.wallet');
  await expect(page.getByRole('link', { name: /APK/ })).toHaveCount(0);
});

test('links from before the app moved to /app/ still open it', async ({ page }) => {
  await page.goto('/#/records');
  await expect(page).toHaveURL(/\/app\/#\/records$/);
  await expect(page.getByRole('heading', { name: 'Sign in' })).toBeVisible();
  await page.goto('/?email=expired');
  await expect(page.getByText('That confirmation link has expired or was already used.')).toBeVisible();
  await expect(page).toHaveURL(/\/app\/$/);
  await page.goto('/app');
  await expect(page).toHaveURL(/\/app\/$/);
});

test('the installed app opens the app, and so does an install from before the move', async ({ page, request }) => {
  const manifest = await (await request.get('/manifest.webmanifest')).json();
  expect(manifest.start_url).toBe('/app/');
  expect(manifest.id).toBe('/');
  await page.addInitScript(() => {
    const real = window.matchMedia.bind(window);
    window.matchMedia = (q) => (q === '(display-mode: standalone)' ? { ...real(q), matches: true } : real(q));
  });
  await page.goto('/');
  await expect(page).toHaveURL(/\/app\/$/);
});
