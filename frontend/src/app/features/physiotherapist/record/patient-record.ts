import { DatePipe, DOCUMENT } from '@angular/common';
import {
  afterRenderEffect,
  Component,
  computed,
  forwardRef,
  inject,
  signal,
  viewChild,
} from '@angular/core';
import { rxResource, toSignal } from '@angular/core/rxjs-interop';
import { MatButtonModule } from '@angular/material/button';
import { MatFormFieldModule } from '@angular/material/form-field';
import { MatIconModule } from '@angular/material/icon';
import { MatProgressBarModule } from '@angular/material/progress-bar';
import { MatSelectModule } from '@angular/material/select';
import { MatSnackBar } from '@angular/material/snack-bar';
import { MatTabNav, MatTabsModule } from '@angular/material/tabs';
import { ActivatedRoute, NavigationEnd, Router, RouterLink, RouterOutlet } from '@angular/router';
import { filter, map } from 'rxjs';
import { blobProblemDetailMessage } from '../../../core/http/problem-detail';
import {
  NO_DIAGNOSIS_LABEL,
  TREATMENT_STATUS_LABELS,
  TREATMENT_STATUS_TONES,
  TreatmentStatus,
} from '../../../shared/clinical/treatment-labels';
import { EmptyState } from '../../../shared/ui/empty-state';
import { StatusBadge } from '../../../shared/ui/status-badge';
import { ClinicalRecordApi } from '../clinical-records/clinical-record-api';
import {
  PATIENT_RECORD,
  PatientRecordContext,
  RECORD_TABS,
  RecordTab,
  TreatmentChange,
} from './patient-record-context';

/** How long the `blob:` address of the reimbursement form lives (MEJ-21): enough to load it in its tab. */
export const REIMBURSEMENT_FORM_URL_LIFETIME_MS = 5 * 60 * 1000;

/** MEJ-21: the note shown instead of the button when the insurer has no form to print. */
export const REIMBURSEMENT_NOTES = {
  ONLINE: 'Esta aseguradora gestiona el reembolso en línea.',
  FROM_INSURER: 'Formulario no disponible: el paciente lo solicita a su aseguradora.',
} as const;

/** A treatment of the selector: the active one first, then the others from the most recent. */
interface RecordTreatment {
  id: number;
  label: string;
  status: TreatmentStatus;
  startDate: string;
}

/**
 * The patient record of the physiotherapist (MEJ-10), what "Mis Pacientes" opens:
 * `/physio/patients/:patientId/treatments/:treatmentId/...`. Above, the patient, the treatment (a selector when there
 * are more than one) and the quick actions; below, one tab per part of the record: "Resumen", "Valoración", "Mapa del
 * dolor" and "Sesiones y línea de tiempo" (RECORD_TABS, ready for "Exámenes" and "Resúmenes IA"). Each tab is a child
 * route, so a link opens it directly. The outlet is created again when the treatment changes, so every page reads
 * the parameters of its own treatment.
 */
@Component({
  selector: 'app-patient-record',
  imports: [
    DatePipe,
    RouterLink,
    RouterOutlet,
    MatButtonModule,
    MatFormFieldModule,
    MatIconModule,
    MatProgressBarModule,
    MatSelectModule,
    MatTabsModule,
    EmptyState,
    StatusBadge,
  ],
  providers: [{ provide: PATIENT_RECORD, useExisting: forwardRef(() => PatientRecord) }],
  templateUrl: './patient-record.html',
  styleUrl: './patient-record.scss',
})
export class PatientRecord implements PatientRecordContext {
  private readonly router = inject(Router);
  private readonly api = inject(ClinicalRecordApi);
  private readonly params = toSignal(inject(ActivatedRoute).paramMap, { requireSync: true });

  protected readonly patientId = computed(() => Number(this.params().get('patientId')));
  protected readonly treatmentId = computed(() => Number(this.params().get('treatmentId')));
  protected readonly base = computed(
    () => `/physio/patients/${this.patientId()}/treatments/${this.treatmentId()}`,
  );
  protected readonly tabs = RECORD_TABS;
  protected readonly statusLabels = TREATMENT_STATUS_LABELS;
  protected readonly statusTones = TREATMENT_STATUS_TONES;
  protected readonly reimbursementNotes = REIMBURSEMENT_NOTES;

  /** The record of the patient (the API audits it as READ ClinicalRecord). */
  protected readonly record = rxResource({
    params: () => this.patientId(),
    stream: ({ params }) => this.api.findRecord(params),
  });

  /** RHE-61: what the pages of the record changed since it was read, by treatment. */
  private readonly changes = signal<ReadonlyMap<number, TreatmentChange>>(new Map());

  private readonly url = toSignal(
    this.router.events.pipe(
      filter((event) => event instanceof NavigationEnd),
      map(() => this.router.url),
    ),
    { initialValue: this.router.url },
  );

  protected readonly treatments = computed<RecordTreatment[]>(() => {
    if (!this.record.hasValue()) {
      return [];
    }
    const { activeTreatment, previousTreatments } = this.record.value();
    const all = activeTreatment
      ? [
          {
            id: activeTreatment.id,
            diagnosis: activeTreatment.diagnosis,
            status: activeTreatment.status,
            startDate: activeTreatment.startDate,
          },
        ]
      : [];
    const changes = this.changes();
    const latest = [...all, ...previousTreatments].map((treatment) => {
      const change = changes.get(treatment.id);
      return {
        ...treatment,
        status: change?.status ?? treatment.status,
        diagnosis: change?.diagnosis ?? treatment.diagnosis,
      };
    });
    return latest.map((treatment) => ({
      id: treatment.id,
      // MEJ-13: a treatment in assessment, or abandoned during it, has no diagnosis yet
      label: treatment.diagnosis
        ? `${treatment.diagnosis.code} ${treatment.diagnosis.description}`
        : treatment.status === 'IN_ASSESSMENT'
          ? 'En valoración · diagnóstico por definir'
          : NO_DIAGNOSIS_LABEL,
      status: treatment.status,
      startDate: treatment.startDate,
    }));
  });

  protected readonly current = computed(
    () => this.treatments().find((treatment) => treatment.id === this.treatmentId()) ?? null,
  );

  /** The tab of the page shown: the first segment after the treatment in the address. */
  protected readonly activeTab = computed<RecordTab | null>(() => {
    const path = this.url().split('?')[0];
    const segment = path.split(`/treatments/${this.treatmentId()}/`)[1]?.split('/')[0] ?? '';
    return (
      this.tabs.find((tab) => tab.path === segment || (tab.also ?? []).includes(segment)) ?? null
    );
  });

  private readonly snackBar = inject(MatSnackBar);
  private readonly window = inject(DOCUMENT).defaultView;
  /** MEJ-21: the reimbursement form is being fetched. */
  protected readonly printing = signal(false);

  private readonly tabNav = viewChild(MatTabNav);

  constructor() {
    // With five tabs (MEJ-11) a narrow page paginates them. Material scrolls to the active tab when it first lays them
    // out, which can happen before the web font loads and the labels widen: measure again once the fonts are ready,
    // and on every change of tab, so the active one is always in view.
    afterRenderEffect(() => {
      const nav = this.tabNav();
      const active = this.activeTab();
      const index = active ? this.tabs.indexOf(active) : -1;
      if (!nav || index < 0) {
        return;
      }
      const fontsReady: Promise<unknown> = document.fonts?.ready ?? Promise.resolve();
      void fontsReady.then(() => {
        nav.updatePagination();
        nav._scrollToLabel(index);
      });
    });
  }

  /**
   * MEJ-21: opens the official blank reimbursement form of the patient's insurer in a new tab, where the browser's PDF
   * viewer prints it. The API needs the token, so the form is fetched here and shown from a `blob:` address; the tab is
   * opened first, during the click, so the browser does not block it. If the request fails, the tab is closed and the
   * message of the API is shown.
   */
  protected printReimbursementForm(): void {
    const tab = this.window?.open('', '_blank') ?? null;
    if (!tab) {
      this.snackBar.open(
        'El navegador bloqueó la pestaña nueva. Permita las ventanas emergentes de Rehab Elite e intente nuevamente.',
        'Cerrar',
        { duration: 8000 },
      );
      return;
    }
    tab.opener = null;
    this.printing.set(true);
    this.api.reimbursementForm(this.patientId()).subscribe({
      next: (form) => {
        this.printing.set(false);
        const url = URL.createObjectURL(new Blob([form], { type: 'application/pdf' }));
        tab.location.href = url;
        // The viewer keeps the document once loaded; free the content after a while
        setTimeout(() => URL.revokeObjectURL(url), REIMBURSEMENT_FORM_URL_LIFETIME_MS);
      },
      error: (error: unknown) => {
        tab.close();
        void blobProblemDetailMessage(
          error,
          'No se pudo abrir la hoja de reembolso. Intente nuevamente.',
        ).then((message) => {
          this.printing.set(false);
          this.snackBar.open(message, 'Cerrar', { duration: 6000 });
        });
      },
    });
  }

  treatmentChanged(change: TreatmentChange): void {
    this.changes.update((changes) =>
      new Map(changes).set(change.id, { ...changes.get(change.id), ...change }),
    );
  }

  /** Another treatment of the patient opens its summary. */
  protected selectTreatment(treatmentId: number): void {
    void this.router.navigateByUrl(
      `/physio/patients/${this.patientId()}/treatments/${treatmentId}/summary`,
    );
  }
}
