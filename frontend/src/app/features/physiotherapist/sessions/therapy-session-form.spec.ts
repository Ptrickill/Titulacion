import { provideHttpClient } from '@angular/common/http';
import { HttpTestingController, provideHttpClientTesting } from '@angular/common/http/testing';
import { TestBed } from '@angular/core/testing';
import { MatSelect } from '@angular/material/select';
import { By } from '@angular/platform-browser';
import { provideRouter, Router } from '@angular/router';
import { RouterTestingHarness } from '@angular/router/testing';
import { logInForTest } from '../../../core/auth/auth-testing';
import { fakePatient } from '../../../shared/people/patient-testing';
import { fakeTreatment } from '../clinical-records/treatment-testing';
import { fakeCatalog, fakePainZone } from '../assessment/assessment-testing';
import { fakeSession, fakeSoap, pageOf } from './session-testing';
import { ACTIVITIES_OR_INTERVENTIONS, TherapySessionForm } from './therapy-session-form';
import { fakeReservation, fakeUnitSummary } from '../../../shared/equipment/equipment-testing';

describe('TherapySessionForm', () => {
  let harness: RouterTestingHarness;
  let backend: HttpTestingController;
  let component: TherapySessionForm;
  let element: HTMLElement;

  const form = () => component['form'];
  const readonlyValues = () =>
    Array.from(
      element.querySelectorAll<HTMLInputElement | HTMLTextAreaElement>(
        'input[readonly], textarea[readonly]',
      ),
    ).map((field) => field.value);
  const errors = () =>
    Array.from(element.querySelectorAll('mat-error')).map((error) => error.textContent?.trim());
  const submitButton = () =>
    Array.from(element.querySelectorAll('button')).find((b) => b.type === 'submit');

  async function settle(): Promise<void> {
    harness.detectChanges();
    await harness.fixture.whenStable();
  }

  async function openNew(
    treatmentStatus: 'ACTIVE' | 'COMPLETED' = 'ACTIVE',
    query = '',
  ): Promise<void> {
    harness = await RouterTestingHarness.create();
    component = await harness.navigateByUrl(
      `/physio/patients/15/treatments/30/sessions/new${query}`,
      TherapySessionForm,
    );
    element = harness.routeNativeElement as HTMLElement;
    backend.expectOne('/api/clinical-catalogs').flush(fakeCatalog());
    backend.expectOne('/api/physio/equipment-units').flush([fakeUnitSummary()]);
    // MEJ-12: the units reserved for the appointment the session comes from
    for (const reserved of backend.match((r) =>
      /\/api\/physio\/appointments\/\d+\/equipment-reservations/.test(r.url),
    )) {
      reserved.flush([fakeReservation({ appointmentId: 501 })]);
    }
    backend.expectOne('/api/patients/15').flush(fakePatient(15));
    backend.expectOne('/api/treatments/30').flush(fakeTreatment(30, { status: treatmentStatus }));
    const count = backend.expectOne((r) => r.url === '/api/treatments/30/therapy-sessions');
    expect(count.request.params.get('size')).toBe('1');
    count.flush(pageOf([fakeSession(90)], 3));
    await settle();
  }

  async function openEdit(responsibleId = 7, overrides = {}): Promise<void> {
    harness = await RouterTestingHarness.create();
    component = await harness.navigateByUrl(
      '/physio/patients/15/treatments/30/sessions/90/edit',
      TherapySessionForm,
    );
    element = harness.routeNativeElement as HTMLElement;
    backend.expectOne('/api/clinical-catalogs').flush(fakeCatalog());
    backend.expectOne('/api/physio/equipment-units').flush([fakeUnitSummary()]);
    backend.expectOne('/api/patients/15').flush(fakePatient(15));
    backend.expectOne('/api/treatments/30').flush(fakeTreatment(30));
    backend.expectOne('/api/therapy-sessions/90').flush(
      fakeSession(90, {
        sequenceNumber: 2,
        responsible: {
          id: responsibleId,
          fullName: responsibleId === 7 ? 'Lcda. Valeria Andrade' : 'Lcdo. Mateo Ríos',
        },
        ...overrides,
      }),
    );
    await settle();
  }

  async function submit(): Promise<void> {
    element.querySelector<HTMLFormElement>('form')!.dispatchEvent(new Event('submit'));
    await settle();
  }

  function fill(): void {
    form().patchValue({
      sessionType: ' Fisioterapia lumbar mecánica ',
      sessionDate: '2026-11-04',
      sessionTime: '22:59',
      painScore: 4,
      status: 'COMPLETED',
      progressStatus: 'IMPROVING',
      activitiesPerformed: 'Movilización lumbar',
      clinicalObservations: 'Buena tolerancia',
      patientInstructions: '   ',
    });
  }

  beforeEach(() => {
    TestBed.configureTestingModule({
      providers: [
        provideRouter([
          {
            path: 'physio/patients/:patientId/treatments/:treatmentId/sessions/new',
            component: TherapySessionForm,
          },
          {
            path: 'physio/patients/:patientId/treatments/:treatmentId/sessions/:sessionId/edit',
            component: TherapySessionForm,
          },
        ]),
        provideHttpClient(),
        provideHttpClientTesting(),
      ],
    });
    backend = TestBed.inject(HttpTestingController);
    logInForTest('PHYSIOTHERAPIST', 'Lcda. Valeria Andrade', 7);
  });

  afterEach(() => backend.verify());

  it('shows the patient, the next session number and the responsible as read-only', async () => {
    await openNew();

    expect(element.querySelector('h1')?.textContent).toContain('Registrar Sesión Terapéutica');
    expect(readonlyValues()).toEqual([
      'Juan Carlos Pérez Gómez (Cédula 1710034065) - Lumbago con ciática',
      'Sesión N.º 4',
      'Lcda. Valeria Andrade',
    ]);
    expect(element.textContent).toContain('Lo asigna el sistema al guardar.');
    expect(submitButton()?.textContent).toContain('Registrar sesión');
  });

  it('groups a completed session in the four SOAP blocks', async () => {
    await openNew();
    const headings = Array.from(element.querySelectorAll('h3')).map((h) => h.textContent?.trim());
    expect(headings).toEqual(['S Subjetivo', 'O Objetivo', 'A Análisis', 'P Plan']);
    expect(element.textContent).toContain('Comparado con la sesión anterior');
    expect(element.textContent).toContain('Tolerancia a la sesión');
    expect(element.querySelectorAll('mat-chip-option').length).toBe(
      fakeCatalog().interventions.length,
    );

    // A session that did not take place has no SOAP details: only S, A and P with its notes
    form().controls.status.setValue('NO_SHOW');
    await settle();
    expect(element.querySelector('#soap-o')).toBeNull();
    expect(element.textContent).not.toContain('Tolerancia a la sesión');
    expect(element.querySelector('mat-chip-option')).toBeNull();
  });

  it('validates the required fields in Spanish and sends nothing', async () => {
    await openNew();
    form().controls.sessionType.setValue('   ');

    await submit();

    expect(errors()).toEqual(
      expect.arrayContaining([
        'Ingrese el tipo de sesión.',
        'Seleccione la EVA de la sesión.',
        'Seleccione el estado de evolución.',
        'Ingrese las observaciones clínicas.',
      ]),
    );
    expect(element.textContent).toContain('Revise los campos marcados antes de guardar.');

    // Once the fields are fixed, the notice goes away
    fill();
    await settle();
    expect(element.textContent).not.toContain('Revise los campos marcados antes de guardar.');
  });

  it('needs the activities or the interventions applied', async () => {
    await openNew();
    vi.spyOn(TestBed.inject(Router), 'navigateByUrl').mockResolvedValue(true);
    fill();
    form().controls.activitiesPerformed.setValue('  ');

    await submit();
    expect(element.textContent).toContain(ACTIVITIES_OR_INTERVENTIONS);

    // With an intervention the activities are optional
    component['interventions'].set([{ intervention: 'MANUAL_THERAPY', durationMinutes: 20 }]);
    await submit();
    const request = backend.expectOne('/api/treatments/30/therapy-sessions');
    expect(request.request.body.activitiesPerformed).toBeNull();
    expect(request.request.body.interventions).toEqual([
      { intervention: 'MANUAL_THERAPY', durationMinutes: 20 },
    ]);
    request.flush(fakeSession(95));
    await settle();
  });

  it('sends the SOAP details of a completed session', async () => {
    await openNew();
    vi.spyOn(TestBed.inject(Router), 'navigateByUrl').mockResolvedValue(true);
    fill();
    component['comparison'].set('BETTER');
    component['tolerance'].set('FAIR');
    component['measurementRows'].set([
      { kind: 'ROM', code: 'KNEE_FLEXION', side: 'LEFT', value: 110 },
    ]);
    component['interventions'].set([{ intervention: 'TENS', durationMinutes: 10 }]);
    component['exerciseRows'].set([
      { exercise: 'QUADRICEPS_SET', sets: 3, repetitions: 10, timesPerDay: 2 },
    ]);
    await settle();
    expect(element.querySelectorAll('app-session-measurements .row').length).toBe(1);
    expect(element.querySelectorAll('app-session-exercises .row').length).toBe(1);

    await submit();

    const request = backend.expectOne('/api/treatments/30/therapy-sessions');
    expect(request.request.body).toEqual(
      expect.objectContaining({
        comparedToPrevious: 'BETTER',
        tolerance: 'FAIR',
        measurements: [{ kind: 'ROM', code: 'KNEE_FLEXION', side: 'LEFT', value: 110 }],
        interventions: [{ intervention: 'TENS', durationMinutes: 10 }],
        homeExercises: [{ exercise: 'QUADRICEPS_SET', sets: 3, repetitions: 10, timesPerDay: 2 }],
        appointmentId: null,
      }),
    );
    request.flush(fakeSession(95));
    await settle();
  });

  it('does not save an incomplete measurement or exercise', async () => {
    await openNew();
    fill();
    component['measurementRows'].set([{ kind: 'STRENGTH', code: '', side: 'NONE', value: null }]);
    await submit();
    expect(element.textContent).toContain(
      'Complete o quite las mediciones y los ejercicios incompletos.',
    );

    component['measurementRows'].set([]);
    component['exerciseRows'].set([
      { exercise: 'QUADRICEPS_SET', sets: 11, repetitions: 10, timesPerDay: 2 },
    ]);
    await submit();
    expect(element.textContent).toContain('Las series van de 1 a 10.');
  });

  // ----- MEJ-09 and MEJ-10 (D63): the pain map of a completed session -----

  it('starts the pain map from the last one of the treatment to adjust it', async () => {
    await openNew();
    vi.spyOn(TestBed.inject(Router), 'navigateByUrl').mockResolvedValue(true);
    fill();
    await settle();
    expect(element.textContent).toContain('Mapa del dolor (opcional)');
    expect(element.querySelector('app-pain-map-editor')).toBeNull();

    component['togglePainMap'](true);
    backend.expectOne('/api/treatments/30/body-chart').flush({
      treatmentId: 30,
      patientId: 15,
      active: true,
      points: [
        {
          label: 'Evaluación inicial',
          date: '2026-10-01',
          sessionId: null,
          sequenceNumber: null,
          zones: [],
        },
        {
          label: 'Sesión 2',
          date: '2026-10-20',
          sessionId: 88,
          sequenceNumber: 2,
          zones: [fakePainZone({ zone: 'LUMBAR_SPINE', intensity: 6 })],
        },
      ],
    });
    await settle();
    expect(element.textContent).toContain('Copiado del mapa de Sesión 2');

    element
      .querySelector<SVGPolygonElement>('polygon[data-zone="KNEE_FRONT_LEFT"]')!
      .dispatchEvent(new MouseEvent('click'));
    await settle();
    await submit();

    const request = backend.expectOne('/api/treatments/30/therapy-sessions');
    // In the order of the catalog: the copied zone and the one touched, with EVA 5 until it is changed
    expect(request.request.body.painMap).toEqual([
      fakePainZone({ zone: 'KNEE_FRONT_LEFT' }),
      fakePainZone({ zone: 'LUMBAR_SPINE', intensity: 6 }),
    ]);
    request.flush(fakeSession(95));
    await settle();
  });

  it('sends no pain map nor SOAP details for a session that did not take place', async () => {
    await openNew();
    vi.spyOn(TestBed.inject(Router), 'navigateByUrl').mockResolvedValue(true);
    fill();
    component['togglePainMap'](true);
    backend
      .expectOne('/api/treatments/30/body-chart')
      .flush({ treatmentId: 30, patientId: 15, active: true, points: [] });
    component['tolerance'].set('GOOD');
    form().controls.status.setValue('NO_SHOW');
    await settle();
    expect(element.textContent).not.toContain('Mapa del dolor (opcional)');

    await submit();
    const request = backend.expectOne('/api/treatments/30/therapy-sessions');
    expect(request.request.body.painMap).toBeNull();
    expect(request.request.body.tolerance).toBeNull();
    expect(request.request.body.interventions).toEqual([]);
    request.flush(fakeSession(95));
    await settle();
  });

  it('opens the correction with the pain map and the SOAP details that were recorded', async () => {
    await openEdit(7, { painMap: [fakePainZone({ intensity: 7 })], soap: fakeSoap() });

    expect(component['recordPainMap']()).toBe(true);
    expect(
      element.querySelector('polygon[data-zone="LUMBAR_SPINE"]')?.getAttribute('aria-label'),
    ).toBe('Columna lumbar (espalda), EVA 7');
    expect(component['comparison']()).toBe('BETTER');
    expect(component['interventions']()).toEqual([
      { intervention: 'MANUAL_THERAPY', durationMinutes: 15, equipmentUnitId: null },
    ]);
    expect(component['exerciseRows']()).toEqual([
      { exercise: 'QUADRICEPS_SET', sets: 3, repetitions: 10, timesPerDay: 2 },
    ]);
  });

  it('opens the correction with the material used (MEJ-18)', async () => {
    const soap = fakeSoap({
      interventions: [
        {
          code: 'STRENGTHENING',
          label: 'Fortalecimiento',
          durationMinutes: 20,
          materials: [
            { code: 'WEIGHTS', label: 'Pesas' },
            { code: 'ELASTIC_BAND', label: 'Banda elástica' },
          ],
        },
      ],
    });
    await openEdit(7, { soap });

    expect(component['interventions']()).toEqual([
      {
        intervention: 'STRENGTHENING',
        durationMinutes: 20,
        equipmentUnitId: null,
        materials: ['WEIGHTS', 'ELASTIC_BAND'],
      },
    ]);
    const material = harness.fixture.debugElement.query(
      By.css('mat-select[aria-label="Material usado en Fortalecimiento"]'),
    ).componentInstance as MatSelect;
    expect(material.value).toEqual(['WEIGHTS', 'ELASTIC_BAND']);
  });

  it('folds the pain map, the measurements and the home exercises of a correction with their summary', async () => {
    await openEdit(7, { painMap: [fakePainZone({ intensity: 7 })], soap: fakeSoap() });

    const panels = Array.from(element.querySelectorAll('mat-expansion-panel.fold-panel'));
    expect(
      panels.map((panel) => panel.querySelector('mat-panel-title')?.textContent?.trim()),
    ).toEqual(['1 zona con dolor', '1 medición', '1 ejercicio']);
    expect(panels[1].querySelector('mat-panel-description')?.textContent).toContain(
      'izquierdo 110°',
    );
    expect(panels[2].querySelector('mat-panel-description')?.textContent).toContain(
      'Contracción isométrica de cuádriceps 3 × 10, 2 al día',
    );
    expect(panels.every((panel) => !panel.classList.contains('mat-expanded'))).toBe(true);

    component['measurementRows'].set([]);
    await settle();
    expect(panels[1].querySelector('mat-panel-title')?.textContent?.trim()).toBe('Sin mediciones');
  });

  it('keeps the lists of a new session open, without panels', async () => {
    await openNew();

    expect(element.querySelector('mat-expansion-panel.fold-panel')).toBeNull();
  });

  it('does not accept a date after today', async () => {
    await openNew();
    fill();
    form().controls.sessionDate.setValue('2999-01-01');

    await submit();

    expect(errors()).toContain('La fecha no puede ser posterior a hoy.');
  });

  it('registers the session without a responsible nor a number and opens the list', async () => {
    await openNew();
    const navigate = vi.spyOn(TestBed.inject(Router), 'navigateByUrl').mockResolvedValue(true);
    fill();

    await submit();

    const request = backend.expectOne('/api/treatments/30/therapy-sessions');
    expect(request.request.method).toBe('POST');
    expect(request.request.body).toEqual({
      sessionDate: '2026-11-04',
      sessionTime: '22:59',
      sessionType: 'Fisioterapia lumbar mecánica',
      activitiesPerformed: 'Movilización lumbar',
      clinicalObservations: 'Buena tolerancia',
      patientInstructions: null,
      painScore: 4,
      progressStatus: 'IMPROVING',
      status: 'COMPLETED',
      painMap: null,
      comparedToPrevious: null,
      tolerance: null,
      measurements: [],
      interventions: [],
      homeExercises: [],
      appointmentId: null,
    });
    request.flush(fakeSession(95, { sequenceNumber: 4 }));
    await settle();

    expect(navigate).toHaveBeenCalledWith('/physio/patients/15/treatments/30/sessions');
  });

  it('registers the session of an appointment with its day and time and goes back to the agenda', async () => {
    await openNew('ACTIVE', '?appointment=501&date=2026-11-03&time=08:00');
    const navigate = vi.spyOn(TestBed.inject(Router), 'navigateByUrl').mockResolvedValue(true);
    expect(element.textContent).toContain('Sesión de la cita del 03/11/2026 a las 08:00');
    expect(form().controls.sessionDate.disabled).toBe(true);
    expect(form().controls.sessionTime.disabled).toBe(true);
    // The day and the time stay the appointment's: only the other fields are typed
    form().patchValue({
      sessionType: 'Fisioterapia lumbar mecánica',
      painScore: 4,
      status: 'COMPLETED',
      progressStatus: 'IMPROVING',
      activitiesPerformed: 'Movilización lumbar',
      clinicalObservations: 'Buena tolerancia',
    });

    await submit();

    const request = backend.expectOne('/api/treatments/30/therapy-sessions');
    expect(request.request.body).toEqual(
      expect.objectContaining({
        appointmentId: 501,
        sessionDate: '2026-11-03',
        sessionTime: '08:00',
      }),
    );
    request.flush(fakeSession(95, { appointmentId: 501 }));
    await settle();
    expect(navigate).toHaveBeenCalledWith('/physio/agenda');
  });

  it('shows the message of the server when the session is rejected', async () => {
    await openNew();
    fill();

    await submit();
    backend
      .expectOne('/api/treatments/30/therapy-sessions')
      .flush(
        { status: 422, detail: 'Solo se pueden registrar sesiones en un tratamiento activo.' },
        { status: 422, statusText: 'Unprocessable Content' },
      );
    await settle();

    expect(element.textContent).toContain(
      'Solo se pueden registrar sesiones en un tratamiento activo.',
    );
    expect(submitButton()?.disabled).toBe(false);
  });

  it('does not offer to register a session on a closed treatment', async () => {
    await openNew('COMPLETED');

    expect(element.querySelector('[role="alert"]')?.textContent).toContain(
      'El tratamiento no está activo',
    );
    expect(submitButton()).toBeUndefined();
    expect(form().disabled).toBe(true);
  });

  it('lets the author correct the session, keeping its number and responsible', async () => {
    await openEdit();
    vi.spyOn(TestBed.inject(Router), 'navigateByUrl').mockResolvedValue(true);

    expect(element.querySelector('h1')?.textContent).toContain('Corregir Sesión Terapéutica');
    expect(readonlyValues()).toEqual([
      'Juan Carlos Pérez Gómez (Cédula 1710034065) - Lumbago con ciática',
      'Sesión N.º 2',
      'Lcda. Valeria Andrade',
    ]);
    expect(form().getRawValue()).toEqual(
      expect.objectContaining({
        sessionTime: '09:30',
        painScore: 4,
        activitiesPerformed: 'Movilización lumbar y TENS 15 minutos',
      }),
    );

    form().controls.painScore.setValue(3);
    await submit();

    const request = backend.expectOne('/api/therapy-sessions/90');
    expect(request.request.method).toBe('PUT');
    expect(request.request.body).toEqual(
      expect.objectContaining({ painScore: 3, sessionTime: '09:30' }),
    );
    expect(request.request.body).not.toHaveProperty('responsibleId');
    expect(request.request.body).not.toHaveProperty('sequenceNumber');
    expect(request.request.body).not.toHaveProperty('appointmentId');
    request.flush(fakeSession(90, { sequenceNumber: 2, painScore: 3 }));
    await settle();
  });

  it('shows the session of another physiotherapist read-only', async () => {
    await openEdit(8);

    expect(element.querySelector('[role="alert"]')?.textContent).toContain(
      'Solo el fisioterapeuta que registró la sesión puede corregirla.',
    );
    expect(readonlyValues()).toContain('Lcdo. Mateo Ríos');
    expect(form().disabled).toBe(true);
    expect(submitButton()).toBeUndefined();
  });

  it('does not show a session of another treatment', async () => {
    harness = await RouterTestingHarness.create();
    await harness.navigateByUrl('/physio/patients/15/treatments/30/sessions/90/edit');
    element = harness.routeNativeElement as HTMLElement;
    backend.expectOne('/api/clinical-catalogs').flush(fakeCatalog());
    backend.expectOne('/api/physio/equipment-units').flush([fakeUnitSummary()]);
    backend.expectOne('/api/patients/15').flush(fakePatient(15));
    backend.expectOne('/api/treatments/30').flush(fakeTreatment(30));
    backend.expectOne('/api/therapy-sessions/90').flush(fakeSession(90, { treatmentId: 31 }));
    await settle();

    expect(element.textContent).toContain('La sesión no pertenece a este tratamiento.');
    expect(element.querySelector('form')).toBeNull();
  });
});
