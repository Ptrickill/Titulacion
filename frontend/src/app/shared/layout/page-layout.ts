import { ActivatedRouteSnapshot, Route } from '@angular/router';

/**
 * TEC-18: the kind of page a route shows, declared in its `data: { layout }` (docs/frontend/estandar-de-diseno.md).
 * - `form`: forms and personal records, up to `--re-layout-form`, with two columns from the expanded window class;
 * - `data`: tables and lists, up to `--re-layout-data`;
 * - `board`: agendas, boards, occupancy and the patient record, the whole available width.
 */
export type PageLayout = 'form' | 'data' | 'board';

export const PAGE_LAYOUTS: readonly PageLayout[] = ['form', 'data', 'board'];

/** Used only while a route without a declared layout is shown (the layout test forbids them). */
export const DEFAULT_PAGE_LAYOUT: PageLayout = 'data';

/** Route data with the layout of its page. */
export function layout(kind: PageLayout): { layout: PageLayout } {
  return { layout: kind };
}

/** The layout of the deepest activated route that declares one: a child inherits the layout of its parent. */
export function layoutOf(root: ActivatedRouteSnapshot): PageLayout {
  let found: PageLayout = DEFAULT_PAGE_LAYOUT;
  for (let route: ActivatedRouteSnapshot | null = root; route; route = route.firstChild) {
    const declared = route.routeConfig?.data?.['layout'] as PageLayout | undefined;
    if (declared) {
      found = declared;
    }
  }
  return found;
}

/** The layout a route config declares, if any (used by the layout test). */
export function declaredLayout(route: Route): PageLayout | undefined {
  return route.data?.['layout'] as PageLayout | undefined;
}
