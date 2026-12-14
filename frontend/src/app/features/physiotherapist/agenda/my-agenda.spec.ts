import { provideHttpClient } from '@angular/common/http';
import { HttpTestingController, provideHttpClientTesting } from '@angular/common/http/testing';
import { ComponentFixture, TestBed } from '@angular/core/testing';
import { MatDialog } from '@angular/material/dialog';
import { provideRouter } from '@angular/router';
import { of } from 'rxjs';
import { PhysioAgenda } from '../../../shared/appointments/appointment-api';
import {
  fakePhysioAgenda,
  fakePhysioAppointment,
  WEEK_START,
} from '../../../shared/appointments/appointment-testing';
import { WeekReservations } from '../../../shared/equipment/equipment-api';
import { fakeReservation } from '../../../shared/equipment/equipment-testing';
import { MyAgenda } from './my-agenda';

describe('MyAgenda (MEJ-07)', () => {
  let fixture: ComponentFixture<MyAgenda>;
  let element: HTMLElement;
  let backend: HttpTestingController;

  const clean = (node: Element | null | undefined) =>
    node?.textContent?.replace(/\s+/g, ' ').trim();
  const button = (text: string) =>
    Array.from(element.querySelectorAll<HTMLButtonElement>('button')).find((b) =>
      b.textContent?.includes(text),
    );

  async function answer(agenda: PhysioAgenda | null, error?: number) {
    TestBed.tick();
    const request = backend.expectOne((req) => req.url === '/api/physio/appointments');
    if (error) {
      request.flush(
        { detail: 'Su cuenta no tiene un registro del personal.' },
        { status: error, statusText: 'Error' },
      );
    } else {
      request.flush(agenda);
    }
    // MEJ-12: the equipment reservations of the week load on their own
    for (const pending of backend.match('/api/physio/equipment-reservations')) {
      pending.flush(reservationsWeek);
    }
    await fixture.whenStable();
  }

  let reservationsWeek: WeekReservations = {
    weekStart: WEEK_START,
    weekEnd: '2026-12-05',
    reservations: [],
  };
  beforeEach(() => {
    reservationsWeek = { weekStart: WEEK_START, weekEnd: '2026-12-05', reservations: [] };
  });

  async function open(agenda: PhysioAgenda | null, error?: number): Promise<void> {
    TestBed.configureTestingModule({
      providers: [provideHttpClient(), provideHttpClientTesting(), provideRouter([])],
    });
    backend = TestBed.inject(HttpTestingController);
    fixture = TestBed.createComponent(MyAgenda);
    element = fixture.nativeElement as HTMLElement;
    fixture.detectChanges();
    await answer(agenda, error);
  }

  afterEach(() => backend.verify());

  it('shows today first and then the appointments of the week by day', async () => {
    await open(
      fakePhysioAgenda({
        appointments: [
          fakePhysioAppointment(1),
          fakePhysioAppointment(2, {
            date: '2026-12-02',
            start: '14:00',
            end: '14:45',
            patientName: 'Luis Alberto Quishpe Mena',
          }),
        ],
      }),
    );

    expect(element.querySelector('h1')?.textContent).toContain('Mi Agenda');
    const today = element.querySelector('.today');
    expect(clean(today?.querySelector('h2'))).toBe('Hoy · Lunes 30/11');
    expect(today?.textContent).toContain('Rosa Elena Ortiz Vega');
    expect(today?.textContent).not.toContain('Quishpe');
    const headings = Array.from(element.querySelectorAll('.day-heading')).map(clean);
    expect(headings).toEqual(['Lunes 30/11', 'Miércoles 02/12']);
    expect(element.textContent).toContain('14:00 – 14:45');
    expect(element.textContent).toContain('Seguimiento');
  });

  it('marks the appointment of a patient whose consent is pending (MEJ-16)', async () => {
    await open(
      fakePhysioAgenda({ appointments: [fakePhysioAppointment(1, { consentPending: true })] }),
    );

    expect(element.querySelector('.today')?.textContent).toContain('Consentimiento pendiente');
  });

  it('records the attendance of a started appointment', async () => {
    await open(
      fakePhysioAgenda({ appointments: [fakePhysioAppointment(1, { canRecordAttendance: true })] }),
    );

    button('Atendida')!.click();
    const request = backend.expectOne('/api/appointments/1/status');
    expect(request.request.method).toBe('PATCH');
    expect(request.request.body).toEqual({ status: 'ATTENDED' });
    request.flush({});
    await answer(
      fakePhysioAgenda({ appointments: [fakePhysioAppointment(1, { status: 'ATTENDED' })] }),
    );

    expect(element.querySelector('.message')?.textContent).toContain(
      'La cita de Rosa Elena Ortiz Vega quedó como atendida.',
    );
    expect(button('Atendida')).toBeUndefined();
    expect(element.textContent).toContain('Atendida');
  });

  it('marks a no-show and shows the message of the API when it fails', async () => {
    await open(
      fakePhysioAgenda({ appointments: [fakePhysioAppointment(1, { canRecordAttendance: true })] }),
    );

    button('No asistió')!.click();
    backend
      .expectOne('/api/appointments/1/status')
      .flush(
        { detail: 'La asistencia se registra desde la hora de inicio de la cita.' },
        { status: 422, statusText: 'Unprocessable' },
      );
    await fixture.whenStable();

    expect(element.querySelector('.message.error')?.textContent).toContain(
      'La asistencia se registra desde la hora de inicio de la cita.',
    );
  });

  it('offers "Crear historial" on an initial assessment of a patient without a record (D31)', async () => {
    await open(
      fakePhysioAgenda({
        appointments: [
          fakePhysioAppointment(1, {
            type: 'INITIAL_ASSESSMENT',
            hasClinicalRecord: false,
            patientId: 77,
          }),
          fakePhysioAppointment(2, {
            start: '09:00',
            end: '09:45',
            patientId: 78,
            activeTreatmentId: 31,
          }),
          fakePhysioAppointment(3, { start: '10:00', end: '10:45', patientId: 79 }),
        ],
      }),
    );

    const links = Array.from(element.querySelectorAll('a')).map((a) => [
      clean(a),
      a.getAttribute('href'),
    ]);
    expect(links).toContainEqual([
      'note_add Crear historial',
      '/physio/patients/77/clinical-record/new',
    ]);
    // MEJ-10: a patient with an active treatment opens its record; without one, its clinical record
    expect(links).toContainEqual(['Expediente', '/physio/patients/78/treatments/31']);
    // MEJ-08: the assessment of the active treatment opens with one click
    expect(links).toContainEqual([
      'assignment Valoración',
      '/physio/patients/78/treatments/31/assessment',
    ]);
    expect(links.filter(([, href]) => href?.startsWith('/physio/patients/79/treatments'))).toEqual(
      [],
    );
    // Not started yet: no attendance buttons
    expect(button('Atendida')).toBeUndefined();
  });

  it('completes the assessment of a treatment in it, and opens a new treatment for a returning patient (MEJ-13)', async () => {
    await open(
      fakePhysioAgenda({
        appointments: [
          fakePhysioAppointment(1, {
            type: 'INITIAL_ASSESSMENT',
            patientId: 77,
            activeTreatmentId: 31,
            treatmentInAssessment: true,
          }),
          fakePhysioAppointment(2, {
            start: '09:00',
            end: '09:45',
            type: 'INITIAL_ASSESSMENT',
            patientId: 78,
            activeTreatmentId: null,
          }),
        ],
      }),
    );

    const links = Array.from(element.querySelectorAll('a')).map((a) => [
      clean(a),
      a.getAttribute('href'),
    ]);
    expect(links).toContainEqual([
      'assignment Completar valoración',
      '/physio/patients/77/treatments/31/assessment',
    ]);
    expect(links).toContainEqual([
      'note_add Nuevo tratamiento',
      '/physio/patients/78/clinical-record',
    ]);
    expect(links.filter(([text]) => text?.includes('Registrar sesión'))).toEqual([]);
  });

  it('registers the session of an appointment and then links to it (MEJ-10)', async () => {
    await open(
      fakePhysioAgenda({
        appointments: [
          fakePhysioAppointment(1, {
            patientId: 15,
            activeTreatmentId: 30,
            canRegisterSession: true,
          }),
          fakePhysioAppointment(2, {
            start: '09:00',
            end: '09:45',
            patientId: 16,
            activeTreatmentId: 31,
            status: 'ATTENDED',
            sessionId: 95,
          }),
        ],
      }),
    );

    const links = Array.from(element.querySelectorAll('a')).map((a) => [
      clean(a),
      a.getAttribute('href'),
    ]);
    expect(links).toContainEqual([
      'edit_note Registrar sesión',
      '/physio/patients/15/treatments/30/sessions/new?appointment=1&date=2026-11-30&time=08:00',
    ]);
    expect(links).toContainEqual([
      'task_alt Ver sesión',
      '/physio/patients/16/treatments/31/timeline',
    ]);
  });

  it('shows "Mi horario" as the second tab', async () => {
    await open(fakePhysioAgenda());
    const tabs = Array.from(element.querySelectorAll('[role="tab"]')).map((tab) => clean(tab));
    expect(tabs).toEqual(['Agenda', 'Mi horario']);

    element.querySelectorAll<HTMLElement>('[role="tab"]')[1].click();
    fixture.detectChanges();
    backend.expectOne('/api/physio/schedule').flush({
      staffId: 4,
      fullName: 'Valeria Andrade Ruiz',
      openingTime: '07:00',
      closingTime: '20:00',
      slots: [],
    });
    await fixture.whenStable();
    expect(element.textContent).toContain('Horario semanal');
    // Inside the tab, the schedule has no page header of its own
    expect(element.querySelectorAll('app-page-header').length).toBe(1);
  });

  it('moves to another week, where today is not shown', async () => {
    await open(fakePhysioAgenda());

    element.querySelector<HTMLButtonElement>('[aria-label="Semana siguiente"]')!.click();
    TestBed.tick();
    const request = backend.expectOne((req) => req.url === '/api/physio/appointments');
    expect(request.request.params.get('weekStart')).toBe('2026-12-07');
    request.flush(fakePhysioAgenda({ weekStart: '2026-12-07', weekEnd: '2026-12-12' }));
    const reservations = backend.expectOne((req) => req.url === '/api/physio/equipment-reservations');
    expect(reservations.request.params.get('weekStart')).toBe('2026-12-07');
    reservations.flush({ weekStart: '2026-12-07', weekEnd: '2026-12-12', reservations: [] });
    await fixture.whenStable();

    expect(element.querySelector('.today')).toBeNull();
    expect(element.textContent).toContain('No tiene citas esta semana.');
    expect(WEEK_START).toBe('2026-11-30');
  });

  it('says when the account has no staff record', async () => {
    await open(null, 404);

    expect(element.textContent).toContain('Su cuenta no tiene un registro del personal');
  });
  describe('equipment (MEJ-12)', () => {
    const future = { date: '2026-12-02', start: '09:00', end: '09:45' };

    it('shows the reservations of each appointment, the released ones with their reason', async () => {
      reservationsWeek = {
        weekStart: WEEK_START,
        weekEnd: '2026-12-05',
        reservations: [
          fakeReservation({ appointmentId: 1, date: future.date, start: '09:00', end: '09:20' }),
          fakeReservation({
            id: 31,
            appointmentId: 1,
            unitName: 'Ultrasonido terapéutico',
            unitCode: 'US-01',
            date: future.date,
            start: '09:20',
            end: '09:40',
            status: 'RELEASED',
            releaseReason: 'MAINTENANCE',
            releaseReasonLabel: 'Mantenimiento del equipo',
          }),
        ],
      };
      await open(fakePhysioAgenda({ appointments: [fakePhysioAppointment(1, future)] }));

      const items = Array.from(element.querySelectorAll('.reservation')).map(clean);
      expect(items[0]).toContain('Electroestimulador TENS · TENS-01 09:00–09:20');
      expect(items[0]).toContain('Liberar');
      expect(items[1]).toContain('Liberada: Mantenimiento del equipo');
      expect(items[1]).not.toContain('Liberar ');
      expect(element.querySelector('.reservation.released')).not.toBeNull();
    });

    it('offers "Reservar equipo" only in a scheduled appointment that has not ended', async () => {
      await open(
        fakePhysioAgenda({
          appointments: [
            fakePhysioAppointment(1, future),
            fakePhysioAppointment(2, { ...future, start: '10:00', end: '10:45', status: 'ATTENDED' }),
            fakePhysioAppointment(3, { date: '2026-11-28', start: '08:00', end: '08:45' }),
          ],
        }),
      );

      const reserveButtons = Array.from(element.querySelectorAll('button')).filter((b) =>
        b.textContent?.includes('Reservar equipo'),
      );
      expect(reserveButtons.length).toBe(1);
    });

    it('reserves a unit from the dialog and reloads the reservations', async () => {
      await open(fakePhysioAgenda({ appointments: [fakePhysioAppointment(1, future)] }));
      const reservation = fakeReservation({ appointmentId: 1, date: future.date, start: '09:00', end: '09:45' });
      const opened = vi
        .spyOn(TestBed.inject(MatDialog), 'open')
        .mockReturnValue({ afterClosed: () => of(reservation) } as never);

      button('Reservar equipo')!.click();
      expect(opened.mock.calls[0][1]?.data).toEqual({ appointment: fakePhysioAppointment(1, future) });
      TestBed.tick();
      backend.expectOne((req) => req.url === '/api/physio/equipment-reservations').flush({
        ...reservationsWeek,
        reservations: [reservation],
      });
      await fixture.whenStable();

      expect(element.textContent).toContain(
        'Se reservó Electroestimulador TENS de 09:00 a 09:45 para la cita de Rosa Elena Ortiz Vega.',
      );
      expect(clean(element.querySelector('.reservation'))).toContain('09:00–09:45');
    });

    it('releases an active reservation after confirming', async () => {
      reservationsWeek = {
        ...reservationsWeek,
        reservations: [fakeReservation({ appointmentId: 1, date: future.date, start: '09:00', end: '09:20' })],
      };
      await open(fakePhysioAgenda({ appointments: [fakePhysioAppointment(1, future)] }));
      vi.spyOn(TestBed.inject(MatDialog), 'open').mockReturnValue({
        afterClosed: () => of(true),
      } as never);

      element.querySelector<HTMLButtonElement>('[aria-label="Liberar Electroestimulador TENS"]')!.click();
      const release = backend.expectOne('/api/physio/equipment-reservations/30/release');
      expect(release.request.method).toBe('POST');
      release.flush(fakeReservation({ status: 'RELEASED', releaseReason: 'PHYSIOTHERAPIST' }));
      TestBed.tick();
      backend.expectOne((req) => req.url === '/api/physio/equipment-reservations').flush({
        ...reservationsWeek,
        reservations: [],
      });
      await fixture.whenStable();

      expect(element.textContent).toContain('Se liberó Electroestimulador TENS de la cita de Rosa Elena Ortiz Vega.');
      expect(element.querySelector('.reservation')).toBeNull();
    });
  });
});
