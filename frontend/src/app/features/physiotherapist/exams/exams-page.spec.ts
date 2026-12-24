import { HttpEventType, provideHttpClient } from '@angular/common/http';
import { HttpTestingController, provideHttpClientTesting } from '@angular/common/http/testing';
import { ComponentFixture, TestBed } from '@angular/core/testing';
import { MatDialog } from '@angular/material/dialog';
import { ActivatedRoute, convertToParamMap, provideRouter } from '@angular/router';
import { of } from 'rxjs';
import { logInForTest } from '../../../core/auth/auth-testing';
import { FileDownload } from '../../../core/http/file-download';
import { PATIENT_RECORD } from '../record/patient-record-context';
import { ExamDialog } from './exam-dialog';
import { ExamImageViewer } from './exam-image-viewer';
import { ExamList } from './exam-api';
import { ExamsPage } from './exams-page';
import { fakeExam, fakeExamFile, fakeExamList, fakeFile } from './exam-testing';

const LIST = '/api/patients/15/clinical-record/exams';

describe('ExamsPage (MEJ-11)', () => {
  let fixture: ComponentFixture<ExamsPage>;
  let backend: HttpTestingController;
  let element: HTMLElement;
  let dialog: { open: ReturnType<typeof vi.fn> };
  let download: { save: ReturnType<typeof vi.fn> };

  beforeEach(() => {
    dialog = { open: vi.fn() };
    download = { save: vi.fn() };
    TestBed.configureTestingModule({
      providers: [
        provideRouter([]),
        provideHttpClient(),
        provideHttpClientTesting(),
        {
          provide: ActivatedRoute,
          useValue: {
            snapshot: { paramMap: convertToParamMap({ patientId: '15', treatmentId: '30' }) },
          },
        },
        { provide: PATIENT_RECORD, useValue: true },
        { provide: MatDialog, useValue: dialog },
        { provide: FileDownload, useValue: download },
      ],
    });
    backend = TestBed.inject(HttpTestingController);
  });

  afterEach(() => backend.verify());

  async function open(list: ExamList = fakeExamList()): Promise<void> {
    logInForTest('PHYSIOTHERAPIST');
    fixture = TestBed.createComponent(ExamsPage);
    element = fixture.nativeElement as HTMLElement;
    fixture.detectChanges();
    TestBed.tick();
    backend.expectOne(LIST).flush(list);
    await settle();
  }

  async function settle(): Promise<void> {
    fixture.detectChanges();
    await fixture.whenStable();
    fixture.detectChanges();
  }

  const buttons = (label: string) =>
    Array.from(element.querySelectorAll<HTMLButtonElement>('button')).filter((b) =>
      (b.getAttribute('aria-label') ?? b.textContent ?? '').includes(label),
    );

  function drop(files: File[]): void {
    const zone = element.querySelector('.drop')!;
    const event = new Event('drop', { bubbles: true, cancelable: true }) as Event & {
      dataTransfer: { files: File[] };
    };
    Object.defineProperty(event, 'dataTransfer', { value: { files } });
    zone.dispatchEvent(event);
  }

  it('lists each exam with its treatment, region, findings and files', async () => {
    await open(
      fakeExamList({
        exams: [
          fakeExam(),
          fakeExam({
            id: 72,
            type: 'MEDICAL_REPORT',
            typeLabel: 'Informe médico',
            treatmentId: null,
            zoneCode: null,
            zoneLabel: null,
            findings: null,
            files: [],
          }),
        ],
      }),
    );

    expect(element.querySelector('.title')?.textContent).toContain('Exámenes complementarios (2)');
    const exams = element.querySelectorAll('.exam');
    expect(exams[0].querySelector('h3')?.textContent).toBe('Resonancia magnética');
    expect(exams[0].querySelector('.meta')?.textContent?.replace(/\s+/g, ' ').trim()).toBe(
      '28/11/2026 · Tratamiento 2 · Rodilla izquierda (frente)',
    );
    expect(exams[0].querySelector('.findings')?.textContent).toContain(
      'Rotura parcial del menisco medial',
    );
    expect(exams[0].querySelector('.file-name')?.textContent).toBe('placa-rodilla.jpg');
    expect(exams[0].querySelector('.file-size')?.textContent).toBe('337 KB');
    expect(exams[1].querySelector('.meta')?.textContent).toContain('Sin tratamiento');
    expect(exams[1].textContent).toContain('Sin archivos adjuntos.');
    expect(element.querySelectorAll('.drop')).toHaveLength(2);
  });

  it('is read only when the patient cannot receive care', async () => {
    await open(fakeExamList({ editBlocked: 'El paciente no tiene un consentimiento vigente.' }));

    expect(element.querySelector('.blocked')?.textContent).toContain(
      'Exámenes de solo lectura: El paciente no tiene un consentimiento vigente.',
    );
    expect(buttons('Registrar examen')).toHaveLength(0);
    expect(buttons('Editar')).toHaveLength(0);
    expect(element.querySelector('.drop')).toBeNull();
    // Reading and downloading stay
    expect(buttons('Descargar placa-rodilla.jpg')).toHaveLength(1);
  });

  it('invites to register the first exam', async () => {
    await open(fakeExamList({ exams: [] }));

    expect(element.textContent).toContain('Aún no hay exámenes');
  });

  it('registers an exam for the treatment of the record and shows it first', async () => {
    await open();
    const created = fakeExam({ id: 80, examDate: '2026-12-01', files: [] });
    dialog.open.mockReturnValue({ afterClosed: () => of(created) });

    buttons('Registrar examen')[0].click();
    await settle();

    expect(dialog.open).toHaveBeenCalledWith(
      ExamDialog,
      expect.objectContaining({
        data: expect.objectContaining({ patientId: 15, treatmentId: 30 }),
      }),
    );
    expect(element.querySelectorAll('.exam h3')).toHaveLength(2);
    expect(element.querySelector('.exam')?.getAttribute('aria-label')).toContain('01/12/2026');
  });

  it('uploads the dropped files with their progress and refuses the wrong ones in the browser', async () => {
    await open();

    drop([fakeFile('placa2.png', 4000, 'image/png'), fakeFile('estudio.dcm', 4000)]);
    await settle();
    expect(element.querySelector('.upload.failed')?.textContent).toContain(
      'estudio.dcm: solo se admiten archivos PDF, JPG o PNG.',
    );
    const request = backend.expectOne(`${LIST}/71/files`);
    request.event({ type: HttpEventType.UploadProgress, loaded: 1000, total: 4000 });
    await settle();
    expect(element.querySelector('.upload:not(.failed)')?.textContent).toContain(
      'placa2.png · 25 %',
    );

    request.flush(fakeExamFile({ id: 502, originalName: 'placa2.png', contentType: 'image/png' }));
    await settle();
    expect(Array.from(element.querySelectorAll('.file-name')).map((n) => n.textContent)).toEqual([
      'placa-rodilla.jpg',
      'placa2.png',
    ]);
    expect(element.querySelector('.upload:not(.failed)')).toBeNull();
  });

  it('shows the message of the server when it refuses a file', async () => {
    await open();

    drop([fakeFile('informe.pdf', 4000, 'application/pdf')]);
    backend
      .expectOne(`${LIST}/71/files`)
      .flush(
        {
          detail:
            'El PDF está protegido con contraseña o cifrado. Adjunte una copia sin protección.',
        },
        { status: 422, statusText: 'Unprocessable' },
      );
    await settle();

    expect(element.querySelector('.upload.failed')?.textContent).toContain(
      'informe.pdf: El PDF está protegido con contraseña o cifrado.',
    );
  });

  it('sends the files one at a time and goes on after one fails (TEC-20)', async () => {
    await open();

    drop([
      fakeFile('a.png', 10, 'image/png'),
      fakeFile('b.png', 10, 'image/png'),
      fakeFile('c.png', 10, 'image/png'),
    ]);
    await settle();

    // Only the first is sent; the others wait their turn
    const first = backend.expectOne(`${LIST}/71/files`);
    const rows = () =>
      Array.from(element.querySelectorAll('.upload')).map((r) =>
        r.textContent?.replace(/\s+/g, ' ').trim(),
      );
    expect(rows()).toEqual([
      expect.stringContaining('a.png · 0 %'),
      expect.stringContaining('b.png · En espera'),
      expect.stringContaining('c.png · En espera'),
    ]);

    first.flush(
      { detail: 'La imagen está dañada o no se puede leer.' },
      { status: 422, statusText: 'Unprocessable' },
    );
    await settle();
    const second = backend.expectOne(`${LIST}/71/files`);
    expect(rows()).toEqual([
      expect.stringContaining('a.png: La imagen está dañada o no se puede leer.'),
      expect.stringContaining('b.png · 0 %'),
      expect.stringContaining('c.png · En espera'),
    ]);

    second.flush(fakeExamFile({ id: 801, originalName: 'b.png', contentType: 'image/png' }));
    await settle();
    backend
      .expectOne(`${LIST}/71/files`)
      .flush(fakeExamFile({ id: 802, originalName: 'c.png', contentType: 'image/png' }));
    await settle();

    expect(Array.from(element.querySelectorAll('.file-name')).map((n) => n.textContent)).toEqual([
      'placa-rodilla.jpg',
      'b.png',
      'c.png',
    ]);
    expect(rows()).toEqual([expect.stringContaining('a.png: La imagen está dañada')]);
  });

  it('never sends more files than the exam admits', async () => {
    const files = Array.from({ length: 9 }, (_, i) => fakeExamFile({ id: 600 + i }));
    await open(fakeExamList({ exams: [fakeExam({ files })] }));

    drop([fakeFile('a.png', 10, 'image/png'), fakeFile('b.png', 10, 'image/png')]);
    await settle();

    expect(element.querySelector('.upload.failed')?.textContent).toContain(
      'b.png: el examen ya tiene el máximo de 10 archivos.',
    );
    backend.expectOne(`${LIST}/71/files`).flush(fakeExamFile({ id: 700 }));
    await settle();
    expect(element.querySelector('.drop')).toBeNull();
  });

  it('opens an image in the viewer and downloads any file with its generated name', async () => {
    await open(
      fakeExamList({
        exams: [
          fakeExam({
            files: [
              fakeExamFile(),
              fakeExamFile({
                id: 503,
                originalName: 'informe.pdf',
                contentType: 'application/pdf',
              }),
            ],
          }),
        ],
      }),
    );

    expect(buttons('Ver informe.pdf')).toHaveLength(0);
    buttons('Ver placa-rodilla.jpg')[0].click();
    expect(dialog.open).toHaveBeenCalledWith(
      ExamImageViewer,
      expect.objectContaining({
        data: expect.objectContaining({ examId: 71, title: 'Resonancia magnética · 28/11/2026' }),
      }),
    );

    buttons('Descargar informe.pdf')[0].click();
    const blob = new Blob(['%PDF']);
    backend.expectOne(`${LIST}/71/files/503?disposition=attachment`).flush(blob);
    expect(download.save).toHaveBeenCalledWith(blob, 'examen-71-2.pdf');
  });
});
