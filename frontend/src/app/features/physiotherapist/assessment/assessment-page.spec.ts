import { provideHttpClient } from '@angular/common/http';
import { HttpTestingController, provideHttpClientTesting } from '@angular/common/http/testing';
import { TestBed } from '@angular/core/testing';
import { MatChipOption } from '@angular/material/chips';
import { MatDialog } from '@angular/material/dialog';
import { By } from '@angular/platform-browser';
import { provideRouter } from '@angular/router';
import { RouterTestingHarness } from '@angular/router/testing';
import { of } from 'rxjs';
import { provideEcDates } from '../../../shared/forms/ec-date-adapter';
import { PATIENT_RECORD } from '../record/patient-record-context';
import { AnamnesisTab } from './anamnesis-tab';
import { Assessment } from './assessment-api';
import { AssessmentPage } from './assessment-page';
import { fakeAssessment, fakeAssessmentInProgress, fakeCatalog } from './assessment-testing';
import { BackgroundTab } from './background-tab';
import { ExaminationTab } from './examination-tab';
import { PlanTab } from './plan-tab';
import { ScalesTab } from './scales-tab';

describe('AssessmentPage (MEJ-08)', () => {
  let harness: RouterTestingHarness;
  let backend: HttpTestingController;
  let element: HTMLElement;
  const record = { treatmentChanged: vi.fn() };
  /** Whether the page opens inside the patient record. */
  let inRecord: boolean;

  const clean = (node: Element | null | undefined) =>
    node?.textContent?.replace(/\s+/g, ' ').trim();
  const button = (text: string) =>
    Array.from(element.querySelectorAll<HTMLButtonElement>('button')).find((b) =>
      b.textContent?.includes(text),
    );
  const tab = (label: string) =>
    Array.from(element.querySelectorAll<HTMLElement>('[role="tab"]')).find((t) =>
      t.textContent?.includes(label),
    )!;

  async function settle(): Promise<void> {
    harness.detectChanges();
    await harness.fixture.whenStable();
  }

  async function open(assessment: Assessment = fakeAssessment()): Promise<void> {
    harness = await RouterTestingHarness.create();
    await harness.navigateByUrl('/physio/patients/15/treatments/30/assessment', AssessmentPage);
    element = harness.routeNativeElement as HTMLElement;
    TestBed.tick();
    backend.expectOne('/api/treatments/30/assessment').flush(assessment);
    backend.expectOne('/api/clinical-catalogs').flush(fakeCatalog());
    await settle();
  }

  async function openTab(label: string): Promise<void> {
    tab(label).click();
    await settle();
  }

  function tabInstance<T>(type: new (...args: never[]) => T): T {
    return harness.fixture.debugElement.query(By.directive(type)).componentInstance as T;
  }

  beforeEach(() => {
    record.treatmentChanged.mockReset();
    inRecord = false;
    TestBed.configureTestingModule({
      providers: [
        provideRouter([
          {
            path: 'physio/patients/:patientId/treatments/:treatmentId/assessment',
            component: AssessmentPage,
          },
        ]),
        provideHttpClient(),
        provideHttpClientTesting(),
        provideEcDates(),
        { provide: PATIENT_RECORD, useFactory: () => (inRecord ? record : null) },
      ],
    });
    backend = TestBed.inject(HttpTestingController);
  });

  afterEach(() => {
    // MEJ-13: the ICD-10 picker of "Diagnóstico y plan" searches the catalog
    backend.match((r) => r.url === '/api/icd10-diagnoses').forEach((r) => r.flush([]));
    backend.verify();
  });

  it('tells when the reassessment is due and opens it (MEJ-10)', async () => {
    await open(
      fakeAssessment({
        reassessment: {
          every: 6,
          completedSessions: 6,
          sinceLastAssessment: 6,
          lastAssessedOn: null,
          due: true,
        },
      }),
    );

    const notice = element.querySelector('.reassessment')!;
    expect(notice.classList).toContain('due');
    expect(notice.textContent?.replace(/\s+/g, ' ')).toContain(
      'Reevaluación pendiente: 6 de 6 sesiones realizadas desde la última valoración.',
    );
    expect(notice.querySelector('a')?.getAttribute('href')).toBe(
      '/physio/patients/15/treatments/30/reassessment',
    );
    // Outside the patient record, the page keeps its own header
    expect(element.querySelector('app-page-header')).not.toBeNull();
  });

  it('shows the fixed header with the patient, the treatment and the current EVA', async () => {
    await open();

    const header = clean(element.querySelector('app-assessment-header'));
    expect(header).toContain('Juan Carlos Pérez Gómez');
    expect(header).toContain('41 años · Cédula 1710034065');
    expect(header).toContain('M54.5 Lumbago no especificado');
    expect(header).toContain('Activo · desde el 02/11/2026');
    expect(header).toContain('EVA actual');
    expect(header).toContain('5/10');
    expect(element.querySelector('.alerts')).toBeNull();
    expect(Array.from(element.querySelectorAll('[role="tab"]')).map(clean)).toEqual([
      'Anamnesis',
      'Mapa del dolor',
      'Banderas',
      'Antecedentes',
      'Exploración',
      'Escalas funcionales',
      'Diagnóstico y plan',
    ]);
  });

  it('keeps the free text of the previous record as read-only notes', async () => {
    await open(
      fakeAssessment({
        legacyNotes: [
          { label: 'Hábitos', value: 'No fuma' },
          { label: 'Enfermedad actual', value: 'Tres semanas de evolución' },
        ],
      }),
    );

    const legacy = element.querySelector('.legacy')!;
    expect(clean(legacy)).toContain('Notas del registro anterior');
    expect(clean(legacy)).toContain('2 textos');
    expect(legacy.querySelector('input, textarea')).toBeNull();
  });

  it('is read-only and says why when the treatment cannot be edited', async () => {
    await open(
      fakeAssessment({ editBlocked: 'Solo se edita la valoración de un tratamiento activo.' }),
    );

    expect(clean(element.querySelector('.blocked'))).toContain(
      'Valoración de solo lectura: Solo se edita la valoración de un tratamiento activo.',
    );
    expect(button('Guardar anamnesis')).toBeUndefined();
    expect(
      element.querySelector<HTMLInputElement>('[formcontrolname="chiefComplaint"]')?.disabled,
    ).toBe(true);
  });

  it('saves the anamnesis with its chips and updates the header', async () => {
    await open();
    const input = element.querySelector<HTMLInputElement>('[formcontrolname="chiefComplaint"]')!;
    input.value = 'Dolor lumbar irradiado';
    input.dispatchEvent(new Event('input'));
    Array.from(element.querySelectorAll<HTMLElement>('mat-chip-option'))
      .find((chip) => chip.textContent?.includes('Estar sentado'))!
      .querySelector<HTMLElement>('[role="option"]')!
      .click();
    await settle();
    button('Guardar anamnesis')!.click();

    const request = backend.expectOne('/api/treatments/30/anamnesis');
    expect(request.request.method).toBe('PUT');
    expect(request.request.body).toEqual(
      expect.objectContaining({
        chiefComplaint: 'Dolor lumbar irradiado',
        factors: [{ factor: 'SITTING', otherText: null }],
        onsetValue: null,
        expectations: null,
      }),
    );
    request.flush({ ...request.request.body });
    await settle();
  });

  it('asks before leaving a tab with changes not saved', async () => {
    await open();
    const dialog = vi
      .spyOn(TestBed.inject(MatDialog), 'open')
      .mockReturnValue({ afterClosed: () => of(false) } as never);
    const input = element.querySelector<HTMLInputElement>('[formcontrolname="expectations"]')!;
    input.value = 'Volver a correr';
    input.dispatchEvent(new Event('input'));
    await settle();

    await openTab('Banderas');
    await new Promise((resolve) => setTimeout(resolve));
    await settle();

    expect(dialog).toHaveBeenCalled();
    expect((dialog.mock.calls[0][1] as { data: { title: string } }).data.title).toBe(
      'Cambios sin guardar',
    );
    // Staying keeps the tab and what was typed
    expect(element.querySelector<HTMLInputElement>('[formcontrolname="expectations"]')?.value).toBe(
      'Volver a correr',
    );
  });

  it('shows a medical referral in the header when a red flag is answered Sí', async () => {
    await open();
    await openTab('Banderas');
    expect(clean(element.querySelector('app-flags-tab'))).toContain(
      'Solo los ve el fisioterapeuta',
    );
    const row = Array.from(element.querySelectorAll('app-flags-tab li')).find((li) =>
      li.textContent?.includes('Anestesia en silla de montar'),
    )!;
    row.querySelector<HTMLButtonElement>('mat-button-toggle button')!.click();
    await settle();
    button('Guardar banderas')!.click();

    const request = backend.expectOne('/api/treatments/30/flags');
    expect(request.request.body).toEqual({
      flags: [{ flag: 'SADDLE_ANESTHESIA', positive: true }],
    });
    request.flush([{ flag: 'SADDLE_ANESTHESIA', group: 'RED', positive: true }]);
    await settle();

    expect(clean(element.querySelector('.alerts'))).toContain(
      'Derivación médica sugerida: Anestesia en silla de montar',
    );
  });

  it('records the history with contraindications and shows them in the header', async () => {
    await open();
    await openTab('Antecedentes');
    const background = tabInstance(BackgroundTab);
    background['form'].patchValue({
      hasAllergies: true,
      allergyDetails: 'Penicilina',
      pacemaker: true,
      // MEJ-18
      deepVeinThrombosis: true,
      epilepsy: false,
    });
    background['form'].markAsDirty();
    background['addSurgery']();
    background['surgeries'].at(0).patchValue({ description: 'Artroscopia de rodilla', year: 2019 });
    await settle();
    button('Guardar antecedentes')!.click();

    const request = backend.expectOne('/api/patients/15/clinical-record/background');
    expect(request.request.body).toEqual(
      expect.objectContaining({
        hasAllergies: true,
        allergyDetails: 'Penicilina',
        pacemaker: true,
        anticoagulation: null,
        deepVeinThrombosis: true,
        epilepsy: false,
        surgeries: [{ description: 'Artroscopia de rodilla', year: 2019 }],
        conditions: [],
      }),
    );
    request.flush(request.request.body);
    await settle();

    const alerts = clean(element.querySelector('.alerts'));
    expect(alerts).toContain('Alergias: Penicilina');
    expect(alerts).toContain('Marcapasos');
    expect(alerts).toContain('Trombosis venosa profunda (actual o reciente)');
    expect(alerts).not.toContain('Epilepsia');
  });

  it('groups the interventions of the plan and keeps the chips chosen in every group (MEJ-18)', async () => {
    await open();
    await openTab('Diagnóstico y plan');
    const plan = tabInstance(PlanTab);
    const groups = (listbox: string) =>
      Array.from(
        element.querySelectorAll(
          `app-plan-tab mat-chip-listbox[aria-label="${listbox}"] .chip-group`,
        ),
      ).map((group) => group.getAttribute('aria-label'));
    expect(groups('Diagnóstico CIF')).toEqual([
      'Deficiencias',
      'Limitaciones de la actividad',
      'Restricciones de la participación',
    ]);
    expect(groups('Intervenciones previstas')).toEqual([
      'Terapia manual',
      'Ejercicio terapéutico',
      'Agentes físicos y equipos',
      'Otras',
    ]);

    const chip = (text: string) =>
      harness.fixture.debugElement
        .queryAll(By.directive(MatChipOption))
        .find((option) => option.nativeElement.textContent.includes(text))!
        .componentInstance as MatChipOption;
    chip('Fortalecimiento').selectViaInteraction();
    chip('Corrientes analgésicas (TENS)').selectViaInteraction();
    chip('b280').selectViaInteraction();
    chip('d450').selectViaInteraction();
    await settle();

    expect(plan['form'].controls.interventions.value).toEqual(['STRENGTHENING', 'TENS']);
    expect(plan['form'].controls.icfItems.value).toEqual(expect.arrayContaining(['b280', 'd450']));
  });

  it('calculates the range while it is typed and keeps the scales when saving the examination', async () => {
    await open(
      fakeAssessment({
        initialAssessment: {
          assessedOn: '2026-11-02',
          findings: [],
          postureNote: null,
          palpationNote: null,
          rom: [],
          strength: [],
          specialTests: [],
          scales: [{ scale: 'OSWESTRY', scoredOn: '2026-11-02', score: 32 }],
        },
      }),
    );
    await openTab('Exploración');
    const examination = tabInstance(ExaminationTab);
    examination['addMovement']('SHOULDER_FLEXION');
    examination['addMovement']('KNEE_EXTENSION');
    examination['rom'].at(0).patchValue({ activeDegrees: 150 });
    examination['rom'].at(1).patchValue({ side: 'LEFT', activeDegrees: -10 });
    await settle();

    const rows = Array.from(
      element.querySelectorAll('app-examination-tab [formarrayname="rom"] li'),
    );
    expect(clean(rows[0])).toContain('Hombro · Flexión Normal 180°');
    expect(clean(rows[0])).toContain('83 %');
    expect(clean(rows[1])).toContain('Déficit de 10°');

    button('Guardar exploración')!.click();
    const request = backend.expectOne('/api/treatments/30/initial-assessment');
    expect(request.request.body.rom).toEqual([
      { movement: 'SHOULDER_FLEXION', side: 'RIGHT', activeDegrees: 150, passiveDegrees: null },
      { movement: 'KNEE_EXTENSION', side: 'LEFT', activeDegrees: -10, passiveDegrees: null },
    ]);
    expect(request.request.body.scales).toEqual([
      { scale: 'OSWESTRY', scoredOn: '2026-11-02', score: 32 },
    ]);
    request.flush(request.request.body);
    await settle();
  });

  it('does not save a movement without degrees', async () => {
    await open();
    await openTab('Exploración');
    tabInstance(ExaminationTab)['addMovement']('TRUNK_FLEXION');
    await settle();
    button('Guardar exploración')!.click();
    await settle();

    expect(clean(element.querySelector('app-examination-tab .error'))).toContain(
      'cada fila necesita su valor',
    );
    backend.expectNone('/api/treatments/30/initial-assessment');
  });

  it('reads the scales with their band or their minimal important change', async () => {
    await open();
    await openTab('Escalas funcionales');
    expect(clean(element.querySelector('app-scales-tab'))).toContain('Registre solo el puntaje');
    const scales = tabInstance(ScalesTab);
    scales['add']('OSWESTRY');
    scales['add']('QUICK_DASH');
    scales['scales'].at(0).patchValue({ score: 32 });
    scales['scales'].at(1).patchValue({ score: 40 });
    await settle();

    const text = clean(element.querySelector('app-scales-tab'));
    expect(text).toContain('Discapacidad moderada');
    expect(text).toContain('Cambio mínimo importante: 8 puntos (a validar)');
    button('Guardar escalas')!.click();
    const request = backend.expectOne('/api/treatments/30/initial-assessment');
    expect(request.request.body.scales.map((s: { scale: string }) => s.scale)).toEqual([
      'OSWESTRY',
      'QUICK_DASH',
    ]);
    request.flush({ ...request.request.body });
    await settle();
  });

  it('asks for the consent of an invasive intervention and adds a goal', async () => {
    await open();
    await openTab('Diagnóstico y plan');
    const plan = tabInstance(PlanTab);
    plan['form'].patchValue({ interventions: ['DRY_NEEDLING'], icfItems: ['b280'] });
    await settle();

    expect(clean(element.querySelector('.consent'))).toContain(
      'Punción seca es invasiva: falta el consentimiento del procedimiento',
    );
    button('Registrar consentimiento')!.click();
    const consent = backend.expectOne('/api/treatments/30/procedure-consents');
    expect(consent.request.body).toEqual(expect.objectContaining({ intervention: 'DRY_NEEDLING' }));
    consent.flush({
      id: 5,
      intervention: 'DRY_NEEDLING',
      consentedOn: '2026-11-30',
      recordedByName: 'Lcda. Valeria Andrade',
    });
    await settle();
    expect(clean(element.querySelector('.consent.signed'))).toContain('firmado el 30/11/2026');

    vi.spyOn(TestBed.inject(MatDialog), 'open').mockReturnValue({
      afterClosed: () =>
        of({
          term: 'SHORT',
          template: 'REDUCE_PAIN',
          description: null,
          metric: 'PAIN_SCORE',
          metricReference: null,
          targetValue: 3,
          targetWeeks: 4,
        }),
    } as never);
    button('Agregar objetivo')!.click();
    const goal = backend.expectOne('/api/treatments/30/goals');
    expect(goal.request.method).toBe('POST');
    goal.flush({
      id: 9,
      ...goal.request.body,
      status: 'IN_PROGRESS',
      achievedOn: null,
    });
    await settle();
    expect(clean(element.querySelector('.goals'))).toContain('Reducir el dolor');
    expect(clean(element.querySelector('.goals'))).toContain('meta 3 (EVA) · 4 semanas');

    button('Guardar diagnóstico y plan')!.click();
    const request = backend.expectOne('/api/treatments/30/plan');
    expect(request.request.body).toEqual({
      diagnosisCode: 'M54.5',
      severity: 'MODERATE',
      plannedSessions: 12,
      frequencyPerWeek: 2,
      icfItems: ['b280'],
      icfNote: null,
      interventions: ['DRY_NEEDLING'],
      reassessmentEvery: null,
    });
    request.flush(request.request.body);
    await settle();
  });

  it('shows what a treatment in assessment needs and hides the reassessment (MEJ-13)', async () => {
    await open(fakeAssessmentInProgress());

    const notice = element.querySelector('.in-assessment')!;
    expect(notice.textContent).toContain('En valoración.');
    expect(notice.textContent).toContain(
      'el diagnóstico CIE-10, la severidad, el plan con las sesiones estimadas y el mapa del dolor inicial (da la EVA inicial)',
    );
    expect(element.querySelector('.reassessment')).toBeNull();
    const header = element.querySelector('app-assessment-header')!.textContent!;
    expect(header).toContain('Diagnóstico por definir');
    expect(header).toContain('Por definir');
    expect(header).toContain('En valoración');
  });

  it('chooses the ICD-10 diagnosis and the severity in the plan, and reads the page again once active (MEJ-13)', async () => {
    inRecord = true;
    await open(fakeAssessmentInProgress());
    await openTab('Diagnóstico y plan');
    const plan = tabInstance(PlanTab);
    plan['form'].patchValue({
      diagnosis: { code: 'M54.5', description: 'Lumbago no especificado' },
      severity: 'SEVERE',
      plannedSessions: 10,
    });
    await settle();

    button('Guardar diagnóstico y plan')!.click();
    const request = backend.expectOne('/api/treatments/30/plan');
    expect(request.request.body).toEqual(
      expect.objectContaining({ diagnosisCode: 'M54.5', severity: 'SEVERE', plannedSessions: 10 }),
    );
    request.flush({ ...request.request.body, treatmentStatus: 'ACTIVE' });

    // Completed: the page is read again with its new status (answered before waiting for stability)
    harness.detectChanges();
    TestBed.tick();
    backend.expectOne('/api/treatments/30/assessment').flush(fakeAssessment());
    backend.match('/api/clinical-catalogs').forEach((r) => r.flush(fakeCatalog()));
    await settle();
    expect(element.querySelector('.in-assessment')).toBeNull();
    expect(element.querySelector('.reassessment')).not.toBeNull();
    // RHE-61: the header of the patient record follows it
    expect(record.treatmentChanged).toHaveBeenCalledWith({
      id: 30,
      status: 'ACTIVE',
      diagnosis: {
        code: fakeAssessment().header.diagnosisCode,
        description: fakeAssessment().header.diagnosisDescription,
      },
    });
  });

  it('tells the record the new diagnosis of an active treatment, without reading the page again (RHE-62)', async () => {
    inRecord = true;
    await open();
    await openTab('Diagnóstico y plan');
    const save = async (diagnosis?: { code: string; description: string }) => {
      if (diagnosis) {
        tabInstance(PlanTab)['form'].patchValue({ diagnosis });
      }
      await settle();
      button('Guardar diagnóstico y plan')!.click();
      const request = backend.expectOne('/api/treatments/30/plan');
      request.flush({
        ...request.request.body,
        diagnosisDescription: diagnosis?.description ?? null,
        treatmentStatus: 'ACTIVE',
      });
      await settle();
    };

    await save();
    expect(record.treatmentChanged).not.toHaveBeenCalled();

    await save({ code: 'M75.1', description: 'Síndrome del manguito rotatorio' });
    expect(record.treatmentChanged).toHaveBeenCalledExactlyOnceWith({
      id: 30,
      status: 'ACTIVE',
      diagnosis: { code: 'M75.1', description: 'Síndrome del manguito rotatorio' },
    });
    backend.expectNone('/api/treatments/30/assessment');
  });

  it('keeps what is being typed in another tab when the assessment is completed, also if reading it fails (RHE-61)', async () => {
    await open(fakeAssessmentInProgress());
    const page = harness.fixture.debugElement.query(By.directive(AssessmentPage))
      .componentInstance as AssessmentPage;
    await openTab('Anamnesis');
    const complaint = tabInstance(AnamnesisTab)['form'].controls.chiefComplaint;

    page['onPainMap']([]);
    complaint.setValue('Texto aún sin guardar');
    backend
      .expectOne('/api/treatments/30/assessment')
      .flush(null, { status: 503, statusText: 'Service Unavailable' });
    await settle();
    expect(complaint.value).toBe('Texto aún sin guardar');
    expect(element.querySelector('.in-assessment')).not.toBeNull();

    // "Reintentar" of the notice reads it again
    document.querySelector<HTMLButtonElement>('mat-snack-bar-container button')!.click();
    backend.expectOne('/api/treatments/30/assessment').flush(fakeAssessment());
    await settle();
    expect(complaint.value).toBe('Texto aún sin guardar');
    expect(element.querySelector('.in-assessment')).toBeNull();
  });

  it('does not save the plan without the diagnosis and the severity (MEJ-13)', async () => {
    await open(fakeAssessmentInProgress());
    await openTab('Diagnóstico y plan');
    tabInstance(PlanTab)['form'].patchValue({ plannedSessions: 10 });
    await settle();

    button('Guardar diagnóstico y plan')!.click();
    await settle();

    backend.expectNone('/api/treatments/30/plan');
    expect(element.textContent).toContain('Elija el diagnóstico CIE-10 y la severidad.');
  });
});
