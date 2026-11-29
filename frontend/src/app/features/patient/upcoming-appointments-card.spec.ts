import { provideHttpClient } from '@angular/common/http';
import { HttpTestingController, provideHttpClientTesting } from '@angular/common/http/testing';
import { ComponentFixture, TestBed } from '@angular/core/testing';
import { PortalAppointment } from './portal-api';
import { UpcomingAppointmentsCard } from './upcoming-appointments-card';

describe('UpcomingAppointmentsCard (MEJ-07)', () => {
  let fixture: ComponentFixture<UpcomingAppointmentsCard>;
  let element: HTMLElement;
  let backend: HttpTestingController;

  const clean = (node: Element | null | undefined) => node?.textContent?.replace(/\s+/g, ' ').trim();

  async function open(respond: (request: ReturnType<HttpTestingController['expectOne']>) => void) {
    TestBed.configureTestingModule({
      providers: [provideHttpClient(), provideHttpClientTesting()],
    });
    backend = TestBed.inject(HttpTestingController);
    fixture = TestBed.createComponent(UpcomingAppointmentsCard);
    element = fixture.nativeElement as HTMLElement;
    fixture.detectChanges();
    TestBed.tick();
    respond(backend.expectOne('/api/portal/appointments'));
    await fixture.whenStable();
  }

  afterEach(() => backend.verify());

  it('lists the upcoming appointments with the day, the hours, the type and the physiotherapist', async () => {
    const appointments: PortalAppointment[] = [
      {
        date: '2026-11-30',
        start: '08:00',
        end: '08:45',
        type: 'INITIAL_ASSESSMENT',
        physiotherapistName: 'Valeria Andrade Ruiz',
      },
      { date: '2026-12-02', start: '14:00', end: '14:45', type: 'FOLLOW_UP', physiotherapistName: null },
    ];
    await open((request) => request.flush(appointments));

    expect(element.querySelector('h2')?.textContent).toContain('Mis próximas citas');
    const items = Array.from(element.querySelectorAll('.item')).map((item) => [
      clean(item.querySelector('.when')),
      clean(item.querySelector('.hours')),
      clean(item.querySelector('.meta')),
    ]);
    expect(items).toEqual([
      ['lunes 30 de noviembre', '08:00 – 08:45', 'Evaluación inicial · Valeria Andrade Ruiz'],
      ['miércoles 2 de diciembre', '14:00 – 14:45', 'Seguimiento'],
    ]);
    // Read only: the reception books, moves and cancels
    expect(element.querySelectorAll('button, a, input').length).toBe(0);
    expect(element.textContent).toContain('comunícate con la recepción');
  });

  it('says when there are no appointments', async () => {
    await open((request) => request.flush([]));

    expect(element.textContent).toContain('No tienes citas agendadas.');
  });

  it('offers to retry when the appointments cannot be loaded', async () => {
    await open((request) => request.flush({}, { status: 500, statusText: 'Server Error' }));

    expect(element.textContent).toContain('No se pudieron cargar tus citas.');
    expect(element.querySelector('button')?.textContent).toContain('Reintentar');
  });
});
