import { DatePipe } from '@angular/common';
import { HttpErrorResponse } from '@angular/common/http';
import { Component, computed, DestroyRef, effect, inject, signal, untracked } from '@angular/core';
import { rxResource, takeUntilDestroyed } from '@angular/core/rxjs-interop';
import { MatButtonModule } from '@angular/material/button';
import { MatDialog } from '@angular/material/dialog';
import { MatIconModule } from '@angular/material/icon';
import { MatProgressBarModule } from '@angular/material/progress-bar';
import { MatSnackBar } from '@angular/material/snack-bar';
import { ActivatedRoute, RouterLink } from '@angular/router';
import { catchError, exhaustMap, filter, of, switchMap, takeUntil, takeWhile, timer } from 'rxjs';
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
  SECTION_ICONS,
  SummarySection,
} from './ai-summary-api';
import { openDiscardSummaryDialog } from './discard-summary-dialog';
import { SummaryEditor } from './summary-editor';
import { openSummaryInputDialog } from './summary-input-dialog';
import { SystemFactsPanel } from './system-facts-panel';

/** Every how long, and for how long at most, the page looks for a summary whose answer was lost (MEJ-24). */
const POLL_EVERY_MS = 10_000;
const POLL_FOR_MS = 5 * 60_000;

/** The connection was cut (0) or a proxy gave up: the server may still be writing the summary. */
const LOST_ANSWER_STATUSES: readonly number[] = [0, 502, 504, 524];

/**
 * "Resúmenes IA" of the patient record (HU-16), at `/physio/patients/:patientId/treatments/:treatmentId/ai-summaries`:
 * the AI summaries of the treatment, the most recent first, each one in sections of plain text (never rendered as
 * Markdown nor HTML) under what the system calculated (MEJ-24). "Ver datos que se enviarán" shows exactly what the
 * server would send; "Generar resumen" asks for a new one, which waits for review. The server decides when a summary
 * cannot be generated and says why. HU-17: its author approves a pending summary, as it came or edited ("Editar"), and its author or the current responsible may
 * discard it with a reason; the server says who may do what (`canApprove`, `canDiscard`).
 * MEJ-24: writing a summary takes up to two and a half minutes; if the answer is lost on the way, or the page opens
 * while one is being written, it stays in "Sintetizando…" and reads the list again until the summary appears.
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
    SystemFactsPanel,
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
  private readonly destroyRef = inject(DestroyRef);

  protected readonly patientId = Number(this.route.snapshot.paramMap.get('patientId'));
  protected readonly treatmentId = Number(this.route.snapshot.paramMap.get('treatmentId'));
  protected readonly inRecord = inject(PATIENT_RECORD, { optional: true }) !== null;
  protected readonly recordLink = `/physio/patients/${this.patientId}/treatments/${this.treatmentId}/summary`;
  protected readonly icons = SECTION_ICONS;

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

  /** The page is reading the list again until the summary appears. */
  private waiting = false;

  constructor() {
    // Someone's summary is already being written: this tab, a tab closed before, or another physiotherapist
    effect(() => {
      if (this.list()?.generating) {
        untracked(() => this.waitForSummary());
      }
    });
  }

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
  protected approve(summary: AiSummary, sections: SummarySection[]): void {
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
        if (error instanceof HttpErrorResponse && LOST_ANSWER_STATUSES.includes(error.status)) {
          this.waitForSummary();
          return;
        }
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

  /** Reads the list every 10 seconds, for up to 5 minutes, until the summary being written appears or fails. */
  private waitForSummary(): void {
    if (this.waiting) {
      return;
    }
    this.waiting = true;
    this.generating.set(true);
    const known = new Set(this.list()?.summaries.map((summary) => summary.id));
    let message =
      'El resumen está tardando más de lo previsto. Vuelva a abrir esta pestaña en unos minutos.';
    timer(POLL_EVERY_MS, POLL_EVERY_MS)
      .pipe(
        // A read that fails (the connection is still down) is tried again in the next turn
        exhaustMap(() => this.api.list(this.treatmentId).pipe(catchError(() => of(null)))),
        filter((list) => list !== null),
        takeWhile((list) => list.generating, true),
        takeUntil(timer(POLL_FOR_MS + POLL_EVERY_MS / 2)),
        takeUntilDestroyed(this.destroyRef),
      )
      .subscribe({
        next: (list) => {
          if (!list.generating) {
            message = list.summaries.some((summary) => !known.has(summary.id))
              ? 'Resumen generado. Revíselo antes de usarlo.'
              : 'No se pudo generar el resumen. Intente nuevamente.';
          }
          this.resource.set(list);
        },
        complete: () => {
          this.waiting = false;
          this.generating.set(false);
          this.snackBar.open(message, 'Cerrar', { duration: 6000 });
        },
      });
  }
}
