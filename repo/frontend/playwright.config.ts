import { defineConfig, devices } from '@playwright/test';

/**
 * Real browser E2E driven by Playwright against the running api container.
 * The baseURL points at the same JAR that serves the SPA + backend, so the
 * tests exercise the full frontend/backend boundary with no mocks.
 */
export default defineConfig({
  testDir: './e2e',
  fullyParallel: false,
  retries: 1,
  timeout: 30_000,
  expect: { timeout: 7_000 },
  use: {
    baseURL: process.env['PLAYWRIGHT_BASE_URL'] ?? 'http://api:8080',
    trace: 'retain-on-failure',
    screenshot: 'only-on-failure',
    headless: true
  },
  projects: [
    {
      name: 'chromium',
      use: { ...devices['Desktop Chrome'] }
    }
  ]
});
