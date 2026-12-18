import { Component, computed, inject, signal } from '@angular/core';
import { toSignal } from '@angular/core/rxjs-interop';
import {
  AbstractControl,
  FormControl,
  FormGroup,
  ReactiveFormsModule,
  ValidationErrors,
  Validators,
} from '@angular/forms';
import { MatAutocompleteModule } from '@angular/material/autocomplete';
import { MatButtonModule } from '@angular/material/button';
import {
  MAT_DIALOG_DATA,
  MatDialog,
  MatDialogModule,
  MatDialogRef,
} from '@angular/material/dialog';
import { MatFormFieldModule } from '@angular/material/form-field';
import { MatIconModule } from '@angular/material/icon';
import { MatInputModule } from '@angular/material/input';
import { MatProgressSpinnerModule } from '@angular/material/progress-spinner';
import { MatSelectModule } from '@angular/material/select';
import {
  catchError,
  debounceTime,
  distinctUntilChanged,
  map,
  Observable,
  of,
  startWith,
  switchMap,
} from 'rxjs';
import { problemDetailMessage } from '../../../core/http/problem-detail';
import {
  Appointment,
  AppointmentApi,
  AppointmentType,
} from '../../../shared/appointments/appointment-api';
import { APPOINTMENT_TYPE_LABELS, dayHeading } from '../../../shared/appointments/appointment-labels';
import { PatientApi, PatientSummary } from '../../../shared/people/patient-api';

/** A physiotherapist free at the chosen time. */
export interface FreePhysiotherapist {
  staffId: number;
  fullName: string;
}

export interface AppointmentDialogData {
  /** yyyy-MM-dd and HH:mm of the chosen free slot. */
  date: string;
  start: string;
  end: string;
  /** The physiotherapists free then; the first one is preselected. */
  physiotherapists: FreePhysiotherapist[];
  /** When rescheduling: the appointment that moves to the chosen slot. */
  appointment?: Appointment;
  /**
   * TEC-17: an appointment cancelled by the system booked again: a new appointment for its patient, with its type
   * preselected.
   */
  rebook?: Appointment;
}

const SEARCH_DELAY_MS = 300;

/**
 * "Agendar cita" and "Reprogramar cita" (MEJ-07). Booking asks for the patient (by name or national ID), the type and,
 * when several are free, the physiotherapist; rescheduling keeps the patient and moves the appointment to the chosen
 * free slot. The server checks every rule again (consent, schedule, overlaps): its message is shown as it comes. The
 * dialog closes with the saved appointment. "Reagendar cita" (TEC-17) books a new appointment for the patient of an
 * appointment cancelled by the system.
 */
@Component({
  selector: 'app-appointment-dialog',
  imports: [
    ReactiveFormsModule,
    MatDialogModule,
    MatAutocompleteModule,
    MatFormFieldModule,
    MatInputModule,
    MatSelectModule,
    MatButtonModule,
    MatIconModule,
    MatProgressSpinnerModule,
  ],
  templateUrl: './appointment-dialog.html',
  styleUrl: './appointment-dialog.scss',
})
export class AppointmentDialog {
  private readonly appointments = inject(AppointmentApi);
  private readonly patients = inject(PatientApi);
  private readonly dialogRef = inject<MatDialogRef<AppointmentDialog, Appointment>>(MatDialogRef);

  protected readonly data = inject<AppointmentDialogData>(MAT_DIALOG_DATA);
  protected readonly rescheduling = this.data.appointment !== undefined;
  protected readonly rebooking = !this.rescheduling && this.data.rebook !== undefined;
  protected readonly typeLabels = APPOINTMENT_TYPE_LABELS;
  protected readonly types: AppointmentType[] = ['INITIAL_ASSESSMENT', 'FOLLOW_UP'];
  protected readonly when = `${dayHeading(this.data.date)} · ${this.data.start} – ${this.data.end}`;
  protected readonly before = this.data.appointment
    ? `${dayHeading(this.data.appointment.date)} · ${this.data.appointment.start} – ${this.data.appointment.end}`
    : '';
  protected readonly rebookBefore = this.data.rebook
    ? `${dayHeading(this.data.rebook.date)} · ${this.data.rebook.start}`
    : '';

  protected readonly form = new FormGroup({
    patient: new FormControl<PatientSummary | string | null>(null, {
      validators: this.rescheduling || this.rebooking ? [] : [Validators.required, patientChosen],
    }),
    staffId: new FormControl<number | null>(this.initialStaffId(), Validators.required),
    type: new FormControl<AppointmentType | null>(
      this.data.appointment?.type ?? this.data.rebook?.type ?? null,
      Validators.required,
    ),
  });

  /** Matches of the patient field: by the beginning of the national ID or by name, as GET /api/patients. */
  protected readonly matches = toSignal(
    this.form.controls.patient.valueChanges.pipe(
      startWith(this.form.controls.patient.value),
      map((value) => (typeof value === 'string' ? value.trim() : '')),
      debounceTime(SEARCH_DELAY_MS),
      distinctUntilChanged(),
      switchMap((query) =>
        query.length < 2
          ? of([] as PatientSummary[])
          : this.patients.search(query, 0, 8).pipe(
              map((page) => page.content),
              catchError(() => of([] as PatientSummary[])),
            ),
      ),
    ),
    { initialValue: [] as PatientSummary[] },
  );

  protected readonly physiotherapistName = computed(
    () =>
      this.data.physiotherapists.find((option) => option.staffId === this.chosenStaff())?.fullName ??
      '',
  );
  private readonly chosenStaff = toSignal(this.form.controls.staffId.valueChanges, {
    initialValue: this.form.controls.staffId.value,
  });

  protected readonly submitting = signal(false);
  protected readonly errorMessage = signal<string | null>(null);

  protected readonly displayPatient = (value: PatientSummary | string | null): string =>
    value && typeof value === 'object' ? `${value.lastName} ${value.firstName}` : (value ?? '');

  protected submit(): void {
    this.form.markAllAsTouched();
    if (this.form.invalid || this.submitting()) {
      return;
    }
    const { patient, staffId, type } = this.form.getRawValue();
    this.submitting.set(true);
    this.errorMessage.set(null);
    const request = {
      staffId: staffId!,
      date: this.data.date,
      start: this.data.start,
      type: type!,
    };
    const patientId = this.data.rebook?.patientId ?? (patient as PatientSummary | null)?.id;
    const saved = this.data.appointment
      ? this.appointments.reschedule(this.data.appointment.id, request)
      : this.appointments.book({ ...request, patientId: patientId! });
    saved.subscribe({
      next: (appointment) => this.dialogRef.close(appointment),
      error: (error: unknown) => {
        this.submitting.set(false);
        this.errorMessage.set(
          problemDetailMessage(
            error,
            this.rescheduling
              ? 'No se pudo reprogramar la cita. Intente nuevamente.'
              : 'No se pudo agendar la cita. Intente nuevamente.',
          ),
        );
      },
    });
  }

  private initialStaffId(): number | null {
    const current = this.data.appointment?.staffId;
    const options = this.data.physiotherapists;
    if (current !== undefined && options.some((option) => option.staffId === current)) {
      return current;
    }
    return options[0]?.staffId ?? null;
  }
}

/** The patient must be chosen from the list, not only typed. */
function patientChosen(control: AbstractControl): ValidationErrors | null {
  return typeof control.value === 'string' && control.value.trim() !== ''
    ? { patientNotChosen: true }
    : null;
}

/** Opens the dialog; emits the saved appointment, or undefined if it was closed. */
export function openAppointmentDialog(
  dialog: MatDialog,
  data: AppointmentDialogData,
): Observable<Appointment | undefined> {
  return dialog
    .open<AppointmentDialog, AppointmentDialogData, Appointment>(AppointmentDialog, {
      data,
      width: '520px',
      maxWidth: 'calc(100vw - 32px)',
      autoFocus: 'first-tabbable',
      disableClose: true,
    })
    .afterClosed();
}
