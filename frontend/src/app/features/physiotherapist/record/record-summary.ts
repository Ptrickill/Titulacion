import { DatePipe } from '@angular/common';
import { Component, computed, inject } from '@angular/core';
import { rxResource } from '@angular/core/rxjs-interop';
import { MatButtonModule } from '@angular/material/button';
import { MatIconModule } from '@angular/material/icon';
import { MatProgressBarModule } from '@angular/material/progress-bar';
import { ActivatedRoute, RouterLink } from '@angular/router';
import { forkJoin } from 'rxjs';
import { painScoreTone } from '../../../shared/clinical/treatment-labels';
import { EmptyState } from '../../../shared/ui/empty-state';
import { StatusBadge } from '../../../shared/ui/status-badge';
import {
  AssessmentApi,
  ClinicalCatalogApi,
  Goal,
  MISSING_TO_START_LABELS,
} from '../assessment/assessment-api';
import { alertsOf, labelOf } from '../assessment/assessment-rules';

/**
 * "Resumen" of the patient record (MEJ-10): the alerts (red flags, contraindications and allergies), the EVA from the
 * initial one to the current one, the sessions done against the plan, the reassessment due and the SMART goals, with
 * the links to act on them. One read of the assessment, audited as READ Treatment.
 */
@Component({
  selector: 'app-record-summary',
  imports: [
    DatePipe,
    RouterLink,
    MatButtonModule,
    MatIconModule,
    MatProgressBarModule,
    EmptyState,
    StatusBadge,
  ],
  templateUrl: './record-summary.html',
  styleUrl: './record-summary.scss',
})
export class RecordSummary {
  private readonly api = inject(AssessmentApi);
  private readonly catalogApi = inject(ClinicalCatalogApi);
  private readonly params = inject(ActivatedRoute).snapshot.paramMap;

  protected readonly patientId = Number(this.params.get('patientId'));
  protected readonly treatmentId = Number(this.params.get('treatmentId'));
  protected readonly base = `/physio/patients/${this.patientId}/treatments/${this.treatmentId}`;
  protected readonly painTone = painScoreTone;
  /** MEJ-13: what a treatment in assessment still needs. */
  protected readonly missingLabels = MISSING_TO_START_LABELS;

  protected readonly resource = rxResource({
    stream: () =>
      forkJoin({ assessment: this.api.page(this.treatmentId), catalog: this.catalogApi.catalog() }),
  });

  protected readonly alerts = computed(() => {
    if (!this.resource.hasValue()) {
      return null;
    }
    const { assessment, catalog } = this.resource.value();
    return alertsOf(assessment.background, assessment.flags, catalog);
  });

  protected goalText(goal: Goal): string {
    const catalog = this.resource.hasValue() ? this.resource.value().catalog : null;
    const name = goal.template
      ? labelOf(catalog?.goalTemplates ?? [], goal.template)
      : (goal.description ?? 'Objetivo');
    const target = goal.targetValue === null ? '' : ` · meta ${goal.targetValue}`;
    return `${name}${target} · ${goal.targetWeeks} semanas`;
  }
}
