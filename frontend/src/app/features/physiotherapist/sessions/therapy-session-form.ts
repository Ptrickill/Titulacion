import { TextFieldModule } from '@angular/cdk/text-field';
import { DatePipe, NgTemplateOutlet } from '@angular/common';
import { HttpErrorResponse } from '@angular/common/http';
import { Component, computed, inject, signal } from '@angular/core';
import { takeUntilDestroyed } from '@angular/core/rxjs-interop';
import {
  AbstractControl,
  NonNullableFormBuilder,
  ReactiveFormsModule,
  ValidationErrors,
  Validators,
} from '@angular/forms';
import { MatButtonModule } from '@angular/material/button';
import { MatButtonToggleModule } from '@angular/material/button-toggle';
import { MatExpansionModule } from '@angular/material/expansion';
import { MatFormFieldModule } from '@angular/material/form-field';
import { MatIconModule } from '@angular/material/icon';
import { MatInputModule } from '@angular/material/input';
import { MatProgressBarModule } from '@angular/material/progress-bar';
import { MatProgressSpinnerModule } from '@angular/material/progress-spinner';
import { MatSelectModule } from '@angular/material/select';
import { MatSlideToggleModule } from '@angular/material/slide-toggle';
import { MatSnackBar } from '@angular/material/snack-bar';
import { ActivatedRoute, Router, RouterLink } from '@angular/router';
import { forkJoin, map, Observable, of } from 'rxjs';
import { AuthService } from '../../../core/auth/auth-service';
import { problemDetailMessage } from '../../../core/http/problem-detail';
import { PainZone, zoneLabelWithView } from '../../../shared/body-chart/body-zones';
import { EquipmentApi, EquipmentUnitSummary } from '../../../shared/equipment/equipment-api';
import { EmptyState } from '../../../shared/ui/empty-state';
import { PageHeader } from '../../../shared/ui/page-header';
import { StatusBadge } from '../../../shared/ui/status-badge';
// GET /api/patients/{id} is shared by the administrator and the physiotherapist (personal data only)
import { Patient, PatientApi } from '../../../shared/people/patient-api';
import { painScoreTone } from '../clinical-records/clinical-labels';
import { Treatment } from '../clinical-records/clinical-record-api';
import { TreatmentApi } from '../clinical-records/treatment-api';
import { ClinicalCatalog, ClinicalCatalogApi } from '../assessment/assessment-api';
import { BodyChartApi } from '../body-chart/body-chart-api';
import { normalizePainMap, PainMapEditor } from '../body-chart/pain-map-editor';
import {
  COMPARISON_LABELS,
  COMPARISONS,
  PAIN_SCORES,
  painScoreLabel,
  PROGRESS_STATUS_LABELS,
  PROGRESS_STATUSES,
  SESSION_STATUS_OPTIONS,
  SESSION_STATUSES,
  TOLERANCE_LABELS,
  TOLERANCES,
} from './session-labels';
import {
  ExerciseRow,
  exercisesOf,
  exercisesSummary,
  measurementProblem,
  MeasurementRow,
  measurementsSummary,
  SessionExercises,
  SessionInterventions,
  SessionMeasurements,
} from './soap-editors';
import {
  AppliedIntervention,
  ProgressStatus,
  SESSION_TEXT_MAX,
  SESSION_TYPE_MAX,
  SessionComparison,
  SessionStatus,
  TherapySession,
  TherapySessionApi,
  TherapySessionRequest,
  Tolerance,
} from './therapy-session-api';

export const ONLY_THE_AUTHOR_CORRECTS =
  'Solo el fisioterapeuta que registró la sesión puede corregirla.';
const NOT_ACTIVE = 'El tratamiento no está activo: no se pueden registrar sesiones nuevas.';
const CHECK_THE_FIELDS = 'Revise los campos marcados antes de guardar.';
export const ACTIVITIES_OR_INTERVENTIONS =
  'Indique las actividades realizadas o elija las intervenciones aplicadas.';
const INCOMPLETE_ROWS = 'Complete o quite las mediciones y los ejercicios incompletos.';

/** Today in the browser's time zone (the clinic's), as `yyyy-MM-dd`. */
function localDate(date = new Date()): string {
  const pad = (value: number) => String(value).padStart(2, '0');
  return `${date.getFullYear()}-${pad(date.getMonth() + 1)}-${pad(date.getDate())}`;
}

function localTime(date = new Date()): string {
  return `${String(date.getHours()).padStart(2, '0')}:${String(date.getMinutes()).padStart(2, '0')}`;
}

/** The server rejects a session dated after today (400); the form says it first. */
function notInTheFuture(control: AbstractControl<string>): ValidationErrors | null {
  return control.value && control.value > localDate() ? { future: true } : null;
}

/** Text fields must have something besides spaces, as the backend's @NotBlank. */
function notBlank(control: AbstractControl<string>): ValidationErrors | null {
  return control.value && !control.value.trim() ? { required: true } : null;
}

/**
 * Therapy session form of the physiotherapist (HU-10, prototype 06), in SOAP format since MEJ-10.
 *
 * - `/physio/patients/:patientId/treatments/:treatmentId/sessions/new` registers a session on the active treatment;
 *   with `?appointment=ID&date=yyyy-MM-dd&time=HH:mm` (from "Mi agenda") the session comes from that appointment,
 *   which becomes attended, and takes its day and time (D61).
 * - `/physio/patients/:patientId/treatments/:treatmentId/sessions/:sessionId/edit` corrects it; only the
 *   physiotherapist who registered it may do so, the others see the form read-only.
 *
 * The blocks: S (the EVA of the day and how the patient compares with the previous session), O (the pain map, copied
 * from the previous one to adjust it, D63, and optional key measurements), A (the tolerance, the progress status and
 * its short internal note) and P (the interventions applied with their duration, the home exercises with their dose
 * and a short note for the patient). The SOAP details only go in a completed session. The session number and the
 * responsible are read-only: the server assigns them. After saving, the form opens the session list of the treatment.
 */
@Component({
  selector: 'app-therapy-session-form',
  imports: [
    NgTemplateOutlet,
    DatePipe,
    ReactiveFormsModule,
    RouterLink,
    TextFieldModule,
    MatButtonModule,
    MatButtonToggleModule,
    MatExpansionModule,
    MatFormFieldModule,
    MatIconModule,
    MatInputModule,
    MatProgressBarModule,
    MatProgressSpinnerModule,
    MatSelectModule,
    MatSlideToggleModule,
    PainMapEditor,
    SessionExercises,
    SessionInterventions,
    SessionMeasurements,
    PageHeader,
    EmptyState,
    StatusBadge,
  ],
  templateUrl: './therapy-session-form.html',
  styleUrl: './therapy-session-form.scss',
})
export class TherapySessionForm {
  private readonly api = inject(TherapySessionApi);
  private readonly router = inject(Router);
  private readonly snackBar = inject(MatSnackBar);
  private readonly auth = inject(AuthService);
  private readonly catalogApi = inject(ClinicalCatalogApi);
  private readonly bodyChartApi = inject(BodyChartApi);
  private readonly equipmentApi = inject(EquipmentApi);

  private readonly params = inject(ActivatedRoute).snapshot.paramMap;
  private readonly query = inject(ActivatedRoute).snapshot.queryParamMap;
  private readonly patientId = Number(this.params.get('patientId'));
  private readonly treatmentId = Number(this.params.get('treatmentId'));
  private readonly sessionId = this.params.has('sessionId')
    ? Number(this.params.get('sessionId'))
    : null;
  protected readonly isEdit = this.sessionId !== null;
  /** MEJ-10 (D61): the appointment of "Mi agenda" the new session comes from, or null. */
  protected readonly appointmentId =
    !this.isEdit && this.query.has('appointment') ? Number(this.query.get('appointment')) : null;
  /** The session list of the treatment, where the form returns after saving. */
  private readonly sessionList = `/physio/patients/${this.patientId}/treatments/${this.treatmentId}/sessions`;
  /** Back to "Mi Agenda" from an appointment, to the list when correcting, to the timeline of the record otherwise. */
  protected readonly backLink =
    this.appointmentId !== null
      ? '/physio/agenda'
      : this.isEdit
        ? this.sessionList
        : `/physio/patients/${this.patientId}/treatments/${this.treatmentId}/timeline`;

  protected readonly today = localDate();
  protected readonly textMax = SESSION_TEXT_MAX;
  protected readonly typeMax = SESSION_TYPE_MAX;
  protected readonly painScores = PAIN_SCORES;
  protected readonly painLabel = painScoreLabel;
  protected readonly painTone = painScoreTone;
  protected readonly statuses = SESSION_STATUSES;
  protected readonly statusOptions = SESSION_STATUS_OPTIONS;
  protected readonly progressStatuses = PROGRESS_STATUSES;
  protected readonly progressLabels = PROGRESS_STATUS_LABELS;
  protected readonly comparisons = COMPARISONS;
  protected readonly comparisonLabels = COMPARISON_LABELS;
  protected readonly tolerances = TOLERANCES;
  protected readonly toleranceLabels = TOLERANCE_LABELS;

  private readonly fb = inject(NonNullableFormBuilder);
  private readonly text = [Validators.required, notBlank, Validators.maxLength(SESSION_TEXT_MAX)];

  protected readonly form = this.fb.group({
    sessionType: ['', [Validators.required, notBlank, Validators.maxLength(SESSION_TYPE_MAX)]],
    sessionDate: [
      this.appointmentId === null ? this.today : (this.query.get('date') ?? this.today),
      [Validators.required, notInTheFuture],
    ],
    sessionTime: [
      this.appointmentId === null ? localTime() : (this.query.get('time') ?? localTime()),
      Validators.required,
    ],
    painScore: [null as number | null, Validators.required],
    status: ['COMPLETED' as SessionStatus | null, Validators.required],
    progressStatus: [null as ProgressStatus | null, Validators.required],
    // MEJ-10: optional when the session names its interventions (checked on saving)
    activitiesPerformed: ['', Validators.maxLength(SESSION_TEXT_MAX)],
    clinicalObservations: ['', this.text],
    patientInstructions: ['', Validators.maxLength(SESSION_TEXT_MAX)],
  });

  private readonly patient = signal<Patient | null>(null);
  private readonly treatment = signal<Treatment | null>(null);
  private readonly session = signal<TherapySession | null>(null);
  /** Next session number of the treatment (registration only). */
  private readonly nextSequence = signal<number | null>(null);

  protected readonly ready = computed(() => this.patient() !== null && this.treatment() !== null);
  protected readonly loadError = signal<string | null>(null);
  /** MEJ-09: whether this session records its pain map, and its zones. */
  protected readonly recordPainMap = signal(false);
  protected readonly painZones = signal<PainZone[]>([]);
  /** D63: the map the session started from ("Sesión N" or "Evaluación inicial"), or null. */
  protected readonly painMapSource = signal<string | null>(null);
  /** TEC-18: the editor of the map, open or folded; by default open only while the map has no zones. */
  protected readonly painMapOpen = signal<boolean | null>(null);
  protected readonly painMapExpanded = computed(
    () => this.painMapOpen() ?? this.painZones().length === 0,
  );
  protected readonly painMapCount = computed(() => {
    const count = this.painZones().length;
    return count === 0
      ? 'Sin zonas con dolor'
      : count + (count === 1 ? ' zona con dolor' : ' zonas con dolor');
  });
  /** The zones of the folded map, the most intense first: "Columna lumbar (espalda) · EVA 3". */
  protected readonly painMapSummary = computed(() =>
    [...this.painZones()]
      .sort((a, b) => b.intensity - a.intensity)
      .map((zone) => `${zoneLabelWithView(zone.zone)} · EVA ${zone.intensity}`)
      .join(', '),
  );
  protected readonly catalog = signal<ClinicalCatalog | null>(null);
  protected readonly catalogError = signal(false);
  /** MEJ-10: the SOAP details of a completed session. */
  protected readonly comparison = signal<SessionComparison | null>(null);
  protected readonly tolerance = signal<Tolerance | null>(null);
  protected readonly measurementRows = signal<MeasurementRow[]>([]);
  protected readonly interventions = signal<AppliedIntervention[]>([]);
  protected readonly exerciseRows = signal<ExerciseRow[]>([]);
  /**
   * TEC-18: the lists a corrected session already has go in a panel that starts folded, with their summary; the
   * lists of a new session stay as they are.
   */
  protected readonly measurementsFoldable = signal(false);
  protected readonly exercisesFoldable = signal(false);
  protected readonly measurementsOpen = signal(false);
  protected readonly exercisesOpen = signal(false);
  /** MEJ-12: the units of equipment, and by type the unit reserved for the appointment the session comes from. */
  protected readonly equipmentUnits = signal<EquipmentUnitSummary[]>([]);
  protected readonly reservedUnits = signal<Partial<Record<string, number>>>({});
  protected readonly submitting = signal(false);
  protected readonly errorMessage = signal<string | null>(null);

  protected readonly patientLabel = computed(() => {
    const patient = this.patient();
    const treatment = this.treatment();
    return patient && treatment
      ? `${patient.firstName} ${patient.lastName} (${patient.identification}) - ${treatment.diagnosis?.description ?? 'diagnóstico por definir'}`
      : '';
  });
  protected readonly sequenceLabel = computed(() => {
    const number = this.session()?.sequenceNumber ?? this.nextSequence();
    return number === null ? '' : `Sesión N.º ${number}`;
  });
  protected readonly responsibleName = computed(() => {
    const session = this.session();
    if (session) {
      return session.responsible.fullName ?? `Usuario #${session.responsible.id}`;
    }
    return this.auth.user()?.fullName ?? '';
  });
  /** Why the form cannot be saved: a closed treatment, or a session registered by someone else. */
  protected readonly blockedMessage = computed(() => {
    const session = this.session();
    if (session) {
      return session.responsible.id === this.auth.user()?.id ? null : ONLY_THE_AUTHOR_CORRECTS;
    }
    return this.treatment() && this.treatment()!.status !== 'ACTIVE' ? NOT_ACTIVE : null;
  });

  constructor() {
    // The notice about the marked fields goes away once they are fixed
    this.form.statusChanges.pipe(takeUntilDestroyed()).subscribe((status) => {
      if (status === 'VALID' && this.errorMessage() === CHECK_THE_FIELDS) {
        this.errorMessage.set(null);
      }
    });
    // The catalogs of the SOAP blocks (and of the pain map), asked once per session of the application
    this.loadCatalog();
    this.loadEquipment();
    if (this.appointmentId !== null) {
      // The day and the time are the appointment's: the server takes them anyway
      this.form.controls.sessionDate.disable();
      this.form.controls.sessionTime.disable();
    }
    forkJoin({
      patient: inject(PatientApi).findById(this.patientId),
      treatment: inject(TreatmentApi).find(this.treatmentId),
      session: this.sessionId === null ? of(null) : this.api.find(this.sessionId),
      // The sessions are never deleted, so the next number is their count + 1
      next: this.sessionId === null ? this.nextNumber() : of(null),
    }).subscribe({
      next: ({ patient, treatment, session, next }) => {
        const mismatch = this.mismatch(treatment, session);
        if (mismatch) {
          this.loadError.set(mismatch);
          return;
        }
        if (session) {
          this.form.setValue({
            sessionType: session.sessionType,
            sessionDate: session.sessionDate,
            sessionTime: session.sessionTime.slice(0, 5),
            painScore: session.painScore,
            status: session.status,
            progressStatus: session.progressStatus,
            activitiesPerformed: session.activitiesPerformed ?? '',
            clinicalObservations: session.clinicalObservations,
            patientInstructions: session.patientInstructions ?? '',
          });
          if (session.appointmentId) {
            this.form.controls.sessionDate.disable();
            this.form.controls.sessionTime.disable();
          }
          this.applySoap(session);
        }
        if (session?.painMap) {
          this.painZones.set(session.painMap);
          this.recordPainMap.set(true);
        }
        this.session.set(session);
        this.nextSequence.set(next);
        this.patient.set(patient);
        this.treatment.set(treatment);
        if (this.blockedMessage()) {
          this.form.disable();
        }
      },
      error: (error: unknown) => this.loadError.set(this.messageFor(error)),
    });
  }

  protected submit(): void {
    if (this.blockedMessage() || this.submitting()) {
      return;
    }
    if (this.form.invalid) {
      this.form.markAllAsTouched();
      this.errorMessage.set(CHECK_THE_FIELDS);
      return;
    }
    const problem = this.soapProblem();
    if (problem) {
      this.errorMessage.set(problem);
      return;
    }
    this.submitting.set(true);
    this.errorMessage.set(null);

    const request = this.request();
    const save =
      this.sessionId === null
        ? this.api.register(this.treatmentId, { ...request, appointmentId: this.appointmentId })
        : this.api.correct(this.sessionId, request);
    save.subscribe({
      next: (saved) => {
        this.snackBar.open(
          this.isEdit
            ? `Sesión N.º ${saved.sequenceNumber} corregida correctamente.`
            : `Sesión N.º ${saved.sequenceNumber} registrada correctamente.`,
          'Cerrar',
          { duration: 5000 },
        );
        // A session from an appointment goes back to the agenda, where the appointment is now attended
        void this.router.navigateByUrl(
          this.appointmentId !== null ? '/physio/agenda' : this.sessionList,
        );
      },
      error: (error: unknown) => {
        this.submitting.set(false);
        this.errorMessage.set(
          problemDetailMessage(error, 'No se pudo guardar. Revise los datos e intente nuevamente.'),
        );
      },
    });
  }

  /**
   * Turns the pain map on or off. A new session starts from the last map of the treatment, the previous session's or
   * the initial assessment's (D63), so the physiotherapist only adjusts it.
   */
  protected togglePainMap(on: boolean): void {
    this.recordPainMap.set(on);
    if (on && !this.isEdit && this.painZones().length === 0 && this.painMapSource() === null) {
      this.bodyChartApi.evolution(this.treatmentId).subscribe({
        next: (evolution) => {
          const last = evolution.points.at(-1);
          if (last && this.painZones().length === 0) {
            this.painZones.set(last.zones);
            this.painMapSource.set(last.label);
          }
        },
        // Without the previous map the physiotherapist starts from an empty one
        error: () => this.painMapSource.set(null),
      });
    }
  }

  protected loadCatalog(): void {
    this.catalogError.set(false);
    this.catalogApi.catalog().subscribe({
      next: (catalog) => this.catalog.set(catalog),
      error: () => this.catalogError.set(true),
    });
  }

  /**
   * MEJ-12: the units, to say which one each intervention used, and the units reserved for the appointment, which an
   * intervention of their type starts with. Both are a help: without them the session is registered all the same.
   */
  private loadEquipment(): void {
    const equipment = this.equipmentApi;
    equipment.physioUnits().subscribe({
      next: (units) => this.equipmentUnits.set(units),
      error: () => undefined,
    });
    if (this.appointmentId !== null) {
      equipment.ofAppointment(this.appointmentId).subscribe({
        next: (reservations) => {
          const byType: Partial<Record<string, number>> = {};
          for (const reservation of reservations) {
            byType[reservation.type] ??= reservation.unitId;
          }
          this.reservedUnits.set(byType);
        },
        error: () => undefined,
      });
    }
  }

  /** "Sin mediciones", "1 medición", "2 mediciones". */
  protected countLabel(count: number, one: string, many: string): string {
    if (count === 0) {
      return `Sin ${many}`;
    }
    return `${count} ${count === 1 ? one : many}`;
  }

  protected measurementsText(catalog: ClinicalCatalog): string {
    return measurementsSummary(this.measurementRows(), catalog);
  }

  protected exercisesText(catalog: ClinicalCatalog): string {
    return exercisesSummary(this.exerciseRows(), catalog);
  }

  /** The SOAP details of the session being corrected. */
  private applySoap(session: TherapySession): void {
    const soap = session.soap;
    if (!soap) {
      return;
    }
    this.comparison.set(soap.comparedToPrevious);
    this.tolerance.set(soap.tolerance);
    this.measurementRows.set(
      soap.measurements.map((m) => ({ kind: m.kind, code: m.code, side: m.side, value: m.value })),
    );
    this.interventions.set(
      soap.interventions.map((i) => ({
        intervention: i.code,
        durationMinutes: i.durationMinutes,
        equipmentUnitId: i.equipmentUnitId ?? null,
        // MEJ-18: the material used, only when the intervention recorded any
        ...(i.materials?.length ? { materials: i.materials.map((m) => m.code) } : {}),
      })),
    );
    this.measurementsFoldable.set(soap.measurements.length > 0);
    this.exercisesFoldable.set(soap.homeExercises.length > 0);
    this.exerciseRows.set(
      soap.homeExercises.map((e) => ({
        exercise: e.code,
        sets: e.sets,
        repetitions: e.repetitions,
        timesPerDay: e.timesPerDay,
      })),
    );
  }

  /** What the reactive form cannot check: the activities or the interventions, and the rows of the lists. */
  private soapProblem(): string | null {
    const completed = this.form.controls.status.value === 'COMPLETED';
    const interventions = completed ? this.interventions() : [];
    if (!this.form.controls.activitiesPerformed.value.trim() && interventions.length === 0) {
      return ACTIVITIES_OR_INTERVENTIONS;
    }
    if (!completed) {
      return null;
    }
    const catalog = this.catalog();
    const badMeasurement =
      catalog !== null &&
      this.measurementRows().some((row) => measurementProblem(row, catalog) !== null);
    const badDuration = interventions.some((i) => i.durationMinutes < 1 || i.durationMinutes > 120);
    return badMeasurement || badDuration || exercisesOf(this.exerciseRows()) === null
      ? INCOMPLETE_ROWS
      : null;
  }

  private nextNumber(): Observable<number> {
    return this.api.list(this.treatmentId, 0, 1).pipe(map((page) => page.totalElements + 1));
  }

  private mismatch(treatment: Treatment, session: TherapySession | null): string | null {
    if (treatment.patientId !== this.patientId) {
      return 'El tratamiento no pertenece a este paciente.';
    }
    return session && session.treatmentId !== this.treatmentId
      ? 'La sesión no pertenece a este tratamiento.'
      : null;
  }

  private request(): TherapySessionRequest {
    const value = this.form.getRawValue();
    const instructions = value.patientInstructions.trim();
    const completed = value.status === 'COMPLETED';
    return {
      sessionDate: value.sessionDate,
      sessionTime: value.sessionTime,
      sessionType: value.sessionType.trim(),
      activitiesPerformed: value.activitiesPerformed.trim() || null,
      clinicalObservations: value.clinicalObservations.trim(),
      patientInstructions: instructions || null,
      painScore: value.painScore!,
      progressStatus: value.progressStatus!,
      status: value.status!,
      // Only a session that took place has a pain map
      painMap: completed && this.recordPainMap() ? normalizePainMap(this.painZones()) : null,
      // MEJ-10: only a completed session has SOAP details
      comparedToPrevious: completed ? this.comparison() : null,
      tolerance: completed ? this.tolerance() : null,
      measurements: completed
        ? this.measurementRows().map((row) => ({
            kind: row.kind,
            code: row.code,
            side: row.side,
            value: row.value!,
          }))
        : [],
      interventions: completed ? this.interventions() : [],
      homeExercises: completed ? (exercisesOf(this.exerciseRows()) ?? []) : [],
    };
  }

  private messageFor(error: unknown): string {
    return error instanceof HttpErrorResponse && error.status === 404
      ? problemDetailMessage(error, 'La sesión o el tratamiento no existe.')
      : 'Revise su conexión e intente nuevamente.';
  }
}
