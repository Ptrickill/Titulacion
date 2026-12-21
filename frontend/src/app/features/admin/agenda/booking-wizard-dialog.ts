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
import { MatButtonToggleModule } from '@angular/material/button-toggle';
import { MatChipsModule } from '@angular/material/chips';
import {
  MAT_DIALOG_DATA,
  MatDialog,
  MatDialogModule,
  MatDialogRef,
} from '@angular/material/dialog';
import { MatFormFieldModule } from '@angular/material/form-field';
import { MatIconModule } from '@angular/material/icon';
import { MatInputModule } from '@angular/material/input';
import { MatProgressBarModule } from '@angular/material/progress-bar';
import { MatSelectModule } from '@angular/material/select';
import {
  catchError,
  combineLatest,
  debounceTime,
  distinctUntilChanged,
  filter,
  map,
  Observable,
  of,
  startWith,
  switchMap,
} from 'rxjs';
import { problemDetailMessage } from '../../../core/http/problem-detail';
import {
  AgendaPhysiotherapist,
  AppointmentApi,
  AppointmentType,
  FreeSlot,
  SeriesResult,
  SuggestedSpecialist,
} from '../../../shared/appointments/appointment-api';
import {
  APPOINTMENT_TYPE_LABELS,
  dayHeading,
} from '../../../shared/appointments/appointment-labels';
import { DateField } from '../../../shared/forms/date-field';
import { PatientApi, PatientSummary } from '../../../shared/people/patient-api';

export interface BookingWizardData {
  /** The active physiotherapists of the agenda, with their schedules. */
  physiotherapists: AgendaPhysiotherapist[];
  /** "Agendar serie": several follow-ups the same days of the week at the same hour. */
  series: boolean;
  /** Today in Quito (yyyy-MM-dd), the first day a series can start. */
  today: string;
}

/** What the wizard booked: how many appointments, to tell and reload the agenda. */
export interface BookingWizardResult {
  created: number;
  /** The single appointment booked, for its message. */
  date?: string;
  start?: string;
}

/** A day of the next free slots, in order. */
interface FreeDay {
  date: string;
  heading: string;
  slots: FreeSlot[];
}

const SEARCH_DELAY_MS = 300;
const WEEK_DAYS = [
  { value: 1, label: 'Lun' },
  { value: 2, label: 'Mar' },
  { value: 3, label: 'Mié' },
  { value: 4, label: 'Jue' },
  { value: 5, label: 'Vie' },
  { value: 6, label: 'Sáb' },
];
const SOURCE_HINTS: Record<SuggestedSpecialist['source'], string> = {
  RESPONSIBLE: 'Responsable del tratamiento del paciente.',
  ASSIGNED: 'Especialista asignado por la evaluación inicial.',
};

/**
 * The guided booking of the reception (MEJ-13, D94 and D95), opened from the buttons of the agenda.
 *
 * - "Agendar cita": the patient (by name or national ID), the type and the physiotherapist, preselected by the API (the
 *   responsible of the patient's treatment for a follow-up, the assigned one for an initial assessment), and its next
 *   free slots in two weeks, grouped by day.
 * - "Agendar serie": follow-ups with a physiotherapist on the chosen days of the week at one hour, how many and from
 *   which day. The server books in one transaction those that fit and returns the ones that clash, which the dialog
 *   lists with their reason to solve by hand.
 *
 * The server checks every rule (consent, schedule, overlaps) and its message is shown as it comes.
 */
@Component({
  selector: 'app-booking-wizard-dialog',
  imports: [
    ReactiveFormsModule,
    MatAutocompleteModule,
    MatButtonModule,
    MatButtonToggleModule,
    MatChipsModule,
    MatDialogModule,
    MatFormFieldModule,
    MatIconModule,
    MatInputModule,
    MatProgressBarModule,
    MatSelectModule,
    DateField,
  ],
  templateUrl: './booking-wizard-dialog.html',
  styleUrl: './booking-wizard-dialog.scss',
})
export class BookingWizardDialog {
  private readonly appointments = inject(AppointmentApi);
  private readonly patients = inject(PatientApi);
  private readonly dialogRef =
    inject<MatDialogRef<BookingWizardDialog, BookingWizardResult>>(MatDialogRef);

  protected readonly data = inject<BookingWizardData>(MAT_DIALOG_DATA);
  protected readonly series = this.data.series;
  protected readonly typeLabels = APPOINTMENT_TYPE_LABELS;
  protected readonly types: AppointmentType[] = ['INITIAL_ASSESSMENT', 'FOLLOW_UP'];
  protected readonly weekDays = WEEK_DAYS;
  protected readonly physiotherapists = this.data.physiotherapists;

  protected readonly form = new FormGroup({
    patient: new FormControl<PatientSummary | string | null>(null, [
      Validators.required,
      patientChosen,
    ]),
    type: new FormControl<AppointmentType>(this.series ? 'FOLLOW_UP' : 'INITIAL_ASSESSMENT', {
      nonNullable: true,
    }),
    staffId: new FormControl<number | null>(null, Validators.required),
    // "Agendar cita": the chosen free slot
    slot: new FormControl<FreeSlot | null>(null, this.series ? [] : Validators.required),
    // "Agendar serie"
    days: new FormControl<number[]>([], this.series ? Validators.required : []),
    start: new FormControl<string>('08:00', {
      nonNullable: true,
      validators: this.series ? [Validators.required] : [],
    }),
    count: new FormControl<number>(8, {
      nonNullable: true,
      validators: this.series ? [Validators.required, Validators.min(1), Validators.max(30)] : [],
    }),
    from: new FormControl<string>(this.data.today, { nonNullable: true }),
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

  /** Why the physiotherapist was preselected, or null. */
  protected readonly suggestion = signal<string | null>(null);
  protected readonly loadingSlots = signal(false);
  protected readonly slotsError = signal<string | null>(null);
  private readonly freeSlots = signal<FreeSlot[]>([]);
  protected readonly freeDays = computed<FreeDay[]>(() => {
    const days = new Map<string, FreeSlot[]>();
    for (const slot of this.freeSlots()) {
      days.set(slot.date, [...(days.get(slot.date) ?? []), slot]);
    }
    return [...days.entries()].map(([date, slots]) => ({ date, heading: dayHeading(date), slots }));
  });

  protected readonly submitting = signal(false);
  protected readonly errorMessage = signal<string | null>(null);
  /** The answer of the series: shown in the dialog before closing. */
  protected readonly seriesResult = signal<SeriesResult | null>(null);

  protected readonly displayPatient = (value: PatientSummary | string | null): string =>
    value && typeof value === 'object' ? `${value.lastName} ${value.firstName}` : (value ?? '');

  protected readonly compareSlots = (a: FreeSlot | null, b: FreeSlot | null): boolean =>
    !!a && !!b && a.date === b.date && a.start === b.start;

  constructor() {
    // The patient and the type preselect the physiotherapist
    combineLatest([
      this.form.controls.patient.valueChanges,
      this.form.controls.type.valueChanges.pipe(startWith(this.form.controls.type.value)),
    ])
      .pipe(
        filter(([patient]) => !!patient && typeof patient === 'object'),
        switchMap(([patient, type]) =>
          this.appointments
            .suggestedSpecialist((patient as PatientSummary).id, type)
            .pipe(catchError(() => of(null))),
        ),
      )
      .subscribe((suggested) => this.preselect(suggested));
    // The physiotherapist loads its next free slots ("Agendar cita")
    if (!this.series) {
      this.form.controls.staffId.valueChanges
        .pipe(
          distinctUntilChanged(),
          switchMap((staffId) => {
            this.form.controls.slot.setValue(null);
            this.freeSlots.set([]);
            this.slotsError.set(null);
            if (staffId === null) {
              return of(null);
            }
            this.loadingSlots.set(true);
            return this.appointments.freeSlots(staffId).pipe(
              catchError((error: unknown) => {
                this.slotsError.set(
                  problemDetailMessage(error, 'No se pudieron cargar los espacios libres.'),
                );
                return of(null);
              }),
            );
          }),
        )
        .subscribe((free) => {
          this.loadingSlots.set(false);
          this.freeSlots.set(free?.slots ?? []);
        });
    }
  }

  protected hasSchedule(physiotherapist: AgendaPhysiotherapist): boolean {
    return physiotherapist.slots.length > 0;
  }

  protected submit(): void {
    this.form.markAllAsTouched();
    if (this.form.invalid || this.submitting()) {
      return;
    }
    const value = this.form.getRawValue();
    const patientId = (value.patient as PatientSummary).id;
    this.submitting.set(true);
    this.errorMessage.set(null);
    if (this.series) {
      this.appointments
        .bookSeries({
          patientId,
          staffId: value.staffId!,
          days: [...(value.days ?? [])].sort((a, b) => a - b),
          start: value.start,
          count: Number(value.count),
          from: value.from || null,
        })
        .subscribe({
          next: (result) => {
            this.submitting.set(false);
            if (result.conflicts.length === 0) {
              this.dialogRef.close({ created: result.created.length });
              return;
            }
            this.seriesResult.set(result);
          },
          error: (error: unknown) => this.failed(error, 'No se pudo agendar la serie.'),
        });
      return;
    }
    const slot = value.slot!;
    this.appointments
      .book({
        patientId,
        staffId: value.staffId!,
        date: slot.date,
        start: slot.start,
        type: value.type,
      })
      .subscribe({
        next: (appointment) =>
          this.dialogRef.close({ created: 1, date: appointment.date, start: appointment.start }),
        error: (error: unknown) => this.failed(error, 'No se pudo agendar la cita.'),
      });
  }

  /** Closes after reading the clashes of the series. */
  protected finish(): void {
    this.dialogRef.close({ created: this.seriesResult()?.created.length ?? 0 });
  }

  protected heading(date: string): string {
    return dayHeading(date);
  }

  private preselect(suggested: SuggestedSpecialist | null): void {
    const option = suggested
      ? this.physiotherapists.find(
          (physiotherapist) => physiotherapist.staffId === suggested.staffId,
        )
      : undefined;
    if (suggested && option && this.hasSchedule(option)) {
      this.form.controls.staffId.setValue(suggested.staffId);
      this.suggestion.set(SOURCE_HINTS[suggested.source]);
    } else {
      this.suggestion.set(null);
    }
  }

  private failed(error: unknown, fallback: string): void {
    this.submitting.set(false);
    this.errorMessage.set(problemDetailMessage(error, `${fallback} Intente nuevamente.`));
  }
}

/** The patient must be chosen from the list, not only typed. */
function patientChosen(control: AbstractControl): ValidationErrors | null {
  return typeof control.value === 'string' && control.value.trim() !== ''
    ? { patientNotChosen: true }
    : null;
}

/** Opens the wizard; emits what it booked, or undefined if it was closed. */
export function openBookingWizard(
  dialog: MatDialog,
  data: BookingWizardData,
): Observable<BookingWizardResult | undefined> {
  return dialog
    .open<BookingWizardDialog, BookingWizardData, BookingWizardResult>(BookingWizardDialog, {
      data,
      width: '640px',
      maxWidth: 'calc(100vw - 32px)',
      autoFocus: 'first-tabbable',
      disableClose: true,
    })
    .afterClosed();
}
