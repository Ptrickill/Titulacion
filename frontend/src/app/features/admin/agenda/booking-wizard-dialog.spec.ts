import { provideHttpClient } from '@angular/common/http';
import { HttpTestingController, provideHttpClientTesting } from '@angular/common/http/testing';
import { ComponentFixture, TestBed } from '@angular/core/testing';
import { MAT_DIALOG_DATA, MatDialogRef } from '@angular/material/dialog';
import { AgendaPhysiotherapist } from '../../../shared/appointments/appointment-api';
import { fakeAppointment, WEEK_START } from '../../../shared/appointments/appointment-testing';
import { provideEcDates } from '../../../shared/forms/ec-date-adapter';
import { PatientSummary } from '../../../shared/people/patient-api';
import { BookingWizardData, BookingWizardDialog } from './booking-wizard-dialog';

const ROSA: PatientSummary = {
  id: 15,
  nationalId: '1710034065',
  identification: 'Cédula 1710034065',
  medicalRecordNumber: '1710034065',
  firstName: 'Rosa Elena',
  lastName: 'Ortiz Vega',
  age: 58,
  phone: '0991234567',
  email: 'rosa@rehabelite.test',
  needsCompletion: false,
  consentPending: false,
};

const PHYSIOTHERAPISTS: AgendaPhysiotherapist[] = [
  {
    staffId: 4,
    fullName: 'Valeria Andrade Ruiz',
    slots: [{ day: 'MONDAY', start: '08:00', end: '12:00' }],
  },
  {
    staffId: 5,
    fullName: 'Mateo Cevallos Lara',
    slots: [{ day: 'MONDAY', start: '08:00', end: '12:00' }],
  },
  { staffId: 6, fullName: 'Paula Paredes Mora', slots: [] },
];

describe('BookingWizardDialog (MEJ-13)', () => {
  let fixture: ComponentFixture<BookingWizardDialog>;
  let element: HTMLElement;
  let backend: HttpTestingController;
  const dialogRef = { close: vi.fn() };

  const form = () => fixture.componentInstance['form'];
  const button = (text: string) =>
    Array.from(element.querySelectorAll('button')).find((b) => b.textContent?.includes(text))!;
  const clean = (node: Element | null) => node?.textContent?.replace(/\s+/g, ' ').trim();

  async function open(series = false): Promise<void> {
    TestBed.configureTestingModule({
      providers: [
        provideHttpClient(),
        provideHttpClientTesting(),
        provideEcDates(),
        { provide: MatDialogRef, useValue: dialogRef },
        {
          provide: MAT_DIALOG_DATA,
          useValue: {
            physiotherapists: PHYSIOTHERAPISTS,
            series,
            today: '2026-11-28',
          } satisfies BookingWizardData,
        },
      ],
    });
    backend = TestBed.inject(HttpTestingController);
    fixture = TestBed.createComponent(BookingWizardDialog);
    element = fixture.nativeElement as HTMLElement;
    await fixture.whenStable();
  }

  /** Chooses the patient as the autocomplete does, and answers the suggestion of the physiotherapist. */
  async function choosePatient(suggested: object | null): Promise<void> {
    form().controls.patient.setValue(ROSA);
    const request = backend.expectOne((r) => r.url === '/api/appointments/suggested-specialist');
    expect(request.request.params.get('patientId')).toBe('15');
    request.flush(suggested);
    await fixture.whenStable();
  }

  beforeEach(() => dialogRef.close.mockReset());
  afterEach(() => backend.verify());

  it('preselects the assigned physiotherapist, shows its next free slots by day and books one', async () => {
    await open();
    expect(clean(element.querySelector('.title'))).toBe('Agendar cita');
    // Without a schedule, a physiotherapist cannot be chosen
    expect(fixture.componentInstance['hasSchedule'](PHYSIOTHERAPISTS[2])).toBe(false);

    await choosePatient({ staffId: 5, fullName: 'Mateo Cevallos Lara', source: 'ASSIGNED' });
    expect(form().controls.staffId.value).toBe(5);
    expect(element.textContent).toContain('Especialista asignado por la evaluación inicial.');
    const free = backend.expectOne((r) => r.url === '/api/appointments/free-slots');
    expect(free.request.params.get('staffId')).toBe('5');
    expect(free.request.params.get('days')).toBe('14');
    free.flush({
      staffId: 5,
      fullName: 'Mateo Cevallos Lara',
      from: '2026-11-28',
      to: '2026-12-11',
      durationMinutes: 45,
      slots: [
        { staffId: 5, date: WEEK_START, start: '08:00', end: '08:45' },
        { staffId: 5, date: WEEK_START, start: '08:45', end: '09:30' },
        { staffId: 5, date: '2026-12-07', start: '08:00', end: '08:45' },
      ],
    });
    await fixture.whenStable();

    const days = Array.from(element.querySelectorAll('.day')).map((day) => [
      clean(day.querySelector('.day-heading')),
      Array.from(day.querySelectorAll('mat-chip-option')).map((chip) => clean(chip)),
    ]);
    expect(days).toEqual([
      ['Lunes 30/11', ['08:00', '08:45']],
      ['Lunes 07/12', ['08:00']],
    ]);
    form().controls.slot.setValue({ staffId: 5, date: WEEK_START, start: '08:45', end: '09:30' });
    button('Agendar cita').click();

    const book = backend.expectOne('/api/appointments');
    expect(book.request.body).toEqual({
      patientId: 15,
      staffId: 5,
      date: WEEK_START,
      start: '08:45',
      type: 'INITIAL_ASSESSMENT',
    });
    book.flush(fakeAppointment(9, { staffId: 5, start: '08:45' }));
    expect(dialogRef.close).toHaveBeenCalledWith({ created: 1, date: WEEK_START, start: '08:45' });
  });

  it('preselects the responsible of a follow-up and needs a free slot', async () => {
    await open();
    form().controls.type.setValue('FOLLOW_UP');
    await choosePatient({ staffId: 4, fullName: 'Valeria Andrade Ruiz', source: 'RESPONSIBLE' });
    // The patient and the type each ask for the suggestion; the last one wins
    backend
      .match((r) => r.url === '/api/appointments/suggested-specialist')
      .forEach((r) =>
        r.flush({ staffId: 4, fullName: 'Valeria Andrade Ruiz', source: 'RESPONSIBLE' }),
      );
    await fixture.whenStable();
    expect(element.textContent).toContain('Responsable del tratamiento del paciente.');
    backend
      .expectOne((r) => r.url === '/api/appointments/free-slots')
      .flush({
        staffId: 4,
        fullName: 'Valeria Andrade Ruiz',
        from: '2026-11-28',
        to: '2026-12-11',
        durationMinutes: 45,
        slots: [],
      });
    await fixture.whenStable();
    expect(element.textContent).toContain('No tiene espacios libres en las próximas dos semanas.');

    button('Agendar cita').click();
    await fixture.whenStable();
    backend.expectNone('/api/appointments');
  });

  it('books a series and lists the appointments that clash', async () => {
    await open(true);
    expect(clean(element.querySelector('.title'))).toBe('Agendar serie');
    expect(element.textContent).toContain('una serie es siempre de seguimiento');
    await choosePatient(null);
    expect(form().controls.staffId.value).toBeNull();

    form().patchValue({ staffId: 4, days: [3, 1], start: '08:00', count: 4, from: WEEK_START });
    button('Agendar serie').click();

    const series = backend.expectOne('/api/appointments/series');
    expect(series.request.body).toEqual({
      patientId: 15,
      staffId: 4,
      days: [1, 3],
      start: '08:00',
      count: 4,
      from: WEEK_START,
    });
    series.flush({
      created: [fakeAppointment(1), fakeAppointment(2), fakeAppointment(3)],
      conflicts: [
        {
          date: '2026-12-02',
          start: '08:00',
          reason: 'Ese espacio acaba de ser tomado. Elija otro.',
        },
      ],
    });
    await fixture.whenStable();

    expect(dialogRef.close).not.toHaveBeenCalled();
    expect(clean(element.querySelector('.result'))).toContain('Se agendaron 3 citas. 1 choca');
    const conflict = element.querySelector('.conflicts li')!;
    expect(clean(conflict.querySelector('strong'))).toBe('Miércoles 02/12 · 08:00');
    expect(clean(conflict.querySelector('span'))).toBe(
      'Ese espacio acaba de ser tomado. Elija otro.',
    );
    button('Listo').click();
    expect(dialogRef.close).toHaveBeenCalledWith({ created: 3 });
  });

  it('closes a series without clashes and shows the message of the API', async () => {
    await open(true);
    await choosePatient(null);
    form().patchValue({ staffId: 4, days: [], count: 4 });
    button('Agendar serie').click();
    await fixture.whenStable();
    backend.expectNone('/api/appointments/series');
    expect(element.textContent).toContain('Elija al menos un día.');

    form().patchValue({ days: [1] });
    button('Agendar serie').click();
    backend
      .expectOne('/api/appointments/series')
      .flush(
        {
          detail:
            'El paciente no tiene un consentimiento vigente para el tratamiento de sus datos.',
        },
        { status: 422, statusText: 'Unprocessable Content' },
      );
    await fixture.whenStable();
    expect(clean(element.querySelector('.error'))).toContain(
      'El paciente no tiene un consentimiento vigente para el tratamiento de sus datos.',
    );

    button('Agendar serie').click();
    backend
      .expectOne('/api/appointments/series')
      .flush({ created: [fakeAppointment(1)], conflicts: [] });
    expect(dialogRef.close).toHaveBeenCalledWith({ created: 1 });
  });
});
