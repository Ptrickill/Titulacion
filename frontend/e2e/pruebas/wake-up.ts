import { request, type FullConfig } from '@playwright/test';

const LIMIT_MINUTES = 10;

/** The free backend sleeps when nobody uses it: waits up to ten minutes for it to answer. */
export default async function wakeUp(config: FullConfig): Promise<void> {
  const { baseURL } = config.projects[0].use;
  const context = await request.newContext({ baseURL });
  const deadline = Date.now() + LIMIT_MINUTES * 60_000;
  console.log(`Esperando a ${baseURL} (hasta ${LIMIT_MINUTES} minutos)...`);
  try {
    while (Date.now() < deadline) {
      const response = await context
        .get('/api/legal/privacy-notice', { timeout: 60_000 })
        .catch(() => undefined);
      if (response?.ok()) {
        console.log('El backend respondió.');
        return;
      }
      await new Promise((resolve) => setTimeout(resolve, 5_000));
    }
    throw new Error(`El backend no respondió en ${LIMIT_MINUTES} minutos.`);
  } finally {
    await context.dispose();
  }
}
