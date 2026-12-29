import { Component, computed, inject, linkedSignal, signal, viewChild } from '@angular/core';
import { rxResource } from '@angular/core/rxjs-interop';
import { MatButtonModule } from '@angular/material/button';
import { MatDialog } from '@angular/material/dialog';
import { MatExpansionModule } from '@angular/material/expansion';
import { MatIconModule } from '@angular/material/icon';
import { MatProgressBarModule } from '@angular/material/progress-bar';
import { MatSnackBar } from '@angular/material/snack-bar';
import { MatTabsModule } from '@angular/material/tabs';
import { ActivatedRoute, RouterLink } from '@angular/router';
import { forkJoin } from 'rxjs';
import { openConfirmDialog } from '../../../shared/ui/confirm-dialog';
import { EmptyState } from '../../../shared/ui/empty-state';
import { PATIENT_RECORD } from '../record/patient-record-context';
import { PainZone } from '../../../shared/body-chart/body-zones';
import { PageHeader } from '../../../shared/ui/page-header';
import { PainMapTab } from '../body-chart/pain-map-tab';
import { AnamnesisTab } from './anamnesis-tab';
import {
  Anamnesis,
  Assessment,
  AssessmentApi,
  Background,
  ClinicalCatalog,
  ClinicalCatalogApi,
  Examination,
  FlagAnswer,
  Goal,
  MISSING_TO_START_LABELS,
  MissingToStart,
  Plan,
  ProcedureConsent,
} from './assessment-api';
import { AssessmentHeader } from './assessment-header';
import { alertsOf } from './assessment-rules';
import { BackgroundTab } from './background-tab';
import { ExaminationTab } from './examination-tab';
import { FlagsTab } from './flags-tab';
import { PlanTab } from './plan-tab';
import { ScalesTab } from './scales-tab';

/** A tab that can tell whether it has changes not saved, and drop them. */
interface DirtyTab {
  dirty(): boolean;
  discard(): void;
}

interface Loaded {
  assessment: Assessment;
  catalog: ClinicalCatalog;
}

/**
 * The structured physiotherapy assessment of a treatment (MEJ-08), at
 * `/physio/patients/:patientId/treatments/:treatmentId/assessment`: the fixed header with the alerts, the notes of the
 * record before MEJ-08 and seven tabs (Anamnesis, Mapa del dolor (MEJ-09), Banderas, Antecedentes, Exploración,
 * Escalas funcionales and Diagnóstico y plan), each saved apart. Leaving a tab with changes not saved asks first. A treatment that is not
 * active, or a patient without consent, makes the page read-only and says why.
 */
@Component({
  selector: 'app-assessment-page',
  imports: [
    RouterLink,
    MatButtonModule,
    MatExpansionModule,
    MatIconModule,
    MatProgressBarModule,
    MatTabsModule,
    EmptyState,
    PageHeader,
    AssessmentHeader,
    AnamnesisTab,
    PainMapTab,
    FlagsTab,
    BackgroundTab,
    ExaminationTab,
    ScalesTab,
    PlanTab,
  ],
  templateUrl: './assessment-page.html',
  styleUrl: './assessment-page.scss',
})
export class AssessmentPage {
  private readonly api = inject(AssessmentApi);
  private readonly catalogApi = inject(ClinicalCatalogApi);
  private readonly dialog = inject(MatDialog);
  private readonly snackBar = inject(MatSnackBar);
  private readonly route = inject(ActivatedRoute).snapshot;

  protected readonly patientId = Number(this.route.paramMap.get('patientId'));
  protected readonly treatmentId = Number(this.route.paramMap.get('treatmentId'));

  protected readonly resource = rxResource({
    stream: () =>
      forkJoin({ assessment: this.api.page(this.treatmentId), catalog: this.catalogApi.catalog() }),
  });

  /** The page as the tabs left it after each save. */
  protected readonly state = linkedSignal<Loaded | undefined>(() =>
    this.resource.hasValue() ? this.resource.value() : undefined,
  );
  protected readonly alerts = computed(() => {
    const state = this.state();
    return state
      ? alertsOf(state.assessment.background, state.assessment.flags, state.catalog)
      : null;
  });
  protected readonly editable = computed(() => this.state()?.assessment.editBlocked === null);
  protected readonly wrongPatient = computed(() => {
    const state = this.state();
    return !!state && state.assessment.header.patientId !== this.patientId;
  });

  protected readonly selectedTab = signal(0);
  private readonly anamnesisTab = viewChild(AnamnesisTab);
  private readonly painMapTab = viewChild(PainMapTab);
  private readonly flagsTab = viewChild(FlagsTab);
  private readonly backgroundTab = viewChild(BackgroundTab);
  private readonly examinationTab = viewChild(ExaminationTab);
  private readonly scalesTab = viewChild(ScalesTab);
  private readonly planTab = viewChild(PlanTab);
  /** The tabs in their order; they stay rendered (preserveContent), so a cancelled change keeps what was typed. */
  private readonly tabs = [
    this.anamnesisTab,
    this.painMapTab,
    this.flagsTab,
    this.backgroundTab,
    this.examinationTab,
    this.scalesTab,
    this.planTab,
  ];

  /** MEJ-10: inside a tab of the patient record, the record already shows the patient and the tabs. */
  private readonly record = inject(PATIENT_RECORD, { optional: true });
  protected readonly inRecord = this.record !== null;
  protected readonly recordLink = `/physio/patients/${this.patientId}/clinical-record`;
  protected readonly reassessmentLink = `/physio/patients/${this.patientId}/treatments/${this.treatmentId}/reassessment`;
  protected readonly timelineLink = `/physio/patients/${this.patientId}/treatments/${this.treatmentId}/timeline`;
  protected readonly bodyChartLink = `/physio/patients/${this.patientId}/treatments/${this.treatmentId}/body-chart`;
  protected readonly examsLink = `/physio/patients/${this.patientId}/treatments/${this.treatmentId}/exams`;

  /** Leaving a tab with changes not saved asks first; staying keeps the tab and its changes. */
  protected changeTab(index: number): void {
    const current = this.selectedTab();
    const tab: DirtyTab | undefined = this.tabs[current]();
    if (index === current || !tab?.dirty()) {
      this.selectedTab.set(index);
      return;
    }
    // Keep the tab shown while the user decides
    this.selectedTab.set(index);
    queueMicrotask(() => this.selectedTab.set(current));
    openConfirmDialog(this.dialog, {
      title: 'Cambios sin guardar',
      message: 'Esta pestaña tiene cambios sin guardar. Si cambia de pestaña, se descartarán.',
      confirmLabel: 'Descartar cambios',
      cancelLabel: 'Seguir editando',
      tone: 'danger',
      icon: 'warning',
    }).subscribe((discard) => {
      if (discard) {
        tab.discard();
        this.selectedTab.set(index);
      }
    });
  }

  protected onAnamnesis(anamnesis: Anamnesis): void {
    this.update((a) => ({
      ...a,
      anamnesis,
      header: { ...a.header, chiefComplaint: anamnesis.chiefComplaint },
    }));
  }

  /** MEJ-13: the map sets the initial EVA, and may complete the assessment: read the header again. */
  protected onPainMap(initialPainMap: PainZone[]): void {
    this.update((a) => ({ ...a, initialPainMap }));
    this.refreshHeader();
  }

  protected onFlags(flags: FlagAnswer[]): void {
    this.update((a) => ({ ...a, flags }));
  }

  protected onBackground(background: Background): void {
    this.update((a) => ({ ...a, background }));
  }

  protected onExamination(initialAssessment: Examination): void {
    this.update((a) => ({ ...a, initialAssessment }));
  }

  /** MEJ-13: the plan sets the diagnosis and the severity; completing the assessment reads the header again. */
  protected onPlan(plan: Plan): void {
    const before = this.state()?.assessment.header;
    this.update((a) => ({
      ...a,
      plan,
      header: {
        ...a.header,
        plannedSessions: plan.plannedSessions,
        diagnosisCode: plan.diagnosisCode,
        diagnosisDescription: plan.diagnosisDescription ?? a.header.diagnosisDescription,
        severity: plan.severity,
      },
    }));
    if (plan.treatmentStatus && plan.treatmentStatus !== before?.status) {
      this.refreshHeader();
    } else if (plan.diagnosisCode !== before?.diagnosisCode) {
      this.notifyRecord(this.state()!.assessment.header);
    }
  }

  /**
   * RHE-61: the header of the page and the one of the record as the API has them after a save, without touching the
   * tabs: what is typed in them stays, also if the request fails.
   */
  private refreshHeader(): void {
    this.api.page(this.treatmentId).subscribe({
      next: ({ header, reassessment, editBlocked }) => {
        this.update((a) => ({ ...a, header, reassessment, editBlocked }));
        this.notifyRecord(header);
      },
      error: () =>
        this.snackBar
          .open('Se guardó, pero no se pudo actualizar la cabecera.', 'Reintentar', {
            duration: 10_000,
          })
          .onAction()
          .subscribe(() => this.refreshHeader()),
    });
  }

  /** RHE-61: the header of the record shows the status and the diagnosis of the treatment. */
  private notifyRecord({
    status,
    diagnosisCode,
    diagnosisDescription,
  }: Assessment['header']): void {
    this.record?.treatmentChanged({
      id: this.treatmentId,
      status,
      diagnosis: diagnosisCode
        ? { code: diagnosisCode, description: diagnosisDescription ?? '' }
        : null,
    });
  }

  /** MEJ-13: "el diagnóstico CIE-10, la severidad y …", in the order of the assessment. */
  protected missingText(missing: MissingToStart[]): string {
    const labels = missing.map((part) => MISSING_TO_START_LABELS[part]);
    return labels.length <= 1
      ? (labels[0] ?? '')
      : `${labels.slice(0, -1).join(', ')} y ${labels[labels.length - 1]}`;
  }

  protected onGoals(goals: Goal[]): void {
    this.update((a) => ({ ...a, goals }));
  }

  protected onConsents(procedureConsents: ProcedureConsent[]): void {
    this.update((a) => ({ ...a, procedureConsents }));
  }

  private update(change: (assessment: Assessment) => Assessment): void {
    this.state.update((state) =>
      state ? { ...state, assessment: change(state.assessment) } : state,
    );
  }
}
