import { expect, test, type Page } from '@playwright/test';

/**
 * TEC-18 (D123): every view of the four roles and the public pages, at six window widths, against the real
 * application with the `dev` seed. It only reads: it never creates or changes data.
 * - No horizontal overflow at any width (WCAG 2.2, 1.4.10 Reflow).
 * - The content never goes past the maximum width of its type (form 960, data 1280, board 1440, plus the two
 *   page gutters), and at 1920 px it reaches it, centered.
 * - No label is cut: no text with an ellipsis that does not fit and no floating label wider than its field.
 * - A sticky table header stays right under the header of the shell, never under it nor over it.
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
/** The maximum width of each type of page (`--re-layout-*` plus 2 × `--re-page-gutter`, 24 px). */
const MAX_WIDTH: Record<string, number> = {
  form: 960 + 48,
  data: 1280 + 48,
  board: 1440 + 48,
};

type Route = readonly [name: string, path: string];

interface Measure {
  layout: string | null;
  mainWidth: number;
  overflow: number;
  cut: string[];
}

interface StickyHeader {
  thTop: number;
  headerBottom: number;
  covered: boolean;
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
    const visible = (element: Element): boolean => {
      const box = element.getBoundingClientRect();
      const style = getComputedStyle(element);
      return (
        box.width > 0 && box.height > 0 && style.visibility !== 'hidden' && style.display !== 'none'
      );
    };
    const doc = document.documentElement;
    const content = document.querySelector('mat-sidenav-content');
    const main = document.querySelector('main.page');
    const cut: string[] = [];
    // A text with an ellipsis that does not fit
    for (const element of Array.from(document.body.querySelectorAll('*'))) {
      if (!visible(element) || element.children.length > 2) {
        continue;
      }
      const text = (element.textContent ?? '').trim();
      if (
        text &&
        getComputedStyle(element).textOverflow === 'ellipsis' &&
        element.scrollWidth > element.clientWidth + 1
      ) {
        cut.push(text.slice(0, 40));
      }
    }
    // A floating label wider than its field (the field clips it, with or without an ellipsis)
    for (const label of Array.from(document.querySelectorAll('.mdc-floating-label'))) {
      const wrapper = label.closest('.mat-mdc-text-field-wrapper');
      if (!visible(label) || !wrapper) {
        continue;
      }
      const range = document.createRange();
      range.selectNodeContents(label);
      if (range.getBoundingClientRect().right > wrapper.getBoundingClientRect().right - 2) {
        cut.push(`label: ${(label.textContent ?? '').trim().slice(0, 40)}`);
      }
    }
    return {
      layout: main
        ? (Array.from(main.classList)
            .find((name) => name.startsWith('layout-'))
            ?.slice('layout-'.length) ?? null)
        : null,
      mainWidth: main ? Math.round(main.getBoundingClientRect().width) : 0,
      overflow: Math.max(
        doc.scrollWidth - doc.clientWidth,
        content ? content.scrollWidth - content.clientWidth : 0,
      ),
      cut: [...new Set(cut)],
    };
  });
}

/** Scrolls the first long table under the header of the shell and reads where its header row sits. */
async function stickyHeader(page: Page): Promise<StickyHeader | null> {
  return page.evaluate(async () => {
    const content = document.querySelector('mat-sidenav-content');
    const th = document.querySelector('main.page table thead th');
    const table = th?.closest('table');
    if (!content || !th || !table || content.scrollHeight <= content.clientHeight) {
      return null;
    }
    if (table.getBoundingClientRect().height < 200) {
      return null;
    }
    content.scrollTop =
      table.getBoundingClientRect().top -
      content.getBoundingClientRect().top +
      content.scrollTop +
      120;
    await new Promise((resolve) => setTimeout(resolve, 200));
    const header = document.querySelector('mat-sidenav-content header');
    const headerBottom = header ? header.getBoundingClientRect().bottom : 0;
    const tableBox = table.getBoundingClientRect();
    const thTop = th.getBoundingClientRect().top;
    const hit = document.elementFromPoint(th.getBoundingClientRect().left + 10, thTop + 4);
    content.scrollTop = 0;
    // The page could not scroll the table under the header, or the table already ended
    if (tableBox.top > headerBottom || tableBox.bottom < headerBottom + 40) {
      return null;
    }
    return {
      thTop: Math.round(thTop),
      headerBottom: Math.round(headerBottom),
      covered: hit ? !th.contains(hit) && !hit.contains(th) : true,
    };
  });
}

async function checkRoutes(page: Page, routes: readonly Route[]): Promise<void> {
  for (const width of WIDTHS) {
    await page.setViewportSize({ width, height: HEIGHTS[width] });
    for (const [name, path] of routes) {
      await page.goto(path);
      await settle(page);
      const where = `${name} (${path}) at ${width} px`;
      const result = await measure(page);
      expect.soft(result.overflow, `${where} overflows horizontally`).toBe(0);
      expect.soft(result.cut, `${where} cuts labels`).toEqual([]);
      const maxWidth = result.layout ? MAX_WIDTH[result.layout] : undefined;
      if (maxWidth) {
        expect
          .soft(result.mainWidth, `${where} is wider than its type`)
          .toBeLessThanOrEqual(maxWidth);
        if (width === 1920) {
          expect
            .soft(result.mainWidth, `${where} does not reach the width of its type`)
            .toBe(maxWidth);
        }
      }
      if (width >= 840) {
        const sticky = await stickyHeader(page);
        if (sticky) {
          expect.soft(sticky.covered, `${where}: the table header is covered`).toBe(false);
          expect
            .soft(
              Math.abs(sticky.thTop - sticky.headerBottom),
              `${where}: the table header is not under the header`,
            )
            .toBeLessThanOrEqual(2);
        }
      }
    }
  }
}

test.describe('layout standard', () => {
  test('public pages', async ({ page }) => {
    await checkRoutes(page, [
      ['login', '/login'],
      ['privacy-notice', '/privacy-notice'],
      ['forgot-password', '/olvide-contrasena'],
      ['activate', '/activar-cuenta?token=sin-enlace'],
      ['reset-password', '/restablecer-contrasena?token=sin-enlace'],
      ['confirm-email', '/confirmar-correo?token=sin-enlace'],
    ]);
  });

  test.describe('signed in', () => {
    test.skip(
      !SEED_PASSWORD,
      'Defina E2E_SEED_PASSWORD con la contraseña de las cuentas del seed.',
    );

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
});
