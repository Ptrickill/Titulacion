import { provideHttpClient } from '@angular/common/http';
import { HttpTestingController, provideHttpClientTesting } from '@angular/common/http/testing';
import { TestBed } from '@angular/core/testing';
import { provideRouter } from '@angular/router';
import { RouterTestingHarness } from '@angular/router/testing';
import { fakeCatalog, fakePainZone } from '../assessment/assessment-testing';
import { BodyChartEvolution } from './body-chart-api';
import { BodyChartPage, compareMaps } from './body-chart-page';

function evolution(overrides: Partial<BodyChartEvolution> = {}): BodyChartEvolution {
  return {
    treatmentId: 30,
    patientId: 15,
    active: true,
    points: [
      {
        label: 'Evaluación inicial',
        date: '2026-11-02',
        sessionId: null,
        sequenceNumber: null,
        zones: [
          fakePainZone({ zone: 'KNEE_FRONT_LEFT', intensity: 7, types: ['SHARP'], radiatesTo: 'CALF_LEFT' }),
          fakePainZone({ zone: 'LUMBAR_SPINE', intensity: 4 }),
        ],
      },
      {
        label: 'Sesión 1',
        date: '2026-11-05',
        sessionId: 91,
        sequenceNumber: 1,
        zones: [fakePainZone({ zone: 'KNEE_FRONT_LEFT', intensity: 5 })],
      },
      {
        label: 'Sesión 2',
        date: '2026-11-09',
        sessionId: 92,
        sequenceNumber: 2,
        zones: [
          fakePainZone({ zone: 'KNEE_FRONT_LEFT', intensity: 3, pattern: 'INTERMITTENT', depth: 'DEEP' }),
          fakePainZone({ zone: 'HIP_GROIN_LEFT', intensity: 2 }),
        ],
      },
    ],
    ...overrides,
  };
}

describe('BodyChartPage', () => {
  let harness: RouterTestingHarness;
  let backend: HttpTestingController;
  let element: HTMLElement;

  async function settle(): Promise<void> {
    harness.detectChanges();
    await harness.fixture.whenStable();
  }

  async function open(chart: BodyChartEvolution): Promise<BodyChartPage> {
    harness = await RouterTestingHarness.create();
    const page = await harness.navigateByUrl(
      '/physio/patients/15/treatments/30/body-chart',
      BodyChartPage,
    );
    element = harness.routeNativeElement as HTMLElement;
    TestBed.tick();
    backend.expectOne('/api/treatments/30/body-chart').flush(chart);
    backend.expectOne('/api/clinical-catalogs').flush(fakeCatalog());
    await settle();
    return page;
  }

  const rows = (selector: string) =>
    Array.from(element.querySelectorAll(`${selector} tbody tr`)).map((row) =>
      Array.from(row.querySelectorAll('th, td')).map((cell) => cell.textContent?.replace(/\s+/g, ' ').trim()),
    );

  beforeEach(() => {
    TestBed.configureTestingModule({
      providers: [
        provideRouter([
          { path: 'physio/patients/:patientId/treatments/:treatmentId/body-chart', component: BodyChartPage },
        ]),
        provideHttpClient(),
        provideHttpClientTesting(),
      ],
    });
    backend = TestBed.inject(HttpTestingController);
  });

  afterEach(() => backend.verify());

  it('shows the most recent map first with the details of each zone', async () => {
    await open(evolution());

    expect(element.querySelector('.slider-label')?.textContent?.trim()).toBe('Sesión 2 · 09/11/2026');
    expect(element.querySelectorAll('app-body-chart')).toHaveLength(1);
    expect(rows('.table')).toEqual([
      ['Rodilla izquierda (frente)', '3', '—', 'Intermitente · Profundo', '—'],
      ['Cadera e ingle izquierdas (frente)', '2', '—', '—', '—'],
    ]);
  });

  it('goes to another map with the slider', async () => {
    const page = await open(evolution());

    page['index'].set(0);
    await settle();

    expect(element.querySelector('.slider-label')?.textContent?.trim()).toBe(
      'Evaluación inicial · 02/11/2026',
    );
    expect(rows('.table')[0]).toEqual([
      'Rodilla izquierda (frente)',
      '7',
      'bolt Punzante',
      '—',
      'Pantorrilla izquierda (espalda)',
    ]);
  });

  it('compares the map with the initial one zone by zone', async () => {
    const page = await open(evolution());

    page['comparing'].set(true);
    await settle();

    expect(element.querySelectorAll('app-body-chart')).toHaveLength(2);
    expect(rows('.table')).toEqual([
      ['Rodilla izquierda (frente)', '7', '3', 'Mejora (-4)'],
      ['Columna lumbar (espalda)', '4', '—', 'Sin dolor ahora'],
      ['Cadera e ingle izquierdas (frente)', '—', '2', 'Zona nueva'],
    ]);
  });

  it('says that there are no maps yet and links to the assessment', async () => {
    await open(evolution({ points: [] }));

    expect(element.textContent).toContain('Aún no hay mapas del dolor');
    expect(element.querySelector('app-body-chart')).toBeNull();
  });

  it('compares two maps', () => {
    expect(
      compareMaps(
        [fakePainZone({ zone: 'SACRUM', intensity: 4 })],
        [fakePainZone({ zone: 'SACRUM', intensity: 6 })],
      ),
    ).toEqual([{ zone: 'SACRUM', initial: 4, current: 6, difference: 2, reading: 'worse' }]);
    expect(compareMaps([fakePainZone({ zone: 'SACRUM' })], [fakePainZone({ zone: 'SACRUM' })])[0].reading).toBe(
      'same',
    );
  });
});
