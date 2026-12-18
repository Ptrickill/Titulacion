import { Exam, ExamFile, ExamList } from './exam-api';

export function fakeExamFile(overrides: Partial<ExamFile> = {}): ExamFile {
  return {
    id: 501,
    originalName: 'placa-rodilla.jpg',
    contentType: 'image/jpeg',
    sizeBytes: 345_000,
    exifOrientation: 1,
    createdAt: '2026-11-30T15:00:00Z',
    ...overrides,
  };
}

export function fakeExam(overrides: Partial<Exam> = {}): Exam {
  return {
    id: 71,
    treatmentId: 30,
    type: 'MRI',
    typeLabel: 'Resonancia magnética',
    examDate: '2026-11-28',
    zoneCode: 'KNEE_FRONT_LEFT',
    zoneLabel: 'Rodilla izquierda (frente)',
    findings: 'Rotura parcial del menisco medial',
    createdAt: '2026-11-30T15:00:00Z',
    updatedAt: null,
    files: [fakeExamFile()],
    ...overrides,
  };
}

export function fakeExamList(overrides: Partial<ExamList> = {}): ExamList {
  return {
    editBlocked: null,
    treatments: [
      { id: 30, number: 2, startDate: '2026-11-02', status: 'ACTIVE', diagnosisCode: 'M23.2' },
      { id: 12, number: 1, startDate: '2025-03-10', status: 'COMPLETED', diagnosisCode: 'M54.5' },
    ],
    exams: [fakeExam()],
    maxFileBytes: 8 * 1024 * 1024,
    maxFilesPerExam: 10,
    ...overrides,
  };
}

/** A File of the given size, without reading memory for its content. */
export function fakeFile(name: string, size: number, type = ''): File {
  const file = new File(['x'], name, { type });
  Object.defineProperty(file, 'size', { value: size });
  return file;
}
