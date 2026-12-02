import { provideHttpClient } from '@angular/common/http';
import { HttpTestingController, provideHttpClientTesting } from '@angular/common/http/testing';
import { ComponentFixture, TestBed } from '@angular/core/testing';
import { provideRouter } from '@angular/router';
import { logInForTest } from '../../../core/auth/auth-testing';
import {
  fakePhysioAgenda,
  fakePhysioAppointment,
} from '../../../shared/appointments/appointment-testing';
import { PhysioHome } from './physio-home';
import { PhysioHomeData } from './physio-home-api';

const TREATMENT = {
  patientId: 15,
  patientName: 'Rosa Ortiz',
  treatmentId: 30,
  diagnosisCode: 'M54.5',
  diagnosisDescription: 'Lumbago no especificado',
  status: 'ACTIVE' as const,
};

function home(overrides: Partial<PhysioHomeData> = {}): PhysioHomeData {
  return {
    pendingReassessments: [
      { treatment: TREATMENT, sinceLastAssessment: 6, every: 6, lastAssessedOn: '2026-10-01' },
    ],
    redFlags: [
      {
        treatment: { ...TREATMENT, patientId: 16, patientName: 'Luis Andrade', treatmentId: 31 },
        flags: [{ code: 'SADDLE_ANESTHESIA', label: 'Anestesia en silla de montar' }],
      },
    ],
    ...overrides,
  };
}

describe('PhysioHome (MEJ-10)', () => {
  let fixture: ComponentFixture<PhysioHome>;
  let backend: HttpTestingController;
  let element: HTMLElement;

  async function render(): Promise<void> {
    fixture = TestBed.createComponent(PhysioHome);
    element = fixture.nativeElement;
    fixture.detectChanges();
    TestBed.tick();
  }

  async function settle(): Promise<void> {
    fixture.detectChanges();
    await fixture.whenStable();
  }

  const links = (selector: string) =>
    Array.from(element.querySelectorAll<HTMLAnchorElement>(`${selector} a`)).map((a) => [
      a.textContent?.trim(),
      a.getAttribute('href'),
    ]);

  beforeEach(() => {
    TestBed.configureTestingModule({
      providers: [provideRouter([]), provideHttpClient(), provideHttpClientTesting()],
    });
    backend = TestBed.inject(HttpTestingController);
    logInForTest('PHYSIOTHERAPIST', 'Valeria Andrade', 7);
  });

  afterEach(() => backend.verify());

  it('shows the appointments of today with "Registrar sesión" from the appointment', async () => {
    await render();
    backend.expectOne('/api/physio/appointments').flush(
      fakePhysioAgenda({
        appointments: [
          fakePhysioAppointment(2, {
            start: '09:00',
            activeTreatmentId: 30,
            patientId: 15,
            canRegisterSession: true,
          }),
          fakePhysioAppointment(1, {
            type: 'INITIAL_ASSESSMENT',
            hasClinicalRecord: false,
            patientId: 77,
            patientName: 'Ana Mora',
          }),
          // Another day of the week is not today
          fakePhysioAppointment(3, { date: '2026-11-04' }),
        ],
      }),
    );
    backend.expectOne('/api/physio/home').flush(home());
    await settle();

    expect(element.querySelector('h1, h2')?.textContent).toContain('Hola, Valeria');
    const today = Array.from(element.querySelectorAll('.today li')).map(
      (li) => li.querySelector('.time')?.textContent,
    );
    expect(today).toEqual(['08:00', '09:00']);
    expect(links('.today')).toEqual([
      ['Crear historial', '/physio/patients/77/clinical-record/new'],
      [
        'Registrar sesión',
        '/physio/patients/15/treatments/30/sessions/new?appointment=2&date=2026-11-30&time=09:00',
      ],
      ['Expediente', '/physio/patients/15/treatments/30'],
    ]);
  });

  it('lists the reassessments due and the patients with red flags', async () => {
    await render();
    backend.expectOne('/api/physio/appointments').flush(fakePhysioAgenda());
    backend.expectOne('/api/physio/home').flush(home());
    await settle();

    const text = element.textContent?.replace(/\s+/g, ' ');
    expect(text).toContain('No tiene citas hoy.');
    expect(text).toContain('6 sesiones desde la última valoración');
    expect(text).toContain('Derivación médica sugerida: Anestesia en silla de montar');
    const all = links('section');
    expect(all).toContainEqual(['Reevaluar', '/physio/patients/15/treatments/30/reassessment']);
    expect(all).toContainEqual(['Valoración', '/physio/patients/16/treatments/31/assessment']);
    expect(links('nav.quick').map(([, href]) => href)).toEqual([
      '/physio/agenda',
      '/physio/agenda?tab=schedule',
      '/physio/patients',
    ]);
  });

  it('keeps each part apart: a failure of one never hides the others', async () => {
    await render();
    backend
      .expectOne('/api/physio/appointments')
      .flush({}, { status: 404, statusText: 'Not Found' });
    backend.expectOne('/api/physio/home').flush(home({ pendingReassessments: [], redFlags: [] }));
    await settle();

    expect(element.textContent).toContain('No se pudieron cargar sus citas.');
    expect(element.textContent).toContain(
      'Ningún tratamiento a su cargo necesita reevaluación hoy.',
    );
    expect(element.textContent).toContain('Ningún paciente en tratamiento tiene banderas rojas.');
  });
});
