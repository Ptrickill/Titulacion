import { DatePipe } from '@angular/common';
import { Component, inject, signal } from '@angular/core';
import { FormControl, FormGroup, ReactiveFormsModule, Validators } from '@angular/forms';
import { MatButtonModule } from '@angular/material/button';
import {
  MAT_DIALOG_DATA,
  MatDialog,
  MatDialogModule,
  MatDialogRef,
} from '@angular/material/dialog';
import { MatIconModule } from '@angular/material/icon';
import { MatProgressSpinnerModule } from '@angular/material/progress-spinner';
import { MatRadioModule } from '@angular/material/radio';
import { Observable } from 'rxjs';
import { problemDetailMessage } from '../../../core/http/problem-detail';
import { AiSummary, AiSummaryApi, DISCARD_REASONS, DiscardReason } from './ai-summary-api';

export interface DiscardSummaryDialogData {
  summary: AiSummary;
}

/**
 * "Descartar el resumen" (HU-17, D109): a coded reason and the reminder that a discarded summary is only kept in the
 * audit. Its author or the current responsible of the treatment may discard it. Discards it itself and closes with
 * true.
 */
@Component({
  selector: 'app-discard-summary-dialog',
  imports: [
    DatePipe,
    ReactiveFormsModule,
    MatDialogModule,
    MatButtonModule,
    MatIconModule,
    MatProgressSpinnerModule,
    MatRadioModule,
  ],
  templateUrl: './discard-summary-dialog.html',
  styleUrl: './discard-summary-dialog.scss',
})
export class DiscardSummaryDialog {
  private readonly api = inject(AiSummaryApi);
  private readonly dialogRef = inject<MatDialogRef<DiscardSummaryDialog, boolean>>(MatDialogRef);

  protected readonly data = inject<DiscardSummaryDialogData>(MAT_DIALOG_DATA);
  protected readonly reasons = DISCARD_REASONS;
  // Newer sessions make the summary outdated: the likely reason is already chosen
  protected readonly reason = new FormControl<DiscardReason | null>(
    this.data.summary.newerSessions ? 'OUTDATED' : null,
    Validators.required,
  );
  protected readonly form = new FormGroup({ reason: this.reason });
  protected readonly submitting = signal(false);
  protected readonly errorMessage = signal<string | null>(null);

  protected submit(): void {
    if (this.reason.invalid || this.submitting()) {
      this.reason.markAsTouched();
      return;
    }
    this.submitting.set(true);
    this.errorMessage.set(null);
    this.api.discard(this.data.summary.id, this.reason.value!).subscribe({
      next: () => this.dialogRef.close(true),
      error: (error: unknown) => {
        this.submitting.set(false);
        this.errorMessage.set(
          problemDetailMessage(error, 'No se pudo descartar el resumen. Intente nuevamente.'),
        );
      },
    });
  }
}

/** Opens the dialog; emits true when the summary was discarded, or undefined if it was cancelled. */
export function openDiscardSummaryDialog(
  dialog: MatDialog,
  summary: AiSummary,
): Observable<boolean | undefined> {
  return dialog
    .open<DiscardSummaryDialog, DiscardSummaryDialogData, boolean>(DiscardSummaryDialog, {
      data: { summary },
      width: '520px',
      maxWidth: 'calc(100vw - 32px)',
      autoFocus: 'first-heading',
      disableClose: true,
    })
    .afterClosed();
}
