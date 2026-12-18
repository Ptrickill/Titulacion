import { provideHttpClient } from '@angular/common/http';
import { HttpTestingController, provideHttpClientTesting } from '@angular/common/http/testing';
import { ComponentFixture, TestBed } from '@angular/core/testing';
import { Occupancy } from './equipment-api';
import { fakeOccupancy } from './equipment-testing';
import { OccupancyCalendar } from './occupancy-calendar';

describe('OccupancyCalendar (MEJ-12)', () => {
  let fixture: ComponentFixture<OccupancyCalendar>;
  let element: HTMLElement;
  let backend: HttpTestingController;

  const clean = (node: Element | null | undefined) => node?.textContent?.replace(/\s+/g, ' ').trim();

  async function answer(occupancy: Occupancy, check?: (params: URLSearchParams) => void) {
    TestBed.tick();
    const request = backend.expectOne((req) => req.url === '/api/equipment/occupancy');
    check?.(new URLSearchParams(request.request.params.toString()));
    request.flush(occupancy);
    await fixture.whenStable();
  }

  beforeEach(async () => {
    TestBed.configureTestingModule({ providers: [provideHttpClient(), provideHttpClientTesting()] });
    backend = TestBed.inject(HttpTestingController);
    fixture = TestBed.createComponent(OccupancyCalendar);
    fixture.componentRef.setInput('note', 'Nunca el paciente.');
    element = fixture.nativeElement as HTMLElement;
    fixture.detectChanges();
    await answer(fakeOccupancy(), (params) => {
      expect(params.get('view')).toBe('DAY');
      expect(params.has('date')).toBe(false);
    });
  });

  afterEach(() => backend.verify());

  it('places the reservations and the maintenances of the day on each unit, never the patient', () => {
    expect(element.textContent).toContain('Miércoles 2 de diciembre');
    expect(element.textContent).toContain('Nunca el paciente.');
    const rows = element.querySelectorAll('.timeline-row');
    expect(rows.length).toBe(2);
    const reservation = rows[0].querySelector<HTMLElement>('.block')!;
    expect(reservation.getAttribute('aria-label')).toBe('08:00–08:20 · Lucía Andrade');
    // 20 minutes are too narrow for the time: only the color, with the time in the tooltip
    expect(clean(reservation)).toBe('');
    expect(reservation.getAttribute('title')).toBe('08:00–08:20 · Lucía Andrade');
    // 08:00 is 60 of the 780 minutes from 07:00 to 20:00
    expect(Number.parseFloat(reservation.style.left)).toBeCloseTo((60 / 780) * 100, 3);
    const maintenance = rows[1].querySelector('.block.maintenance');
    expect(maintenance?.getAttribute('aria-label')).toBe(
      '13:00–15:00 · Mantenimiento: Calibración preventiva',
    );
    expect(clean(maintenance)).toBe('13:00');
    expect(clean(rows[1].querySelector('.unit-cell'))).toContain('En mantenimiento');
    // The narrow screens read the same items as a list
    expect(clean(element.querySelector('.compact'))).toContain('08:00–08:20 · Lucía Andrade');
  });

  it('moves day by day, skipping Sunday, and back to today', async () => {
    element.querySelector<HTMLButtonElement>('[aria-label="Día siguiente"]')!.click();
    await answer(fakeOccupancy({ from: '2026-12-03', to: '2026-12-03' }), (params) =>
      expect(params.get('date')).toBe('2026-12-03'),
    );
    element.querySelector<HTMLButtonElement>('[aria-label="Día siguiente"]')!.click();
    await answer(fakeOccupancy({ from: '2026-12-04', to: '2026-12-04' }));
    element.querySelector<HTMLButtonElement>('[aria-label="Día siguiente"]')!.click();
    await answer(fakeOccupancy({ from: '2026-12-05', to: '2026-12-05' }));
    element.querySelector<HTMLButtonElement>('[aria-label="Día siguiente"]')!.click();
    await answer(fakeOccupancy({ from: '2026-12-07', to: '2026-12-07' }), (params) =>
      expect(params.get('date')).toBe('2026-12-07'),
    );

    const today = Array.from(element.querySelectorAll('button')).find((b) => b.textContent?.trim() === 'Hoy')!;
    today.click();
    await answer(fakeOccupancy(), (params) => expect(params.has('date')).toBe(false));
  });

  it('shows the week as a grid of units and days', async () => {
    element.querySelectorAll<HTMLButtonElement>('mat-button-toggle button')[1].click();
    await answer(fakeOccupancy({ from: '2026-11-30', to: '2026-12-05' }), (params) =>
      expect(params.get('view')).toBe('WEEK'),
    );

    const headings = Array.from(element.querySelectorAll('.week thead th')).map(clean);
    expect(headings).toEqual(['Equipo', 'Lun 30/11', 'Mar 01/12', 'Mié 02/12', 'Jue 03/12', 'Vie 04/12', 'Sáb 05/12']);
    const firstRow = element.querySelectorAll('.week tbody tr')[0];
    expect(clean(firstRow.querySelectorAll('td')[2])).toBe('08:00–08:20 · Lucía Andrade');
    expect(clean(firstRow.querySelectorAll('td')[0])).toBe('Libre');
  });
});
