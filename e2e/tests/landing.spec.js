// The introduction page at /, and the app at /app/.
const { test, expect } = require('./fixtures');

test('the introduction page leads to the app', async ({ page }) => {
  await page.goto('/');
  await expect(page.getByRole('heading', { name: /You pay\.\s*It's written down\./ })).toBeVisible();
  await expect(page.getByRole('list', { name: 'Where records come from' })).toContainText('Transit IC cards');
  await page.getByRole('link', { name: 'Get started' }).first().click();
  await expect(page).toHaveURL(/\/app\/$/);
  await expect(page.getByRole('heading', { name: 'Sign in' })).toBeVisible();
});

test('payments arrive as notifications and become records, and the story follows the scroll', async ({ page }) => {
  for (const [name, size] of [['phone', { width: 390, height: 844 }], ['desktop', { width: 1280, height: 800 }]]) {
    await page.setViewportSize(size);
    await page.goto('/');
    // The hero plays the day from empty: a notification, then its record on top.
    const records = page.locator('.feed .record');
    await expect(records).toHaveCount(3);
    await expect(page.locator('.heads .notice.show')).toHaveCount(1);
    await expect(page.locator('.heads .notice.show')).toContainText('支払いを受け付けました');
    await expect(records.nth(0)).not.toHaveClass(/\bout\b/);
    await expect(records.nth(0)).toContainText('Eating out');
    await expect(page.locator('#day-net')).toHaveText('-¥660');
    await expect(records.nth(1)).not.toHaveClass(/\bout\b/, { timeout: 5000 });
    await expect(records.nth(1)).toContainText('Convenience stores');
    await page.screenshot({ path: test.info().outputPath(`${name}-hero.png`) });

    // Category tiles hold their icon in the middle.
    // Measured in one frame: records slide while they're filed.
    const offsets = await page.locator('.feed .cat-tile').evaluateAll((tiles) => tiles.map((tile) => {
      const box = tile.getBoundingClientRect();
      const icon = tile.querySelector('svg').getBoundingClientRect();
      return [icon.x + icon.width / 2 - (box.x + box.width / 2), icon.y + icon.height / 2 - (box.y + box.height / 2)];
    }));
    expect(offsets).toHaveLength(3);
    for (const [dx, dy] of offsets) {
      expect(Math.abs(dx)).toBeLessThanOrEqual(1);
      expect(Math.abs(dy)).toBeLessThanOrEqual(1);
    }

    // How it works: the picture shows the step in view.
    const steps = page.locator('.story-step');
    const panels = page.locator('.stage-panel');
    await expect(steps).toHaveCount(4);
    for (const i of [1, 3]) {
      await steps.nth(i).evaluate((el) => el.scrollIntoView({ block: 'center' }));
      await expect(steps.nth(i)).toHaveClass(/\bon\b/);
      await expect(panels.nth(i)).toHaveClass(/\bon\b/);
      await expect(page.locator('.stage-panel.on')).toHaveCount(1);
      await page.waitForTimeout(1200); // let the picture settle for the screenshot
      await page.screenshot({ path: test.info().outputPath(`${name}-story-${i + 1}.png`) });
    }

    // Each section rises in as it arrives.
    const close = page.getByRole('heading', { name: /Start with\s*one card\./ });
    await close.scrollIntoViewIfNeeded();
    await expect(close).toHaveClass(/\bin\b/);
    await expect(close).toBeVisible();
  }
});

test('with reduced motion nothing waits to be revealed, and the day shows whole', async ({ page }) => {
  await page.emulateMedia({ reducedMotion: 'reduce' });
  await page.goto('/');
  await expect(page.locator('html')).not.toHaveClass(/motion/);
  await expect(page.locator('.landing-close h2')).toHaveCSS('opacity', '1');
  await expect(page.locator('.feed .record.out')).toHaveCount(0);
  await expect(page.locator('.heads .notice.show')).toHaveCount(0);
  await expect(page.locator('#day-net')).toHaveText('-¥6,072');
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
