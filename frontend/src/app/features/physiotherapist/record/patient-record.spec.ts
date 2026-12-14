import { provideHttpClient } from '@angular/common/http';
import { HttpTestingController, provideHttpClientTesting } from '@angular/common/http/testing';
import { Component, inject } from '@angular/core';
import { TestBed } from '@angular/core/testing';
import { ActivatedRoute, provideRouter, Router, withRouterConfig } from '@angular/router';
import { RouterTestingHarness } from '@angular/router/testing';
import { fakeClinicalRecord } from '../clinical-records/clinical-record-testing';
import { PatientRecord } from './patient-record';
import { PATIENT_RECORD } from './patient-record-context';

/** A tab page that only shows the treatment it reads and whether it is inside the record. */
@Component({
  selector: 'app-tab-page',
  template: `<p class="tab-page">{{ treatment }} {{ inRecord }}</p>`,
})
class TabPage {
  protected readonly treatment = inject(ActivatedRoute).snapshot.paramMap.get('treatmentId');
  protected readonly inRecord = inject(PATIENT_RECORD, { optional: true }) !== null;
}

describe('PatientRecord (MEJ-10)', () => {
  let harness: RouterTestingHarness;
  let backend: HttpTestingController;
  let element: HTMLElement;

  async function settle(): Promise<void> {
    harness.detectChanges();
    await harness.fixture.whenStable();
  }

  async function open(url: string): Promise<void> {
    harness = await RouterTestingHarness.create();
    await harness.navigateByUrl(url);
    element = harness.routeNativeElement as HTMLElement;
    TestBed.tick();
    backend.expectOne('/api/patients/15/clinical-record').flush(fakeClinicalRecord(15));
    await settle();
  }

  const tabs = () =>
    Array.from(element.querySelectorAll<HTMLAnchorElement>('a[mat-tab-link]')).map((tab) => [
      tab.textContent?.replace(/\s+/g, ' ').trim(),
      tab.getAttribute('href'),
      tab.classList.contains('mdc-tab--active'),
    ]);

  beforeEach(() => {
    const children = [
      'summary',
      'assessment',
      'reassessment',
      'body-chart',
      'timeline',
      'sessions',
    ].map((path) => ({ path, component: TabPage }));
    TestBed.configureTestingModule({
      providers: [
        provideRouter(
          [
            {
              path: 'physio/patients/:patientId/treatments/:treatmentId',
              component: PatientRecord,
              children: [{ path: '', pathMatch: 'full', redirectTo: 'summary' }, ...children],
            },
          ],
          withRouterConfig({ paramsInheritanceStrategy: 'always' }),
        ),
        provideHttpClient(),
        provideHttpClientTesting(),
      ],
    });
    backend = TestBed.inject(HttpTestingController);
  });

  afterEach(() => backend.verify());

  it('shows the patient, the treatment and one tab per part of the record', async () => {
    await open('/physio/patients/15/treatments/30');

    expect(element.querySelector('h1')?.textContent).toContain('Juan Carlos Pérez Gómez');
    expect(element.textContent).toContain('Cédula 1710034065');
    // MEJ-17: the name of the private insurer, with the plan of BMI
    expect(element.querySelector('.insurer')?.textContent).toContain(
      'Aseguradora: BMI Igualas Médicas (Corporativo)',
    );
    expect(tabs()).toEqual([
      ['dashboard Resumen', '/physio/patients/15/treatments/30/summary', true],
      ['assignment Valoración', '/physio/patients/15/treatments/30/assessment', false],
      ['accessibility_new Mapa del dolor', '/physio/patients/15/treatments/30/body-chart', false],
      ['timeline Sesiones y línea de tiempo', '/physio/patients/15/treatments/30/timeline', false],
      ['attach_file Exámenes', '/physio/patients/15/treatments/30/exams', false],
      ['auto_awesome Resúmenes IA', '/physio/patients/15/treatments/30/ai-summaries', false],
    ]);
    // The page of the tab reads the parameters of its parent and knows it is inside the record
    expect(element.querySelector('.tab-page')?.textContent).toBe('30 true');
    const register = Array.from(element.querySelectorAll('a')).find((a) =>
      a.textContent?.includes('Registrar sesión'),
    );
    expect(register?.getAttribute('href')).toBe('/physio/patients/15/treatments/30/sessions/new');
  });

  it('marks the tab of a page that belongs to it', async () => {
    await open('/physio/patients/15/treatments/30/reassessment');

    expect(tabs().map(([, , active]) => active)).toEqual([false, true, false, false, false, false]);
  });

  it('opens the summary of another treatment of the patient', async () => {
    await open('/physio/patients/15/treatments/30/timeline');
    const navigate = vi.spyOn(TestBed.inject(Router), 'navigateByUrl');

    expect(element.querySelector('mat-select')).not.toBeNull();
    const record = harness.fixture.debugElement.query(
      (node) => node.componentInstance instanceof PatientRecord,
    ).componentInstance as PatientRecord;
    record['selectTreatment'](20);

    expect(navigate).toHaveBeenCalledWith('/physio/patients/15/treatments/20/summary');
    await settle();
    expect(element.querySelector('.tab-page')?.textContent).toBe('20 true');
  });

  it('does not open a treatment of another patient', async () => {
    await open('/physio/patients/15/treatments/99');

    expect(element.textContent).toContain('El tratamiento es de otro paciente');
    expect(element.querySelector('a[mat-tab-link]')).toBeNull();
  });
});
