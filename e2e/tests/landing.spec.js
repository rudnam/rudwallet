// The introduction page at /, and the app at /app/.
const { test, expect } = require('./fixtures');

test('the introduction page leads to the app', async ({ page }) => {
  await page.goto('/');
  await expect(page.getByRole('heading', { name: 'Your money, quietly kept in order.' })).toBeVisible();
  await expect(page.getByRole('list', { name: 'Where records come from' })).toContainText('Transit IC cards');
  await page.getByRole('link', { name: 'Get started' }).first().click();
  await expect(page).toHaveURL(/\/app\/$/);
  await expect(page.getByRole('heading', { name: 'Sign in' })).toBeVisible();
});

test('the path of a payment shows stop by stop, and everything shows once scrolled to', async ({ page }) => {
  for (const [name, size] of [['phone', { width: 390, height: 844 }], ['desktop', { width: 1280, height: 800 }]]) {
    await page.setViewportSize(size);
    await page.goto('/');
    await expect(page.locator('.landing-card.front strong')).toHaveCSS('font-weight', '600');
    await page.screenshot({ path: test.info().outputPath(`${name}-hero.png`) });
    const flow = page.getByRole('heading', { name: 'From a payment to a record.' });
    await flow.scrollIntoViewIfNeeded();
    const stops = page.locator('.flow-stop');
    await expect(stops).toHaveCount(3);
    await expect(stops.nth(0)).toContainText('支払いを受け付けました');
    await stops.nth(2).scrollIntoViewIfNeeded();
    await expect(stops.nth(2)).toHaveClass(/\bin\b/);
    await page.waitForTimeout(900); // let the stops settle for the picture
    await page.screenshot({ path: test.info().outputPath(`${name}-flow.png`) });
    const tiles = page.locator('.landing-tile');
    await expect(tiles).toHaveCount(4);
    for (let i = 0; i < 4; i++) {
      const pad = await tiles.nth(i).evaluate((el) => {
        const s = getComputedStyle(el);
        return { left: s.paddingLeft, right: s.paddingRight };
      });
      expect(pad).toEqual({ left: '0px', right: '0px' });
    }
    const svgs = page.locator('.landing-tile svg');
    await expect(svgs).toHaveCount(2);
    for (let i = 0; i < 2; i++) {
      const svg = svgs.nth(i);
      const tileBox = await svg.locator('..').boundingBox();
      const svgBox = await svg.boundingBox();
      expect(Math.abs((svgBox.x + svgBox.width / 2) - (tileBox.x + tileBox.width / 2))).toBeLessThanOrEqual(1);
      expect(Math.abs((svgBox.y + svgBox.height / 2) - (tileBox.y + tileBox.height / 2))).toBeLessThanOrEqual(1);
    }
    // Each section fades in as it arrives.
    const close = page.getByRole('heading', { name: 'Start with one card.' });
    await close.scrollIntoViewIfNeeded();
    await expect(page.locator('.landing-close')).toHaveClass(/\bin\b/);
    await expect(close).toBeVisible();
  }
});

test('with reduced motion nothing waits to be revealed', async ({ page }) => {
  await page.emulateMedia({ reducedMotion: 'reduce' });
  await page.goto('/');
  await expect(page.locator('html')).not.toHaveClass(/motion/);
  await expect(page.locator('.landing-close')).toHaveCSS('opacity', '1');
});

test('the Android app is offered on Google Play, with how to join its test', async ({ page }) => {
  await page.goto('/');
  await page.getByRole('link', { name: 'Get the Android app' }).click();
  const play = page.getByRole('link', { name: 'Get it on Google Play' });
  await expect(play).toBeInViewport();
  await expect(play).toHaveAttribute('href', 'https://play.google.com/store/apps/details?id=com.rudnam.wallet');
  // Testers join a Google Group the closed test is open to, then opt in.
  await expect(page.getByRole('link', { name: 'Join the group' })).toHaveAttribute('href', 'https://groups.google.com/g/rudwallet-testers');
  await expect(page.getByRole('link', { name: 'Join the test' })).toHaveAttribute('href', 'https://play.google.com/apps/testing/com.rudnam.wallet');
  await expect(page.getByRole('link', { name: /APK/ })).toHaveCount(0);
});

test('links from before the app moved to /app/ still open it', async ({ page }) => {
  // A page of the app, as bookmarked at /.
  await page.goto('/#/records');
  await expect(page).toHaveURL(/\/app\/#\/records$/);
  await expect(page.getByRole('heading', { name: 'Sign in' })).toBeVisible();
  // A notice an older server sent the browser back with.
  await page.goto('/?email=expired');
  await expect(page.getByText('That confirmation link has expired or was already used.')).toBeVisible();
  await expect(page).toHaveURL(/\/app\/$/);
  // /app without the slash.
  await page.goto('/app');
  await expect(page).toHaveURL(/\/app\/$/);
});

test('the installed app opens the app, and so does an install from before the move', async ({ page, request }) => {
  const manifest = await (await request.get('/manifest.webmanifest')).json();
  expect(manifest.start_url).toBe('/app/');
  expect(manifest.id).toBe('/'); // unchanged, so it's still the same installed app
  await page.addInitScript(() => {
    const real = window.matchMedia.bind(window);
    window.matchMedia = (q) => (q === '(display-mode: standalone)' ? { ...real(q), matches: true } : real(q));
  });
  await page.goto('/');
  await expect(page).toHaveURL(/\/app\/$/);
});

test('text selection uses a translucent cool highlight in light and dark themes', async ({ page }) => {
  const light = 'rgba(56, 139, 253, 0.22)';
  const dark = 'rgba(110, 175, 255, 0.28)';

  for (const [colorScheme, expected, oppositeTheme, oppositeExpected] of [
    ['light', light, 'dark', dark],
    ['dark', dark, 'light', light],
  ]) {
    await page.emulateMedia({ colorScheme });
    await page.goto('/');
    const h1 = page.locator('h1');
    await expect(h1).toBeVisible();

    const actual = await page.evaluate(() => getComputedStyle(document.body, '::selection').backgroundColor);
    expect(actual).toBe(expected);

    const overridden = await page.evaluate((theme) => {
      document.documentElement.dataset.theme = theme;
      const bg = getComputedStyle(document.body, '::selection').backgroundColor;
      delete document.documentElement.dataset.theme;
      return bg;
    }, oppositeTheme);
    expect(overridden).toBe(oppositeExpected);

    for (const [name, size] of [['desktop', { width: 1280, height: 800 }], ['phone', { width: 390, height: 844 }]]) {
      await page.setViewportSize(size);
      await page.evaluate(() => {
        const heading = document.querySelector('h1');
        const range = document.createRange();
        range.selectNodeContents(heading);
        const sel = window.getSelection();
        sel.removeAllRanges();
        sel.addRange(range);
      });
      await page.screenshot({ path: test.info().outputPath(`selection-${colorScheme}-${name}.png`) });
    }
  }
});
