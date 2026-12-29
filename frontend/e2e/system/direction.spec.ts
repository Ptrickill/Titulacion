import { readFile } from 'node:fs/promises';
import { inflateSync } from 'node:zlib';
import { ACTIVATION_SUBJECT, linkOf } from '../support/mailbox';
import { choose, logIn, logOut, openSection } from '../support/pages';
import { ADDRESS, newPassword, newPerson } from '../support/people';
import { quitoDate } from '../support/quito';
import { covers, expect, test } from '../support/test';

/** The content of the pages of a PDF of the application: compressed streams with the standard fonts. */
function textOf(pdf: Buffer): string {
  return [...pdf.toString('latin1').matchAll(/<<([^>]*)>>\s*stream\r?\n/g)]
    .filter((stream) => stream[1].includes('/FlateDecode'))
    .map((stream) => inflateSync(pdf.subarray(stream.index + stream[0].length)).toString('latin1'))
    .join('\n');
}

test.describe('Dirección', () => {
  test(
    'registra a un fisioterapeuta, edita su horario y él activa su cuenta con las condiciones',
    covers('Dirección'),
    async ({ page, clinic }) => {
      const person = newPerson();
      const password = newPassword();
      await logIn(page, await clinic.direction());

      await test.step('Registro del personal', async () => {
        await openSection(page, 'Gestión de Personal');
        await page.getByRole('button', { name: 'Registrar personal' }).click();
        const form = page.getByRole('dialog');
        const next = form.getByRole('button', { name: 'Siguiente' });
        await form.getByRole('radio', { name: 'Fisioterapeuta' }).click();
        await next.click();
        await form.getByRole('textbox', { name: 'Cédula' }).fill(person.nationalId);
        await next.click();
        await form.getByLabel('Nombres').fill(person.firstName);
        await form.getByLabel('Apellidos').fill(person.lastName);
        await form.getByRole('textbox', { name: 'Fecha de nacimiento' }).fill('14/05/1990');
        await choose(form, 'Sexo', 'Femenino');
        await form.getByLabel('Teléfono').fill(person.phone);
        await form.getByLabel('Correo electrónico').fill(person.email);
        await choose(form, 'Provincia', 'Pichincha');
        await choose(form, 'Cantón', 'Distrito Metropolitano de Quito');
        await choose(form, 'Parroquia', 'Conocoto');
        await form.getByLabel('Calle principal').fill(ADDRESS.mainStreet);
        await form.getByLabel('Calle secundaria').fill(ADDRESS.crossStreet);
        await form.getByLabel('Referencia').fill(ADDRESS.reference);
        await next.click();
        await form.getByRole('button', { name: 'Registrar', exact: true }).click();
        await expect(page.getByRole('heading', { name: person.fullName })).toBeVisible();
      });

      await test.step('Horario', async () => {
        await page.getByRole('button', { name: 'Editar horario' }).click();
        const dialog = page.getByRole('dialog', { name: /horario/i });
        await dialog.getByRole('button', { name: 'Agregar franja' }).click();
        await choose(dialog, 'Día', 'Martes');
        await dialog.getByLabel('Desde').fill('09:00');
        await dialog.getByLabel('Hasta').fill('13:00');
        await dialog.getByRole('button', { name: 'Guardar horario' }).click();
        await expect(dialog).toBeHidden();
        await expect(page.locator('app-weekly-schedule')).toContainText(/09:00\s*–\s*13:00/);
      });
      await logOut(page);

      await test.step('Activación con las condiciones de uso', async () => {
        await page.goto(linkOf(await clinic.mail.receive(person.email, ACTIVATION_SUBJECT)));
        const activate = page.getByRole('button', { name: 'Activar cuenta' });
        await expect(activate).toBeDisabled();
        await page.getByRole('checkbox', { name: /Leí y acepto las condiciones de uso/ }).check();
        await page.getByLabel('Contraseña nueva').fill(password);
        await page.getByLabel('Confirmar contraseña').fill(password);
        await activate.click();
        await page.getByRole('link', { name: 'Ir a iniciar sesión' }).click();
        await logIn(page, { email: person.email, password });
        await expect(page).toHaveURL(/\/physio$/);
      });
    },
  );

  test(
    'reasigna al responsable de un tratamiento activo y él lo recibe con su historial',
    covers('Dirección', 'CP-20'),
    async ({ page, clinic }) => {
      const [current, other, patient] = await Promise.all([
        clinic.physiotherapist(),
        clinic.physiotherapist(),
        clinic.patient(),
      ]);
      const treatment = await clinic.treatment(current, patient);
      await logIn(page, await clinic.direction());
      await openSection(page, 'Horarios y asignaciones');

      // The list has no search: the treatment may be on another page
      const row = page.getByRole('row').filter({ hasText: patient.fullName });
      const nextPage = page.getByRole('button', { name: 'Página siguiente' });
      const table = page.getByRole('table', { name: 'Tratamientos activos para asignar' });
      await expect(table.getByRole('row').nth(1)).toBeVisible();
      while (!(await row.isVisible()) && (await nextPage.isEnabled())) {
        const loaded = page.waitForResponse('**/api/operations/treatments?*');
        await nextPage.click();
        await loaded;
        await expect(page.getByRole('progressbar')).toBeHidden();
      }
      await expect(row).toContainText(current.fullName);
      await row.getByRole('button', { name: /^Reasignar el tratamiento de / }).click();

      const dialog = page.getByRole('dialog', { name: 'Reasignar fisioterapeuta' });
      await dialog.getByRole('radio', { name: new RegExp(other.fullName) }).check();
      await dialog.getByRole('button', { name: 'Reasignar' }).click();
      await expect(page.getByText(`Responsable actualizado: ${other.fullName}.`)).toBeVisible();
      await logOut(page);

      // The new one finds the patient among the assigned ones; the previous assignment is kept
      await logIn(page, other);
      await openSection(page, 'Mis Pacientes');
      await expect(page.getByRole('row').filter({ hasText: patient.fullName })).toBeVisible();
      await page.goto(`/physio/patients/${patient.id}/treatments/${treatment}/plan`);
      const responsibles = page
        .getByRole('region', { name: 'Historial de responsables' })
        .getByRole('listitem');
      await expect(responsibles).toHaveCount(2);
      await expect(responsibles.filter({ hasText: 'Vigente' })).toContainText(other.fullName);
      await expect(responsibles.filter({ hasText: current.fullName })).not.toContainText('Vigente');
    },
  );

  test(
    'filtra los reportes por fisioterapeuta y descarga el PDF con el mismo resultado',
    covers('Dirección', 'CP-10'),
    async ({ page, clinic }) => {
      const [physiotherapist, patient, other, otherPatient] = await Promise.all([
        clinic.physiotherapist(),
        clinic.patient(),
        clinic.physiotherapist(),
        clinic.patient(),
      ]);
      const [treatment] = await Promise.all([
        clinic.treatment(physiotherapist, patient),
        clinic.treatment(other, otherPatient),
      ]);
      await clinic.session(physiotherapist, treatment, 4);
      await logIn(page, await clinic.direction());

      await choose(page, 'Fisioterapeuta responsable', physiotherapist.fullName);
      await choose(page, 'Estado del tratamiento', 'Activo');
      await expect(page.getByRole('heading', { name: 'Tratamientos (1)' })).toBeVisible();
      await expect(page.getByRole('row').filter({ hasText: patient.fullName })).toBeVisible();
      await expect(page.getByRole('region', { name: 'Indicadores' })).toContainText('1 realizada');

      const today = quitoDate();
      const download = page.waitForEvent('download');
      await page.getByRole('button', { name: 'Exportar informe operativo' }).click();
      const file = await download;
      // Two dates only if the day changes in Quito while it downloads
      expect([today, quitoDate()].map((day) => `informe-operativo-${day}.pdf`)).toContain(
        file.suggestedFilename(),
      );
      const content = await readFile(await file.path());
      expect(content.subarray(0, 5).toString()).toBe('%PDF-');
      const report = textOf(content);
      expect(report).toContain('Tratamientos \\(1\\)');
      expect(report).toContain(patient.lastName.split(' ')[0]);
      expect(report).not.toContain(otherPatient.lastName.split(' ')[0]);
    },
  );
});
