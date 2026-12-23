import { DatePipe } from '@angular/common';
import { Component, computed, inject, signal } from '@angular/core';
import { rxResource, takeUntilDestroyed } from '@angular/core/rxjs-interop';
import { MatButtonModule } from '@angular/material/button';
import { MatDialog } from '@angular/material/dialog';
import { MatIconModule } from '@angular/material/icon';
import { MatProgressBarModule } from '@angular/material/progress-bar';
import { MatSnackBar } from '@angular/material/snack-bar';
import { MatTooltipModule } from '@angular/material/tooltip';
import { ActivatedRoute, RouterLink } from '@angular/router';
import { EMPTY, Observable, Subject, catchError, concatMap, tap } from 'rxjs';
import { FileDownload } from '../../../core/http/file-download';
import { blobProblemDetailMessage, problemDetailMessage } from '../../../core/http/problem-detail';
import { EmptyState } from '../../../shared/ui/empty-state';
import { PageHeader } from '../../../shared/ui/page-header';
import { PATIENT_RECORD } from '../record/patient-record-context';
import {
  ACCEPTED_FILE_TYPES,
  Exam,
  ExamApi,
  ExamFile,
  ExamList,
  fileProblem,
  formatSize,
} from './exam-api';
import { openExamDialog } from './exam-dialog';
import { openExamImageViewer } from './exam-image-viewer';

/** A file waiting its turn, being sent, or one the browser or the server refused. */
export interface UploadItem {
  key: number;
  name: string;
  percent: number;
  error: string | null;
  /** Waiting for the files before it to finish (TEC-20). */
  queued: boolean;
}

/** A file to send to an exam, in the order it was chosen. */
interface UploadJob {
  examId: number;
  file: File;
  item: UploadItem;
}

let nextUploadKey = 1;

/**
 * "Exámenes" of the patient record (MEJ-11), at `/physio/patients/:patientId/treatments/:treatmentId/exams`: every
 * complementary exam of the patient, the most recent first, with its files. A file is attached by dropping it on its
 * exam or choosing it, checked first in the browser (PDF, JPG or PNG up to the limit of the server) and sent with its
 * progress, one file at a time (TEC-20: the server decodes one image at a time, and a failed file does not stop the
 * others); an image opens in a viewer and any file can be downloaded. The server stores everything encrypted and
 * audits every view and download. With no consent or a blocked patient the exams stay readable only.
 */
@Component({
  selector: 'app-exams-page',
  imports: [
    DatePipe,
    RouterLink,
    MatButtonModule,
    MatIconModule,
    MatProgressBarModule,
    MatTooltipModule,
    EmptyState,
    PageHeader,
  ],
  templateUrl: './exams-page.html',
  styleUrl: './exams-page.scss',
})
export class ExamsPage {
  private readonly route = inject(ActivatedRoute);
  private readonly api = inject(ExamApi);
  private readonly dialog = inject(MatDialog);
  private readonly snackBar = inject(MatSnackBar);
  private readonly fileDownload = inject(FileDownload);

  protected readonly patientId = Number(this.route.snapshot.paramMap.get('patientId'));
  protected readonly treatmentId = Number(this.route.snapshot.paramMap.get('treatmentId'));
  protected readonly inRecord = inject(PATIENT_RECORD, { optional: true }) !== null;
  protected readonly recordLink = `/physio/patients/${this.patientId}/treatments/${this.treatmentId}/summary`;
  protected readonly accept = ACCEPTED_FILE_TYPES;
  protected readonly formatSize = formatSize;

  protected readonly resource = rxResource({
    stream: () => this.api.list(this.patientId),
  });

  protected readonly list = computed<ExamList | null>(() =>
    this.resource.hasValue() ? this.resource.value() : null,
  );
  protected readonly editable = computed(() => this.list()?.editBlocked === null);

  /** The uploads of each exam, by its id. */
  protected readonly uploads = signal<Record<number, UploadItem[]>>({});
  /** The exam a file is being dragged over. */
  protected readonly dragOver = signal<number | null>(null);

  /** The files to send, one after another in the order they were chosen, for every exam of the page. */
  private readonly queue = new Subject<UploadJob>();

  constructor() {
    this.queue
      .pipe(
        concatMap((job) => this.send(job)),
        takeUntilDestroyed(),
      )
      .subscribe();
  }

  protected treatmentLabel(exam: Exam): string {
    const treatment = this.list()?.treatments.find((t) => t.id === exam.treatmentId);
    return treatment ? `Tratamiento ${treatment.number}` : 'Sin tratamiento';
  }

  protected isImage(file: ExamFile): boolean {
    return file.contentType !== 'application/pdf';
  }

  protected canAttach(exam: Exam): boolean {
    const list = this.list();
    return this.editable() && !!list && exam.files.length < list.maxFilesPerExam;
  }

  protected register(): void {
    const list = this.list();
    if (!list) {
      return;
    }
    openExamDialog(this.dialog, {
      patientId: this.patientId,
      treatments: list.treatments,
      treatmentId: list.treatments.some((t) => t.id === this.treatmentId) ? this.treatmentId : null,
    }).subscribe((exam) => {
      if (exam) {
        this.snackBar.open('Examen registrado. Adjunte sus archivos.', 'Cerrar', {
          duration: 4000,
        });
        this.resource.update((value) =>
          value ? { ...value, exams: sortExams([exam, ...value.exams]) } : value,
        );
      }
    });
  }

  protected edit(exam: Exam): void {
    const list = this.list();
    if (!list) {
      return;
    }
    openExamDialog(this.dialog, {
      patientId: this.patientId,
      treatments: list.treatments,
      treatmentId: exam.treatmentId,
      exam,
    }).subscribe((saved) => {
      if (saved) {
        this.snackBar.open('Examen actualizado.', 'Cerrar', { duration: 3000 });
        this.resource.update((value) =>
          value
            ? {
                ...value,
                exams: sortExams(value.exams.map((e) => (e.id === saved.id ? saved : e))),
              }
            : value,
        );
      }
    });
  }

  protected view(exam: Exam, file: ExamFile): void {
    openExamImageViewer(this.dialog, {
      patientId: this.patientId,
      examId: exam.id,
      title: `${exam.typeLabel} · ${formatDay(exam.examDate)}`,
      file,
    });
  }

  protected download(exam: Exam, file: ExamFile, index: number): void {
    this.api.file(this.patientId, exam.id, file.id, 'attachment').subscribe({
      next: (blob) =>
        this.fileDownload.save(blob, `examen-${exam.id}-${index + 1}.${extensionOf(file)}`),
      error: async (error) =>
        this.snackBar.open(
          await blobProblemDetailMessage(error, 'No se pudo descargar el archivo.'),
          'Cerrar',
          { duration: 5000 },
        ),
    });
  }

  protected onDragOver(event: DragEvent, exam: Exam): void {
    if (!this.canAttach(exam)) {
      return;
    }
    event.preventDefault();
    this.dragOver.set(exam.id);
  }

  protected onDragLeave(exam: Exam): void {
    if (this.dragOver() === exam.id) {
      this.dragOver.set(null);
    }
  }

  protected onDrop(event: DragEvent, exam: Exam): void {
    event.preventDefault();
    this.dragOver.set(null);
    if (this.canAttach(exam)) {
      this.attach(exam, Array.from(event.dataTransfer?.files ?? []));
    }
  }

  protected onChosen(input: HTMLInputElement, exam: Exam): void {
    this.attach(exam, Array.from(input.files ?? []));
    input.value = '';
  }

  /**
   * Checks each file like the server, then puts the valid ones in line (only as many as the exam still admits): they
   * are sent one at a time.
   */
  protected attach(exam: Exam, files: File[]): void {
    const list = this.list();
    if (!list || files.length === 0) {
      return;
    }
    let room = list.maxFilesPerExam - exam.files.length - this.pending(exam.id);
    for (const file of files) {
      const item: UploadItem = {
        key: nextUploadKey++,
        name: file.name,
        percent: 0,
        error: null,
        queued: true,
      };
      const problem = fileProblem(file, list.maxFileBytes);
      if (problem) {
        this.setUpload(exam.id, { ...item, error: problem });
        continue;
      }
      if (room <= 0) {
        this.setUpload(exam.id, {
          ...item,
          error: `${file.name}: el examen ya tiene el máximo de ${list.maxFilesPerExam} archivos.`,
        });
        continue;
      }
      room--;
      this.setUpload(exam.id, item);
      this.queue.next({ examId: exam.id, file, item });
    }
  }

  /** Sends one file; a failure stays on its row and the next file goes on. */
  private send({ examId, file, item }: UploadJob): Observable<unknown> {
    const sending = { ...item, queued: false };
    this.setUpload(examId, sending);
    return this.api.upload(this.patientId, examId, file).pipe(
      tap((event) => {
        if (event.kind === 'progress') {
          this.setUpload(examId, { ...sending, percent: event.percent });
        } else {
          this.removeUpload(examId, item.key);
          this.resource.update((value) =>
            value
              ? {
                  ...value,
                  exams: value.exams.map((e) =>
                    e.id === examId ? { ...e, files: [...e.files, event.file] } : e,
                  ),
                }
              : value,
          );
        }
      }),
      catchError((error) => {
        this.setUpload(examId, {
          ...sending,
          error: `${file.name}: ${problemDetailMessage(error, 'no se pudo subir. Intente nuevamente.')}`,
        });
        return EMPTY;
      }),
    );
  }

  protected dismiss(examId: number, key: number): void {
    this.removeUpload(examId, key);
  }

  private pending(examId: number): number {
    return (this.uploads()[examId] ?? []).filter((item) => item.error === null).length;
  }

  private setUpload(examId: number, item: UploadItem): void {
    this.uploads.update((all) => {
      const items = all[examId] ?? [];
      const exists = items.some((i) => i.key === item.key);
      return {
        ...all,
        [examId]: exists ? items.map((i) => (i.key === item.key ? item : i)) : [...items, item],
      };
    });
  }

  private removeUpload(examId: number, key: number): void {
    this.uploads.update((all) => ({
      ...all,
      [examId]: (all[examId] ?? []).filter((i) => i.key !== key),
    }));
  }
}

/** The most recent exam first, as the server lists them. */
function sortExams(exams: Exam[]): Exam[] {
  return [...exams].sort((a, b) =>
    a.examDate === b.examDate ? b.id - a.id : b.examDate.localeCompare(a.examDate),
  );
}

function formatDay(date: string): string {
  const [year, month, day] = date.split('-');
  return `${day}/${month}/${year}`;
}

function extensionOf(file: ExamFile): string {
  return file.contentType === 'application/pdf'
    ? 'pdf'
    : file.contentType === 'image/png'
      ? 'png'
      : 'jpg';
}
