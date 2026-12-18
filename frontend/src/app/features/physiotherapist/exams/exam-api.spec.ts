import { HttpEventType, provideHttpClient } from '@angular/common/http';
import { HttpTestingController, provideHttpClientTesting } from '@angular/common/http/testing';
import { TestBed } from '@angular/core/testing';
import { ExamApi, fileProblem, formatSize, UploadEvent } from './exam-api';
import { fakeExamFile, fakeFile } from './exam-testing';

describe('exam-api (MEJ-11)', () => {
  const max = 8 * 1024 * 1024;

  it('checks the files like the server before sending them', () => {
    expect(fileProblem(fakeFile('placa.JPG', 1000), max)).toBeNull();
    expect(fileProblem(fakeFile('informe.pdf', max), max)).toBeNull();
    expect(fileProblem(fakeFile('dicom.dcm', 1000), max)).toBe(
      'dicom.dcm: solo se admiten archivos PDF, JPG o PNG.',
    );
    expect(fileProblem(fakeFile('png', 1000), max)).toContain('solo se admiten');
    expect(fileProblem(fakeFile('vacio.png', 0), max)).toBe('vacio.png: el archivo está vacío.');
    expect(fileProblem(fakeFile('grande.png', max + 1), max)).toBe(
      'grande.png: supera el tamaño máximo de 8 MB.',
    );
  });

  it('writes the sizes in KB or MB with the decimal comma', () => {
    expect(formatSize(345_000)).toBe('337 KB');
    expect(formatSize(1_258_291)).toBe('1,2 MB');
    expect(formatSize(10)).toBe('1 KB');
  });

  it('uploads the file as multipart and reports its progress until the stored file', () => {
    TestBed.configureTestingModule({
      providers: [provideHttpClient(), provideHttpClientTesting()],
    });
    const api = TestBed.inject(ExamApi);
    const backend = TestBed.inject(HttpTestingController);
    const events: UploadEvent[] = [];

    api.upload(15, 71, fakeFile('placa.png', 2000, 'image/png')).subscribe((e) => events.push(e));
    const request = backend.expectOne('/api/patients/15/clinical-record/exams/71/files');
    expect(request.request.method).toBe('POST');
    expect((request.request.body as FormData).get('file')).toBeInstanceOf(File);
    request.event({ type: HttpEventType.UploadProgress, loaded: 500, total: 2000 });
    request.flush(fakeExamFile({ id: 9 }));

    expect(events).toEqual([
      { kind: 'progress', percent: 25 },
      { kind: 'done', file: fakeExamFile({ id: 9 }) },
    ]);
    backend.verify();
  });

  it('asks for a file to view it or to download it', () => {
    TestBed.configureTestingModule({
      providers: [provideHttpClient(), provideHttpClientTesting()],
    });
    const api = TestBed.inject(ExamApi);
    const backend = TestBed.inject(HttpTestingController);

    api.file(15, 71, 501, 'attachment').subscribe();
    const request = backend.expectOne(
      '/api/patients/15/clinical-record/exams/71/files/501?disposition=attachment',
    );
    expect(request.request.responseType).toBe('blob');
    request.flush(new Blob(['%PDF']));
    backend.verify();
  });
});
