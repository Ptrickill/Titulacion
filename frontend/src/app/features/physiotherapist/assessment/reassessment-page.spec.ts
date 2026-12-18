import { provideHttpClient } from '@angular/common/http';
import { HttpTestingController, provideHttpClientTesting } from '@angular/common/http/testing';
import { TestBed } from '@angular/core/testing';
import { provideRouter } from '@angular/router';
import { RouterTestingHarness } from '@angular/router/testing';
import { stubCanvas } from '../sessions/session-testing';
import { AssessmentComparison } from './assessment-api';
import { fakeCatalog, fakeComparison } from './assessment-testing';
import { ReassessmentPage } from './reassessment-page';

describe('ReassessmentPage (MEJ-10)', () => {
  let harness: RouterTestingHarness;
  let backend: HttpTestingController;
  let page: ReassessmentPage;
  let element: HTMLElement;
  let restoreCanvas: () => void;

  async function settle(): Promise<void> {
    harness.detectChanges();
    await harness.fixture.whenStable();
  }

  async function open(comparison: AssessmentComparison = fakeComparison()): Promise<void> {
    harness = await RouterTestingHarness.create();
    page = await harness.navigateByUrl(
      '/physio/patients/15/treatments/30/reassessment',
      ReassessmentPage,
    );
    element = harness.routeNativeElement as HTMLElement;
    backend.expectOne('/api/treatments/30/assessments/comparison').flush(comparison);
    backend.expectOne('/api/clinical-catalogs').flush(fakeCatalog());
    await settle();
  }

  const button = (text: string) =>
    Array.from(element.querySelectorAll('button')).find((b) => b.textContent?.includes(text));

  beforeEach(() => {
    restoreCanvas = stubCanvas();
    TestBed.configureTestingModule({
      providers: [
        provideRouter([
          {
            path: 'physio/patients/:patientId/treatments/:treatmentId/reassessment',
            component: ReassessmentPage,
          },
        ]),
        provideHttpClient(),
        provideHttpClientTesting(),
      ],
    });
    backend = TestBed.inject(HttpTestingController);
  });

  afterEach(() => {
    backend.verify();
    restoreCanvas();
  });

  it('compares the assessments with charts and a table of every value', async () => {
    await open();

    expect(element.textContent).toContain('Reevaluación pendiente');
    expect(element.textContent).toContain('Cada 6 sesiones realizadas. 7 desde la última valoración');
    expect(element.querySelectorAll('app-comparison-charts canvas').length).toBe(3);
    const rows = Array.from(element.querySelectorAll('table.comparison tbody tr')).map((row) =>
      Array.from(row.children).map((cell) => cell.textContent?.trim()),
    );
    expect(rows).toEqual([
      ['Hombro flexión (der.)', '120°', '150°'],
      ['Extensores de rodilla (izq.)', '3/5', '4/5'],
      ['Índice de discapacidad de Oswestry (ODI)', '40 %', '24 %'],
    ]);
    const headers = Array.from(element.querySelectorAll('table.comparison thead th')).map((th) =>
      th.textContent?.trim(),
    );
    expect(headers).toEqual(['Medición', 'Inicial 01/10', 'Reevaluación 20/10']);
  });

  it('repeats the rows recorded before, empty, with their previous value', async () => {
    await open();

    const labels = Array.from(element.querySelectorAll('.row .label')).map((label) =>
      label.textContent?.replace(/\s+/g, ' ').trim(),
    );
    expect(labels).toEqual([
      'Hombro · Flexión (derecho)Anterior: A 150°',
      'Extensores de rodilla (izquierdo)Anterior: 4/5',
      'Índice de discapacidad de Oswestry (ODI)Anterior: 24 %',
    ]);
    expect(page['rom']()[0].active).toBeNull();
  });

  it('suggests a goal reached with the values typed, and saves what the physiotherapist confirms', async () => {
    await open();
    expect(element.textContent).not.toContain('Meta alcanzada');

    page['setRom'](0, { active: 165 });
    page['setScale'](0, 18);
    await settle();
    // The text of the badge after its icon
    const suggested = Array.from(element.querySelectorAll('.goals app-status-badge')).map((badge) =>
      badge.textContent?.replace('flag', '').trim(),
    );
    expect(suggested).toEqual(['Meta alcanzada (165): sugerido', 'Meta alcanzada (18): sugerido']);
    // Only the goals in progress are offered
    expect(element.querySelectorAll('.goals li').length).toBe(2);

    page['toggleGoal'](1, true);
    button('Guardar reevaluación')!.click();
    const request = backend.expectOne('/api/treatments/30/reassessments');
    expect(request.request.body).toEqual({
      assessedOn: page['today'],
      rom: [{ movement: 'SHOULDER_FLEXION', side: 'RIGHT', activeDegrees: 165, passiveDegrees: null }],
      strength: [],
      scales: [{ scale: 'OSWESTRY', scoredOn: page['today'], score: 18 }],
      achievedGoalIds: [1],
    });
    request.flush(
      fakeComparison({
        reassessment: { every: 6, completedSessions: 7, sinceLastAssessment: 0, lastAssessedOn: null, due: false },
      }),
    );
    await settle();
    expect(element.textContent).toContain('Próxima en 6 sesiones');
    expect(page['rom']()[0].active).toBeNull();
  });

  it('asks for a value before saving and shows the message of the API', async () => {
    await open();

    button('Guardar reevaluación')!.click();
    await settle();
    expect(element.textContent).toContain(
      'Registre al menos una medición o una escala en la reevaluación.',
    );

    page['setStrength'](0, 5);
    button('Guardar reevaluación')!.click();
    backend
      .expectOne('/api/treatments/30/reassessments')
      .flush(
        { detail: 'Solo se edita la valoración de un tratamiento activo.' },
        { status: 422, statusText: 'Unprocessable' },
      );
    await settle();
    expect(element.textContent).toContain('Solo se edita la valoración de un tratamiento activo.');
  });

  it('is read-only for a treatment that is not active', async () => {
    await open(fakeComparison({ active: false }));

    expect(element.textContent).not.toContain('Nueva reevaluación');
    expect(button('Guardar reevaluación')).toBeUndefined();
  });

  it('explains that there is nothing to repeat without measurements', async () => {
    await open(fakeComparison({ assessments: [], goals: [] }));

    expect(element.textContent).toContain('Aún no hay valoraciones para comparar.');
    expect(element.textContent).toContain('La valoración aún no tiene goniometría, fuerza ni escalas.');
  });
});
