import { expect, type Locator, type Page } from '@playwright/test';

/** Steps that several flows repeat, as a person does them: by role and label, waiting for what is on the screen. */

const SESSION_KEY = 'rehab-elite.session';

/** Types the credentials and presses the button, without expecting how it ends. */
export async function submitLogin(page: Page, email: string, password: string): Promise<void> {
  await page.getByLabel('Correo electrónico').fill(email);
  await page.getByLabel('Contraseña', { exact: true }).fill(password);
  await page.getByRole('button', { name: 'Ingresar al sistema' }).click();
}

/**
 * Signs in and waits for the home of the role. The review of the personal data is offered on every sign-in until it is
 * done (MEJ-20): it is left for later, as the dialog allows.
 */
export async function logIn(
  page: Page,
  account: { email: string; password: string },
): Promise<void> {
  if (!page.url().endsWith('/login')) {
    await page.goto('/login');
  }
  const personalData = page.waitForResponse(
    (response) =>
      response.url().endsWith('/personal-data') && response.request().method() === 'GET',
  );
  await submitLogin(page, account.email, account.password);
  const { reviewPending } = (await (await personalData).json()) as { reviewPending: boolean };
  if (reviewPending) {
    const review = page.getByRole('dialog', { name: 'Revise sus datos personales' });
    await review.getByRole('button', { name: 'Más tarde' }).click();
    await expect(review).toBeHidden();
  }
  await expect(userMenu(page)).toBeVisible();
}

export async function logOut(page: Page): Promise<void> {
  await userMenu(page).click();
  await page.getByRole('menuitem', { name: 'Cerrar sesión' }).click();
  await expect(page.getByRole('button', { name: 'Ingresar al sistema' })).toBeVisible();
}

export function userMenu(page: Page): Locator {
  return page.getByRole('button', { name: /^Menú de / });
}

export async function openSection(page: Page, name: string): Promise<void> {
  await page
    .getByRole('navigation', { name: 'Menú principal' })
    .getByRole('link', { name })
    .click();
}

/** Chooses an option of a mat-select. */
export async function choose(scope: Page | Locator, label: string, option: string): Promise<void> {
  const page = 'page' in scope ? scope.page() : scope;
  await scope.getByRole('combobox', { name: label }).click();
  const chosen = page.getByRole('option', { name: option, exact: true });
  await chosen.click();
  await expect(chosen).toBeHidden();
}

/** Types in an autocomplete and chooses the option that contains a text. */
export async function search(
  scope: Page | Locator,
  label: string | RegExp,
  text: string,
  option: string | RegExp,
): Promise<void> {
  const page = 'page' in scope ? scope.page() : scope;
  await scope.getByRole('combobox', { name: label }).fill(text);
  await page.getByRole('option', { name: option }).click();
}

/**
 * Types a value that the form checks with the server (a national ID or an email already registered) and waits for the
 * answer: until then the form does not go to the next step.
 */
export async function fillChecked(page: Page, field: Locator, value: string): Promise<void> {
  const checked = page.waitForResponse((response) =>
    decodeURIComponent(response.url()).endsWith(`=${value}`),
  );
  await field.fill(value);
  await checked;
}

/** The role of the session kept by the browser; the server never trusts it. */
export async function pretendRole(page: Page, role: string): Promise<void> {
  await page.evaluate(
    ([key, value]) => {
      const session = JSON.parse(sessionStorage.getItem(key)!);
      session.user.role = value;
      sessionStorage.setItem(key, JSON.stringify(session));
    },
    [SESSION_KEY, role],
  );
}
