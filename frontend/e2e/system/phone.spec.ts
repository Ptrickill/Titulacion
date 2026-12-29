import type { Page } from '@playwright/test';
import { logIn, openSection } from '../support/pages';
import { covers, expect, test } from '../support/test';

/** A short check at the size of a phone; layout.spec.ts measures every view at six widths. */
test.use({ viewport: { width: 390, height: 844 } });

async function expectNoSidewaysScroll(page: Page): Promise<void> {
  const overflow = await page.evaluate(() => {
    const content = document.querySelector('mat-sidenav-content') ?? document.documentElement;
    return content.scrollWidth - content.clientWidth;
  });
  expect(overflow, 'píxeles fuera del ancho de la pantalla').toBeLessThanOrEqual(0);
}

/** The greeting with the whole name fits in the header, which keeps the height of the sticky table headers. */
async function expectWholeGreeting(page: Page): Promise<void> {
  const header = (await page.getByRole('banner').boundingBox())!;
  const greeting = (await page.getByText(/^Bienvenid/).boundingBox())!;
  expect(header.height, 'alto de la cabecera').toBeLessThanOrEqual(73);
  expect(greeting.y, 'el saludo empieza dentro de la cabecera').toBeGreaterThanOrEqual(header.y);
}

test.describe('En un teléfono (390 px)', () => {
  test(
    'el paciente ingresa y ve su tratamiento',
    covers('Paciente', 'CP-14'),
    async ({ page, clinic }) => {
      const [physiotherapist, patient] = await Promise.all([
        clinic.physiotherapist(),
        clinic.patient(),
      ]);
      const treatment = await clinic.treatment(physiotherapist, patient);
      await clinic.session(physiotherapist, treatment, 4);
      await logIn(page, patient);
      await expect(page.locator('app-treatment-progress-card')).toContainText('10%');
      await expect(page.getByRole('region', { name: 'Mapa del dolor' })).toBeVisible();
      await expectNoSidewaysScroll(page);
    },
  );

  test(
    'la recepción abre el menú y el formulario de registro',
    covers('Recepción', 'CP-14'),
    async ({ page, clinic }) => {
      await logIn(page, await clinic.reception());
      await expectWholeGreeting(page);
      await page.getByRole('button', { name: 'Abrir menú' }).click();
      await openSection(page, 'Registro de Pacientes');
      await expect(page.getByRole('table')).toBeVisible();
      await expectNoSidewaysScroll(page);
      await page.getByRole('button', { name: 'Registrar paciente' }).click();
      await expect(page.getByRole('dialog').getByRole('textbox', { name: 'Cédula' })).toBeVisible();
    },
  );
});
