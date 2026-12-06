import { provideHttpClient } from '@angular/common/http';
import { HttpTestingController, provideHttpClientTesting } from '@angular/common/http/testing';
import { ComponentFixture, TestBed } from '@angular/core/testing';
import { fakeUsage } from '../../../shared/equipment/equipment-testing';
import { EquipmentUsage } from './equipment-usage';

describe('EquipmentUsage (MEJ-12)', () => {
  let fixture: ComponentFixture<EquipmentUsage>;
  let element: HTMLElement;
  let backend: HttpTestingController;

  const clean = (node: Element | null | undefined) => node?.textContent?.replace(/\s+/g, ' ').trim();

  function type(name: 'from' | 'to', value: string) {
    const input = element.querySelector<HTMLInputElement>(`input[formcontrolname="${name}"]`)!;
    input.value = value;
    input.dispatchEvent(new Event('input'));
  }

  beforeEach(async () => {
    TestBed.configureTestingModule({ providers: [provideHttpClient(), provideHttpClientTesting()] });
    backend = TestBed.inject(HttpTestingController);
    fixture = TestBed.createComponent(EquipmentUsage);
    element = fixture.nativeElement as HTMLElement;
    fixture.detectChanges();
    TestBed.tick();
    const request = backend.expectOne((req) => req.url === '/api/equipment/usage');
    expect(request.request.params.keys()).toEqual([]);
    request.flush(fakeUsage());
    await fixture.whenStable();
  });

  afterEach(() => backend.verify());

  it('draws one bar per unit, relative to the most used, with its hours and its share of the clinic hours', () => {
    expect(element.textContent).toContain('Del 01/12/2026 al 02/12/2026');
    const rows = element.querySelectorAll('.bar-row');
    expect(rows.length).toBe(2);
    expect(clean(rows[0])).toContain('Electroestimulador TENS');
    expect(clean(rows[0].querySelector('.value'))).toBe('1,5 h · 5,8 %');
    expect(rows[0].querySelector<HTMLElement>('.bar')!.style.width).toBe('100%');
    expect(rows[1].querySelector<HTMLElement>('.bar')!.style.width).toBe('0%');
    expect(clean(rows[1])).toContain('En mantenimiento');
    // The same values for screen readers
    const cells = Array.from(element.querySelectorAll('table tbody tr:first-child > *')).map(clean);
    expect(cells).toEqual(['Electroestimulador TENS (TENS-01)', '1,5 h', '3', '5,8 %']);
  });

  it('asks for the period typed and never for an inverted one', async () => {
    type('from', '2026-11-01');
    TestBed.tick();
    const request = backend.expectOne((req) => req.url === '/api/equipment/usage');
    expect(request.request.params.get('from')).toBe('2026-11-01');
    request.flush(fakeUsage({ from: '2026-11-01' }));
    await fixture.whenStable();

    type('to', '2026-10-01');
    TestBed.tick();
    await fixture.whenStable();
    expect(element.textContent).toContain('La fecha inicial no puede ser posterior a la fecha final.');
    backend.expectNone((req) => req.url === '/api/equipment/usage');
  });
});
