import type { Page } from '@playwright/test';
import { choose, logIn, logOut, openSection, search } from '../support/pages';
import { quitoDate, shown, weeksUntil } from '../support/quito';
import { covers, expect, test } from '../support/test';

/** With this diagnosis the local stand-in of the AI service answers as an outage (e2e/stack/fake-anthropic.mjs). */
const OUTAGE_DIAGNOSIS = 'M79.7';

/** A synthetic image of one pixel. */
const PNG = Buffer.from(
  'iVBORw0KGgoAAAANSUhEUgAAAAEAAAABCAYAAAAfFcSJAAAADUlEQVR42mNk+M9QDwADhgGAWjR9awAAAABJRU5ErkJggg==',
  'base64',
);

const recordOf = (patientId: number, treatmentId: number, tab: string) =>
  `/physio/patients/${patientId}/treatments/${treatmentId}/${tab}`;

/** Fills the SOAP form that is open and saves it. */
async function registerSession(page: Page, type: string): Promise<void> {
  await page.getByLabel('Tipo de sesión / intervención').fill(type);
  await choose(page, 'EVA del día (0–10)', '4 - Dolor moderado');
  await page
    .getByRole('radiogroup', { name: 'Comparado con la sesión anterior' })
    .getByRole('radio', { name: 'Mejor' })
    .click();
  await page
    .getByRole('radiogroup', { name: 'Tolerancia a la sesión' })
    .getByRole('radio', { name: 'Buena' })
    .click();
  await choose(page, 'Respuesta (estado de evolución)', 'En mejoría');
  await page
    .getByLabel('Nota de la respuesta (uso interno)')
    .fill('Nota sintética de la respuesta.');
  await page
    .getByRole('listbox', { name: 'Intervenciones aplicadas' })
    .getByRole('option', { name: 'Terapia manual', exact: true })
    .click();
  await page.getByRole('button', { name: 'Agregar ejercicio' }).click();
  await choose(page.getByRole('group', { name: 'Ejercicio 1' }), 'Ejercicio', 'Puente de glúteos');
  await page
    .getByLabel(/^Nota de los ejercicios e indicaciones/)
    .fill('Caminar veinte minutos al día.');
  await page.getByRole('button', { name: 'Registrar sesión' }).click();
  await expect(
    page.getByRole('table', { name: 'Sesiones del tratamiento' }).getByRole('row', { name: type }),
  ).toBeVisible();
}

/** The last part of the assessment, with a diagnosis that only the full ICD-10 list has. */
async function completePlan(page: Page): Promise<void> {
  const plan = page.getByRole('tabpanel', { name: 'Diagnóstico y plan' });
  await search(plan, /CIE-10/, 'miositis intersticial', /M60\.1/);
  await choose(plan, 'Severidad', 'Moderada');
  await plan.getByLabel('Sesiones estimadas').fill('8');
  await plan
    .getByRole('listbox', { name: 'Intervenciones previstas' })
    .getByRole('option', { name: 'Terapia manual', exact: true })
    .click();
  await plan.getByRole('button', { name: 'Guardar diagnóstico y plan' }).click();
  await expect(page.getByText('Plan guardado.')).toBeVisible();
}

test.describe('Fisioterapeuta', () => {
  test(
    'crea el historial, completa la valoración, registra una sesión SOAP y ve la línea de tiempo',
    covers('Fisioterapeuta', 'CP-07', 'CP-08'),
    async ({ page, clinic }) => {
      const [physiotherapist, patient] = await Promise.all([
        clinic.physiotherapist(),
        clinic.patient(),
      ]);
      // The record around it has tabs with the same names
      const assessment = page.locator('app-assessment-page');
      await logIn(page, physiotherapist);

      await test.step('Historial', async () => {
        await openSection(page, 'Mis Pacientes');
        await page.getByRole('radio', { name: 'Todos' }).click();
        await page
          .getByRole('searchbox', { name: 'Buscar por nombres o cédula' })
          .fill(patient.nationalId);
        await page.getByRole('link', { name: `Crear historial de ${patient.fullName}` }).click();
        await page.getByLabel('Motivo de consulta').fill('Dolor lumbar sintético');
        await page
          .locator('form')
          .getByRole('button', { name: /Crear|Guardar/ })
          .click();
        await expect(page.getByText(/^En valoración\./)).toBeVisible();
      });

      await test.step('Mapa del dolor', async () => {
        await assessment.getByRole('tab', { name: 'Mapa del dolor' }).click();
        await page.getByLabel('Buscar zona').fill('columna lumbar');
        await page
          .getByRole('region', { name: 'Lista de zonas' })
          .getByRole('button', { name: /Columna lumbar/ })
          .click();
        await page.getByRole('button', { name: 'Guardar mapa' }).click();
        await expect(page.getByText('Mapa del dolor guardado.')).toBeVisible();
      });

      await test.step('Diagnóstico de la CIE-10 completa y plan', async () => {
        await assessment.getByRole('tab', { name: 'Diagnóstico y plan' }).click();
        await completePlan(page);
        await expect(page.getByText(/^En valoración\./)).toBeHidden();
      });

      await test.step('Sesión SOAP', async () => {
        await page.getByRole('link', { name: 'Registrar sesión' }).click();
        await registerSession(page, 'Movilización lumbar');
        // The number and the responsible physiotherapist are set by the server
        const session = page.getByRole('row', { name: 'Movilización lumbar' });
        await expect(session.getByRole('cell').first()).toHaveText('N.º 1');
        await expect(session).toContainText(physiotherapist.fullName);
      });

      await test.step('Línea de tiempo', async () => {
        await page.getByRole('tab', { name: 'Sesiones y línea de tiempo' }).click();
        const session = page
          .getByRole('list', { name: 'Sesiones en orden cronológico' })
          .getByRole('article', { name: 'Sesión 1' });
        await expect(session).toContainText('Movilización lumbar');
        await expect(session).toContainText('Caminar veinte minutos al día.');
        await expect(page.getByRole('heading', { name: 'Curva de EVA por sesión' })).toBeVisible();
      });
    },
  );

  test(
    'registra un examen y adjunta su imagen',
    covers('Fisioterapeuta'),
    async ({ page, clinic }) => {
      const [physiotherapist, patient] = await Promise.all([
        clinic.physiotherapist(),
        clinic.patient(),
      ]);
      const treatment = await clinic.treatment(physiotherapist, patient);
      await logIn(page, physiotherapist);
      await page.goto(recordOf(patient.id, treatment, 'exams'));

      await page.getByRole('button', { name: 'Registrar examen' }).first().click();
      const dialog = page.getByRole('dialog', { name: 'Registrar examen' });
      await choose(dialog, 'Tipo de examen', 'Radiografía');
      await dialog.getByRole('textbox', { name: 'Fecha del examen' }).fill(shown(quitoDate()));
      await dialog.getByLabel('Hallazgos (opcional)').fill('Hallazgo sintético.');
      await dialog.getByRole('button', { name: 'Registrar' }).click();
      await expect(dialog).toBeHidden();

      await page
        .getByLabel('Adjuntar archivos a Radiografía')
        .setInputFiles({ name: 'radiografia.png', mimeType: 'image/png', buffer: PNG });
      await expect(
        page.getByRole('list', { name: 'Archivos de Radiografía' }).getByText('radiografia.png'),
      ).toBeVisible();
      await page.getByRole('button', { name: 'Ver radiografia.png' }).click();
      const image = page.getByRole('dialog').getByRole('img').last();
      await expect(image).toBeVisible();
      // Decoded by the browser: the stored file is a real image
      await expect
        .poll(() => image.evaluate((element) => (element as HTMLImageElement).naturalWidth))
        .toBe(1);
    },
  );

  test(
    'genera un resumen de IA y lo valida',
    covers('Fisioterapeuta', 'CP-11'),
    async ({ page, clinic }) => {
      const [physiotherapist, patient] = await Promise.all([
        clinic.physiotherapist(),
        clinic.patient(),
      ]);
      const treatment = await clinic.treatment(physiotherapist, patient);
      await clinic.session(physiotherapist, treatment, 4);
      await logIn(page, physiotherapist);
      await page.goto(recordOf(patient.id, treatment, 'ai-summaries'));

      await page.getByRole('button', { name: 'Generar resumen' }).click();
      const summary = page.getByRole('article', { name: /^Resumen del / });
      await expect(summary).toContainText('Pendiente de validación');
      await expect(summary).toContainText('Calculado por el sistema');
      await summary.getByRole('button', { name: 'Validar' }).click();
      await page
        .getByRole('dialog', { name: 'Validar el resumen' })
        .getByRole('button', { name: 'Validar' })
        .click();
      await expect(
        page.getByText('Resumen validado y anexado a la historia clínica.'),
      ).toBeVisible();
      await expect(summary).toContainText(`Validado por ${physiotherapist.fullName}`);
    },
  );

  test(
    'con la IA caída ve el aviso y sigue registrando sesiones',
    covers('Fisioterapeuta', 'CP-12'),
    async ({ page, clinic }) => {
      const [physiotherapist, patient] = await Promise.all([
        clinic.physiotherapist(),
        clinic.patient(),
      ]);
      const treatment = await clinic.treatment(physiotherapist, patient, OUTAGE_DIAGNOSIS);
      await clinic.session(physiotherapist, treatment, 5);
      await logIn(page, physiotherapist);
      await page.goto(recordOf(patient.id, treatment, 'ai-summaries'));

      await page.getByRole('button', { name: 'Generar resumen' }).click();
      await expect(
        page.getByText('El asistente de IA no está disponible en este momento. Intente más tarde.'),
      ).toBeVisible();
      await expect(page.getByRole('article', { name: /^Resumen del / })).toHaveCount(0);

      await page.getByRole('link', { name: 'Registrar sesión' }).click();
      await registerSession(page, 'Sesión sin asistente');
    },
  );

  test(
    'la valoración rechaza una EVA fuera de 0 a 10 y cero sesiones',
    covers('Fisioterapeuta', 'CP-06'),
    async ({ page, clinic }) => {
      const [physiotherapist, patient] = await Promise.all([
        clinic.physiotherapist(),
        clinic.patient(),
      ]);
      const treatment = await clinic.treatmentInAssessment(physiotherapist, patient);
      const assessment = page.locator('app-assessment-page');
      await logIn(page, physiotherapist);
      await page.goto(recordOf(patient.id, treatment, 'assessment'));

      await test.step('La EVA no sale de 0 a 10', async () => {
        await assessment.getByRole('tab', { name: 'Mapa del dolor' }).click();
        await page
          .getByRole('region', { name: 'Lista de zonas' })
          .getByRole('button', { name: /Columna lumbar/ })
          .click();
        const score = page.getByRole('region', { name: /^Zona: / }).getByRole('slider');
        await score.press('End');
        await score.press('ArrowRight');
        await expect(score).toHaveValue('10');
        await score.press('Home');
        await score.press('ArrowLeft');
        await expect(score).toHaveValue('0');
        for (const intensity of [-1, 11]) {
          const { status } = await clinic.answer(
            physiotherapist,
            'put',
            `/api/treatments/${treatment}/initial-assessment/pain-map`,
            { zones: [{ zone: 'LUMBAR_SPINE', intensity }] },
          );
          expect(status, `EVA ${intensity}`).toBe(400);
        }
      });

      await test.step('Las sesiones estimadas empiezan en 1', async () => {
        await page.reload();
        await assessment.getByRole('tab', { name: 'Diagnóstico y plan' }).click();
        const plan = page.getByRole('tabpanel', { name: 'Diagnóstico y plan' });
        await search(plan, /CIE-10/, 'M54.5', /M54\.5/);
        await choose(plan, 'Severidad', 'Moderada');
        await plan.getByLabel('Sesiones estimadas').fill('0');
        await plan.getByRole('button', { name: 'Guardar diagnóstico y plan' }).click();
        await expect(plan.getByText('Indique las sesiones estimadas (de 1 a 200).')).toBeVisible();
        const { status } = await clinic.answer(
          physiotherapist,
          'put',
          `/api/treatments/${treatment}/plan`,
          { diagnosisCode: 'M54.5', severity: 'MODERATE', plannedSessions: 0 },
        );
        expect(status).toBe(400);
        await expect(page.getByText(/^En valoración\./)).toBeVisible();
      });
    },
  );

  test(
    'la línea de tiempo ordena las sesiones por fecha y hora, con la curva de la EVA',
    covers('Fisioterapeuta', 'CP-08'),
    async ({ page, clinic }) => {
      const [physiotherapist, patient] = await Promise.all([
        clinic.physiotherapist(),
        clinic.patient(),
      ]);
      const treatment = await clinic.treatment(physiotherapist, patient);
      // Registered the other way round
      await clinic.session(physiotherapist, treatment, 3, '10:00');
      await clinic.session(physiotherapist, treatment, 5, '08:00');
      await logIn(page, physiotherapist);
      await page.goto(recordOf(patient.id, treatment, 'timeline'));

      const sessions = page
        .getByRole('list', { name: 'Sesiones en orden cronológico' })
        .getByRole('article');
      await expect(sessions).toHaveCount(2);
      await expect(sessions.nth(0)).toHaveAccessibleName('Sesión 2');
      await expect(sessions.nth(1)).toHaveAccessibleName('Sesión 1');
      // The curve as text: the initial score of the pain map and then each session
      const points = page.getByRole('table', { name: 'Curva de EVA' }).getByRole('row');
      await expect(points).toContainText([
        'Punto',
        /Evaluación inicial.*7\/10/s,
        /Sesión 0?2.*5\/10/s,
        /Sesión 0?1.*3\/10/s,
      ]);
    },
  );

  test(
    'un tratamiento finalizado no vuelve a activo',
    covers('Fisioterapeuta', 'CP-19'),
    async ({ page, clinic }) => {
      const [physiotherapist, patient] = await Promise.all([
        clinic.physiotherapist(),
        clinic.patient(),
      ]);
      const treatment = await clinic.treatment(physiotherapist, patient);
      await logIn(page, physiotherapist);
      await page.goto(recordOf(patient.id, treatment, 'plan'));
      await expect(page.getByRole('link', { name: 'Registrar sesión' })).toBeVisible();

      const change = page.getByRole('button', { name: 'Cambiar estado' });
      await change.click();
      const dialog = page.getByRole('dialog', { name: 'Cambiar estado del tratamiento' });
      await choose(dialog, 'Nuevo estado', 'Finalizado');
      await dialog.getByLabel('Motivo del cambio').fill('Objetivos cumplidos.');
      await dialog.getByRole('button', { name: 'Guardar cambio' }).click();

      await expect(
        page.getByText(/^\s*lock\s*Tratamiento finalizado: es un estado final/),
      ).toBeVisible();
      await expect(change).toBeDisabled();
      // The header of the open record follows the change
      await expect(page.getByRole('link', { name: 'Registrar sesión' })).toBeHidden();
      const { status, body } = await clinic.answer(
        physiotherapist,
        'patch',
        `/api/treatments/${treatment}/status`,
        { newStatus: 'ACTIVE', reason: 'Intento de reactivar.' },
      );
      expect(status).toBe(422);
      expect(body).toContain('Transición de estado no permitida.');
    },
  );

  test(
    'reserva un equipo desde su cita y la ocupación no muestra al paciente',
    covers('Fisioterapeuta'),
    async ({ page, clinic }) => {
      const [physiotherapist, patient, unit] = await Promise.all([
        clinic.physiotherapist(),
        clinic.patient(),
        clinic.equipment(),
      ]);
      const { date, start } = await clinic.appointment(physiotherapist.staffId, patient.id);
      await logIn(page, physiotherapist);

      await test.step('Reserva desde "Mi Agenda"', async () => {
        await openSection(page, 'Mi Agenda');
        for (let week = weeksUntil(date); week > 0; week--) {
          const loaded = page.waitForResponse('**/api/physio/appointments?*');
          await page.getByRole('button', { name: 'Semana siguiente' }).click();
          await loaded;
        }
        const appointment = page.getByRole('article', { name: `${start} ${patient.fullName}` });
        await appointment.getByRole('button', { name: 'Reservar equipo' }).click();
        const dialog = page.getByRole('dialog', { name: 'Reservar equipo' });
        await dialog.getByRole('option', { name: /^Ultrasonido/ }).click();
        await dialog.getByRole('radio', { name: new RegExp(unit.code) }).check();
        await dialog.getByRole('button', { name: 'Reservar', exact: true }).click();
        await expect(page.getByText(`Se reservó ${unit.name}`)).toBeVisible();
        await expect(
          page.getByRole('list', { name: `Equipos de la cita de ${patient.fullName}` }),
        ).toContainText(unit.code);
      });
      await logOut(page);

      await test.step('Ocupación de la semana para la recepción', async () => {
        await logIn(page, await clinic.reception());
        await openSection(page, 'Equipos');
        await page.getByRole('radio', { name: 'Semana' }).click();
        for (let week = weeksUntil(date); week > 0; week--) {
          const loaded = page.waitForResponse('**/api/equipment/occupancy?*');
          await page.getByRole('button', { name: 'Semana siguiente' }).click();
          await loaded;
        }
        const row = page
          .getByRole('table', { name: 'Ocupación de la semana por equipo' })
          .getByRole('row')
          .filter({ hasText: unit.code });
        await expect(row).toContainText(start);
        await expect(row).toContainText(physiotherapist.fullName);
        await expect(page.locator('main')).not.toContainText(patient.lastName);
      });
    },
  );

  test(
    'el expediente abierto ofrece registrar la sesión al completar la valoración',
    covers('Fisioterapeuta', 'RHE-61'),
    async ({ page, clinic }) => {
      const [physiotherapist, patient] = await Promise.all([
        clinic.physiotherapist(),
        clinic.patient(),
      ]);
      const treatment = await clinic.treatmentInAssessment(physiotherapist, patient);
      await logIn(page, physiotherapist);
      await page.goto(recordOf(patient.id, treatment, 'assessment'));
      await page
        .locator('app-assessment-page')
        .getByRole('tab', { name: 'Diagnóstico y plan' })
        .click();
      await completePlan(page);
      await expect(page.getByText(/^En valoración\./)).toBeHidden();
      await expect(page.getByRole('link', { name: 'Registrar sesión' })).toBeVisible();
    },
  );
});
