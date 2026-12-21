import { Component, signal } from '@angular/core';
import { ComponentFixture, TestBed } from '@angular/core/testing';
import { By } from '@angular/platform-browser';
import { PainZone } from '../../../shared/body-chart/body-zones';
import { fakeCatalog, fakePainZone } from '../assessment/assessment-testing';
import { normalizePainMap, PainMapEditor, samePainMap } from './pain-map-editor';

@Component({
  imports: [PainMapEditor],
  template: `<app-pain-map-editor [catalog]="catalog" [editable]="editable()" [(zones)]="zones" />`,
})
class Host {
  readonly catalog = fakeCatalog();
  readonly editable = signal(true);
  readonly zones = signal<PainZone[]>([]);
}

/** The protected handler the controls of the panel call. */
type Panel = { change(change: Partial<PainZone>): void };

describe('PainMapEditor', () => {
  let fixture: ComponentFixture<Host>;
  let host: Host;
  let element: HTMLElement;

  async function settle(): Promise<void> {
    fixture.detectChanges();
    await fixture.whenStable();
  }

  async function render(zones: PainZone[] = [], editable = true): Promise<void> {
    fixture = TestBed.createComponent(Host);
    host = fixture.componentInstance;
    host.zones.set(zones);
    host.editable.set(editable);
    element = fixture.nativeElement as HTMLElement;
    await settle();
  }

  const polygon = (code: string) => element.querySelector(`polygon[data-zone="${code}"]`)!;
  const touch = async (code: string) => {
    polygon(code).dispatchEvent(new MouseEvent('click'));
    await settle();
  };
  const panel = () =>
    fixture.debugElement.query(By.directive(PainMapEditor)).componentInstance as unknown as Panel;
  const options = () =>
    Array.from(element.querySelectorAll<HTMLButtonElement>('.options .option')).map((button) =>
      button.textContent?.replace(/\s+/g, ' ').trim(),
    );

  it('adds a touched zone with EVA 5 and opens its panel', async () => {
    await render();

    await touch('KNEE_FRONT_LEFT');

    expect(host.zones()).toEqual([fakePainZone({ zone: 'KNEE_FRONT_LEFT' })]);
    expect(element.querySelector('.panel h4')?.textContent).toBe('Rodilla izquierda (frente)');
    expect(element.querySelector('.panel .level')?.textContent?.trim()).toBe('5');
    expect(element.querySelector('.panel .words')?.textContent).toBe('moderado');
    // The kinds of pain with their icons, and the qualities
    const chips = Array.from(element.querySelectorAll('.panel mat-chip-option')).map((chip) =>
      chip.textContent?.replace(/\s+/g, ' ').trim(),
    );
    expect(chips).toEqual([
      'compress Sordo',
      'bolt Punzante',
      'local_fire_department Quemante',
      'grain Hormigueo',
      'ac_unit Entumecimiento',
      'lock Rigidez',
    ]);
    expect(element.querySelector('.panel')?.textContent).toContain('Intermitente');
    expect(element.querySelector('.panel')?.textContent).toContain('Profundo');
    expect(element.querySelector('.count')?.textContent?.trim()).toBe('1 zona con dolor');
  });

  it('changes the qualities of the selected zone and removes a zone with the arrows to it', async () => {
    await render([
      fakePainZone({ zone: 'LUMBAR_SPINE', radiatesTo: 'BUTTOCK_LEFT' }),
      fakePainZone({ zone: 'BUTTOCK_LEFT', intensity: 3 }),
    ]);
    await touch('LUMBAR_SPINE');

    panel().change({ intensity: 8, types: ['SHARP', 'TINGLING'], pattern: 'CONSTANT', depth: 'DEEP' });
    await settle();
    expect(host.zones()[0]).toEqual(
      fakePainZone({
        zone: 'LUMBAR_SPINE',
        intensity: 8,
        types: ['SHARP', 'TINGLING'],
        pattern: 'CONSTANT',
        depth: 'DEEP',
        radiatesTo: 'BUTTOCK_LEFT',
      }),
    );
    expect(polygon('LUMBAR_SPINE').getAttribute('aria-label')).toBe('Columna lumbar (espalda), EVA 8');

    await touch('BUTTOCK_LEFT');
    element.querySelector<HTMLButtonElement>('.remove')!.click();
    await settle();
    expect(host.zones().map((zone) => zone.zone)).toEqual(['LUMBAR_SPINE']);
    expect(host.zones()[0].radiatesTo).toBeNull();
  });

  it('finds a zone by its name without accents and selects it from the list', async () => {
    await render([fakePainZone({ zone: 'CALF_LEFT', intensity: 2 })]);

    // The painful zones go first
    expect(options()[0]).toBe('Pantorrilla izquierda (espalda) 2');
    const search = element.querySelector<HTMLInputElement>('.search input')!;
    search.value = 'TALON';
    search.dispatchEvent(new Event('input'));
    await settle();
    expect(options()).toEqual([
      'Talón y tendón de Aquiles derechos (espalda)',
      'Talón y tendón de Aquiles izquierdos (espalda)',
    ]);

    element.querySelectorAll<HTMLButtonElement>('.options .option')[1].click();
    await settle();
    expect(host.zones().map((zone) => zone.zone)).toEqual(['CALF_LEFT', 'HEEL_LEFT']);

    search.value = 'nariz';
    search.dispatchEvent(new Event('input'));
    await settle();
    expect(element.querySelector('.none')?.textContent).toBe('Ninguna zona coincide con la búsqueda.');
  });

  it('only shows the details of a zone when read-only', async () => {
    await render([fakePainZone({ zone: 'LUMBAR_SPINE', intensity: 7 })], false);

    await touch('SACRUM');
    expect(host.zones()).toHaveLength(1);
    expect(element.querySelector('.panel .empty')?.textContent).toBe('Sin dolor registrado en esta zona.');

    await touch('LUMBAR_SPINE');
    expect(element.querySelector('.panel .level')?.textContent?.trim()).toBe('7');
    expect(element.querySelector('.remove')).toBeNull();
  });

  it('compares and normalizes maps as the API keeps them', () => {
    const knee = fakePainZone({ zone: 'KNEE_FRONT_LEFT', types: ['TINGLING', 'SHARP', 'SHARP'] });
    const lumbar = fakePainZone({ zone: 'LUMBAR_SPINE' });
    expect(normalizePainMap([lumbar, knee]).map((zone) => zone.zone)).toEqual([
      'KNEE_FRONT_LEFT',
      'LUMBAR_SPINE',
    ]);
    expect(normalizePainMap([knee])[0].types).toEqual(['SHARP', 'TINGLING']);
    expect(samePainMap([lumbar, knee], [knee, lumbar])).toBe(true);
    expect(samePainMap([lumbar], [{ ...lumbar, intensity: 6 }])).toBe(false);
    expect(samePainMap(null, [])).toBe(false);
    expect(samePainMap(null, null)).toBe(true);
  });

  // TEC-19: the explicit comparator keeps the code-unit order of the codes, without depending on the locale
  it('sorts the kinds of pain of a zone always in the same order of their codes', () => {
    const zone = fakePainZone({
      types: ['TINGLING', 'STIFFNESS', 'DULL', 'SHARP', 'NUMBNESS', 'BURNING', 'DULL'],
    });
    const expected = ['BURNING', 'DULL', 'NUMBNESS', 'SHARP', 'STIFFNESS', 'TINGLING'];

    expect(normalizePainMap([zone])[0].types).toEqual(expected);
    expect(normalizePainMap([{ ...zone, types: [...expected].reverse() }])[0].types).toEqual(expected);
  });
});
