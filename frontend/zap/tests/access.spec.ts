import { createHmac } from 'node:crypto';
import {
  exampleOf,
  operationsOf,
  rolesOf,
  urlOf,
  type ApiDocs,
  type Operation,
} from './operations';
import { handOver, setting, take, test } from './session';
import { ROLES, type Example, type Role } from './world';

const encode = (value: object): string => Buffer.from(JSON.stringify(value)).toString('base64url');
const sign = (content: string): string =>
  createHmac('sha256', setting('ZAP_JWT_SECRET')).update(content).digest('base64url');

/** Tokens that the application must refuse, made from a good one. */
function wrongTokens(token: string): Record<string, string> {
  const [header, payload, signature] = token.split('.');
  const claims = JSON.parse(Buffer.from(payload, 'base64url').toString()) as Record<
    string,
    unknown
  >;
  const now = Math.floor(Date.now() / 1000);
  const expired = `${header}.${encode({ ...claims, iat: now - 7200, exp: now - 3600 })}`;
  const promoted = encode({ ...claims, role: 'OPERATIONS_DIRECTOR' });
  return {
    altered: `${header}.${promoted}.${signature}`,
    expired: `${expired}.${sign(expired)}`,
    unsigned: `${encode({ alg: 'none', typ: 'JWT' })}.${payload}.`,
  };
}

interface Result {
  operation: string;
  session: string;
  expected: string;
  status: number;
  ok: boolean;
}

/**
 * Every operation with every session. ZAP attacks what each role may use; this checks the rest: 403 for the roles of
 * other areas, and 401 without a session or with a token that was altered, expired or not signed.
 */
test('every operation answers only to its roles', async ({ api, builder }) => {
  const world = await builder.build(setting('ZAP_DIRECTOR_PASSWORD'));
  const operations = operationsOf(await take<ApiDocs>(api, 'docs'));
  const wrong = wrongTokens(await builder.token(world.accounts.ADMINISTRATOR));
  const results: Result[] = [];

  const send = (operation: Operation, example: Example, token: string | null) =>
    api.fetch(urlOf(operation, example), {
      method: operation.method,
      ...(example.file ? { multipart: { file: example.file } } : {}),
      ...(example.body ? { data: example.body } : {}),
      headers: token ? { Authorization: `Bearer ${token}` } : {},
    });
  const expect = async (
    operation: Operation,
    session: string,
    expected: '2xx' | '401' | '403',
    example: Example,
    token: string | null,
  ): Promise<void> => {
    const status = (await send(operation, example, token)).status();
    const ok = expected === '2xx' ? status >= 200 && status < 300 : status === Number(expected);
    results.push({ operation: operation.key, session, expected, status, ok });
  };

  for (const operation of operations) {
    const roles = rolesOf(operation);
    if (roles === null) {
      await expect(operation, 'PUBLIC', '2xx', exampleOf(world.examples, operation, null), null);
      continue;
    }
    const any = exampleOf(world.examples, operation, roles[0]);
    await expect(operation, 'PUBLIC', '401', any, null);
    for (const [name, token] of Object.entries(wrong)) {
      await expect(operation, name, '401', any, token);
    }
    // The refused ones first: if one were accepted, it would use up the example of the others and both would fail
    const inOrder = [...ROLES].sort((a, b) => +roles.includes(a) - +roles.includes(b));
    for (const role of inOrder) {
      const example = roles.includes(role) ? exampleOf(world.examples, operation, role) : any;
      const expected = roles.includes(role) ? '2xx' : '403';
      await expect(operation, role, expected, example, await builder.token(world.accounts[role]));
    }
  }

  // The portal answers the same to another patient's treatment as to one that does not exist
  const patient = await builder.token(world.accounts.PATIENT);
  for (const view of ['progress', 'sessions', 'body-chart', 'instructions']) {
    const template = `/api/portal/treatments/{treatmentId}/${view}`;
    for (const treatmentId of [world.foreignTreatmentId, 999_999]) {
      await expect(
        { key: `GET ${template} (ajeno)`, method: 'GET', template },
        'PATIENT',
        '403',
        { path: { treatmentId } },
        patient,
      );
    }
  }

  // Last, because it closes the session of the patient
  const template = '/api/portal/consents/{type}/revocation';
  const revocation = { key: `POST ${template} (DATA_PROCESSING)`, method: 'POST', template };
  await expect(revocation, 'PATIENT', '2xx', { path: { type: 'DATA_PROCESSING' } }, patient);
  const portal = '/api/portal/treatments';
  await expect(
    { key: `GET ${portal} (tras revocar)`, method: 'GET', template: portal },
    'PATIENT',
    '401',
    {},
    patient,
  );
  await handOver(api, 'access', {
    operations: operations.map(({ key }) => key),
    results,
    secrets: world.secrets,
  });
});
