import { linkOf, RESET_SUBJECT } from '../support/mailbox';
import { logIn, logOut, pretendRole, submitLogin, userMenu } from '../support/pages';
import { newPassword } from '../support/people';
import { covers, expect, test } from '../support/test';

const WRONG_CREDENTIALS = 'Correo o contraseña incorrectos';

test.describe('Ingreso y acceso por rol', () => {
  test(
    'la recepción ingresa y llega a su área',
    covers('Recepción', 'CP-01'),
    async ({ page, clinic }) => {
      await logIn(page, await clinic.reception());
      await expect(page).toHaveURL(/\/admin$/);
      await expect(page.getByRole('link', { name: 'Registro de Pacientes' })).toBeVisible();
    },
  );

  test(
    'la dirección ingresa y llega a su área',
    covers('Dirección', 'CP-01'),
    async ({ page, clinic }) => {
      await logIn(page, await clinic.direction());
      await expect(page).toHaveURL(/\/director\/reports$/);
      await expect(page.getByRole('link', { name: 'Gestión de Personal' })).toBeVisible();
    },
  );

  test(
    'el fisioterapeuta ingresa y llega a su área',
    covers('Fisioterapeuta', 'CP-01'),
    async ({ page, clinic }) => {
      await logIn(page, await clinic.physiotherapist());
      await expect(page).toHaveURL(/\/physio$/);
      await expect(page.getByRole('link', { name: 'Mis Pacientes' }).first()).toBeVisible();
    },
  );

  test(
    'el paciente ingresa y llega a su área',
    covers('Paciente', 'CP-01'),
    async ({ page, clinic }) => {
      await logIn(page, await clinic.patient());
      await expect(page).toHaveURL(/\/patient$/);
      await expect(page.getByRole('link', { name: 'Mi Tratamiento' })).toBeVisible();
    },
  );

  test(
    'cinco intentos fallidos bloquean la cuenta, también con la contraseña correcta',
    covers('Todos', 'CP-02'),
    async ({ page, clinic }) => {
      const account = await clinic.physiotherapist();
      await page.goto('/login');
      for (let attempt = 1; attempt <= 5; attempt++) {
        const answer = page.waitForResponse('**/api/auth/login');
        await submitLogin(page, account.email, newPassword());
        expect((await answer).status(), `intento ${attempt}`).toBe(401);
        await expect(page.getByRole('alert')).toBeVisible();
      }
      const answer = page.waitForResponse('**/api/auth/login');
      await submitLogin(page, account.email, account.password);
      expect((await answer).status(), 'con la contraseña correcta').toBe(401);
      await expect(page.getByRole('alert')).toContainText('la cuenta está bloqueada temporalmente');
      await expect(userMenu(page)).toBeHidden();
    },
  );

  test(
    'cada rol vuelve a su área al abrir la de otro',
    covers('Todos', 'CP-03'),
    async ({ page, clinic }) => {
      const visits = [
        { account: await clinic.patient(), other: '/physio/patients', home: /\/patient$/ },
        { account: await clinic.physiotherapist(), other: '/director/staff', home: /\/physio$/ },
        { account: await clinic.reception(), other: '/physio/patients', home: /\/admin$/ },
        { account: await clinic.direction(), other: '/admin/patients', home: /\/director/ },
      ];
      for (const { account, other, home } of visits) {
        await logIn(page, account);
        await page.goto(other);
        await expect(page.getByText('No tiene acceso a esa sección.')).toBeVisible();
        await expect(page).toHaveURL(home);
        await logOut(page);
      }
    },
  );

  test(
    'la API rechaza con 403 a quien altera su rol en el navegador',
    covers('Fisioterapeuta', 'CP-03'),
    async ({ page, clinic }) => {
      await logIn(page, await clinic.physiotherapist());
      await pretendRole(page, 'OPERATIONS_DIRECTOR');
      const rejected = page.waitForResponse((response) => response.status() === 403);
      await page.goto('/director/staff');
      expect((await rejected).url()).toContain('/api/staff');
      await expect(page.getByRole('heading', { name: 'Acceso denegado' })).toBeVisible();
    },
  );

  test(
    'quien olvidó su contraseña define otra desde el correo',
    covers('Todos'),
    async ({ page, clinic }) => {
      const account = await clinic.physiotherapist();
      const password = newPassword();
      await page.goto('/login');
      await page.getByRole('link', { name: '¿Olvidó su contraseña?' }).click();
      // The sign-in has a field with the same label
      await expect(page.getByRole('heading', { name: '¿Olvidó su contraseña?' })).toBeVisible();
      await page.getByLabel('Correo electrónico').fill(account.email);
      await page.getByRole('button', { name: 'Enviar enlace' }).click();
      await expect(page.locator('main')).toContainText(
        'recibirá en unos minutos un enlace para restablecer la contraseña',
      );

      await page.goto(linkOf(await clinic.mail.receive(account.email, RESET_SUBJECT)));
      await page.getByLabel('Contraseña nueva').fill(password);
      await page.getByLabel('Confirmar contraseña').fill(password);
      await page.locator('form').getByRole('button').last().click();
      await page.getByRole('link', { name: 'Ir a iniciar sesión' }).click();

      await submitLogin(page, account.email, account.password);
      await expect(page.getByRole('alert')).toContainText(WRONG_CREDENTIALS);
      await logIn(page, { ...account, password });
      await expect(page).toHaveURL(/\/physio$/);
    },
  );
});
