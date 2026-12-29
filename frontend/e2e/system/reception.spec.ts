import type { Locator, Page } from '@playwright/test';
import type { Clinic } from '../support/clinic';
import { ACTIVATION_SUBJECT, codeOf, CONSENT_SUBJECT } from '../support/mailbox';
import { choose, logIn, openSection, search } from '../support/pages';
import { ADDRESS, newPerson, wrongNationalId } from '../support/people';
import { weeksUntil } from '../support/quito';
import { covers, expect, test } from '../support/test';

async function openRegistration(page: Page, clinic: Clinic): Promise<Locator> {
  await logIn(page, await clinic.reception());
  await openSection(page, 'Registro de Pacientes');
  await page.getByRole('button', { name: 'Registrar paciente' }).click();
  const form = page.getByRole('dialog');
  await expect(form.getByLabel('Cédula', { exact: true })).toBeVisible();
  return form;
}

test.describe('Recepción', () => {
  test(
    'desde su inicio ve las citas de hoy y los indicadores, y registra a un paciente',
    covers('Recepción'),
    async ({ page, clinic }) => {
      await clinic.registeredPatient();
      await logIn(page, await clinic.reception());

      const indicators = page.getByRole('region', { name: 'Indicadores de los pacientes' });
      await expect(indicators).toContainText(/Pacientes registrados\s*[1-9]/);
      const today = page.getByRole('region', { name: 'Citas de hoy' });
      // The appointments of today of the seed, or none on a Sunday
      await expect(
        today
          .getByRole('listitem')
          .first()
          .or(today.getByText(/^No hay/)),
      ).toBeVisible();
      await page.getByRole('button', { name: 'Registrar paciente' }).click();
      await expect(page.getByRole('dialog').getByRole('textbox', { name: 'Cédula' })).toBeVisible();
    },
  );

  test(
    'registra a un paciente, acepta el consentimiento con el código y crea su acceso',
    covers('Recepción', 'CP-04'),
    async ({ page, clinic }) => {
      const person = newPerson();
      const form = await openRegistration(page, clinic);
      const next = form.getByRole('button', { name: 'Siguiente' });

      await test.step('Registro en cuatro pasos', async () => {
        await form.getByRole('textbox', { name: 'Cédula' }).fill(person.nationalId);
        await expect(form.getByLabel('N.º de historia clínica')).toHaveValue(person.nationalId);
        // At once, while the national ID is still being checked: the form waits and goes on by itself
        await next.click();

        await form.getByLabel('Nombres').fill(person.firstName);
        await form.getByLabel('Apellidos').fill(person.lastName);
        await form.getByRole('textbox', { name: 'Fecha de nacimiento' }).fill('20/03/1985');
        await choose(form, 'Sexo', 'Masculino');
        await form.getByLabel('Teléfono').fill(person.phone);
        await form.getByLabel('Correo electrónico').fill(person.email);
        await choose(form, 'Provincia', 'Pichincha');
        await choose(form, 'Cantón', 'Distrito Metropolitano de Quito');
        await choose(form, 'Parroquia', 'Conocoto');
        await form.getByLabel('Calle principal').fill(ADDRESS.mainStreet);
        await form.getByLabel('Calle secundaria').fill(ADDRESS.crossStreet);
        await form.getByLabel('Referencia').fill(ADDRESS.reference);
        await next.click();

        await search(form, 'Ocupación', 'docente', 'Docente');
        await choose(form, 'Nivel de instrucción', 'Superior');
        await form
          .getByRole('radiogroup', { name: '¿Tiene seguro de salud?' })
          .getByRole('radio', { name: 'No' })
          .click();
        await next.click();

        await form.getByRole('button', { name: 'Registrar', exact: true }).click();
        await expect(page.getByRole('heading', { name: person.fullName })).toBeVisible();
      });

      await test.step('Consentimiento con el código del correo', async () => {
        const code = codeOf(await clinic.mail.receive(person.email, CONSENT_SUBJECT));
        await page.getByRole('button', { name: 'Aceptar con el código' }).click();
        const dialog = page.getByRole('dialog', { name: 'Aceptar con el código' });
        await expect(dialog.getByRole('checkbox', { name: /^Tratamiento de datos/ })).toBeChecked();
        await dialog.getByLabel('Código del correo').fill(code);
        await dialog.getByRole('button', { name: 'Aceptar consentimientos' }).click();
        await expect(dialog).toBeHidden();
        await expect(
          page.getByRole('list', { name: 'Consentimientos del paciente' }).getByText('Vigente'),
        ).toBeVisible();
      });

      await test.step('Acceso al portal', async () => {
        await page.getByRole('button', { name: 'Crear acceso al portal' }).click();
        const dialog = page.getByRole('dialog', { name: 'Crear acceso al portal' });
        await expect(dialog).toContainText(person.email);
        await dialog.getByRole('button', { name: 'Crear acceso' }).click();
        await expect(page.getByText('Pendiente de activación').first()).toBeVisible();
        await clinic.mail.receive(person.email, ACTIVATION_SUBJECT);
      });
    },
  );

  test(
    'rechaza una cédula con el dígito verificador equivocado',
    covers('Recepción', 'CP-04'),
    async ({ page, clinic }) => {
      const form = await openRegistration(page, clinic);
      await form.getByRole('textbox', { name: 'Cédula' }).fill(wrongNationalId());
      await form.getByRole('button', { name: 'Siguiente' }).click();
      await expect(form.getByText(/dígito verificador/)).toBeVisible();
      await expect(form.getByLabel('Nombres')).toBeHidden();
    },
  );

  test(
    'rechaza una cédula registrada y ofrece la ficha existente',
    covers('Recepción', 'CP-05'),
    async ({ page, clinic }) => {
      const registered = await clinic.registeredPatient();
      const form = await openRegistration(page, clinic);
      await form.getByRole('textbox', { name: 'Cédula' }).fill(registered.nationalId);
      // Also when "Siguiente" is pressed before the check ends
      await form.getByRole('button', { name: 'Siguiente' }).click();
      await expect(form.getByRole('alert')).toContainText(
        'Ya existe un paciente registrado con esta cédula',
      );
      await form.getByRole('button', { name: 'Siguiente' }).click();
      await expect(form.getByLabel('Nombres')).toBeHidden();
      await form.getByRole('link', { name: 'Ver registro existente' }).click();
      await expect(page.getByRole('heading', { name: registered.fullName })).toBeVisible();
    },
  );

  test('agenda, reprograma y cancela una cita', covers('Recepción'), async ({ page, clinic }) => {
    const [physiotherapist, patient] = await Promise.all([
      clinic.physiotherapist(),
      clinic.patient(),
    ]);
    // The last day of the two weeks always has free times, even on a Sunday night or at the end of a month
    const { date } = (await clinic.freeSlots(physiotherapist.staffId)).at(-1)!;
    await logIn(page, await clinic.reception());
    await openSection(page, 'Agenda');

    await test.step('Agendar', async () => {
      await page.getByRole('button', { name: 'Agendar cita' }).click();
      const dialog = page.getByRole('dialog', { name: 'Agendar cita' });
      await search(dialog, 'Paciente', patient.nationalId, new RegExp(patient.lastName));
      await dialog.getByRole('radio', { name: 'Evaluación inicial' }).click();
      await choose(dialog, 'Fisioterapeuta', physiotherapist.fullName);
      await dialog
        .getByRole('listbox', { name: /^Espacios libres del / })
        .last()
        .getByRole('option')
        .first()
        .click();
      await dialog.getByRole('button', { name: 'Agendar cita' }).click();
      await expect(page.getByText(/^Cita agendada para el /)).toBeVisible();
    });

    await choose(page, 'Fisioterapeuta', physiotherapist.fullName);
    for (let week = weeksUntil(date); week > 0; week--) {
      const loaded = page.waitForResponse('**/api/appointments/agenda?*');
      await page.getByRole('button', { name: 'Semana siguiente' }).click();
      await loaded;
    }
    const appointment = page.getByRole('article').filter({ hasText: patient.fullName });
    const actions = page.getByRole('button', {
      name: `Acciones de la cita de ${patient.fullName}`,
    });
    await expect(appointment).toContainText('Agendada');

    await test.step('Reprogramar', async () => {
      await actions.click();
      await page.getByRole('menuitem', { name: 'Reprogramar' }).click();
      const free = page.getByRole('button', { name: /^Mover la cita al / }).last();
      const [, time] = /a las (\d\d:\d\d)/.exec((await free.getAttribute('aria-label'))!)!;
      await free.click();
      await page
        .getByRole('dialog', { name: 'Reprogramar cita' })
        .getByRole('button', { name: 'Reprogramar' })
        .click();
      await expect(page.getByText(/^Cita reprogramada para el /)).toContainText(time);
      await expect(appointment).toHaveCount(1);
      await expect(appointment).toContainText(time);
    });

    await test.step('Cancelar', async () => {
      await actions.click();
      await page.getByRole('menuitem', { name: 'Cancelar cita' }).click();
      await page.getByRole('dialog').getByRole('button', { name: 'Cancelar cita' }).click();
      await expect(page.getByText(`Se canceló la cita de ${patient.fullName}.`)).toBeVisible();
      await expect(appointment).toBeHidden();
    });
  });
});
