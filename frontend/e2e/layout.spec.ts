import { expect, test, type Page } from '@playwright/test';

/**
 * TEC-18 (D123): every view of the four roles, at six window widths, against the real application
 * with the `dev` seed. It only reads: it never creates or changes data.
 * - No horizontal overflow at any width (WCAG 2.2, 1.4.10 Reflow).
 * - At 1920 px, a `data` or `board` view uses at least 1300 px of width.
 */

const SEED_PASSWORD = process.env['E2E_SEED_PASSWORD'] ?? '';
const WIDTHS = [390, 768, 1024, 1366, 1568, 1920] as const;
const HEIGHTS: Record<(typeof WIDTHS)[number], number> = {
  390: 844,
  768: 1024,
  1024: 768,
  1366: 768,
  1568: 900,
  1920: 1080,
};
const MIN_WIDE_WIDTH = 1300;

type Route = readonly [name: string, path: string];

interface Measure {
  layout: string | null;
  mainWidth: number;
  overflow: number;
}

async function logIn(page: Page, email: string): Promise<void> {
  await page.setViewportSize({ width: 1366, height: 768 });
  await page.goto('/login');
  await page.locator('#login-email').fill(email);
  await page.locator('#login-password').fill(SEED_PASSWORD);
  await page.getByRole('button', { name: 'Ingresar al sistema' }).click();
  await page.waitForURL((url) => url.pathname !== '/login');
}

/** Reads the API with the session token, to find the ids of the seed. */
async function api<T>(page: Page, path: string): Promise<T> {
  return page.evaluate(async (url) => {
    const session = sessionStorage.getItem('rehab-elite.session');
    const token = session ? (JSON.parse(session) as { token: string }).token : '';
    const response = await fetch(url, { headers: { Authorization: `Bearer ${token}` } });
    if (!response.ok) {
      throw new Error(`GET ${url} answered ${response.status}`);
    }
    return response.json();
  }, path) as Promise<T>;
}

async function settle(page: Page): Promise<void> {
  await page.waitForLoadState('networkidle').catch(() => undefined);
  await page.evaluate(() => document.fonts.ready);
  await page.waitForTimeout(500);
}

async function measure(page: Page): Promise<Measure> {
  return page.evaluate(() => {
    const doc = document.documentElement;
    const content = document.querySelector('mat-sidenav-content');
    const main = document.querySelector('main.page');
    const layout = main
      ? (Array.from(main.classList)
          .find((name) => name.startsWith('layout-'))
          ?.slice('layout-'.length) ?? null)
      : null;
    return {
      layout,
      mainWidth: main ? Math.round(main.getBoundingClientRect().width) : 0,
      overflow: Math.max(
        doc.scrollWidth - doc.clientWidth,
        content ? content.scrollWidth - content.clientWidth : 0,
      ),
    };
  });
}

async function checkRoutes(page: Page, routes: readonly Route[]): Promise<void> {
  for (const width of WIDTHS) {
    await page.setViewportSize({ width, height: HEIGHTS[width] });
    for (const [name, path] of routes) {
      await page.goto(path);
      await settle(page);
      const result = await measure(page);
      expect
        .soft(result.overflow, `${name} (${path}) overflows horizontally at ${width} px`)
        .toBe(0);
      if (width === 1920 && (result.layout === 'data' || result.layout === 'board')) {
        expect
          .soft(result.mainWidth, `${name} (${path}) is too narrow at 1920 px`)
          .toBeGreaterThanOrEqual(MIN_WIDE_WIDTH);
      }
    }
  }
}

test.describe('layout standard', () => {
  test.skip(!SEED_PASSWORD, 'Defina E2E_SEED_PASSWORD con la contraseña de las cuentas del seed.');

  test('reception', async ({ page }) => {
    await logIn(page, 'recepcion@dev-seed.rehabelite.test');
    const people = await api<{ content: { id: number; type: string }[] }>(
      page,
      '/api/people?size=50',
    );
    const patient = people.content.find((person) => person.type === 'PATIENT');
    const routes: Route[] = [
      ['home', '/admin'],
      ['patients', '/admin/patients'],
      ['agenda', '/admin/agenda'],
      ['equipment', '/admin/equipment'],
      ['audit', '/admin/audit'],
    ];
    if (patient) {
      routes.push(['patient-detail', `/admin/patients/${patient.id}`]);
    }
    await checkRoutes(page, routes);
  });

  test('operations director', async ({ page }) => {
    await logIn(page, 'direccion@dev-seed.rehabelite.test');
    const staff = await api<{ content: { id: number; role: string }[] }>(
      page,
      '/api/staff?size=50',
    );
    const physiotherapist = staff.content.find((person) => person.role === 'PHYSIOTHERAPIST');
    const routes: Route[] = [
      ['reports', '/director/reports'],
      ['staff', '/director/staff'],
      ['schedules', '/director/schedules'],
      ['equipment', '/director/equipment'],
      ['data-requests', '/director/data-requests'],
      ['audit', '/director/audit'],
    ];
    if (physiotherapist) {
      routes.push(['staff-detail', `/director/staff/${physiotherapist.id}`]);
    }
    await checkRoutes(page, routes);
  });

  test('physiotherapist', async ({ page }) => {
    await logIn(page, 'fisio.andrade@dev-seed.rehabelite.test');
    const patients = await api<{
      content: {
        id: number;
        clinicalRecordId: number | null;
        currentTreatment: { id: number } | null;
      }[];
    }>(page, '/api/physio/patients?size=50&assignedToMe=false');
    const routes: Route[] = [
      ['home', '/physio'],
      ['agenda', '/physio/agenda'],
      ['my-schedule', '/physio/agenda?tab=schedule'],
      ['patients', '/physio/patients'],
      ['equipment', '/physio/equipment'],
    ];
    const withTreatment = patients.content.find((patient) => patient.currentTreatment);
    if (withTreatment?.currentTreatment) {
      const record = `/physio/patients/${withTreatment.id}/treatments/${withTreatment.currentTreatment.id}`;
      for (const tab of [
        'summary',
        'plan',
        'assessment',
        'reassessment',
        'body-chart',
        'exams',
        'ai-summaries',
        'timeline',
        'sessions',
        'sessions/new',
      ]) {
        routes.push([`record-${tab}`, `${record}/${tab}`]);
      }
      routes.push(
        ['clinical-record-view', `/physio/patients/${withTreatment.id}/clinical-record`],
        ['clinical-record-edit', `/physio/patients/${withTreatment.id}/clinical-record/edit`],
      );
    }
    const withoutRecord = patients.content.find((patient) => !patient.clinicalRecordId);
    if (withoutRecord) {
      routes.push([
        'clinical-record-new',
        `/physio/patients/${withoutRecord.id}/clinical-record/new`,
      ]);
    }
    await checkRoutes(page, routes);
  });

  test('patient portal', async ({ page }) => {
    await logIn(page, 'paciente.ortiz@dev-seed.rehabelite.test');
    await checkRoutes(page, [['dashboard', '/patient']]);
  });
});
