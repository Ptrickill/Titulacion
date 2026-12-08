import { DatePipe } from '@angular/common';
import { Component, computed, inject, signal } from '@angular/core';
import { rxResource } from '@angular/core/rxjs-interop';
import { MatButtonModule } from '@angular/material/button';
import { MatDialog } from '@angular/material/dialog';
import { MatIconModule } from '@angular/material/icon';
import { MatProgressBarModule } from '@angular/material/progress-bar';
import { MatSnackBar } from '@angular/material/snack-bar';
import { ActivatedRoute, RouterLink } from '@angular/router';
import { problemDetailMessage } from '../../../core/http/problem-detail';
import { EmptyState } from '../../../shared/ui/empty-state';
import { PageHeader } from '../../../shared/ui/page-header';
import { StatusBadge } from '../../../shared/ui/status-badge';
import { PATIENT_RECORD } from '../record/patient-record-context';
import {
  AI_SUMMARY_STATUS,
  AiSummary,
  AiSummaryApi,
  AiSummaryList,
  SUMMARY_SECTIONS,
} from './ai-summary-api';
import { openSummaryInputDialog } from './summary-input-dialog';

/**
 * "Resúmenes IA" of the patient record (HU-16), at `/physio/patients/:patientId/treatments/:treatmentId/ai-summaries`:
 * the AI summaries of the treatment, the most recent first, each one in five sections of plain text (never rendered as
 * Markdown nor HTML). "Ver datos que se enviarán" shows exactly what the server would send; "Generar resumen" asks for
 * a new one, which waits for review. The server decides when a summary cannot be generated and says why.
 */
@Component({
  selector: 'app-ai-summaries-page',
  imports: [
    DatePipe,
    RouterLink,
    MatButtonModule,
    MatIconModule,
    MatProgressBarModule,
    EmptyState,
    PageHeader,
    StatusBadge,
  ],
  templateUrl: './ai-summaries-page.html',
  styleUrl: './ai-summaries-page.scss',
})
export class AiSummariesPage {
  private readonly route = inject(ActivatedRoute);
  private readonly api = inject(AiSummaryApi);
  private readonly dialog = inject(MatDialog);
  private readonly snackBar = inject(MatSnackBar);

  protected readonly patientId = Number(this.route.snapshot.paramMap.get('patientId'));
  protected readonly treatmentId = Number(this.route.snapshot.paramMap.get('treatmentId'));
  protected readonly inRecord = inject(PATIENT_RECORD, { optional: true }) !== null;
  protected readonly recordLink = `/physio/patients/${this.patientId}/treatments/${this.treatmentId}/summary`;
  protected readonly sections = SUMMARY_SECTIONS;

  protected readonly resource = rxResource({
    stream: () => this.api.list(this.treatmentId),
  });

  protected readonly list = computed<AiSummaryList | null>(() =>
    this.resource.hasValue() ? this.resource.value() : null,
  );
  protected readonly generating = signal(false);
  protected readonly canGenerate = computed(() => {
    const list = this.list();
    return !!list && list.available && list.generationBlocked === null && !this.generating();
  });

  protected statusOf(summary: AiSummary) {
    return AI_SUMMARY_STATUS[summary.status];
  }

  protected showInput(): void {
    openSummaryInputDialog(this.dialog, this.treatmentId);
  }

  protected generate(): void {
    if (!this.canGenerate()) {
      return;
    }
    this.generating.set(true);
    this.api.generate(this.treatmentId).subscribe({
      next: () => {
        this.generating.set(false);
        this.snackBar.open('Resumen generado. Revíselo antes de usarlo.', 'Cerrar', {
          duration: 4000,
        });
        // The list says again whether another one can be generated
        this.resource.reload();
      },
      error: (error) => {
        this.generating.set(false);
        this.snackBar.open(
          problemDetailMessage(error, 'No se pudo generar el resumen. Intente nuevamente.'),
          'Cerrar',
          { duration: 6000 },
        );
        this.resource.reload();
      },
    });
  }
}
