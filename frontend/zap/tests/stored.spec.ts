import type { Page } from '@playwright/test';
import { CONSENT_SUBJECT, RESET_SUBJECT } from '../../e2e/support/mailbox';
import { exampleOf, operationsOf, rolesOf, urlOf, type ApiDocs } from './operations';
import { open, pagesOf, signIn, withoutFonts } from './pages';
import { handOver, setting, take, test } from './session';
import { ROLES, type Example } from './world';

/**
 * The fields whose text a person writes freely. The others are codes, dates and numbers of closed lists. In each one
 * goes an image that does not exist with its own number: as text it is harmless, as HTML it would run its handler.
 */
const FREE_TEXT = new Set([
  'activitiesPerformed', 'allergies', 'allergyDetails', 'chiefComplaint', 'clinicalObservations', 'currentMedication',
  'description', 'dosage', 'educationLevel', 'ethnicSelfIdentification', 'expectations', 'familyHistory', 'findings',
  'firstName', 'habits', 'icfNote', 'lastName', 'mainStreet', 'mechanismOther', 'name', 'note', 'occupationOther',
  'otherText', 'palpationNote', 'patientInstructions', 'personalHistory', 'physicalActivity', 'postureNote', 'reason',
  'reference', 'referringPhysician', 'religion', 'response', 'sessionType', 'surgicalHistory', 'text',
]); // prettier-ignore
/** With these words a field is a code in some bodies and a text in others. */
const isCode = (value: string): boolean => /^[A-Z][A-Z_]+$/.test(value);
const markup = (id: number): string => `<img src=x onerror=mk(${id})>`;

interface Mark {
  id: number;
  operation: string;
  field: string;
  status: number;
  shownOn: string[];
}

test('stored markup is shown as text in the pages and in the emails', async ({
  api,
  builder,
  browser,
}) => {
  const world = await builder.build(setting('ZAP_DIRECTOR_PASSWORD'));
  const operations = operationsOf(await take<ApiDocs>(api, 'docs'));
  const marks: Mark[] = [];
  const interpreted: string[] = [];

  /** The free texts of a body, by their path as the API names it in its errors: conditions[0].otherText. */
  const textsOf = (value: unknown, path = '', field = ''): string[] => {
    if (typeof value === 'string') {
      return FREE_TEXT.has(field) && !isCode(value) ? [path] : [];
    }
    if (Array.isArray(value)) {
      return value.flatMap((item, index) => textsOf(item, `${path}[${index}]`, field));
    }
    return Object.entries(value ?? {}).flatMap(([name, child]) =>
      textsOf(child, path ? `${path}.${name}` : name, name),
    );
  };
  const replace = (value: unknown, texts: Map<string, string>, path = ''): unknown => {
    if (Array.isArray(value)) {
      return value.map((item, index) => replace(item, texts, `${path}[${index}]`));
    }
    if (value !== null && typeof value === 'object') {
      return Object.fromEntries(
        Object.entries(value).map(([name, child]) => [
          name,
          replace(child, texts, path ? `${path}.${name}` : name),
        ]),
      );
    }
    return texts.get(path) ?? value;
  };

  for (const operation of operations) {
    const role = rolesOf(operation)?.[0];
    if (operation.method === 'GET' || !role) {
      continue;
    }
    const example: Example = exampleOf(world.examples, operation, role);
    const own = textsOf(example.body).map((field, index) => ({
      id: marks.length + index,
      operation: operation.key,
      field,
      status: 0,
      shownOn: [],
    }));
    marks.push(...own);
    // Every free text at once; the ones that the validation refuses go back to their value, and it is sent again
    let pending: Mark[] = own;
    while (pending.length > 0) {
      const texts = new Map(pending.map(({ id, field }) => [field, markup(id)]));
      const response = await api.fetch(urlOf(operation, example), {
        method: operation.method,
        data: replace(example.body, texts) as object,
        headers: { Authorization: `Bearer ${await builder.token(world.accounts[role])}` },
      });
      const errors =
        response.status() === 400
          ? (((await response.json()) as { errors?: { field: string }[] }).errors ?? [])
          : [];
      const refused = pending.filter(({ field }) => errors.some((error) => error.field === field));
      (refused.length > 0 ? refused : pending).forEach((mark) => (mark.status = response.status()));
      pending = refused.length > 0 ? pending.filter((mark) => !refused.includes(mark)) : [];
    }
  }

  const look = async (page: Page, where: string): Promise<void> => {
    const { text, images, ran } = await page.evaluate(() => ({
      text: [
        document.body.innerText,
        ...[...document.querySelectorAll('input, textarea')].map(
          (field) => (field as HTMLInputElement).value,
        ),
      ].join('\n'),
      images: document.querySelectorAll('img[src="x"]').length,
      ran: 'mkRan' in window,
    }));
    if (images > 0 || ran) {
      interpreted.push(where);
    }
    for (const mark of marks) {
      if (text.includes(`onerror=mk(${mark.id})`) && !mark.shownOn.includes(where)) {
        mark.shownOn.push(where);
      }
    }
  };
  for (const role of ROLES) {
    const context = await browser.newContext({ baseURL: setting('ZAP_WEB_URL') });
    await context.addInitScript(() => {
      Object.assign(window, { mk: () => Object.assign(window, { mkRan: true }) });
    });
    const page = await context.newPage();
    await withoutFonts(page);
    await signIn(page, world.accounts[role]);
    for (const path of [...pagesOf(role, world), ...(world.changedPages[role] ?? [])]) {
      await open(page, path);
      await look(page, path.replace(/\d+/g, '{id}'));
      for (const tab of await page.getByRole('tab').all()) {
        // A tab of the page, not one of the record, which are pages of their own
        if ((await tab.getAttribute('href')) === null && (await tab.isVisible())) {
          await tab.click({ timeout: 2000 }).catch(() => undefined);
          const discard = page.getByRole('button', { name: /sin guardar|Descartar/ });
          await discard.click({ timeout: 300 }).catch(() => undefined);
          await look(page, path.replace(/\d+/g, '{id}'));
        }
      }
    }
    await context.close();
  }

  // The validation refuses markup in a name, so it goes straight to the database: the escape must not depend on it
  const name = markup(0);
  builder.sql(`UPDATE users SET full_name = '${name}' WHERE email = '${world.resetVictim.email}';`);
  await builder.call(null, 'post', '/api/auth/forgot-password', { email: world.resetVictim.email });
  builder.sql(`UPDATE patients SET first_name = '${name}' WHERE id = ${world.pendingPatientId};`);
  await builder.call(
    world.accounts.ADMINISTRATOR,
    'post',
    `/api/patients/${world.pendingPatientId}/consents/code`,
  );
  const emails = await builder.markedEmails([RESET_SUBJECT, CONSENT_SUBJECT], name);
  await handOver(api, 'stored', { marks, interpreted, emails, secrets: world.secrets });
});
