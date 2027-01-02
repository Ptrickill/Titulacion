import { test as base, type APIRequestContext } from '@playwright/test';
import { WorldBuilder } from './world';

/** Reads what zap/run.mjs gives: addresses and the password of the first direction. */
export function setting(name: string): string {
  const value = process.env[name];
  if (!value) {
    throw new Error(`${name} is not set: use npm run zap`);
  }
  return value;
}

/**
 * What this process needs and what it finds go through a loopback address of run.mjs, never through a file: they have
 * the sessions.
 */
const handoff = (name: string): string => `${setting('ZAP_HANDOFF_URL')}/${name}`;

export async function handOver(
  request: APIRequestContext,
  name: string,
  result: object,
): Promise<void> {
  const response = await request.post(handoff(name), { data: result });
  if (!response.ok()) {
    throw new Error(`The result could not be handed over: ${response.status()}`);
  }
}

export async function take<T>(request: APIRequestContext, name: string): Promise<T> {
  const response = await request.get(handoff(name));
  if (!response.ok()) {
    throw new Error(`run.mjs has no "${name}": ${response.status()}`);
  }
  return (await response.json()) as T;
}

export const test = base.extend<{ api: APIRequestContext; builder: WorldBuilder }>({
  api: async ({ playwright }, use) => {
    const api = await playwright.request.newContext({
      baseURL: setting('ZAP_WEB_URL'),
      userAgent: 'rehab-elite-check',
    });
    await use(api);
    await api.dispose();
  },
  builder: async ({ api }, use) => use(new WorldBuilder(api)),
});
