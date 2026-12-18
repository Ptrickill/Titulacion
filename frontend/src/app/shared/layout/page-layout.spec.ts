import { ActivatedRouteSnapshot, Route, Routes } from '@angular/router';
import { routes } from '../../app.routes';
import { declaredLayout, layoutOf, PAGE_LAYOUTS, PageLayout } from './page-layout';

/** The children of a route, also the lazy ones (loadChildren), resolved as the router would. */
async function childrenOf(route: Route): Promise<Routes> {
  if (route.children) {
    return route.children;
  }
  if (route.loadChildren) {
    const loaded = await (route.loadChildren as () => Promise<Routes>)();
    return loaded;
  }
  return [];
}

/** Every route that shows a page without a layout of its own or of an ancestor, as "parent/child" paths. */
async function routesWithoutLayout(
  list: Routes,
  inherited: PageLayout | undefined,
  prefix: string,
) {
  const missing: string[] = [];
  for (const route of list) {
    const path = `${prefix}/${route.path ?? ''}`;
    const kind = declaredLayout(route) ?? inherited;
    const showsPage = Boolean(route.component || route.loadComponent);
    if (showsPage && !kind) {
      missing.push(path);
    }
    missing.push(...(await routesWithoutLayout(await childrenOf(route), kind, path)));
  }
  return missing;
}

/** Every declared layout, to check its value. */
async function declaredLayouts(list: Routes): Promise<string[]> {
  const found: string[] = [];
  for (const route of list) {
    const kind = route.data?.['layout'];
    if (kind !== undefined) {
      found.push(kind);
    }
    found.push(...(await declaredLayouts(await childrenOf(route))));
  }
  return found;
}

function snapshot(layouts: (PageLayout | undefined)[]): ActivatedRouteSnapshot {
  let child: ActivatedRouteSnapshot | null = null;
  for (const kind of [...layouts].reverse()) {
    child = {
      routeConfig: kind ? { data: { layout: kind } } : {},
      firstChild: child,
    } as unknown as ActivatedRouteSnapshot;
  }
  return child!;
}

describe('page layouts (TEC-18)', () => {
  // The pages inside the AppShell: the public pages (login, account links, privacy notice) have their own card
  const shell = routes.find((route) => route.path === '' && route.children)!;

  it('declares a layout for every page of the four roles, or inherits it from its parent', async () => {
    expect(await routesWithoutLayout(shell.children!, undefined, '')).toEqual([]);
  });

  it('declares only the layouts of the standard', async () => {
    const found = await declaredLayouts(shell.children!);
    expect(found.length).toBeGreaterThan(20);
    for (const kind of found) {
      expect(PAGE_LAYOUTS).toContain(kind);
    }
  });

  it('declares the record of the physiotherapist as a board for all its tabs', async () => {
    const physio = await childrenOf(shell.children!.find((route) => route.path === 'physio')!);
    const record = physio.find(
      (route) => route.path === 'patients/:patientId/treatments/:treatmentId',
    )!;
    expect(declaredLayout(record)).toBe('board');
    expect(record.children!.every((child) => declaredLayout(child) === undefined)).toBe(true);
  });

  it('takes the layout of the deepest route that declares one', () => {
    expect(layoutOf(snapshot([undefined, 'board', undefined]))).toBe('board');
    expect(layoutOf(snapshot([undefined, 'board', 'form']))).toBe('form');
    expect(layoutOf(snapshot([undefined]))).toBe('data');
  });
});
