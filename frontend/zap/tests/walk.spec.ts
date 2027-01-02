import { MINIMAL_PDF } from './pdf';
import { open, pagesOf, PUBLIC_PAGES, signIn, withoutFonts } from './pages';
import { setting, take, test } from './session';
import type { Account } from '../../e2e/support/clinic';
import type { Role, World } from './world';

interface Prepared {
  account: Account | null;
  token: string | null;
  sent: { url: string; body?: object }[];
  world: World;
}

/**
 * A browser goes through every page of the session with ZAP in the middle, so ZAP knows the real interface: its
 * documents, its scripts and the requests that its pages send.
 */
test('walks the pages of the session through the proxy of ZAP', async ({ api, browser }) => {
  const prepared = await take<Prepared>(api, 'prepared');
  const role = setting('ZAP_SESSION') as Role | 'PUBLIC';
  const context = await browser.newContext({
    baseURL: setting('ZAP_TARGET'),
    proxy: { server: setting('ZAP_PROXY_URL') },
  });
  const page = await context.newPage();
  await withoutFonts(page);
  for (const path of PUBLIC_PAGES) {
    await open(page, path);
  }
  if (role !== 'PUBLIC') {
    await signIn(page, prepared.account!);
    for (const path of pagesOf(role, prepared.world)) {
      await open(page, path);
    }
  }
  for (const { url, body } of prepared.sent) {
    const file = { name: 'informe.pdf', mimeType: 'application/pdf', buffer: MINIMAL_PDF };
    const response = await context.request.post(url, {
      ...(body ? { data: body } : { multipart: { file } }),
      headers: { Authorization: `Bearer ${prepared.token}` },
    });
    if (!response.ok()) {
      throw new Error(`A request of the definition was not accepted: ${response.status()}`);
    }
  }
  await context.close();
});
