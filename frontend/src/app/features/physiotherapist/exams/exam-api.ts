import { HttpClient, HttpEvent, HttpEventType, HttpParams } from '@angular/common/http';
import { inject, Injectable } from '@angular/core';
import { filter, map, Observable } from 'rxjs';

/** The types of exam (MEJ-11), in the order of the backend. */
export const EXAM_TYPES = [
  'XRAY',
  'MRI',
  'CT',
  'ULTRASOUND',
  'EMG',
  'LABORATORY',
  'MEDICAL_REPORT',
  'OTHER',
] as const;
export type ExamType = (typeof EXAM_TYPES)[number];

export const EXAM_TYPE_LABELS: Record<ExamType, string> = {
  XRAY: 'Radiografía',
  MRI: 'Resonancia magnética',
  CT: 'Tomografía',
  ULTRASOUND: 'Ecografía',
  EMG: 'Electromiografía',
  LABORATORY: 'Laboratorio',
  MEDICAL_REPORT: 'Informe médico',
  OTHER: 'Otro',
};

export type ExamContentType = 'application/pdf' | 'image/jpeg' | 'image/png';

/** A file of an exam, without its content. */
export interface ExamFile {
  id: number;
  originalName: string;
  contentType: ExamContentType;
  sizeBytes: number;
  /** EXIF orientation (1 to 8) of a JPEG kept as it was: the viewer applies it. */
  exifOrientation: number;
  createdAt: string;
}

export interface Exam {
  id: number;
  treatmentId: number | null;
  type: ExamType;
  typeLabel: string;
  examDate: string;
  zoneCode: string | null;
  zoneLabel: string | null;
  findings: string | null;
  createdAt: string;
  updatedAt: string | null;
  files: ExamFile[];
}

/** A treatment of the record the exam can be linked to. */
export interface ExamTreatmentOption {
  id: number;
  /** 1 for the oldest treatment of the record. */
  number: number;
  startDate: string;
  status: string;
  diagnosisCode: string | null;
}

/** GET /api/patients/{id}/clinical-record/exams. */
export interface ExamList {
  /** Why exams cannot be added or edited (no consent, blocked patient), or null. */
  editBlocked: string | null;
  treatments: ExamTreatmentOption[];
  exams: Exam[];
  maxFileBytes: number;
  maxFilesPerExam: number;
}

export interface ExamRequest {
  type: ExamType;
  examDate: string;
  treatmentId: number | null;
  zoneCode: string | null;
  findings: string | null;
}

/** The progress of an upload (0 to 100) until the server answers with the stored file. */
export type UploadEvent = { kind: 'progress'; percent: number } | { kind: 'done'; file: ExamFile };

export const ACCEPTED_FILE_TYPES = '.pdf,.jpg,.jpeg,.png,application/pdf,image/jpeg,image/png';

/** The problem of a file before it is sent, with the same rules as the server, or null. */
export function fileProblem(file: File, maxBytes: number): string | null {
  const extension = file.name.toLowerCase().split('.').pop() ?? '';
  if (!['pdf', 'jpg', 'jpeg', 'png'].includes(extension) || file.name.indexOf('.') < 0) {
    return `${file.name}: solo se admiten archivos PDF, JPG o PNG.`;
  }
  if (file.size === 0) {
    return `${file.name}: el archivo está vacío.`;
  }
  if (file.size > maxBytes) {
    return `${file.name}: supera el tamaño máximo de ${Math.round(maxBytes / (1024 * 1024))} MB.`;
  }
  return null;
}

/** "1,2 MB", "350 KB". */
export function formatSize(bytes: number): string {
  if (bytes >= 1024 * 1024) {
    return `${(bytes / (1024 * 1024)).toLocaleString('es-EC', { maximumFractionDigits: 1 })} MB`;
  }
  return `${Math.max(1, Math.round(bytes / 1024))} KB`;
}

/** The complementary exams of the record and their files (MEJ-11); the server audits every read. */
@Injectable({ providedIn: 'root' })
export class ExamApi {
  private readonly http = inject(HttpClient);

  list(patientId: number): Observable<ExamList> {
    return this.http.get<ExamList>(this.base(patientId));
  }

  create(patientId: number, request: ExamRequest): Observable<Exam> {
    return this.http.post<Exam>(this.base(patientId), request);
  }

  update(patientId: number, examId: number, request: ExamRequest): Observable<Exam> {
    return this.http.put<Exam>(`${this.base(patientId)}/${examId}`, request);
  }

  upload(patientId: number, examId: number, file: File): Observable<UploadEvent> {
    const body = new FormData();
    body.append('file', file, file.name);
    return this.http
      .post<ExamFile>(`${this.base(patientId)}/${examId}/files`, body, {
        reportProgress: true,
        observe: 'events',
      })
      .pipe(
        filter(
          (event: HttpEvent<ExamFile>) =>
            event.type === HttpEventType.UploadProgress || event.type === HttpEventType.Response,
        ),
        map((event): UploadEvent => {
          if (event.type === HttpEventType.Response) {
            return { kind: 'done', file: event.body! };
          }
          const total = event.type === HttpEventType.UploadProgress ? (event.total ?? 0) : 0;
          const loaded = event.type === HttpEventType.UploadProgress ? event.loaded : 0;
          return { kind: 'progress', percent: total > 0 ? Math.round((loaded / total) * 100) : 0 };
        }),
      );
  }

  /** The file decrypted by the server: "inline" to view it (READ), "attachment" to download it (EXPORT). */
  file(
    patientId: number,
    examId: number,
    fileId: number,
    disposition: 'inline' | 'attachment',
  ): Observable<Blob> {
    return this.http.get(`${this.base(patientId)}/${examId}/files/${fileId}`, {
      params: new HttpParams().set('disposition', disposition),
      responseType: 'blob',
    });
  }

  private base(patientId: number): string {
    return `/api/patients/${patientId}/clinical-record/exams`;
  }
}
