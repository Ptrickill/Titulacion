import type { Page } from '@playwright/test';
import type { Account } from '../../e2e/support/clinic';
import type { Role, World } from './world';

/** Every page of the application, by the role that opens it. A new route goes here too. */
export const PUBLIC_PAGES = [
  '/login',
  '/olvide-contrasena',
  '/activar-cuenta?token=ejemplo',
  '/restablecer-contrasena?token=ejemplo',
  '/confirmar-correo?token=ejemplo',
  '/consentimiento?token=ejemplo',
  '/privacy-notice',
];

export function pagesOf(role: Role, world: World): string[] {
  const record = `/physio/patients/${world.patientId}`;
  const treatment = `${record}/treatments/${world.treatmentId}`;
  const pages: Record<Role, string[]> = {
    ADMINISTRATOR: [
      '/admin',
      '/admin/patients',
      `/admin/patients/${world.patientId}`,
      '/admin/agenda',
      '/admin/equipment',
      '/admin/audit',
      '/admin/my-data',
    ],
    PHYSIOTHERAPIST: [
      '/physio',
      '/physio/agenda',
      '/physio/agenda?tab=schedule',
      '/physio/patients',
      '/physio/equipment',
      '/physio/my-data',
      `${record}/clinical-record`,
      `${record}/clinical-record/edit`,
      `/physio/patients/${world.newRecordPatientId}/clinical-record/new`,
      ...[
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
      ].map((tab) => `${treatment}/${tab}`),
    ],
    PATIENT: ['/patient', '/patient/my-data'],
    OPERATIONS_DIRECTOR: [
      '/director/reports',
      '/director/staff',
      `/director/staff/${world.staffId}`,
      '/director/schedules',
      '/director/equipment',
      '/director/data-requests',
      '/director/audit',
      '/director/my-data',
    ],
  };
  return pages[role];
}

export async function signIn(page: Page, { email, password }: Account): Promise<void> {
  await page.goto('/login');
  await page.locator('#login-email').fill(email);
  await page.locator('#login-password').fill(password);
  await page.getByRole('button', { name: 'Ingresar al sistema' }).click();
  await page.waitForURL((url) => url.pathname !== '/login', { timeout: 30_000 });
}

/** The fonts are on the internet, which this application cannot reach. */
export async function withoutFonts(page: Page): Promise<void> {
  await page.route(/fonts\.(googleapis|gstatic)\.com/, (route) => route.abort());
}

export async function open(page: Page, path: string): Promise<void> {
  await page.goto(path);
  await page.waitForLoadState('networkidle', { timeout: 15_000 }).catch(() => undefined);
}
