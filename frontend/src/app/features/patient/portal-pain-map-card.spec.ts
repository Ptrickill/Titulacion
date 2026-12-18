import { Component, signal } from '@angular/core';
import { ComponentFixture, TestBed } from '@angular/core/testing';
import { By } from '@angular/platform-browser';
import { PortalPainMap } from './portal-api';
import { PortalPainMapCard } from './portal-pain-map-card';

@Component({
  imports: [PortalPainMapCard],
  template: `<app-portal-pain-map-card [maps]="maps()" />`,
})
class Host {
  readonly maps = signal<PortalPainMap[]>([]);
}

const MAPS: PortalPainMap[] = [
  {
    label: 'Evaluación inicial',
    date: '2026-11-02',
    zones: [
      { zone: 'LUMBAR_SPINE', intensity: 8 },
      { zone: 'BUTTOCK_LEFT', intensity: 5 },
    ],
  },
  { label: 'Sesión 3', date: '2026-11-12', zones: [{ zone: 'LUMBAR_SPINE', intensity: 3 }] },
  { label: 'Sesión 5', date: '2026-11-19', zones: [] },
];

describe('PortalPainMapCard', () => {
  let fixture: ComponentFixture<Host>;
  let element: HTMLElement;

  async function render(maps: PortalPainMap[]): Promise<PortalPainMapCard> {
    fixture = TestBed.createComponent(Host);
    fixture.componentInstance.maps.set(maps);
    fixture.detectChanges();
    await fixture.whenStable();
    element = fixture.nativeElement as HTMLElement;
    return fixture.debugElement.query(By.directive(PortalPainMapCard)).componentInstance as PortalPainMapCard;
  }

  const zones = () =>
    Array.from(element.querySelectorAll('.zone-chip')).map((zone) => zone.textContent?.replace(/\s+/g, ' ').trim());

  it('shows the most recent map first and goes back with the slider', async () => {
    const card = await render(MAPS);

    expect(element.querySelector('.title')?.textContent).toBe('Mapa del dolor');
    expect(element.querySelector('.slider-label')?.textContent?.trim()).toBe('Sesión 5 · 19/11/2026');
    expect(element.querySelector('.none')?.textContent).toBe('Sin zonas con dolor en este registro.');

    card['index'].set(0);
    fixture.detectChanges();
    expect(element.querySelector('.slider-label')?.textContent?.trim()).toBe('Evaluación inicial · 02/11/2026');
    expect(zones()).toEqual(['8 Columna lumbar (espalda)', '5 Glúteo izquierdo (espalda)']);
  });

  it('is read only: the chart has no buttons and no arrows', async () => {
    await render([MAPS[0]]);

    expect(element.querySelector('mat-slider')).toBeNull();
    expect(element.querySelector('polygon[role="button"]')).toBeNull();
    expect(element.querySelector('line.arrow')).toBeNull();
    expect(element.querySelector('svg')?.getAttribute('aria-label')).toBe(
      'Evaluación inicial: 2 zonas con dolor',
    );
  });
});
