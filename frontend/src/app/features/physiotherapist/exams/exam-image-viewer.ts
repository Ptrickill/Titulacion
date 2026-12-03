import { Component, DestroyRef, inject, OnInit, signal } from '@angular/core';
import { MatButtonModule } from '@angular/material/button';
import { MAT_DIALOG_DATA, MatDialog, MatDialogModule } from '@angular/material/dialog';
import { MatIconModule } from '@angular/material/icon';
import { MatProgressBarModule } from '@angular/material/progress-bar';
import { blobProblemDetailMessage } from '../../../core/http/problem-detail';
import { ExamApi, ExamFile } from './exam-api';

export interface ExamImageViewerData {
  patientId: number;
  examId: number;
  /** "Radiografía · 30/11/2026", the heading of the dialog. */
  title: string;
  file: ExamFile;
}

/**
 * The CSS transform that shows an image as its EXIF orientation says (MEJ-11): the server removed the EXIF data of a
 * JPEG it did not reduce, so the browser cannot read the orientation from the file any more.
 */
export const ORIENTATION_TRANSFORMS: Record<number, string> = {
  1: 'none',
  2: 'scaleX(-1)',
  3: 'rotate(180deg)',
  4: 'scaleY(-1)',
  5: 'scaleX(-1) rotate(90deg)',
  6: 'rotate(90deg)',
  7: 'scaleX(-1) rotate(270deg)',
  8: 'rotate(270deg)',
};

/**
 * Shows an image of an exam (MEJ-11): it is requested with the session (the server audits the view), kept as a
 * temporary `blob:` URL while the dialog is open and released when it closes. Nothing is cached by the browser
 * (`Cache-Control: no-store`).
 */
@Component({
  selector: 'app-exam-image-viewer',
  imports: [MatButtonModule, MatDialogModule, MatIconModule, MatProgressBarModule],
  template: `
    <h2 mat-dialog-title>{{ data.title }}</h2>
    <mat-dialog-content class="content">
      @if (url(); as src) {
        <div class="frame" [class.swapped]="swapped">
          <img
            [src]="src"
            [alt]="'Imagen del examen: ' + data.title"
            [style.transform]="transform"
          />
        </div>
      } @else if (error(); as message) {
        <p class="error" role="alert">
          <mat-icon aria-hidden="true">error</mat-icon>
          <span>{{ message }}</span>
        </p>
      } @else {
        <mat-progress-bar mode="indeterminate" aria-label="Cargando la imagen" />
      }
    </mat-dialog-content>
    <mat-dialog-actions align="end">
      <button mat-flat-button type="button" mat-dialog-close>Cerrar</button>
    </mat-dialog-actions>
  `,
  styles: `
    .content {
      min-width: min(480px, calc(100vw - 80px));
    }

    .frame {
      display: flex;
      justify-content: center;
      align-items: center;
      padding: var(--re-space-2);
      background: var(--re-navy);
      border-radius: var(--re-radius-sm);

      img {
        display: block;
        max-width: 100%;
        max-height: 70vh;
      }

      /* Rotated a quarter turn: the image is laid out before turning, so its sides swap */
      &.swapped {
        min-height: min(70vh, 640px);

        img {
          max-width: min(70vh, 640px);
          max-height: min(calc(100vw - 120px), 70vh);
        }
      }
    }

    .error {
      display: flex;
      gap: var(--re-space-2);
      align-items: center;
      color: var(--re-danger);
    }
  `,
})
export class ExamImageViewer implements OnInit {
  protected readonly data = inject<ExamImageViewerData>(MAT_DIALOG_DATA);
  private readonly api = inject(ExamApi);
  private readonly destroyRef = inject(DestroyRef);

  protected readonly url = signal<string | null>(null);
  protected readonly error = signal<string | null>(null);
  protected readonly transform =
    ORIENTATION_TRANSFORMS[this.data.file.exifOrientation] ?? ORIENTATION_TRANSFORMS[1];
  protected readonly swapped = this.data.file.exifOrientation >= 5;

  ngOnInit(): void {
    const subscription = this.api
      .file(this.data.patientId, this.data.examId, this.data.file.id, 'inline')
      .subscribe({
        next: (blob) => this.url.set(URL.createObjectURL(blob)),
        error: async (error) =>
          this.error.set(await blobProblemDetailMessage(error, 'No se pudo cargar la imagen.')),
      });
    this.destroyRef.onDestroy(() => {
      subscription.unsubscribe();
      const url = this.url();
      if (url) {
        URL.revokeObjectURL(url);
      }
    });
  }
}

export function openExamImageViewer(dialog: MatDialog, data: ExamImageViewerData): void {
  dialog.open(ExamImageViewer, {
    data,
    width: '880px',
    maxWidth: 'calc(100vw - 32px)',
  });
}
