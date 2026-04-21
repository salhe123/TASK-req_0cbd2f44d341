import { test, expect } from '@playwright/test';

/**
 * Full no-mock user journey driven through the real Angular SPA, rendered
 * by a real browser against the live backend JAR. Exercises:
 *   - routing redirect when unauthenticated
 *   - real form submission
 *   - error messaging on wrong credentials
 *   - successful login → projects list render
 *   - logout + session cookie clear + redirect back to /login
 *   - session persistence across a hard reload
 */

const ADMIN = { username: 'admin', password: 'admin' };

test.describe('SPA auth flow', () => {

  test.beforeEach(async ({ context }) => {
    await context.clearCookies();
  });

  test('root URL redirects unauthenticated user to /login', async ({ page }) => {
    await page.goto('/');
    await expect(page).toHaveURL(/\/login$/);
    await expect(page.getByTestId('login-username')).toBeVisible();
    await expect(page.getByTestId('login-password')).toBeVisible();
    await expect(page.getByTestId('login-submit')).toBeVisible();
  });

  test('wrong credentials surface an accessible error alert', async ({ page }) => {
    // Use a fresh nonexistent username each run so we never drift the real
    // admin account's failed-attempts counter.
    const stranger = `no-such-user-${Date.now()}`;
    await page.goto('/login');
    await page.getByTestId('login-username').fill(stranger);
    await page.getByTestId('login-password').fill('definitely-wrong');
    await page.getByTestId('login-submit').click();

    const error = page.getByTestId('login-error');
    await expect(error).toBeVisible();
    await expect(error).toContainText(/incorrect|invalid/i);
    // Must not navigate away on failure.
    await expect(page).toHaveURL(/\/login$/);
  });

  test('valid credentials navigate to /projects and render the nav badge', async ({ page }) => {
    await page.goto('/login');
    await page.getByTestId('login-username').fill(ADMIN.username);
    await page.getByTestId('login-password').fill(ADMIN.password);
    await page.getByTestId('login-submit').click();

    await expect(page).toHaveURL(/\/projects$/);
    const badge = page.getByTestId('nav-user');
    await expect(badge).toBeVisible();
    await expect(badge).toContainText(ADMIN.username);
    await expect(badge).toContainText('ADMIN');
    // Logout control is exposed after login.
    await expect(page.getByTestId('nav-logout')).toBeVisible();
  });

  test('logout clears the session and returns to /login', async ({ page }) => {
    await page.goto('/login');
    await page.getByTestId('login-username').fill(ADMIN.username);
    await page.getByTestId('login-password').fill(ADMIN.password);
    await page.getByTestId('login-submit').click();
    await expect(page).toHaveURL(/\/projects$/);

    await page.getByTestId('nav-logout').click();
    await expect(page).toHaveURL(/\/login$/);
    await expect(page.getByTestId('nav-guest')).toBeVisible();

    // Deep-linking to /projects after logout must redirect back to /login.
    await page.goto('/projects');
    await expect(page).toHaveURL(/\/login$/);
  });

  test('session survives a hard browser reload', async ({ page, context }) => {
    await page.goto('/login');
    await page.getByTestId('login-username').fill(ADMIN.username);
    await page.getByTestId('login-password').fill(ADMIN.password);
    await page.getByTestId('login-submit').click();
    await expect(page).toHaveURL(/\/projects$/);

    await page.reload();
    // After reload the guard re-hydrates via /api/auth/session → should stay
    // on /projects without re-prompting for credentials.
    await expect(page).toHaveURL(/\/projects$/);
    await expect(page.getByTestId('nav-user')).toContainText(ADMIN.username);

    // Direct session-only cookie API validation: VIEWER_SESSION remains set.
    const cookies = await context.cookies();
    expect(cookies.some(c => c.name === 'VIEWER_SESSION')).toBe(true);
    expect(cookies.some(c => c.name === 'XSRF-TOKEN')).toBe(true);
  });

  test('deep link to unknown SPA route falls back to /projects (logged in)', async ({ page }) => {
    await page.goto('/login');
    await page.getByTestId('login-username').fill(ADMIN.username);
    await page.getByTestId('login-password').fill(ADMIN.password);
    await page.getByTestId('login-submit').click();
    await expect(page).toHaveURL(/\/projects$/);

    await page.goto('/some/unknown/route');
    await expect(page).toHaveURL(/\/projects$/);
  });
});
