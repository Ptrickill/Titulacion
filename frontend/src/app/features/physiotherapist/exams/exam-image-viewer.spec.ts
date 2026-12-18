import { provideHttpClient } from '@angular/common/http';
import { HttpTestingController, provideHttpClientTesting } from '@angular/common/http/testing';
import { TestBed } from '@angular/core/testing';
import { MAT_DIALOG_DATA } from '@angular/material/dialog';
import { ExamImageViewer, ExamImageViewerData, ORIENTATION_TRANSFORMS } from './exam-image-viewer';
import { fakeExamFile } from './exam-testing';

describe('ExamImageViewer (MEJ-11)', () => {
  let backend: HttpTestingController;
  const createObjectURL = vi.fn(() => 'blob:http://localhost/imagen');
  const revokeObjectURL = vi.fn();
  const original = { create: URL.createObjectURL, revoke: URL.revokeObjectURL };

  beforeEach(() => {
    URL.createObjectURL = createObjectURL;
    URL.revokeObjectURL = revokeObjectURL;
  });

  afterEach(() => {
    URL.createObjectURL = original.create;
    URL.revokeObjectURL = original.revoke;
    backend.verify();
    vi.clearAllMocks();
  });

  function open(orientation: number) {
    const data: ExamImageViewerData = {
      patientId: 15,
      examId: 71,
      title: 'Radiografía · 30/11/2026',
      file: fakeExamFile({ exifOrientation: orientation }),
    };
    TestBed.configureTestingModule({
      providers: [
        provideHttpClient(),
        provideHttpClientTesting(),
        { provide: MAT_DIALOG_DATA, useValue: data },
      ],
    });
    backend = TestBed.inject(HttpTestingController);
    const fixture = TestBed.createComponent(ExamImageViewer);
    fixture.detectChanges();
    return fixture;
  }

  it('shows the image from a temporary URL with its orientation and releases it on close', () => {
    const fixture = open(6);
    const blob = new Blob(['jpeg'], { type: 'image/jpeg' });
    backend
      .expectOne('/api/patients/15/clinical-record/exams/71/files/501?disposition=inline')
      .flush(blob);
    fixture.detectChanges();

    const image = (fixture.nativeElement as HTMLElement).querySelector('img')!;
    expect(createObjectURL).toHaveBeenCalledWith(blob);
    expect(image.getAttribute('src')).toBe('blob:http://localhost/imagen');
    expect(image.style.transform).toBe('rotate(90deg)');
    expect(image.alt).toBe('Imagen del examen: Radiografía · 30/11/2026');
    expect(fixture.nativeElement.querySelector('.frame.swapped')).not.toBeNull();

    fixture.destroy();
    expect(revokeObjectURL).toHaveBeenCalledWith('blob:http://localhost/imagen');
  });

  it('says so when the image cannot be loaded', async () => {
    const fixture = open(1);
    backend
      .expectOne('/api/patients/15/clinical-record/exams/71/files/501?disposition=inline')
      .flush(new Blob([JSON.stringify({ detail: 'El archivo no existe.' })]), {
        status: 404,
        statusText: 'Not Found',
      });
    await fixture.whenStable();
    await new Promise((resolve) => setTimeout(resolve));
    fixture.detectChanges();

    expect((fixture.nativeElement as HTMLElement).querySelector('.error')?.textContent).toContain(
      'El archivo no existe.',
    );
  });

  it('has a transform for each EXIF orientation', () => {
    expect(Object.keys(ORIENTATION_TRANSFORMS)).toEqual(['1', '2', '3', '4', '5', '6', '7', '8']);
    expect(ORIENTATION_TRANSFORMS[1]).toBe('none');
    expect(ORIENTATION_TRANSFORMS[8]).toBe('rotate(270deg)');
  });
});
