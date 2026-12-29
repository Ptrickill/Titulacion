import { request, type FullConfig } from '@playwright/test';

/**
 * One sign-in of the seed direction for the whole run. The tests use it only to register their own staff; every account
 * that signs in through a page belongs to one test.
 */
export default async function globalSetup(config: FullConfig): Promise<void> {
  const password = process.env['E2E_SEED_PASSWORD'];
  if (!password) {
    throw new Error(
      'E2E_SEED_PASSWORD is not set: use npm run e2e, or npm run e2e:up before playwright test',
    );
  }
  const context = await request.newContext({ baseURL: config.projects[0].use.baseURL });
  const response = await context.post('/api/auth/login', {
    data: { email: 'direccion@dev-seed.rehabelite.test', password },
  });
  if (!response.ok()) {
    throw new Error(`The seed direction could not sign in: ${response.status()}`);
  }
  process.env['E2E_DIRECTION_TOKEN'] = ((await response.json()) as { token: string }).token;
  await context.dispose();
}
