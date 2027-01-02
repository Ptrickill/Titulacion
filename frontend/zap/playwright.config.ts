import { defineConfig, devices } from '@playwright/test';

/**
 * PRU-04 (RHE-64): what zap/run.mjs asks Playwright for, one project at a time. It never keeps videos, traces nor
 * screenshots: they would have the sessions.
 */
export default defineConfig({
  testDir: './tests',
  // An error leaves the text of the page here: the folder is removed with the application
  outputDir: '../zap-results/work/playwright',
  workers: 1,
  retries: 0,
  forbidOnly: !!process.env['CI'],
  timeout: 10 * 60_000,
  expect: { timeout: 15_000 },
  reporter: [['list']],
  use: {
    ...devices['Desktop Chrome'],
    viewport: { width: 1366, height: 768 },
    locale: 'es-EC',
    timezoneId: 'America/Guayaquil',
    actionTimeout: 20_000,
    video: 'off',
    trace: 'off',
    screenshot: 'off',
  },
  projects: ['prepare', 'walk', 'access', 'stored'].map((name) => ({
    name,
    testMatch: `${name}.spec.ts`,
  })),
});
