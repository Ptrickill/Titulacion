import { defineConfig } from '@playwright/test';

/**
 * TEC-18: end-to-end checks of the layout standard (docs/frontend/estandar-de-diseno.md).
 *
 * They run locally only (`npm run e2e:layout`) against a running application with the `dev` seed,
 * never with a mocked API, and join the CI with the Playwright work of sprint 6.
 * - E2E_BASE_URL: the frontend to check (default http://localhost:4200).
 * - E2E_SEED_PASSWORD: the password of the seed accounts (DEV_SEED_PASSWORD of that backend).
 */
export default defineConfig({
  testDir: './e2e',
  fullyParallel: true,
  reporter: 'list',
  timeout: 10 * 60 * 1000,
  use: {
    baseURL: process.env['E2E_BASE_URL'] ?? 'http://localhost:4200',
    channel: 'chrome',
    locale: 'es-EC',
    timezoneId: 'America/Guayaquil',
  },
});
