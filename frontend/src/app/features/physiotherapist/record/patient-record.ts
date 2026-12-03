import { DatePipe } from '@angular/common';
import { afterRenderEffect, Component, computed, inject, viewChild } from '@angular/core';
import { rxResource, toSignal } from '@angular/core/rxjs-interop';
import { MatButtonModule } from '@angular/material/button';
import { MatFormFieldModule } from '@angular/material/form-field';
import { MatIconModule } from '@angular/material/icon';
import { MatProgressBarModule } from '@angular/material/progress-bar';
import { MatSelectModule } from '@angular/material/select';
import { MatTabNav, MatTabsModule } from '@angular/material/tabs';
import { ActivatedRoute, NavigationEnd, Router, RouterLink, RouterOutlet } from '@angular/router';
import { filter, map } from 'rxjs';
import {
  NO_DIAGNOSIS_LABEL,
  TREATMENT_STATUS_LABELS,
  TREATMENT_STATUS_TONES,
  TreatmentStatus,
} from '../../../shared/clinical/treatment-labels';
import { EmptyState } from '../../../shared/ui/empty-state';
import { StatusBadge } from '../../../shared/ui/status-badge';
import { ClinicalRecordApi } from '../clinical-records/clinical-record-api';
import { PATIENT_RECORD, RECORD_TABS, RecordTab } from './patient-record-context';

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
  providers: [{ provide: PATIENT_RECORD, useValue: true }],
  templateUrl: './patient-record.html',
  styleUrl: './patient-record.scss',
})
export class PatientRecord {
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

  /** The record of the patient (the API audits it as READ ClinicalRecord). */
  protected readonly record = rxResource({
    params: () => this.patientId(),
    stream: ({ params }) => this.api.findRecord(params),
  });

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
    return [...all, ...previousTreatments].map((treatment) => ({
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

  /** Another treatment of the patient opens its summary. */
  protected selectTreatment(treatmentId: number): void {
    void this.router.navigateByUrl(
      `/physio/patients/${this.patientId()}/treatments/${treatmentId}/summary`,
    );
  }
}
