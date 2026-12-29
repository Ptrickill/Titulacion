import { expect, test, type Page } from '@playwright/test';

/**
 * The deployed environment `pruebas`, only reading: the browser lets no request through but the reads and the sign-in,
 * so nothing is created and no email leaves. A sign-in and the reads of clinical data stay in the audit log, as always.
 */
const ROLES = [
  { name: 'recepción', variable: 'E2E_RECEPTION', home: /\/admin$/ },
  { name: 'fisioterapeuta', variable: 'E2E_PHYSIOTHERAPIST', home: /\/physio$/ },
  { name: 'paciente', variable: 'E2E_PATIENT', home: /\/patient$/ },
  { name: 'dirección', variable: 'E2E_DIRECTION', home: /\/director\/reports$/ },
];

test.beforeEach(async ({ page }) => {
  await page.route('**/*', (route) => {
    const request = route.request();
    const signIn = request.method() === 'POST' && request.url().endsWith('/api/auth/login');
    return request.method() === 'GET' || signIn ? route.continue() : route.abort();
  });
});

test('la página de ingreso abre', async ({ page }) => {
  await page.goto('/login');
  await expect(page.getByRole('button', { name: 'Ingresar al sistema' })).toBeVisible();
});

test('el aviso de privacidad abre', async ({ page }) => {
  await page.goto('/privacy-notice');
  await expect(page.getByRole('heading', { level: 1 })).toContainText(/privacidad/i);
  await expect(page.getByText(/Versión/i).first()).toBeVisible();
});

for (const { name, variable, home } of ROLES) {
  test(`${name}: ingresa y abre su inicio`, async ({ page }) => {
    const email = process.env[`${variable}_EMAIL`];
    const password = process.env[`${variable}_PASSWORD`];
    test.skip(!email || !password, `Faltan ${variable}_EMAIL y ${variable}_PASSWORD`);

    await page.goto('/login');
    await type(page, 'Correo electrónico', email!);
    await type(page, 'Contraseña', password!);
    const answer = page.waitForResponse('**/api/auth/login');
    await page.getByRole('button', { name: 'Ingresar al sistema' }).click();
    const response = await answer;
    expect(response.status(), 'respuesta del ingreso').toBe(200);
    const { staffTermsPending } = (await response.json()) as { staffTermsPending?: boolean };
    expect(
      staffTermsPending ?? false,
      'la cuenta tiene pendientes las condiciones del personal: acéptelas a mano primero',
    ).toBe(false);

    await expect(page).toHaveURL(home);
    const review = page.getByRole('dialog', { name: 'Revise sus datos personales' });
    const menu = page.getByRole('button', { name: /^Menú de / });
    await expect(review.or(menu).first()).toBeVisible();
    // The page behind the dialog is hidden from the roles; a dialog that opens later is closed all the same
    await page.addLocatorHandler(review, () =>
      review.getByRole('button', { name: 'Más tarde' }).click(),
    );
    await expect(menu).toBeVisible();
    await expect(page.getByRole('main')).toBeVisible();
    // The page finished reading its data (the storage card of the reports always shows its own bar)
    await expect(page.getByRole('progressbar', { name: /^Cargando/ })).toHaveCount(0);
    await expect(page.getByText(/^No se pud/)).toHaveCount(0);
  });
}

/** Types without leaving the value in the error of a field that does not appear. */
async function type(page: Page, label: string, value: string): Promise<void> {
  const field = page.getByLabel(label, { exact: true });
  await expect(field).toBeEditable();
  await field.fill(value).catch(() => {
    throw new Error(`No se pudo escribir en "${label}"`);
  });
}
