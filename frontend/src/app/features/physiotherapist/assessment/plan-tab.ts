import { DatePipe } from '@angular/common';
import { Component, computed, effect, inject, input, output, signal } from '@angular/core';
import { toSignal } from '@angular/core/rxjs-interop';
import {
  FormControl,
  NonNullableFormBuilder,
  ReactiveFormsModule,
  Validators,
} from '@angular/forms';
import { MatButtonModule } from '@angular/material/button';
import { MatChipsModule } from '@angular/material/chips';
import { MatDialog } from '@angular/material/dialog';
import { MatFormFieldModule } from '@angular/material/form-field';
import { MatIconModule } from '@angular/material/icon';
import { MatInputModule } from '@angular/material/input';
import { MatSelectModule } from '@angular/material/select';
import { MatSliderModule } from '@angular/material/slider';
import { MatSnackBar } from '@angular/material/snack-bar';
import { filter, finalize, startWith, switchMap } from 'rxjs';
import { problemDetailMessage } from '../../../core/http/problem-detail';
import { DateField } from '../../../shared/forms/date-field';
import { StatusBadge } from '../../../shared/ui/status-badge';
import { SEVERITIES, SEVERITY_LABELS } from '../clinical-records/clinical-labels';
import { Icd10Diagnosis, Severity } from '../clinical-records/clinical-record-api';
import { Icd10Picker } from '../clinical-records/icd10-picker';
import { AssessmentApi, ClinicalCatalog, Goal, Plan, ProcedureConsent } from './assessment-api';
import { groupInterventions, labelOf, todayIso } from './assessment-rules';
import { openGoalDialog } from './goal-dialog';

/**
 * Tab "Diagnóstico y plan" of the assessment (MEJ-08): the ICD-10 diagnosis and the severity (MEJ-13: chosen here, after
 * assessing the patient; with them, the plan and the pain map a treatment in assessment becomes active), the ICF
 * diagnosis as chips
 * by component with a short note, the plan (estimated sessions, sessions per week and the interventions of the
 * catalog), the clinical consent of an invasive intervention (dry needling: day and who recorded it, not a LOPDP
 * consent) and the SMART goals.
 */
@Component({
  selector: 'app-plan-tab',
  imports: [
    DatePipe,
    ReactiveFormsModule,
    MatButtonModule,
    MatChipsModule,
    MatFormFieldModule,
    MatIconModule,
    MatInputModule,
    MatSelectModule,
    MatSliderModule,
    DateField,
    StatusBadge,
    Icd10Picker,
  ],
  templateUrl: './plan-tab.html',
  styleUrl: './assessment-tab.scss',
  styles: `
    .slider {
      display: flex;
      flex-wrap: wrap;
      gap: var(--re-space-2) var(--re-space-3);
      align-items: center;
    }
    .slider mat-slider {
      width: min(100%, 280px);
    }
    .consent {
      display: flex;
      flex-wrap: wrap;
      gap: var(--re-space-2) var(--re-space-3);
      align-items: center;
      margin-top: var(--re-space-3);
      padding: var(--re-space-3);
      background: var(--re-warning-bg);
      border: 1px solid var(--re-warning-border);
      border-radius: var(--re-radius-sm);
      font-size: 13px;
    }
    .consent.signed {
      background: var(--re-success-bg);
      border-color: var(--re-success-border);
    }
    .consent app-date-field {
      width: 180px;
    }
    .goal-text {
      flex: 1 1 200px;
      min-width: 0;
      overflow-wrap: anywhere;
    }
    .goal-meta {
      display: block;
      color: var(--re-text-muted);
      font-size: 12px;
    }
    .diagnosis {
      margin: 0 0 var(--re-space-3);
    }
    .diagnosis .full {
      grid-column: 1 / -1;
      max-width: var(--re-field-max-width);
    }
    // TEC-18: from the large window class, the plan (with its save button) and the SMART goals share a row
    @media (min-width: 1200px) {
      :host {
        display: grid;
        grid-template-columns: minmax(0, 7fr) minmax(0, 5fr);
        gap: var(--re-space-4);
        align-items: start;
      }
      .tab-form {
        display: contents;
      }
      .tab-form > * {
        grid-column: 1 / -1;
      }
      .tab-form > .plan,
      .tab-form > .error,
      .tab-form > .actions {
        grid-column: 1;
      }
      .goals {
        grid-column: 2;
        grid-row: 2 / span 3;
      }
    }
  `,
})
export class PlanTab {
  private readonly api = inject(AssessmentApi);
  private readonly dialog = inject(MatDialog);
  private readonly snackBar = inject(MatSnackBar);
  private readonly fb = inject(NonNullableFormBuilder);

  readonly treatmentId = input.required<number>();
  readonly catalog = input.required<ClinicalCatalog>();
  readonly value = input.required<Plan>();
  readonly goals = input.required<Goal[]>();
  readonly consents = input.required<ProcedureConsent[]>();
  readonly editable = input(true);
  readonly saved = output<Plan>();
  /** MEJ-10: the options of "Reevaluar cada": 1 to 30 completed sessions. */
  protected readonly reassessmentOptions = Array.from({ length: 30 }, (_, index) => index + 1);
  readonly goalsChanged = output<Goal[]>();
  readonly consentsChanged = output<ProcedureConsent[]>();

  protected readonly severities = SEVERITIES;
  protected readonly severityLabels = SEVERITY_LABELS;

  protected readonly form = this.fb.group({
    // MEJ-13: the ICD-10 diagnosis of the catalog and the severity
    diagnosis: new FormControl<Icd10Diagnosis | null>(null, Validators.required),
    severity: new FormControl<Severity | null>(null, Validators.required),
    plannedSessions: new FormControl<number | null>(null, [
      Validators.required,
      Validators.min(1),
      Validators.max(200),
    ]),
    frequencyPerWeek: [2],
    // MEJ-10: reassess every N completed sessions; null uses the clinic's default
    reassessmentEvery: [null as number | null],
    icfItems: [[] as string[]],
    icfNote: ['', Validators.maxLength(300)],
    interventions: [[] as string[]],
  });
  protected readonly consentDay = new FormControl(todayIso(), { nonNullable: true });

  protected readonly saving = signal(false);
  protected readonly error = signal<string | null>(null);
  private readonly selectedInterventions = toSignal(
    this.form.controls.interventions.valueChanges.pipe(
      startWith(this.form.controls.interventions.value),
    ),
    { initialValue: [] as string[] },
  );

  protected readonly icfGroups = computed(() =>
    this.catalog().icfComponents.map((component) => ({
      ...component,
      items: this.catalog().icfItems.filter((item) => item.component === component.code),
    })),
  );
  /** MEJ-18: the interventions of the catalog by group, in one listbox. */
  protected readonly interventionGroups = computed(() =>
    groupInterventions(this.catalog().interventionGroups, this.catalog().interventions),
  );
  /** The invasive interventions chosen in the plan, each with its consent or a notice. */
  protected readonly invasive = computed(() =>
    this.catalog()
      .interventions.filter(
        (option) => option.invasive && this.selectedInterventions().includes(option.code),
      )
      .map((option) => ({
        ...option,
        consent: this.consents().find((consent) => consent.intervention === option.code) ?? null,
      })),
  );

  constructor() {
    effect(() => this.reset(this.value()));
    effect(() => {
      if (this.editable()) {
        this.form.enable();
        this.consentDay.enable();
      } else {
        this.form.disable();
        this.consentDay.disable();
      }
    });
  }

  dirty(): boolean {
    return this.form.dirty;
  }

  /** Drops the changes not saved. */
  discard(): void {
    this.reset(this.value());
  }

  protected goalText(goal: Goal): string {
    return goal.description ?? labelOf(this.catalog().goalTemplates, goal.template);
  }

  protected goalMeta(goal: Goal): string {
    const term = labelOf(this.catalog().goalTerms, goal.term);
    const reference = goal.metricReference
      ? ` · ${labelOf([...this.catalog().movements, ...this.catalog().scales], goal.metricReference)}`
      : '';
    const target =
      goal.targetValue === null
        ? ''
        : ` · meta ${goal.targetValue} (${labelOf(this.catalog().goalMetrics, goal.metric)}${reference})`;
    return `${term}${target} · ${goal.targetWeeks} semanas`;
  }

  protected save(): void {
    this.form.markAllAsTouched();
    if (this.form.invalid) {
      this.error.set(
        this.form.controls.diagnosis.invalid || this.form.controls.severity.invalid
          ? 'Elija el diagnóstico CIE-10 y la severidad.'
          : 'Indique las sesiones estimadas (de 1 a 200).',
      );
      return;
    }
    const value = this.form.getRawValue();
    const plan: Plan = {
      diagnosisCode: value.diagnosis!.code,
      severity: value.severity,
      plannedSessions: value.plannedSessions!,
      frequencyPerWeek: value.frequencyPerWeek,
      reassessmentEvery: value.reassessmentEvery,
      icfItems: value.icfItems,
      icfNote: value.icfNote.trim() || null,
      interventions: value.interventions,
    };
    this.saving.set(true);
    this.error.set(null);
    this.api
      .savePlan(this.treatmentId(), plan)
      .pipe(finalize(() => this.saving.set(false)))
      .subscribe({
        next: (saved) => {
          this.snackBar.open('Plan guardado.', 'Cerrar', { duration: 4000 });
          this.saved.emit(saved);
        },
        error: (error: unknown) =>
          this.error.set(problemDetailMessage(error, 'No se pudo guardar el plan.')),
      });
  }

  protected addGoal(): void {
    openGoalDialog(this.dialog, { catalog: this.catalog() })
      .pipe(
        filter((request) => request !== undefined),
        switchMap((request) => this.api.addGoal(this.treatmentId(), request!)),
      )
      .subscribe({
        next: (goal) => {
          this.snackBar.open('Objetivo agregado.', 'Cerrar', { duration: 4000 });
          this.goalsChanged.emit([...this.goals(), goal]);
        },
        error: (error: unknown) =>
          this.error.set(problemDetailMessage(error, 'No se pudo agregar el objetivo.')),
      });
  }

  protected editGoal(goal: Goal): void {
    openGoalDialog(this.dialog, { catalog: this.catalog(), goal })
      .pipe(
        filter((request) => request !== undefined),
        switchMap((request) => this.api.updateGoal(this.treatmentId(), goal.id, request!)),
      )
      .subscribe({
        next: (updated) => {
          this.snackBar.open('Objetivo guardado.', 'Cerrar', { duration: 4000 });
          this.goalsChanged.emit(this.goals().map((g) => (g.id === updated.id ? updated : g)));
        },
        error: (error: unknown) =>
          this.error.set(problemDetailMessage(error, 'No se pudo guardar el objetivo.')),
      });
  }

  protected recordConsent(intervention: string): void {
    this.api
      .recordProcedureConsent(this.treatmentId(), intervention, this.consentDay.value)
      .subscribe({
        next: (consent) => {
          this.snackBar.open('Consentimiento del procedimiento registrado.', 'Cerrar', {
            duration: 4000,
          });
          this.consentsChanged.emit([...this.consents(), consent]);
        },
        error: (error: unknown) =>
          this.error.set(problemDetailMessage(error, 'No se pudo registrar el consentimiento.')),
      });
  }

  private reset(plan: Plan): void {
    this.form.reset({
      diagnosis:
        plan.diagnosisCode === null
          ? null
          : { code: plan.diagnosisCode, description: plan.diagnosisDescription ?? '' },
      severity: plan.severity,
      plannedSessions: plan.plannedSessions,
      frequencyPerWeek: plan.frequencyPerWeek ?? 2,
      reassessmentEvery: plan.reassessmentEvery ?? null,
      icfItems: plan.icfItems,
      icfNote: plan.icfNote ?? '',
      interventions: plan.interventions,
    });
    this.error.set(null);
  }
}
