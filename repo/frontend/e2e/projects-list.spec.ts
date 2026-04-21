import { test, expect } from '@playwright/test';

/**
 * Drives the projects list UI against a freshly created project on the live
 * backend, confirming that the API payload renders through the Angular
 * component with the expected DOM shape.
 */

const ADMIN = { username: 'admin', password: 'admin' };

async function login(page: import('@playwright/test').Page) {
  await page.goto('/login');
  await page.getByTestId('login-username').fill(ADMIN.username);
  await page.getByTestId('login-password').fill(ADMIN.password);
  await page.getByTestId('login-submit').click();
  await expect(page).toHaveURL(/\/projects$/);
}

async function adminApi(
  page: import('@playwright/test').Page,
  method: 'POST' | 'DELETE',
  path: string,
  body?: unknown
) {
  const cookies = await page.context().cookies();
  const csrf = cookies.find(c => c.name === 'XSRF-TOKEN')?.value ?? '';
  const res = await page.request.fetch(path, {
    method,
    headers: { 'X-XSRF-TOKEN': csrf, 'Content-Type': 'application/json' },
    data: body ? JSON.stringify(body) : undefined
  });
  return res;
}

test.describe('Projects list SPA render', () => {

  test.beforeEach(async ({ context }) => {
    await context.clearCookies();
  });

  test('renders a newly created project as a list item', async ({ page }) => {
    await login(page);

    const name = `E2E-UI-${Date.now()}`;
    const createRes = await adminApi(page, 'POST', '/api/projects', { name });
    expect(createRes.status()).toBe(201);
    const created = await createRes.json();

    await page.goto('/projects');
    const list = page.getByTestId('projects-list');
    await expect(list).toBeVisible();

    const item = list.locator(`li[data-project-id="${created.id}"]`);
    await expect(item).toHaveCount(1);
    await expect(item).toContainText(name);

    // Cleanup so the test is hermetic against a shared backend.
    const deleteRes = await adminApi(page, 'DELETE', `/api/projects/${created.id}`);
    expect(deleteRes.status()).toBe(204);
  });

  test('renders empty state when admin has no projects', async ({ page }) => {
    await login(page);

    // Wipe every project we can see so the list is empty.
    const listRes = await page.request.get('/api/projects');
    const existing = await listRes.json();
    for (const p of existing) {
      await adminApi(page, 'DELETE', `/api/projects/${p.id}`);
    }

    await page.goto('/projects');
    await expect(page.getByTestId('projects-empty')).toBeVisible();
    await expect(page.getByTestId('projects-list')).toHaveCount(0);
  });
});
