import { provideHttpClient } from '@angular/common/http';
import { HttpTestingController, provideHttpClientTesting } from '@angular/common/http/testing';
import { TestBed } from '@angular/core/testing';
import { provideRouter } from '@angular/router';
import { RouterTestingHarness } from '@angular/router/testing';
import { Assessment } from '../assessment/assessment-api';
import {
  fakeAssessment,
  fakeAssessmentInProgress,
  fakeCatalog,
  fakeGoal,
} from '../assessment/assessment-testing';
import { RecordSummary } from './record-summary';

describe('RecordSummary (MEJ-10)', () => {
  let harness: RouterTestingHarness;
  let backend: HttpTestingController;
  let element: HTMLElement;

  async function open(assessment: Assessment): Promise<void> {
    harness = await RouterTestingHarness.create();
    await harness.navigateByUrl('/physio/patients/15/treatments/30/summary', RecordSummary);
    element = harness.routeNativeElement as HTMLElement;
    TestBed.tick();
    backend.expectOne('/api/treatments/30/assessment').flush(assessment);
    backend.expectOne('/api/clinical-catalogs').flush(fakeCatalog());
    harness.detectChanges();
    await harness.fixture.whenStable();
  }

  const text = (selector: string) =>
    element.querySelector(selector)?.textContent?.replace(/\s+/g, ' ').trim() ?? '';
  const link = (label: string) =>
    Array.from(element.querySelectorAll('a')).find((a) => a.textContent?.includes(label));

  beforeEach(() => {
    TestBed.configureTestingModule({
      providers: [
        provideRouter([
          {
            path: 'physio/patients/:patientId/treatments/:treatmentId/summary',
            component: RecordSummary,
          },
        ]),
        provideHttpClient(),
        provideHttpClientTesting(),
      ],
    });
    backend = TestBed.inject(HttpTestingController);
  });

  afterEach(() => backend.verify());

  it('shows the alerts, the EVA, the reassessment due and the goals', async () => {
    const assessment = fakeAssessment();
    await open({
      ...assessment,
      header: {
        ...assessment.header,
        initialPainScore: 7,
        currentPainScore: 4,
        plannedSessions: 12,
      },
      flags: [{ flag: 'SADDLE_ANESTHESIA', positive: true }],
      reassessment: {
        every: 6,
        completedSessions: 7,
        sinceLastAssessment: 7,
        lastAssessedOn: null,
        due: true,
      },
      goals: [
        fakeGoal({ template: 'REDUCE_PAIN', description: null, targetValue: 3 }),
        fakeGoal({ id: 2, status: 'ACHIEVED' }),
      ],
    });

    expect(text('.alerts')).toContain('Derivación médica sugerida');
    expect(text('#pain-title + .pain')).toContain('7/10');
    expect(text('#pain-title + .pain')).toContain('4/10');
    expect(element.textContent).toContain('7 de 12 sesiones realizadas');
    expect(element.textContent).toContain('Reevaluación pendiente');
    expect(link('Reevaluar ahora')?.getAttribute('href')).toBe(
      '/physio/patients/15/treatments/30/reassessment',
    );
    const goals = Array.from(element.querySelectorAll('.goals li')).map((li) => [
      li.querySelector('app-status-badge')?.textContent?.trim(),
      li.querySelector(':scope > span')?.textContent?.trim(),
    ]);
    expect(goals).toEqual([
      ['En curso', 'Reducir el dolor · meta 3 · 6 semanas'],
      ['Logrado', 'Flexionar el hombro · meta 160 · 6 semanas'],
    ]);
    expect(link('Plan y asignación')?.getAttribute('href')).toBe(
      '/physio/patients/15/treatments/30/plan',
    );
  });

  it('says when there are no alerts nor goals yet', async () => {
    await open(fakeAssessment());

    expect(element.textContent).toContain('Sin alertas registradas en la valoración.');
    expect(element.textContent).toContain('Aún no hay objetivos');
    expect(link('Ver comparación')).toBeDefined();
  });

  it('shows what a treatment in assessment needs instead of the reassessment (MEJ-13)', async () => {
    await open(fakeAssessmentInProgress());

    expect(text('#in-assessment-title')).toContain('En valoración');
    expect(
      Array.from(element.querySelectorAll('.missing li')).map((li) => li.textContent?.trim()),
    ).toEqual([
      'el diagnóstico CIE-10',
      'la severidad',
      'el plan con las sesiones estimadas',
      'el mapa del dolor inicial (da la EVA inicial)',
    ]);
    expect(link('Completar la valoración')?.getAttribute('href')).toBe(
      '/physio/patients/15/treatments/30/assessment',
    );
    expect(element.querySelector('#reassessment-title')).toBeNull();
    expect(text('#pain-title + .pain')).toContain('Por definir');
    expect(element.textContent).toContain('Sesiones estimadas por definir');
  });
});
