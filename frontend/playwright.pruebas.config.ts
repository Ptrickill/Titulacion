import { defineConfig } from '@playwright/test';

/**
 * PRU-01 (RHE-60): a check by hand of the deployed environment `pruebas` (`npm run e2e:pruebas`). It only reads. The
 * accounts are real ones of that environment, so nothing that could show their password is kept: no trace, video,
 * screenshot nor HTML report.
 */
export default defineConfig({
  testDir: './e2e/pruebas',
  globalSetup: './e2e/pruebas/wake-up.ts',
  outputDir: './test-results/pruebas',
  // One at a time: the free backend has a tenth of a CPU
  workers: 1,
  timeout: 3 * 60_000,
  expect: { timeout: 60_000 },
  reporter: 'list',
  use: {
    baseURL: process.env['E2E_PRUEBAS_URL'] ?? 'https://pruebas.rehabeliteec.com',
    locale: 'es-EC',
    timezoneId: 'America/Guayaquil',
    trace: 'off',
    video: 'off',
    screenshot: 'off',
  },
});
