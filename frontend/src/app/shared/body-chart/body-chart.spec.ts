import { Component, signal } from '@angular/core';
import { TestBed } from '@angular/core/testing';
import { BodyChart, ChartZone } from './body-chart';
import { BODY_ZONES, centroidOf, zoneLabelWithView } from './body-zones';
import { painFill, painInk, painWords } from './pain-scale';

@Component({
  imports: [BodyChart],
  template: `<app-body-chart
    [zones]="zones()"
    [selected]="selected()"
    [interactive]="interactive()"
    caption="Sesión 3"
    (zoneClick)="clicked.push($event)"
  />`,
})
class Host {
  readonly zones = signal<ChartZone[]>([]);
  readonly selected = signal<string | null>(null);
  readonly interactive = signal(false);
  readonly clicked: string[] = [];
}

describe('BodyChart', () => {
  let host: Host;
  let element: HTMLElement;

  async function render(zones: ChartZone[], interactive = false, selected: string | null = null) {
    const fixture = TestBed.createComponent(Host);
    host = fixture.componentInstance;
    host.zones.set(zones);
    host.interactive.set(interactive);
    host.selected.set(selected);
    fixture.detectChanges();
    await fixture.whenStable();
    element = fixture.nativeElement as HTMLElement;
    return fixture;
  }

  const zone = (code: string) => element.querySelector<SVGPolygonElement>(`polygon[data-zone="${code}"]`)!;

  it('draws every zone of the catalog, front and back', async () => {
    await render([]);

    const drawn = Array.from(element.querySelectorAll('polygon[data-zone]')).map((p) =>
      p.getAttribute('data-zone'),
    );
    expect(drawn).toEqual(BODY_ZONES.map((shape) => shape.code));
    expect(drawn).toHaveLength(51);
    expect(Array.from(element.querySelectorAll('.view-title')).map((t) => t.textContent?.trim())).toEqual([
      'Frente',
      'Espalda',
    ]);
  });

  it('paints a zone with the colour of its EVA and writes the number, never the colour alone', async () => {
    await render([{ zone: 'KNEE_FRONT_LEFT', intensity: 6 }]);

    expect(zone('KNEE_FRONT_LEFT').style.getPropertyValue('--zone-fill')).toBe('var(--re-pain-6)');
    expect(zone('KNEE_FRONT_LEFT').classList).toContain('painted');
    expect(zone('KNEE_FRONT_RIGHT').classList).not.toContain('painted');
    expect(Array.from(element.querySelectorAll('.mark text')).map((t) => t.textContent?.trim())).toEqual(['6']);
    // Read-only: an image with its summary for screen readers
    expect(element.querySelector('svg')?.getAttribute('role')).toBe('img');
    expect(element.querySelector('svg')?.getAttribute('aria-label')).toBe('Sesión 3: 1 zona con dolor');
    expect(element.querySelector('.re-visually-hidden')?.textContent).toContain(
      'Rodilla izquierda (frente): EVA 6',
    );
    expect(zone('KNEE_FRONT_LEFT').getAttribute('role')).toBeNull();
  });

  it('draws an arrow to the zone it radiates to, dashed between the two views, and says it in words', async () => {
    await render([
      { zone: 'KNEE_FRONT_LEFT', intensity: 6, radiatesTo: 'LEG_FRONT_LEFT' },
      { zone: 'LUMBAR_SPINE', intensity: 8, radiatesTo: 'THIGH_FRONT_LEFT' },
    ]);

    const arrows = Array.from(element.querySelectorAll('line.arrow'));
    expect(arrows).toHaveLength(2);
    expect(arrows.map((arrow) => arrow.classList.contains('across'))).toEqual([false, true]);
    expect(Array.from(element.querySelectorAll('.radiations li')).map((li) => li.textContent?.trim())).toEqual([
      'Rodilla izquierda (frente) irradia a pierna izquierda (anterior) (frente)',
      'Columna lumbar (espalda) irradia a muslo izquierdo (anterior) (frente)',
    ]);
    expect(zone('THIGH_FRONT_LEFT').classList).toContain('target');
  });

  it('makes each zone a button named for screen readers when interactive, also with the keyboard', async () => {
    await render([{ zone: 'LUMBAR_SPINE', intensity: 4 }], true, 'LUMBAR_SPINE');

    expect(zone('LUMBAR_SPINE').getAttribute('role')).toBe('button');
    expect(zone('LUMBAR_SPINE').getAttribute('tabindex')).toBe('0');
    expect(zone('LUMBAR_SPINE').getAttribute('aria-label')).toBe('Columna lumbar (espalda), EVA 4');
    expect(zone('LUMBAR_SPINE').getAttribute('aria-pressed')).toBe('true');
    expect(zone('SACRUM').getAttribute('aria-label')).toBe('Sacro y cóccix (espalda), sin dolor registrado');

    zone('SACRUM').dispatchEvent(new MouseEvent('click'));
    zone('CALF_LEFT').dispatchEvent(new KeyboardEvent('keydown', { key: 'Enter' }));
    zone('HEEL_LEFT').dispatchEvent(new KeyboardEvent('keydown', { key: ' ' }));
    expect(host.clicked).toEqual(['SACRUM', 'CALF_LEFT', 'HEEL_LEFT']);
  });

  it('zooms in and out within limits', async () => {
    const fixture = await render([]);
    const [zoomOut, zoomIn] = Array.from(element.querySelectorAll<HTMLButtonElement>('.zoom button'));
    expect(zoomOut.disabled).toBe(true);

    zoomIn.click();
    zoomIn.click();
    fixture.detectChanges();
    expect(element.querySelector<SVGElement>('svg')!.style.width).toBe('200%');
    zoomIn.click();
    zoomIn.click();
    fixture.detectChanges();
    expect(zoomIn.disabled).toBe(true);
    expect(element.querySelector<SVGElement>('svg')!.style.width).toBe('250%');
  });

  it('keeps the shapes of each pair on opposite sides of the view', () => {
    const centre = (code: string) => centroidOf(BODY_ZONES.find((shape) => shape.code === code)!)[0];
    // Front: the right of the patient is on the viewer's left; back: on the viewer's right
    expect(centre('KNEE_FRONT_RIGHT')).toBeLessThan(100);
    expect(centre('KNEE_FRONT_LEFT')).toBeGreaterThan(100);
    expect(centre('CALF_RIGHT')).toBeGreaterThan(100);
    expect(centre('CALF_LEFT')).toBeLessThan(100);
    expect(zoneLabelWithView('HEEL_LEFT')).toBe('Talón y tendón de Aquiles izquierdos (espalda)');
  });

  it('reads the EVA in colours with contrast and in words', () => {
    expect(painFill(0)).toBe('var(--re-pain-0)');
    expect(painFill(12)).toBe('var(--re-pain-10)');
    expect(painInk(9)).toBe('var(--re-navy)');
    expect(painInk(10)).toBe('#ffffff');
    expect([0, 3, 6, 7].map(painWords)).toEqual(['sin dolor', 'leve', 'moderado', 'intenso']);
  });
});
