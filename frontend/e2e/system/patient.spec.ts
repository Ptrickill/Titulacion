import { PORTAL_INSTRUCTION } from '../support/clinic';
import { CONSENT_SUBJECT, linkOf } from '../support/mailbox';
import { logIn } from '../support/pages';
import { newPassword } from '../support/people';
import { covers, expect, test } from '../support/test';

test.describe('Paciente', () => {
  test(
    'con un solo correo acepta el consentimiento, crea su contraseña e ingresa',
    covers('Paciente', 'CP-01'),
    async ({ page, clinic }) => {
      const patient = await clinic.registeredPatient();
      const password = newPassword();
      const link = linkOf(await clinic.mail.receive(patient.email, CONSENT_SUBJECT));

      await page.goto(link);
      await expect(page.getByText(`Hola, ${patient.firstName}.`)).toBeVisible();
      // The token leaves the address bar as soon as the page opens
      await expect(page).not.toHaveURL(/token=/);
      const next = page.getByRole('button', { name: 'Siguiente' });
      await next.click();
      await expect(next).toBeDisabled();
      await page
        .getByRole('checkbox', { name: /Leí y acepto el tratamiento de mis datos/ })
        .check();
      await next.click();
      await page.getByLabel('Contraseña', { exact: true }).fill(password);
      await page.getByLabel('Confirmar contraseña').fill(password);
      await page.getByRole('button', { name: 'Aceptar y crear mi acceso' }).click();
      await page.getByRole('link', { name: 'Ir a iniciar sesión' }).click();

      await logIn(page, { email: patient.email, password });
      await expect(page).toHaveURL(/\/patient$/);
      expect(await clinic.mail.subjects(patient.email)).toEqual([CONSENT_SUBJECT]);

      await page.goto(link);
      await expect(page.getByRole('alert')).toContainText('El enlace no es válido o ya venció');
    },
  );

  test(
    've su tratamiento, sus sesiones, las indicaciones, el mapa del dolor y sus citas',
    covers('Paciente', 'CP-09'),
    async ({ page, clinic }) => {
      const [physiotherapist, patient] = await Promise.all([
        clinic.physiotherapist(),
        clinic.patient(),
      ]);
      const treatment = await clinic.treatment(physiotherapist, patient);
      await clinic.session(physiotherapist, treatment, 4);
      const appointment = await clinic.appointment(physiotherapist.staffId, patient.id);

      await logIn(page, patient);
      await expect(page.getByText(physiotherapist.fullName).first()).toBeVisible();
      await expect(page.locator('app-treatment-progress-card')).toContainText('10%');
      await expect(page.locator('app-therapist-instruction-card')).toContainText(
        PORTAL_INSTRUCTION,
      );
      await expect(page.getByRole('table', { name: 'Sesiones del tratamiento' })).toContainText(
        'Terapia manual',
      );
      await expect(page.getByRole('region', { name: 'Mapa del dolor' })).toContainText(
        'Columna lumbar',
      );
      await expect(page.getByRole('region', { name: 'Mis próximas citas' })).toContainText(
        appointment.start,
      );
      // The internal notes of the session never reach the portal
      await expect(page.getByText('Nota interna sintética.')).toHaveCount(0);
    },
  );

  test(
    'no puede ver el tratamiento de otro paciente',
    covers('Paciente', 'CP-09'),
    async ({ page, clinic }) => {
      const [physiotherapist, own, other] = await Promise.all([
        clinic.physiotherapist(),
        clinic.patient(),
        clinic.patient(),
      ]);
      const [ownTreatment, otherTreatment] = [
        await clinic.treatment(physiotherapist, own),
        await clinic.treatment(physiotherapist, other),
      ];
      // The page asks for the treatment of another patient, as someone who changes the id by hand
      await page.route(`**/api/portal/treatments/${ownTreatment}/**`, (route) =>
        route.continue({
          url: route.request().url().replace(`/${ownTreatment}/`, `/${otherTreatment}/`),
        }),
      );
      const rejected = page.waitForResponse((response) => response.status() === 403);
      await logIn(page, own);
      expect(await (await rejected).json()).toMatchObject({
        detail: 'No tiene acceso a ese tratamiento.',
      });
      await expect(page.getByRole('heading', { name: 'Acceso denegado' })).toBeVisible();
      await expect(page.getByText(other.fullName)).toHaveCount(0);
    },
  );
});
