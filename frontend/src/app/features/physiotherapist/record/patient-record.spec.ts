import { provideHttpClient } from '@angular/common/http';
import { HttpTestingController, provideHttpClientTesting } from '@angular/common/http/testing';
import { Component, inject } from '@angular/core';
import { TestBed } from '@angular/core/testing';
import { ActivatedRoute, provideRouter, Router, withRouterConfig } from '@angular/router';
import { RouterTestingHarness } from '@angular/router/testing';
import { MatSnackBar } from '@angular/material/snack-bar';
import { PatientClinicalRecord } from '../clinical-records/clinical-record-api';
import { fakeClinicalRecord } from '../clinical-records/clinical-record-testing';
import { PatientRecord, REIMBURSEMENT_NOTES } from './patient-record';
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

  async function open(
    url: string,
    patient: Partial<PatientClinicalRecord['patient']> = {},
    record = fakeClinicalRecord(15),
  ): Promise<void> {
    harness = await RouterTestingHarness.create();
    await harness.navigateByUrl(url);
    element = harness.routeNativeElement as HTMLElement;
    TestBed.tick();
    backend
      .expectOne('/api/patients/15/clinical-record')
      .flush({ ...record, patient: { ...record.patient, ...patient } });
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

  it('shows the status a page of the record just left, without reading it again (RHE-61)', async () => {
    const record = fakeClinicalRecord(15);
    await open('/physio/patients/15/treatments/30/assessment', {}, {
      ...record,
      activeTreatment: { ...record.activeTreatment!, status: 'IN_ASSESSMENT', diagnosis: null },
    });
    const register = () =>
      Array.from(element.querySelectorAll('a')).find((a) =>
        a.textContent?.includes('Registrar sesión'),
      );
    const page = element.querySelector('.tab-page');
    expect(element.querySelector('app-status-badge')?.textContent).toContain('En valoración');
    expect(register()).toBeUndefined();

    const context = harness.fixture.debugElement
      .query((node) => node.componentInstance instanceof TabPage)
      .injector.get(PATIENT_RECORD);
    const diagnosis = { code: 'M54.5', description: 'Lumbago no especificado' };
    context.treatmentChanged({ id: 30, status: 'ACTIVE', diagnosis });
    await settle();

    expect(element.querySelector('app-status-badge')?.textContent).toContain('Activo');
    expect(register()?.getAttribute('href')).toBe('/physio/patients/15/treatments/30/sessions/new');
    // The page of the tab is the same one, with whatever was typed in it
    expect(element.querySelector('.tab-page')).toBe(page);

    // "Plan y asignación" only knows the status: the diagnosis stays
    context.treatmentChanged({ id: 30, status: 'ABANDONED' });
    await settle();
    expect(register()).toBeUndefined();
    const record30 = harness.fixture.debugElement.query(
      (node) => node.componentInstance instanceof PatientRecord,
    ).componentInstance as PatientRecord;
    expect(record30['current']()?.label).toBe('M54.5 Lumbago no especificado');
  });

  it('does not open a treatment of another patient', async () => {
    await open('/physio/patients/15/treatments/99');

    expect(element.textContent).toContain('El tratamiento es de otro paciente');
    expect(element.querySelector('a[mat-tab-link]')).toBeNull();
  });

  describe('reimbursement form (MEJ-21)', () => {
    const FORM_URL = '/api/patients/15/clinical-record/reimbursement-form';
    const original = { create: URL.createObjectURL, revoke: URL.revokeObjectURL };
    const createObjectURL = vi.fn(() => 'blob:http://localhost/hoja');

    /** The new tab: an empty page the record fills with the form, or closes if it fails. */
    function fakeTab() {
      return { opener: {} as unknown, location: { href: '' }, close: vi.fn() };
    }

    const printButton = () =>
      Array.from(element.querySelectorAll<HTMLButtonElement>('button')).find((button) =>
        button.textContent?.includes('Imprimir hoja de reembolso'),
      );

    beforeEach(() => {
      createObjectURL.mockClear();
      URL.createObjectURL = createObjectURL;
      URL.revokeObjectURL = vi.fn();
    });

    afterEach(() => {
      URL.createObjectURL = original.create;
      URL.revokeObjectURL = original.revoke;
      vi.restoreAllMocks();
    });

    it('opens the official form of the insurer in a new tab to print it', async () => {
      await open('/physio/patients/15/treatments/30');
      const tab = fakeTab();
      const windowOpen = vi.spyOn(window, 'open').mockReturnValue(tab as unknown as Window);

      // Next to the name of the insurer
      const line = element.querySelector('.insurer-line');
      expect(line?.textContent).toContain('Aseguradora: BMI Igualas Médicas (Corporativo)');
      expect(line?.querySelector('button')?.textContent).toContain('Imprimir hoja de reembolso');

      printButton()?.click();
      await settle();

      // The tab opens during the click (no popup blocker), without a way back to the record
      expect(windowOpen).toHaveBeenCalledWith('', '_blank');
      expect(tab.opener).toBeNull();
      expect(printButton()?.disabled).toBe(true);
      const request = backend.expectOne(FORM_URL);
      expect(request.request.responseType).toBe('blob');
      request.flush(new Blob(['%PDF-1.7'], { type: 'application/pdf' }));
      await settle();

      expect(createObjectURL).toHaveBeenCalledTimes(1);
      const [shown] = createObjectURL.mock.calls[0] as unknown as [Blob];
      expect(shown.type).toBe('application/pdf');
      expect(tab.location.href).toBe('blob:http://localhost/hoja');
      expect(tab.close).not.toHaveBeenCalled();
      expect(printButton()?.disabled).toBe(false);
    });

    it('closes the tab and shows the message of the API when the form is not available', async () => {
      await open('/physio/patients/15/treatments/30');
      const tab = fakeTab();
      vi.spyOn(window, 'open').mockReturnValue(tab as unknown as Window);
      const snackBar = vi.spyOn(TestBed.inject(MatSnackBar), 'open');

      printButton()?.click();
      await settle();
      const detail = 'No hay una hoja de reembolso disponible para la aseguradora de este paciente.';
      backend
        .expectOne(FORM_URL)
        .flush(new Blob([JSON.stringify({ detail })], { type: 'application/problem+json' }), {
          status: 404,
          statusText: 'Not Found',
        });
      await vi.waitFor(() => expect(snackBar).toHaveBeenCalled());

      expect(tab.close).toHaveBeenCalled();
      expect(snackBar).toHaveBeenCalledWith(detail, 'Cerrar', { duration: 6000 });
      expect(createObjectURL).not.toHaveBeenCalled();
    });

    it('asks to allow the new tab when the browser blocks it, without asking for the form', async () => {
      await open('/physio/patients/15/treatments/30');
      vi.spyOn(window, 'open').mockReturnValue(null);
      const snackBar = vi.spyOn(TestBed.inject(MatSnackBar), 'open');

      printButton()?.click();
      await settle();

      expect(snackBar.mock.calls[0][0]).toContain('El navegador bloqueó la pestaña nueva');
      backend.expectNone(FORM_URL);
    });

    it('says that Saludsa handles the reimbursement online', async () => {
      await open('/physio/patients/15/treatments/30', {
        healthInsurer: 'Saludsa',
        reimbursement: 'ONLINE',
      });

      expect(element.querySelector('.insurer-line')?.textContent).toContain(
        'Esta aseguradora gestiona el reembolso en línea.',
      );
      expect(REIMBURSEMENT_NOTES.ONLINE).toBe('Esta aseguradora gestiona el reembolso en línea.');
      expect(printButton()).toBeUndefined();
    });

    it('says that the patient asks another insurer for its form', async () => {
      await open('/physio/patients/15/treatments/30', {
        healthInsurer: 'Aseguradora de Prueba',
        reimbursement: 'FROM_INSURER',
      });

      expect(element.querySelector('.reimbursement-note')?.textContent).toBe(
        'Formulario no disponible: el paciente lo solicita a su aseguradora.',
      );
      expect(printButton()).toBeUndefined();
    });

    it('shows nothing about the reimbursement while the insurer is to be recorded', async () => {
      await open('/physio/patients/15/treatments/30', { healthInsurer: null, reimbursement: null });

      expect(element.querySelector('.insurer')?.textContent).toContain(
        'Aseguradora: por registrar en recepción',
      );
      expect(element.querySelector('.reimbursement-note')).toBeNull();
      expect(printButton()).toBeUndefined();
    });

    it('shows nothing about the insurer or the reimbursement without insurance', async () => {
      await open('/physio/patients/15/treatments/30', {
        hasHealthInsurance: false,
        healthInsurer: null,
        reimbursement: null,
      });

      expect(element.querySelector('.insurer-line')).toBeNull();
      expect(printButton()).toBeUndefined();
    });
  });
});
