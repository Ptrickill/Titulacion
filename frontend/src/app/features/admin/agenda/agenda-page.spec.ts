import { provideHttpClient } from '@angular/common/http';
import { HttpTestingController, provideHttpClientTesting } from '@angular/common/http/testing';
import { ComponentFixture, TestBed } from '@angular/core/testing';
import { MatDialog } from '@angular/material/dialog';
import { provideRouter } from '@angular/router';
import { of } from 'rxjs';
import { Agenda } from '../../../shared/appointments/appointment-api';
import {
  fakeAgenda,
  fakeAppointment,
  WEEK_START,
} from '../../../shared/appointments/appointment-testing';
import { AgendaPage, daysOf } from './agenda-page';
import { AppointmentDialogData } from './appointment-dialog';
import { BookingWizardData } from './booking-wizard-dialog';

describe('AgendaPage (MEJ-07)', () => {
  let fixture: ComponentFixture<AgendaPage>;
  let element: HTMLElement;
  let backend: HttpTestingController;
  const dialog = { open: vi.fn() };

  const clean = (node: Element | null | undefined) =>
    node?.textContent?.replace(/\s+/g, ' ').trim();
  const days = () => Array.from(element.querySelectorAll<HTMLElement>('.day'));
  const button = (text: string) =>
    Array.from(document.querySelectorAll<HTMLButtonElement>('button')).find((b) =>
      b.textContent?.includes(text),
    )!;

  async function answer(agenda: Agenda = fakeAgenda(), params: Record<string, string> = {}) {
    TestBed.tick();
    const request = backend.expectOne((req) => req.url === '/api/appointments/agenda');
    for (const [name, value] of Object.entries(params)) {
      expect(request.request.params.get(name)).toBe(value);
    }
    request.flush(agenda);
    await fixture.whenStable();
  }

  async function open(agenda: Agenda = fakeAgenda()): Promise<void> {
    TestBed.configureTestingModule({
      providers: [
        provideHttpClient(),
        provideHttpClientTesting(),
        provideRouter([]),
        { provide: MatDialog, useValue: dialog },
      ],
    });
    backend = TestBed.inject(HttpTestingController);
    fixture = TestBed.createComponent(AgendaPage);
    element = fixture.nativeElement as HTMLElement;
    fixture.detectChanges();
    await answer(agenda);
  }

  beforeEach(() => dialog.open.mockReset());
  afterEach(() => backend.verify());

  it('shows the week from Monday to Saturday with the appointments and the free times in order', async () => {
    await open();

    expect(element.querySelector('h1')?.textContent).toContain('Agenda');
    expect(clean(element.querySelector('app-week-navigator .range'))).toContain(
      '30/11 – 05/12/2026',
    );
    expect(days().map((day) => clean(day.querySelector('.long')))).toEqual([
      'Lunes 30/11',
      'Martes 01/12',
      'Miércoles 02/12',
      'Jueves 03/12',
      'Viernes 04/12',
      'Sábado 05/12',
    ]);
    const monday = days()[0];
    const items = Array.from(monday.querySelectorAll('.items > li')).map(clean);
    // The appointment at 08:00 of Andrade, then the free times: at 08:00 only Cevallos, at 08:45 both
    expect(items[0]).toContain('08:00 – 08:45');
    expect(items[0]).toContain('Rosa Elena Ortiz Vega');
    expect(items[0]).toContain('Valeria Andrade Ruiz');
    expect(items[0]).toContain('Seguimiento');
    expect(items[0]).toContain('Agendada');
    const free = Array.from(monday.querySelectorAll('.free')).map(
      (time) => `${clean(time.querySelector('.time'))} ${clean(time.querySelector('.free-label'))}`,
    );
    expect(free).toEqual(['08:00 1 libre', '08:45 2 libres', '09:30 1 libre']);
    expect(items.length).toBe(4);
    expect(clean(days()[1])).toContain('Sin espacios ni citas');
    expect(element.textContent).toContain('Cada cita dura 45 minutos.');
  });

  it('marks the appointment of a patient whose consent is pending (MEJ-16)', async () => {
    await open(fakeAgenda({ appointments: [fakeAppointment(1, { consentPending: true })] }));

    expect(clean(days()[0].querySelector('.items > li'))).toContain('Consentimiento pendiente');
  });

  it('filters by physiotherapist and moves between weeks', async () => {
    await open();

    fixture.componentInstance['selectPhysiotherapist'](4);
    await answer(fakeAgenda({ physiotherapists: [fakeAgenda().physiotherapists[0]] }), {
      staffId: '4',
    });
    // The selector keeps every physiotherapist, and a single one shows "Libre"
    expect(fixture.componentInstance['physiotherapists']().length).toBe(2);

    element.querySelector<HTMLButtonElement>('[aria-label="Semana siguiente"]')!.click();
    await answer(
      fakeAgenda({
        weekStart: '2026-12-07',
        weekEnd: '2026-12-12',
        appointments: [],
        freeSlots: [],
      }),
      {
        weekStart: '2026-12-07',
        staffId: '4',
      },
    );
    expect(clean(element.querySelector('app-week-navigator .range'))).toContain(
      '07/12 – 12/12/2026',
    );

    button('Esta semana').click();
    TestBed.tick();
    const current = backend.expectOne((req) => req.url === '/api/appointments/agenda');
    expect(current.request.params.has('weekStart')).toBe(false);
    current.flush(fakeAgenda());
    await fixture.whenStable();
  });

  it('opens "Agendar cita" with the physiotherapists free at that time and reloads after booking', async () => {
    await open();
    const saved = fakeAppointment(9, { staffId: 5, start: '08:45', end: '09:30' });
    dialog.open.mockReturnValue({ afterClosed: () => of(saved) });

    element
      .querySelector<HTMLButtonElement>(
        '[aria-label="Agendar el lunes 30/11 a las 08:45 (2 fisioterapeutas libres)"]',
      )!
      .click();

    const data = dialog.open.mock.calls[0][1].data as AppointmentDialogData;
    expect(data).toEqual({
      date: WEEK_START,
      start: '08:45',
      end: '09:30',
      physiotherapists: [
        { staffId: 4, fullName: 'Valeria Andrade Ruiz' },
        { staffId: 5, fullName: 'Mateo Cevallos Lara' },
      ],
      appointment: undefined,
    });
    await answer();
    expect(element.querySelector('.message')?.textContent).toContain(
      'Cita agendada para el lunes 30/11 a las 08:45.',
    );
  });

  it('reschedules an appointment into the free time chosen next', async () => {
    await open();
    element
      .querySelector<HTMLButtonElement>(
        '[aria-label="Acciones de la cita de Rosa Elena Ortiz Vega"]',
      )!
      .click();
    await fixture.whenStable();
    button('Reprogramar').click();
    await fixture.whenStable();
    expect(element.querySelector('.rescheduling')?.textContent).toContain(
      'Elija el nuevo espacio para la cita de Rosa Elena Ortiz Vega',
    );

    dialog.open.mockReturnValue({
      afterClosed: () => of(fakeAppointment(1, { start: '09:30', end: '10:15' })),
    });
    element
      .querySelector<HTMLButtonElement>('[aria-label^="Mover la cita al lunes 30/11 a las 09:30"]')!
      .click();

    const data = dialog.open.mock.calls[0][1].data as AppointmentDialogData;
    expect(data.appointment?.id).toBe(1);
    expect(data.physiotherapists).toEqual([{ staffId: 4, fullName: 'Valeria Andrade Ruiz' }]);
    await answer();
    expect(element.querySelector('.rescheduling')).toBeNull();
    expect(element.querySelector('.message')?.textContent).toContain('Cita reprogramada');
  });

  it('says how many equipment reservations a reschedule released (MEJ-12)', async () => {
    await open();
    element
      .querySelector<HTMLButtonElement>(
        '[aria-label="Acciones de la cita de Rosa Elena Ortiz Vega"]',
      )!
      .click();
    await fixture.whenStable();
    button('Reprogramar').click();
    await fixture.whenStable();

    dialog.open.mockReturnValue({
      afterClosed: () =>
        of(fakeAppointment(1, { start: '09:30', end: '10:15', releasedEquipmentReservations: 2 })),
    });
    element
      .querySelector<HTMLButtonElement>('[aria-label^="Mover la cita al lunes 30/11 a las 09:30"]')!
      .click();
    await answer();

    expect(element.querySelector('.message')?.textContent).toContain(
      'Se liberaron 2 reservas de equipos que ya no coincidían con la cita.',
    );
  });

  it('cancels an appointment after the confirmation', async () => {
    await open();
    dialog.open.mockReturnValue({ afterClosed: () => of(true) });
    element
      .querySelector<HTMLButtonElement>(
        '[aria-label="Acciones de la cita de Rosa Elena Ortiz Vega"]',
      )!
      .click();
    await fixture.whenStable();
    button('Cancelar cita').click();

    expect(dialog.open.mock.calls[0][1].data.message).toContain(
      'La cita de Rosa Elena Ortiz Vega del lunes 30/11 a las 08:00 quedará cancelada',
    );
    const request = backend.expectOne('/api/appointments/1/status');
    expect(request.request.method).toBe('PATCH');
    expect(request.request.body).toEqual({ status: 'CANCELLED' });
    request.flush(fakeAppointment(1, { status: 'CANCELLED' }));
    await answer(fakeAgenda({ appointments: [] }));

    expect(element.querySelector('.message')?.textContent).toContain(
      'Se canceló la cita de Rosa Elena Ortiz Vega.',
    );
  });

  it('offers to retry when the agenda cannot be loaded', async () => {
    TestBed.configureTestingModule({
      providers: [
        provideHttpClient(),
        provideHttpClientTesting(),
        provideRouter([]),
        { provide: MatDialog, useValue: dialog },
      ],
    });
    backend = TestBed.inject(HttpTestingController);
    fixture = TestBed.createComponent(AgendaPage);
    element = fixture.nativeElement as HTMLElement;
    fixture.detectChanges();
    TestBed.tick();
    backend
      .expectOne((req) => req.url === '/api/appointments/agenda')
      .flush({}, { status: 500, statusText: 'Server Error' });
    await fixture.whenStable();

    expect(element.textContent).toContain('No se pudo cargar la agenda');
    expect(button('Reintentar')).toBeTruthy();
  });

  it('shows the appointments cancelled by the system with the chip and rebooks the ones of a deactivated physiotherapist (TEC-17)', async () => {
    await open();
    expect(element.querySelector('.system-cancelled')).toBeNull();

    element.querySelector<HTMLElement>('.system-cancelled-chip [role="option"]')!.click();
    await answer(
      fakeAgenda({
        systemCancelled: [
          fakeAppointment(7, {
            patientName: 'Luis Andrés Mena Paz',
            start: '09:30',
            end: '10:15',
            status: 'CANCELLED',
            cancellationReason: 'PHYSIOTHERAPIST_INACTIVE',
            type: 'INITIAL_ASSESSMENT',
          }),
          fakeAppointment(8, {
            patientName: 'Marta Lucía Pozo Rey',
            start: '10:15',
            end: '11:00',
            status: 'CANCELLED',
            cancellationReason: 'CONSENT_REVOKED',
          }),
        ],
      }),
      { includeSystemCancelled: 'true' },
    );

    expect(element.querySelector('.system-cancelled-hint')?.textContent).toContain(
      '2 citas canceladas por el sistema esta semana.',
    );
    const cancelled = Array.from(element.querySelectorAll('.system-cancelled')).map(clean);
    expect(cancelled[0]).toContain('Luis Andrés Mena Paz');
    expect(cancelled[0]).toContain('Fisioterapeuta desactivado');
    expect(cancelled[1]).toContain('Consentimiento revocado');
    // Only the appointment of a deactivated physiotherapist can be booked again
    expect(
      element.querySelector('[aria-label="Reagendar la cita de Marta Lucía Pozo Rey"]'),
    ).toBeNull();
    element
      .querySelector<HTMLButtonElement>('[aria-label="Reagendar la cita de Luis Andrés Mena Paz"]')!
      .click();
    await fixture.whenStable();
    expect(element.querySelector('.rescheduling')?.textContent).toContain(
      'Elija el nuevo espacio para reagendar la cita de Luis Andrés Mena Paz',
    );

    dialog.open.mockReturnValue({
      afterClosed: () => of(fakeAppointment(20, { start: '08:45', end: '09:30' })),
    });
    element
      .querySelector<HTMLButtonElement>(
        '[aria-label^="Reagendar la cita el lunes 30/11 a las 08:45"]',
      )!
      .click();
    const data = dialog.open.mock.calls[0][1].data as AppointmentDialogData;
    expect(data.rebook?.id).toBe(7);
    expect(data.appointment).toBeUndefined();
    await answer(fakeAgenda(), { includeSystemCancelled: 'true' });
    expect(element.querySelector('.message')?.textContent).toContain(
      'Cita reagendada para el lunes 30/11 a las 08:45.',
    );
  });

  it('says when the system cancelled nothing that week', async () => {
    await open();
    element.querySelector<HTMLElement>('.system-cancelled-chip [role="option"]')!.click();
    await answer(fakeAgenda(), { includeSystemCancelled: 'true' });

    expect(element.querySelector('.system-cancelled-hint')?.textContent).toContain(
      'No hay citas canceladas por el sistema esta semana.',
    );
  });

  it('groups the free slots of the same start and puts the appointments first', () => {
    const [monday] = daysOf(fakeAgenda());

    expect(monday.items.map((item) => `${item.kind}:${item.start}`)).toEqual([
      'appointment:08:00',
      'free:08:00',
      'free:08:45',
      'free:09:30',
    ]);
  });

  it('puts the appointments cancelled by the system after the ones of the same time', () => {
    const [monday] = daysOf(
      fakeAgenda({
        systemCancelled: [
          fakeAppointment(9, { status: 'CANCELLED', cancellationReason: 'PATIENT_BLOCKED' }),
        ],
      }),
    );

    expect(monday.items.slice(0, 3).map((item) => `${item.kind}:${item.start}`)).toEqual([
      'appointment:08:00',
      'cancelled:08:00',
      'free:08:00',
    ]);
  });

  it('opens "Agendar cita" and "Agendar serie" from the header with the physiotherapists of the week (MEJ-13)', async () => {
    await open();
    dialog.open.mockReturnValue({
      afterClosed: () => of({ created: 1, date: WEEK_START, start: '09:30' }),
    });

    button('Agendar cita').click();

    let data = dialog.open.mock.calls[0][1].data as BookingWizardData;
    expect(data.series).toBe(false);
    expect(data.today).toBe('2026-11-28');
    expect(data.physiotherapists.map((option) => option.staffId)).toEqual([4, 5]);
    await answer();
    expect(element.querySelector('.message')?.textContent).toContain(
      'Cita agendada para el lunes 30/11 a las 09:30.',
    );

    dialog.open.mockReturnValue({ afterClosed: () => of({ created: 6 }) });
    button('Agendar serie').click();
    data = dialog.open.mock.calls[1][1].data as BookingWizardData;
    expect(data.series).toBe(true);
    await answer();
    expect(element.querySelector('.message')?.textContent).toContain(
      'Se agendaron 6 citas de la serie.',
    );
  });

  it('warns when no physiotherapist has a schedule, or the chosen one has none (MEJ-13)', async () => {
    const withoutSchedules = fakeAgenda({
      physiotherapists: fakeAgenda().physiotherapists.map((option) => ({ ...option, slots: [] })),
      freeSlots: [],
    });
    await open(withoutSchedules);

    expect(clean(element.querySelector('.no-schedule span'))).toBe(
      'Ningún fisioterapeuta tiene horario cargado. La dirección operativa lo registra en Gestión de Personal.',
    );

    fixture.componentInstance['selectPhysiotherapist'](5);
    await answer(
      fakeAgenda({
        physiotherapists: [{ staffId: 5, fullName: 'Mateo Cevallos Lara', slots: [] }],
        freeSlots: [],
      }),
    );
    expect(clean(element.querySelector('.no-schedule'))).toContain(
      'Mateo Cevallos Lara no tiene horario cargado. La dirección operativa lo registra en Gestión de Personal.',
    );

    fixture.componentInstance['selectPhysiotherapist']('');
    await answer();
    expect(element.querySelector('.no-schedule')).toBeNull();
  });
});
