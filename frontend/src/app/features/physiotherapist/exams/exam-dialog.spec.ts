import { provideHttpClient } from '@angular/common/http';
import { HttpTestingController, provideHttpClientTesting } from '@angular/common/http/testing';
import { ComponentFixture, TestBed } from '@angular/core/testing';
import { MAT_DIALOG_DATA, MatDialogRef } from '@angular/material/dialog';
import { TestbedHarnessEnvironment } from '@angular/cdk/testing/testbed';
import { MatSelectHarness } from '@angular/material/select/testing';
import { provideEcDates } from '../../../shared/forms/ec-date-adapter';
import { todayIso } from '../assessment/assessment-rules';
import { ExamDialog, ExamDialogData } from './exam-dialog';
import { fakeExam, fakeExamList } from './exam-testing';

describe('ExamDialog (MEJ-11)', () => {
  let fixture: ComponentFixture<ExamDialog>;
  let backend: HttpTestingController;
  let element: HTMLElement;
  let close: ReturnType<typeof vi.fn>;

  async function open(data: Partial<ExamDialogData> = {}): Promise<void> {
    close = vi.fn();
    TestBed.configureTestingModule({
      providers: [
        provideHttpClient(),
        provideHttpClientTesting(),
        provideEcDates(),
        {
          provide: MAT_DIALOG_DATA,
          useValue: {
            patientId: 15,
            treatments: fakeExamList().treatments,
            treatmentId: 30,
            ...data,
          },
        },
        { provide: MatDialogRef, useValue: { close } },
      ],
    });
    backend = TestBed.inject(HttpTestingController);
    fixture = TestBed.createComponent(ExamDialog);
    element = fixture.nativeElement as HTMLElement;
    fixture.detectChanges();
    await fixture.whenStable();
  }

  afterEach(() => backend.verify());

  const submit = () => element.querySelector<HTMLButtonElement>('button[type="submit"]')!;

  it('registers an exam of today for the treatment of the record', async () => {
    await open();
    const loader = TestbedHarnessEnvironment.loader(fixture);
    const [type] = await loader.getAllHarnesses(MatSelectHarness);
    await type.open();
    await type.clickOptions({ text: 'Radiografía' });
    const findings = element.querySelector<HTMLTextAreaElement>('textarea')!;
    findings.value = '  Sin fracturas  ';
    findings.dispatchEvent(new Event('input'));

    submit().click();
    const request = backend.expectOne('/api/patients/15/clinical-record/exams');
    expect(request.request.method).toBe('POST');
    expect(request.request.body).toEqual({
      type: 'XRAY',
      examDate: todayIso(),
      treatmentId: 30,
      zoneCode: null,
      findings: 'Sin fracturas',
    });
    const exam = fakeExam({ type: 'XRAY' });
    request.flush(exam);
    expect(close).toHaveBeenCalledWith(exam);
  });

  it('asks for the type before saving', async () => {
    await open();

    submit().click();
    fixture.detectChanges();

    expect(element.textContent).toContain('Elija el tipo de examen.');
    backend.expectNone('/api/patients/15/clinical-record/exams');
  });

  it('edits an exam with PUT and shows the message of the API when it fails', async () => {
    await open({ exam: fakeExam() });

    expect(element.querySelector('h2')?.textContent).toBe('Editar examen');
    submit().click();
    const request = backend.expectOne('/api/patients/15/clinical-record/exams/71');
    expect(request.request.method).toBe('PUT');
    expect(request.request.body).toEqual({
      type: 'MRI',
      examDate: '2026-11-28',
      treatmentId: 30,
      zoneCode: 'KNEE_FRONT_LEFT',
      findings: 'Rotura parcial del menisco medial',
    });
    request.flush(
      { detail: 'El tratamiento no pertenece al historial del paciente.' },
      { status: 422, statusText: 'Unprocessable' },
    );
    fixture.detectChanges();

    expect(element.querySelector('.error')?.textContent).toContain(
      'El tratamiento no pertenece al historial del paciente.',
    );
    expect(close).not.toHaveBeenCalled();
  });
});
