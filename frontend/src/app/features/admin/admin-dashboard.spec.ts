import { provideHttpClient } from '@angular/common/http';
import { HttpTestingController, provideHttpClientTesting } from '@angular/common/http/testing';
import { ComponentFixture, TestBed } from '@angular/core/testing';
import { MatDialog } from '@angular/material/dialog';
import { provideRouter, Router } from '@angular/router';
import { of } from 'rxjs';
import { logInForTest } from '../../core/auth/auth-testing';
import { fakeAgenda, fakeAppointment } from '../../shared/appointments/appointment-testing';
import { fakePatient } from '../../shared/people/patient-testing';
import { AdminDashboard } from './admin-dashboard';

const TODAY = '2026-12-01';
const STATS = { patients: 40, portalActive: 25, portalPending: 5, withoutPortal: 10 };

describe('AdminDashboard (RHE-61)', () => {
  let fixture: ComponentFixture<AdminDashboard>;
  let backend: HttpTestingController;
  let element: HTMLElement;

  const text = (selector: string) =>
    element.querySelector(selector)?.textContent?.replace(/\s+/g, ' ').trim() ?? '';
  const retry = (selector: string) =>
    Array.from(element.querySelectorAll<HTMLButtonElement>(`${selector} button`)).find((b) =>
      b.textContent?.includes('Reintentar'),
    );

  function render(): void {
    fixture = TestBed.createComponent(AdminDashboard);
    element = fixture.nativeElement as HTMLElement;
    fixture.detectChanges();
    TestBed.tick();
  }

  async function settle(): Promise<void> {
    fixture.detectChanges();
    await fixture.whenStable();
  }

  beforeEach(() => {
    TestBed.configureTestingModule({
      providers: [provideRouter([]), provideHttpClient(), provideHttpClientTesting()],
    });
    backend = TestBed.inject(HttpTestingController);
    logInForTest('ADMINISTRATOR', 'Carla Mena', 3);
  });

  afterEach(() => backend.verify());

  it('shows the appointments of today in order, the indicators and the shortcuts', async () => {
    render();
    backend.expectOne('/api/people/stats').flush(STATS);
    backend.expectOne('/api/appointments/agenda').flush(
      fakeAgenda({
        today: TODAY,
        appointments: [
          fakeAppointment(2, { date: TODAY, start: '10:00', consentPending: true }),
          fakeAppointment(1, {
            date: TODAY,
            start: '08:45',
            patientName: 'Luis Andrade',
            type: 'INITIAL_ASSESSMENT',
            status: 'ATTENDED',
          }),
          // Another day of the week is not today
          fakeAppointment(3, { date: '2026-12-02', patientName: 'Otro Día' }),
        ],
      }),
    );
    await settle();

    expect(text('app-hero-banner')).toContain('Hola, Carla');
    expect(text('app-hero-banner')).toContain('martes 1 de diciembre');
    const rows = Array.from(element.querySelectorAll('.today li')).map((row) =>
      row.textContent?.replace(/\s+/g, ' ').trim(),
    );
    expect(rows).toHaveLength(2);
    expect(rows[0]).toContain('08:45');
    expect(rows[0]).toContain('Luis Andrade');
    expect(rows[0]).toContain('Evaluación inicial · Valeria Andrade Ruiz');
    expect(rows[0]).toContain('Atendida');
    expect(rows[1]).toContain('Consentimiento pendiente');
    expect(element.querySelector('.today li a')?.getAttribute('href')).toBe('/admin/patients/101');
    expect(
      Array.from(element.querySelectorAll('app-stat-card .value')).map((v) => v.textContent),
    ).toEqual(['40', '25', '5', '10']);
    expect(
      Array.from(element.querySelectorAll('.quick a')).map((a) => a.getAttribute('href')),
    ).toEqual(['/admin/agenda', '/admin/patients', '/admin/equipment', '/admin/audit']);
    expect(element.textContent).not.toContain('próximamente');
  });

  it('says so on a day without appointments', async () => {
    render();
    backend.expectOne('/api/people/stats').flush(STATS);
    backend.expectOne('/api/appointments/agenda').flush(fakeAgenda({ appointments: [] }));
    await settle();

    expect(text('.today')).toContain('No hay citas para hoy.');
  });

  it('loads each part on its own: a failure of one keeps the other and offers to try again', async () => {
    render();
    backend.expectOne('/api/people/stats').flush(null, { status: 503, statusText: 'Unavailable' });
    backend.expectOne('/api/appointments/agenda').flush(fakeAgenda({ appointments: [] }));
    await settle();

    expect(text('[role="alert"]')).toContain('No se pudieron cargar los indicadores');
    expect(text('.today')).toContain('No hay citas para hoy.');
    retry('[role="alert"]')!.click();
    TestBed.tick();
    backend.expectOne('/api/people/stats').flush(STATS);
    await settle();
    expect(element.querySelectorAll('app-stat-card')).toHaveLength(4);
  });

  it('keeps the indicators and the shortcuts when the appointments fail', async () => {
    render();
    backend.expectOne('/api/people/stats').flush(STATS);
    backend
      .expectOne('/api/appointments/agenda')
      .flush(null, { status: 503, statusText: 'Unavailable' });
    await settle();

    expect(text('.today')).toContain('No se pudieron cargar las citas.');
    expect(element.querySelectorAll('app-stat-card')).toHaveLength(4);
    expect(element.querySelectorAll('.quick a')).toHaveLength(4);
    retry('.today')!.click();
    TestBed.tick();
    backend.expectOne('/api/appointments/agenda').flush(fakeAgenda({ appointments: [] }));
    await settle();
    expect(text('.today')).toContain('No hay citas para hoy.');
  });

  it('registers a patient with the form of the registry and opens its record', async () => {
    render();
    backend.expectOne('/api/people/stats').flush(STATS);
    backend.expectOne('/api/appointments/agenda').flush(fakeAgenda());
    await settle();
    const open = vi.spyOn(TestBed.inject(MatDialog), 'open').mockReturnValue({
      afterClosed: () => of({ type: 'PATIENT', patient: fakePatient(15) }),
    } as never);
    const navigate = vi.spyOn(TestBed.inject(Router), 'navigate').mockResolvedValue(true);

    element.querySelector<HTMLButtonElement>('.quick button')!.click();

    expect(open).toHaveBeenCalled();
    expect(navigate).toHaveBeenCalledWith(['/admin/patients', 15]);
  });
});
