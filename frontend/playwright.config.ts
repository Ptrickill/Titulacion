import { existsSync, readdirSync, readFileSync } from 'node:fs';
import { join } from 'node:path';
import { defineConfig, devices, type PlaywrightTestConfig } from '@playwright/test';

/**
 * PRU-01 (RHE-60): the system tests against a real, disposable application (`npm run e2e`, e2e/stack/run.mjs), never
 * with a mocked API. The runner gives the addresses and the generated password of the seed accounts:
 * - E2E_BASE_URL: the frontend.
 * - E2E_MAIL_URL: the API of Mailpit.
 * - E2E_SEED_PASSWORD: the password of the seed accounts.
 *
 * After `npm run e2e:up` they are read from the file it leaves, so `npx playwright test` works on its own. The layout
 * check of TEC-18 is one more project; it only needs the first and the last variable, so it can also run against a
 * development server (`npm run e2e:layout`).
 */
const stateFile = join(__dirname, 'node_modules', '.cache', 'rehab-elite-e2e.json');
if (!process.env['E2E_BASE_URL'] && existsSync(stateFile)) {
  Object.assign(process.env, JSON.parse(readFileSync(stateFile, 'utf8')));
}

const inCi = !!process.env['CI'];

/**
 * Edge: the installed browser. A Windows without the Edge application still has its engine (EdgeCore, which other
 * programs of Windows use), the same msedge.exe under another folder.
 */
function edge(): PlaywrightTestConfig['use'] {
  const programs = process.env['ProgramFiles(x86)'];
  if (!programs || existsSync(join(programs, 'Microsoft/Edge/Application/msedge.exe'))) {
    return { channel: 'msedge' };
  }
  const core = join(programs, 'Microsoft/EdgeCore');
  const version = existsSync(core)
    ? readdirSync(core)
        .filter((name) => existsSync(join(core, name, 'msedge.exe')))
        .sort((a, b) => a.localeCompare(b, undefined, { numeric: true }))
        .at(-1)
    : undefined;
  return version
    ? { launchOptions: { executablePath: join(core, version, 'msedge.exe') } }
    : { channel: 'msedge' };
}

const system = { testDir: './e2e/system' };
const desktop = { viewport: { width: 1366, height: 768 } };

export default defineConfig({
  outputDir: './test-results/output',
  globalSetup: './e2e/support/global-setup.ts',
  fullyParallel: true,
  forbidOnly: inCi,
  // One retry, only in the CI: a test that needs it is reported as flaky, never hidden (e2e/stack/report.mjs)
  retries: inCi ? 1 : 0,
  workers: inCi ? 3 : 4,
  timeout: 120_000,
  expect: { timeout: 15_000 },
  reporter: [
    ['list'],
    ['html', { open: 'never' }],
    ['json', { outputFile: 'test-results/results.json' }],
  ],
  use: {
    baseURL: process.env['E2E_BASE_URL'] ?? 'http://localhost:4200',
    locale: 'es-EC',
    timezoneId: 'America/Guayaquil',
    actionTimeout: 20_000,
    video: 'on',
    trace: 'retain-on-failure',
  },
  projects: [
    { name: 'chromium', ...system, use: { ...devices['Desktop Chrome'], ...desktop } },
    { name: 'firefox', ...system, use: { ...devices['Desktop Firefox'], ...desktop } },
    { name: 'msedge', ...system, use: { ...devices['Desktop Edge'], ...desktop, ...edge() } },
    // The engine of Safari, not Safari itself: it approximates it
    { name: 'webkit', ...system, use: { ...devices['Desktop Safari'], ...desktop } },
    {
      name: 'layout',
      testDir: './e2e',
      testMatch: 'layout.spec.ts',
      timeout: 10 * 60_000,
      use: { video: 'off', trace: 'off' },
    },
  ],
});
