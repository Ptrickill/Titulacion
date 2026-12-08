import { DatePipe } from '@angular/common';
import { Component, computed, inject, signal } from '@angular/core';
import { rxResource } from '@angular/core/rxjs-interop';
import { MatButtonModule } from '@angular/material/button';
import { MatDialog } from '@angular/material/dialog';
import { MatIconModule } from '@angular/material/icon';
import { MatProgressBarModule } from '@angular/material/progress-bar';
import { MatSnackBar } from '@angular/material/snack-bar';
import { ActivatedRoute, RouterLink } from '@angular/router';
import { filter, switchMap } from 'rxjs';
import { AuthService } from '../../../core/auth/auth-service';
import { problemDetailMessage } from '../../../core/http/problem-detail';
import { openConfirmDialog } from '../../../shared/ui/confirm-dialog';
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
  SummarySections,
} from './ai-summary-api';
import { openDiscardSummaryDialog } from './discard-summary-dialog';
import { SummaryEditor } from './summary-editor';
import { openSummaryInputDialog } from './summary-input-dialog';

/**
 * "Resúmenes IA" of the patient record (HU-16), at `/physio/patients/:patientId/treatments/:treatmentId/ai-summaries`:
 * the AI summaries of the treatment, the most recent first, each one in five sections of plain text (never rendered as
 * Markdown nor HTML). "Ver datos que se enviarán" shows exactly what the server would send; "Generar resumen" asks for
 * a new one, which waits for review. The server decides when a summary cannot be generated and says why. HU-17: its
 * author approves a pending summary, as it came or edited ("Editar"), and its author or the current responsible may
 * discard it with a reason; the server says who may do what (`canApprove`, `canDiscard`).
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
    SummaryEditor,
  ],
  templateUrl: './ai-summaries-page.html',
  styleUrl: './ai-summaries-page.scss',
})
export class AiSummariesPage {
  private readonly route = inject(ActivatedRoute);
  private readonly api = inject(AiSummaryApi);
  private readonly dialog = inject(MatDialog);
  private readonly snackBar = inject(MatSnackBar);
  private readonly auth = inject(AuthService);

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

  /** The summary whose sections are being edited before approving it, or null. */
  protected readonly editingId = signal<number | null>(null);
  /** The summary being approved or discarded, or null. */
  protected readonly reviewing = signal<number | null>(null);

  /** What the pending summary needs, from the point of view of the authenticated physiotherapist. */
  protected reviewNote(summary: AiSummary): string {
    const author = summary.generatedBy.fullName ?? 'quien lo generó';
    if (summary.canApprove) {
      return 'Sugerencia sin validar: revísela con la historia clínica, edítela si hace falta y valídela.';
    }
    if (summary.generatedBy.id === this.auth.user()?.id) {
      return 'No se puede validar mientras el paciente no pueda recibir atención. Puede descartarlo.';
    }
    if (summary.canDiscard) {
      return `Solo ${author} puede validarlo. Como responsable del tratamiento, usted puede descartarlo.`;
    }
    return `Sugerencia sin validar: solo ${author} puede validarla.`;
  }

  /** Approves the summary with these sections, after confirming that it joins the clinical record. */
  protected approve(summary: AiSummary, sections: SummarySections): void {
    if (this.reviewing() !== null) {
      return;
    }
    openConfirmDialog(this.dialog, {
      title: 'Validar el resumen',
      message:
        'El resumen se anexará a la historia clínica del paciente con su nombre y la fecha de hoy, y ' +
        'aparecerá en su exportación. Después no se puede editar ni descartar.',
      confirmLabel: 'Validar',
      icon: 'task_alt',
    })
      .pipe(
        filter(Boolean),
        switchMap(() => {
          this.reviewing.set(summary.id);
          return this.api.approve(summary.id, sections);
        }),
      )
      .subscribe({
        next: () => {
          this.reviewing.set(null);
          this.editingId.set(null);
          this.snackBar.open('Resumen validado y anexado a la historia clínica.', 'Cerrar', {
            duration: 4000,
          });
          this.resource.reload();
        },
        error: (error) => {
          this.reviewing.set(null);
          this.snackBar.open(
            problemDetailMessage(error, 'No se pudo validar el resumen. Intente nuevamente.'),
            'Cerrar',
            { duration: 6000 },
          );
          this.resource.reload();
        },
      });
  }

  protected discard(summary: AiSummary): void {
    if (this.reviewing() !== null) {
      return;
    }
    openDiscardSummaryDialog(this.dialog, summary).subscribe((discarded) => {
      if (discarded) {
        this.snackBar.open('Resumen descartado. Solo queda en la auditoría.', 'Cerrar', {
          duration: 4000,
        });
        this.resource.reload();
      }
    });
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
