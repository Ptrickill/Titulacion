import { provideHttpClient } from '@angular/common/http';
import { HttpTestingController, provideHttpClientTesting } from '@angular/common/http/testing';
import { ComponentFixture, TestBed } from '@angular/core/testing';
import { MAT_DIALOG_DATA, MatDialogRef } from '@angular/material/dialog';
import { fakeAppointment, WEEK_START } from '../../../shared/appointments/appointment-testing';
import { PatientSummary } from '../../../shared/people/patient-api';
import { AppointmentDialog, AppointmentDialogData } from './appointment-dialog';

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

const BOTH = [
  { staffId: 4, fullName: 'Valeria Andrade Ruiz' },
  { staffId: 5, fullName: 'Mateo Cevallos Lara' },
];

describe('AppointmentDialog (MEJ-07)', () => {
  let fixture: ComponentFixture<AppointmentDialog>;
  let element: HTMLElement;
  let backend: HttpTestingController;
  const dialogRef = { close: vi.fn() };

  const form = () => fixture.componentInstance['form'];
  const button = (text: string) =>
    Array.from(element.querySelectorAll('button')).find((b) => b.textContent?.includes(text))!;
  const wait = (ms: number) => new Promise((resolve) => setTimeout(resolve, ms));

  async function open(data: Partial<AppointmentDialogData> = {}): Promise<void> {
    TestBed.configureTestingModule({
      providers: [
        provideHttpClient(),
        provideHttpClientTesting(),
        { provide: MatDialogRef, useValue: dialogRef },
        {
          provide: MAT_DIALOG_DATA,
          useValue: {
            date: WEEK_START,
            start: '08:45',
            end: '09:30',
            physiotherapists: BOTH,
            ...data,
          } satisfies AppointmentDialogData,
        },
      ],
    });
    backend = TestBed.inject(HttpTestingController);
    fixture = TestBed.createComponent(AppointmentDialog);
    element = fixture.nativeElement as HTMLElement;
    await fixture.whenStable();
  }

  beforeEach(() => dialogRef.close.mockReset());
  afterEach(() => backend.verify());

  it('books the chosen free slot for a patient found by name', async () => {
    await open();
    expect(element.querySelector('.title')?.textContent).toContain('Agendar cita');
    expect(element.querySelector('.subtitle')?.textContent).toContain('Lunes 30/11 · 08:45 – 09:30');

    const input = element.querySelector<HTMLInputElement>('input[formcontrolname="patient"]')!;
    input.focus();
    input.value = 'ortiz';
    input.dispatchEvent(new Event('input'));
    // The search waits 300 ms after the last keystroke (real time: fake timers stop the change detection)
    await wait(350);
    const search = backend.expectOne((request) => request.url === '/api/patients');
    expect(search.request.params.get('q')).toBe('ortiz');
    search.flush({ content: [ROSA], page: 0, size: 8, totalElements: 1, totalPages: 1 });
    await fixture.whenStable();
    expect(document.querySelector('mat-option')?.textContent).toContain('Cédula 1710034065');
    document.querySelector<HTMLElement>('mat-option')!.click();
    await fixture.whenStable();
    expect(form().controls.patient.value).toEqual(ROSA);
    expect(input.value).toBe('Ortiz Vega Rosa Elena');

    form().controls.staffId.setValue(5);
    form().controls.type.setValue('INITIAL_ASSESSMENT');
    button('Agendar').click();
    const book = backend.expectOne('/api/appointments');
    expect(book.request.method).toBe('POST');
    expect(book.request.body).toEqual({
      patientId: 15,
      staffId: 5,
      date: WEEK_START,
      start: '08:45',
      type: 'INITIAL_ASSESSMENT',
    });
    const saved = fakeAppointment(9, { staffId: 5, start: '08:45', end: '09:30' });
    book.flush(saved);

    expect(dialogRef.close).toHaveBeenCalledWith(saved);
  });

  it('does not book without a patient chosen from the list nor a type', async () => {
    await open();
    form().controls.patient.setValue('alguien');
    button('Agendar').click();
    await fixture.whenStable();

    expect(element.textContent).toContain('Elija al paciente de la lista.');
    expect(element.textContent).toContain('Elija el tipo de cita.');
    backend.expectNone('/api/appointments');
  });

  it('shows the message of the API when the slot was just taken', async () => {
    await open({ physiotherapists: [BOTH[0]] });
    // A single physiotherapist is shown, not chosen
    expect(element.querySelector('.fixed')?.textContent).toContain('Valeria Andrade Ruiz');
    form().controls.patient.setValue(ROSA);
    form().controls.type.setValue('FOLLOW_UP');
    button('Agendar').click();
    backend
      .expectOne('/api/appointments')
      .flush(
        { detail: 'Ese espacio acaba de ser tomado. Elija otro.' },
        { status: 409, statusText: 'Conflict' },
      );
    await fixture.whenStable();

    expect(element.querySelector('[role="alert"]')?.textContent).toContain(
      'Ese espacio acaba de ser tomado. Elija otro.',
    );
    expect(dialogRef.close).not.toHaveBeenCalled();
  });

  it('books again the appointment the system cancelled, for its patient and with its type (TEC-17)', async () => {
    const rebook = fakeAppointment(7, {
      patientId: 31,
      patientName: 'Luis Andrés Mena Paz',
      type: 'INITIAL_ASSESSMENT',
      status: 'CANCELLED',
      cancellationReason: 'PHYSIOTHERAPIST_INACTIVE',
    });
    await open({ rebook, physiotherapists: [BOTH[1]] });

    expect(element.querySelector('.title')?.textContent).toContain('Reagendar cita');
    expect(element.querySelector('.moving')?.textContent).toContain('Luis Andrés Mena Paz');
    expect(element.querySelector('.moving')?.textContent).toContain(
      'Cancelada por el sistema: Lunes 30/11 · 08:00',
    );
    expect(element.querySelector('input[formcontrolname="patient"]')).toBeNull();
    expect(form().controls.type.value).toBe('INITIAL_ASSESSMENT');

    button('Reagendar').click();
    const request = backend.expectOne('/api/appointments');
    expect(request.request.method).toBe('POST');
    expect(request.request.body).toEqual({
      patientId: 31,
      staffId: 5,
      date: WEEK_START,
      start: '08:45',
      type: 'INITIAL_ASSESSMENT',
    });
    request.flush(fakeAppointment(20, { patientId: 31, start: '08:45', end: '09:30' }));

    expect(dialogRef.close).toHaveBeenCalled();
  });

  it('moves an appointment to the chosen slot, keeping its patient', async () => {
    const appointment = fakeAppointment(3, { staffId: 5, type: 'FOLLOW_UP' });
    await open({ appointment, start: '09:30', end: '10:15' });

    expect(element.querySelector('.title')?.textContent).toContain('Reprogramar cita');
    expect(element.querySelector('.moving')?.textContent).toContain('Rosa Elena Ortiz Vega');
    expect(element.querySelector('.moving')?.textContent).toContain('Antes: Lunes 30/11 · 08:00 – 08:45');
    expect(element.querySelector('input[formcontrolname="patient"]')).toBeNull();
    // Its physiotherapist stays chosen when it is free at the new time
    expect(form().controls.staffId.value).toBe(5);

    button('Reprogramar').click();
    const request = backend.expectOne('/api/appointments/3');
    expect(request.request.method).toBe('PUT');
    expect(request.request.body).toEqual({
      staffId: 5,
      date: WEEK_START,
      start: '09:30',
      type: 'FOLLOW_UP',
    });
    request.flush({ ...appointment, start: '09:30', end: '10:15' });

    expect(dialogRef.close).toHaveBeenCalled();
  });
});
