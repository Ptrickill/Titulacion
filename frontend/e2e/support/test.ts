import { expect, test as base, type TestDetails } from '@playwright/test';
import { Clinic } from './clinic';

/**
 * `clinic` prepares data through the API; each test has its own, with its own session tokens. `page` also fails the
 * test if the Content-Security-Policy of the production build blocks something.
 */
export const test = base.extend<{ clinic: Clinic }>({
  page: async ({ page }, use) => {
    const blocked: string[] = [];
    page.on('console', (message) => {
      if (message.type() === 'error' && /content.security.policy/i.test(message.text())) {
        blocked.push(message.text());
      }
    });
    await use(page);
    expect(blocked, 'bloqueos de la CSP').toEqual([]);
  },
  clinic: async ({ playwright, baseURL }, use) => {
    const request = await playwright.request.newContext({ baseURL });
    await use(new Clinic(request));
    await request.dispose();
  },
});

export { expect };

export type RoleName = 'Recepción' | 'Paciente' | 'Fisioterapeuta' | 'Dirección' | 'Todos';

/** What the evidence table says about a test: its role and the cases of the test plan it covers (e.g. CP-04). */
export function covers(role: RoleName, ...cases: string[]): TestDetails {
  return {
    annotation: [
      { type: 'rol', description: role },
      ...cases.map((description) => ({ type: 'caso', description })),
    ],
  };
}
