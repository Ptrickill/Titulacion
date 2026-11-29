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

describe('AgendaPage (MEJ-07)', () => {
  let fixture: ComponentFixture<AgendaPage>;
  let element: HTMLElement;
  let backend: HttpTestingController;
  const dialog = { open: vi.fn() };

  const clean = (node: Element | null | undefined) => node?.textContent?.replace(/\s+/g, ' ').trim();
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
    expect(clean(element.querySelector('app-week-navigator .range'))).toContain('30/11 – 05/12/2026');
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

  it('filters by physiotherapist and moves between weeks', async () => {
    await open();

    fixture.componentInstance['selectPhysiotherapist'](4);
    await answer(fakeAgenda({ physiotherapists: [fakeAgenda().physiotherapists[0]] }), {
      staffId: '4',
    });
    // The selector keeps every physiotherapist, and a single one shows "Libre"
    expect(fixture.componentInstance['physiotherapists']().length).toBe(2);

    element.querySelector<HTMLButtonElement>('[aria-label="Semana siguiente"]')!.click();
    await answer(fakeAgenda({ weekStart: '2026-12-07', weekEnd: '2026-12-12', appointments: [], freeSlots: [] }), {
      weekStart: '2026-12-07',
      staffId: '4',
    });
    expect(clean(element.querySelector('app-week-navigator .range'))).toContain('07/12 – 12/12/2026');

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

    element.querySelector<HTMLButtonElement>('[aria-label="Agendar el lunes 30/11 a las 08:45 (2 fisioterapeutas libres)"]')!.click();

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
    element.querySelector<HTMLButtonElement>('[aria-label="Acciones de la cita de Rosa Elena Ortiz Vega"]')!.click();
    await fixture.whenStable();
    button('Reprogramar').click();
    await fixture.whenStable();
    expect(element.querySelector('.rescheduling')?.textContent).toContain(
      'Elija el nuevo espacio para la cita de Rosa Elena Ortiz Vega',
    );

    dialog.open.mockReturnValue({
      afterClosed: () => of(fakeAppointment(1, { start: '09:30', end: '10:15' })),
    });
    element.querySelector<HTMLButtonElement>('[aria-label^="Mover la cita al lunes 30/11 a las 09:30"]')!.click();

    const data = dialog.open.mock.calls[0][1].data as AppointmentDialogData;
    expect(data.appointment?.id).toBe(1);
    expect(data.physiotherapists).toEqual([{ staffId: 4, fullName: 'Valeria Andrade Ruiz' }]);
    await answer();
    expect(element.querySelector('.rescheduling')).toBeNull();
    expect(element.querySelector('.message')?.textContent).toContain('Cita reprogramada');
  });

  it('cancels an appointment after the confirmation', async () => {
    await open();
    dialog.open.mockReturnValue({ afterClosed: () => of(true) });
    element.querySelector<HTMLButtonElement>('[aria-label="Acciones de la cita de Rosa Elena Ortiz Vega"]')!.click();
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

  it('groups the free slots of the same start and puts the appointments first', () => {
    const [monday] = daysOf(fakeAgenda());

    expect(monday.items.map((item) => `${item.kind}:${item.start}`)).toEqual([
      'appointment:08:00',
      'free:08:00',
      'free:08:45',
      'free:09:30',
    ]);
  });
});
