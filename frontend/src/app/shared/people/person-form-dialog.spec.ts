import { provideHttpClient } from '@angular/common/http';
import { HttpTestingController, provideHttpClientTesting } from '@angular/common/http/testing';
import { ComponentFixture, TestBed } from '@angular/core/testing';
import { MAT_DIALOG_DATA, MatDialogRef } from '@angular/material/dialog';
import { provideRouter } from '@angular/router';
import { provideEcDates } from '../forms/ec-date-adapter';
import { FAKE_LOCATIONS, fakePatient, legacyAddress } from './patient-testing';
import { PersonMatch } from './people-api';
import { fakeAccount, fakeMatch, fakeStaff, legacyStaff } from './people-testing';
import { PersonFormDialog } from './person-form-dialog';

describe('PersonFormDialog (MEJ-03, MEJ-02, MEJ-05)', () => {
  let fixture: ComponentFixture<PersonFormDialog>;
  let element: HTMLElement;
  let backend: HttpTestingController;
  const dialogRef = { close: vi.fn() };

  const component = () => fixture.componentInstance as unknown as Record<string, any>;
  const errors = () =>
    Array.from(element.querySelectorAll('mat-error'))
      .map((error) => error.textContent?.trim())
      .filter(Boolean);
  const selectedStep = () => component()['selectedIndex']() as number;
  const button = (selector: string) => element.querySelector<HTMLButtonElement>(selector)!;
  const stepContent = () =>
    element.querySelector('.mat-horizontal-stepper-content-current') as HTMLElement;
  const stepLabels = () =>
    Array.from(element.querySelectorAll('.mat-step-label')).map((label) =>
      label.textContent?.trim(),
    );
  /** Real time: fake timers would also stop the change detection of the zoneless application. */
  const pause = () => new Promise((resolve) => setTimeout(resolve, 350));

  async function create(data: unknown = null): Promise<void> {
    TestBed.configureTestingModule({
      providers: [
        provideHttpClient(),
        provideHttpClientTesting(),
        provideRouter([]),
        ...provideEcDates(),
        { provide: MatDialogRef, useValue: dialogRef },
        { provide: MAT_DIALOG_DATA, useValue: data },
      ],
    });
    backend = TestBed.inject(HttpTestingController);
    fixture = TestBed.createComponent(PersonFormDialog);
    element = fixture.nativeElement as HTMLElement;
    await fixture.whenStable();
    backend.expectOne('/api/catalogs/locations').flush(FAKE_LOCATIONS);
    await fixture.whenStable();
  }

  async function next(): Promise<void> {
    button('button.next').click();
    await fixture.whenStable();
  }

  async function type(selector: string, value: string): Promise<void> {
    const input = element.querySelector<HTMLInputElement>(selector)!;
    input.value = value;
    input.dispatchEvent(new Event('input'));
    input.dispatchEvent(new Event('blur'));
    await fixture.whenStable();
  }

  /** Step 0 of the staff: the role of the account. */
  async function chooseRole(role: string): Promise<void> {
    component()['kind'].controls.role.setValue(role);
    await fixture.whenStable();
    await next();
  }

  /** Answers the pending GET /api/people/matches of a lookup. */
  function answerMatches(
    param: 'nationalId' | 'email' | 'passportNumber',
    matches: PersonMatch[] = [],
  ) {
    const request = backend.expectOne(
      (r) => r.url === '/api/people/matches' && r.params.has(param),
    );
    request.flush(matches);
    return request;
  }

  /** National ID with a valid check digit that nobody has. */
  async function passIdentification(nationalId = '1710034065'): Promise<void> {
    await type('#person-national-id', nationalId);
    await pause();
    answerMatches('nationalId');
    await fixture.whenStable();
    await next();
  }

  /** Fills step 2; the email check answers with the given matches. */
  async function fillPersonal(emailMatches: PersonMatch[] = []): Promise<void> {
    component()['personal'].patchValue({
      firstName: '  juan   CARLOS ',
      lastName: 'PÉREZ de la torre',
      birthDate: '1996-03-15',
      sex: 'MALE',
      phone: '0987654321',
      email: 'Juan.Perez@correo.ec',
    });
    component()['personal'].controls.address.patchValue({
      provinceCode: '17',
      cantonCode: '1701',
      parishCode: '170156',
      mainStreet: 'Av. Ilaló',
      streetNumber: 'N12-34',
      crossStreet: 'Río Pita',
      reference: 'Frente al parque central',
    });
    await pause();
    answerMatches('email', emailMatches);
    await fixture.whenStable();
  }

  function fillAdmission(): void {
    component()['admission'].patchValue({
      occupation: 'ENGINEER_OR_ARCHITECT',
      educationLevel: 'Superior',
      hasHealthInsurance: false,
    });
  }

  beforeEach(() => dialogRef.close.mockReset());
  afterEach(() => backend.verify());

  describe('registration of each side (MEJ-05)', () => {
    it('registers a patient directly, from the identification and without the type step', async () => {
      await create({ type: 'PATIENT' });

      expect(element.querySelector('.title')?.textContent).toContain('Registrar paciente');
      expect(element.querySelector('.subtitle')?.textContent).toContain('Paciente');
      expect(stepLabels()).toEqual([
        'Identificación',
        'Datos personales y contacto',
        'Datos de admisión',
        'Revisión',
      ]);
      expect(element.querySelector('app-person-kind-step')).toBeNull();
      expect(errors()).toEqual([]);
    });

    it('asks the staff only for the role, never whether it is a patient', async () => {
      await create({ type: 'STAFF' });

      expect(element.querySelector('.title')?.textContent).toContain('Registrar personal');
      expect(stepLabels()).toEqual([
        'Rol',
        'Identificación',
        'Datos personales y contacto',
        'Revisión',
      ]);
      expect(stepContent().textContent).not.toContain('Paciente');
      expect(element.querySelector('.choice-error')).toBeNull();

      await next();
      expect(selectedStep()).toBe(0);
      expect(stepContent().textContent).toContain('Seleccione el rol.');

      const roles = Array.from(stepContent().querySelectorAll('.role-choice button')).map((b) =>
        b.textContent?.trim(),
      );
      expect(roles).toEqual(['Fisioterapeuta', 'Recepción', 'Dirección operativa']);
      (stepContent().querySelectorAll('.role-choice button')[1] as HTMLButtonElement).click();
      await fixture.whenStable();
      expect(element.querySelector('.subtitle')?.textContent).toContain('Personal · Recepción');
      await next();
      expect(selectedStep()).toBe(1);
    });
  });
  describe('patient', () => {
    // MEJ-05: the reception registers patients directly, without the type step
    beforeEach(async () => create({ type: 'PATIENT' }));

    it('does not move on with an invalid step and only then shows its errors', async () => {
      expect(errors()).toEqual([]);
      await next();

      expect(selectedStep()).toBe(0);
      expect(errors()).toEqual(['Ingrese la cédula.']);
    });

    it('validates the national ID while typing and shows the medical record number live', async () => {
      await type('#person-national-id', '1710034066');

      expect(errors()).toContain('El dígito verificador de la cédula no es correcto.');
      expect(element.querySelector<HTMLInputElement>('.record-number')?.value).toBe('1710034066');
      backend.expectNone((request) => request.url === '/api/people/matches');
    });

    it('warns in step 1 when a staff member already has the national ID, without opening its record', async () => {
      await type('#person-national-id', '1710034065');
      await pause();
      const lookup = answerMatches('nationalId', [
        fakeMatch({ type: 'STAFF', id: 4, fullName: 'Valeria Andrade Mora' }),
      ]);
      expect(lookup.request.params.get('nationalId')).toBe('1710034065');
      await fixture.whenStable();

      const notice = element.querySelector('.duplicate');
      expect(notice?.textContent).toContain(
        'Ya existe un miembro del personal registrado con esta cédula: Valeria Andrade Mora',
      );
      // MEJ-05: the staff record belongs to the operations director
      expect(notice?.textContent).toContain('Su registro lo administra la dirección operativa.');
      expect(notice?.querySelector('a')).toBeNull();
      await next();
      expect(selectedStep()).toBe(0);
    });

    it('links to the existing patient and moves on when nobody has the national ID', async () => {
      await type('#person-national-id', '1710034065');
      await pause();
      answerMatches('nationalId', [fakeMatch()]);
      await fixture.whenStable();
      expect(element.querySelector('.duplicate a')?.getAttribute('href')).toBe(
        '/admin/patients/15',
      );

      await type('#person-national-id', '1702000165');
      await pause();
      answerMatches('nationalId');
      await fixture.whenStable();
      expect(element.querySelector('.duplicate')).toBeNull();
      await next();
      expect(selectedStep()).toBe(1);
    });

    it('waits for the check of the national ID when "Siguiente" is pressed at once, and moves on by itself (RHE-61)', async () => {
      await type('#person-national-id', '1710034065');
      await next();

      expect(selectedStep()).toBe(0);
      expect(button('button.next').textContent).toContain('Comprobando…');
      expect(button('button.next').getAttribute('aria-disabled')).toBe('true');
      expect(element.querySelector('.actions [role="status"]')?.textContent).toContain(
        'El formulario avanza al terminar.',
      );

      await pause();
      answerMatches('nationalId');
      await fixture.whenStable();
      expect(selectedStep()).toBe(1);
      expect(button('button.next').textContent).toContain('Siguiente');
      expect(element.querySelector('.actions [role="status"]')?.textContent).toBe('');
    });

    it('stays with the usual notice when the check it waited for finds a duplicate (RHE-61)', async () => {
      await type('#person-national-id', '1710034065');
      await next();
      await pause();
      answerMatches('nationalId', [fakeMatch()]);
      await fixture.whenStable();

      expect(selectedStep()).toBe(0);
      expect(element.querySelector('.duplicate')?.textContent).toContain(
        'Ya existe un paciente registrado con esta cédula',
      );
      expect(errors()).toContain('La cédula ya está registrada.');
      expect(button('button.next').textContent).toContain('Siguiente');
    });

    it('does not move on by itself if the national ID changes while it waits (RHE-61)', async () => {
      await type('#person-national-id', '1710034065');
      await next();
      await type('#person-national-id', '1702000165');
      expect(button('button.next').textContent).toContain('Siguiente');

      await pause();
      answerMatches('nationalId');
      await fixture.whenStable();
      expect(selectedStep()).toBe(0);
    });

    it('also waits for the check of the email (RHE-61)', async () => {
      await passIdentification();
      await fillPersonal();
      await type('#person-email', 'otra.persona@correo.ec');
      await next();
      expect(selectedStep()).toBe(1);

      await pause();
      answerMatches('email');
      await fixture.whenStable();
      expect(selectedStep()).toBe(2);
    });

    it('reads the birth date as dd/mm/aaaa, shows the age and rejects dates that do not exist', async () => {
      await passIdentification();
      const birthDate = component()['personal'].controls.birthDate;

      await type('#person-birth-date', '15/03/1996');
      expect(birthDate.value).toBe('1996-03-15');
      expect(element.querySelector('.age-value')?.textContent).toMatch(/\d+ años/);

      await type('#person-birth-date', '31/02/2026');
      expect(birthDate.hasError('invalidDate')).toBe(true);
      expect(errors()).toContain('Ingrese una fecha válida en formato dd/mm/aaaa.');
    });

    it('checks the names, the age and the email with the messages of the API (MEJ-14)', async () => {
      await passIdentification();

      await type('#person-first-name', 'J');
      await type('#person-last-name', 'Pérez 2');
      await type('#person-birth-date', '01/01/1900');
      component()['personal'].controls.email.setValue('rosa@correo');
      component()['personal'].controls.email.markAsTouched();
      await fixture.whenStable();

      expect(errors()).toEqual(
        expect.arrayContaining([
          'Escriba entre 2 y 50 caracteres.',
          "Use solo letras, espacios, apóstrofo (') o guion (-).",
          'La edad no puede ser mayor de 100 años. Revise la fecha de nacimiento.',
          'Ingrese un correo válido, por ejemplo nombre@dominio.com.',
        ]),
      );
      backend.expectNone((request) => request.params.has('email'));
    });

    it('limits the admission date to the last 5 days (MEJ-14)', async () => {
      const admission = component()['admission'].controls.admissionDate;
      const today = component()['today'] as string;
      const sixDaysAgo = new Date(`${today}T12:00:00Z`);
      sixDaysAgo.setUTCDate(sixDaysAgo.getUTCDate() - 6);

      admission.setValue(sixDaysAgo.toISOString().slice(0, 10));
      expect(admission.errors).toEqual({ tooOld: true });
      admission.setValue(today);
      expect(admission.valid).toBe(true);
    });

    it('asks "¿Cuál?" for the occupation "Otra" and sends its text (MEJ-14)', async () => {
      await passIdentification();
      await fillPersonal();
      await next();
      fillAdmission();
      component()['admission'].controls.occupation.setValue('OTHER');
      await fixture.whenStable();

      expect(element.querySelector('#occupation-other-field')).not.toBeNull();
      await next();
      expect(selectedStep()).toBe(2);
      expect(errors()).toContain('Escriba la ocupación (de 2 a 60 caracteres).');

      await type('#occupation-other-field', '  Diseñadora   gráfica ');
      await next();
      expect(selectedStep()).toBe(3);
      expect(stepContent().textContent).toContain('Diseñadora gráfica');

      button('button.submit').click();
      await fixture.whenStable();
      const request = backend.expectOne('/api/patients');
      expect(request.request.body).toEqual(
        expect.objectContaining({ occupation: 'OTHER', occupationOther: 'Diseñadora gráfica' }),
      );
      request.flush(fakePatient(7));
    });

    it('validates the phone with the same message as the API', async () => {
      await passIdentification();

      await type('#person-phone', '+593 98 765 4321');

      expect(errors()).toContain(
        'Ingrese un celular (09XXXXXXXX) o un teléfono fijo con código de provincia',
      );
    });

    it('fills the canton list from the chosen province and clears it on change', async () => {
      await passIdentification();
      const address = component()['personal'].controls.address;

      address.controls.provinceCode.setValue('17');
      address.controls.cantonCode.setValue('1701');
      address.controls.provinceCode.setValue('09');
      await fixture.whenStable();

      expect(address.controls.cantonCode.value).toBe('');
    });

    it('only warns when other patients share the email, and still moves on', async () => {
      await passIdentification();
      await fillPersonal([
        fakeMatch({ id: 20, fullName: 'Rosa Elena Ortiz Vega', field: 'email' }),
      ]);

      expect(stepContent().querySelector('.shared-email')?.textContent).toContain(
        'Otro paciente usa este correo: Rosa Elena Ortiz Vega',
      );
      expect(component()['personal'].controls.email.valid).toBe(true);
      await next();
      expect(selectedStep()).toBe(2);
    });

    it('stops at the email of a staff member', async () => {
      await passIdentification();
      await fillPersonal([
        fakeMatch({ type: 'STAFF', id: 4, fullName: 'Valeria Andrade Mora', field: 'email' }),
      ]);

      expect(stepContent().querySelector('.email-owner')?.textContent).toContain(
        'Este correo ya es de un miembro del personal: Valeria Andrade Mora',
      );
      await next();
      expect(selectedStep()).toBe(1);
      expect(errors()).toContain('El correo ya está registrado.');
    });

    it('answers the health insurance with Sí or No and asks for it before moving on', async () => {
      await passIdentification();
      await fillPersonal();
      await next();
      expect(selectedStep()).toBe(2);

      component()['admission'].patchValue({
        occupation: 'ENGINEER_OR_ARCHITECT',
        educationLevel: 'Superior',
      });
      await next();
      expect(selectedStep()).toBe(2);
      expect(stepContent().textContent).toContain('Indique si tiene seguro de salud.');
    });

    it('asks the insurer with Sí, "¿Cuál?" for "Otra" and the plan for BMI, and sends them (MEJ-17)', async () => {
      await passIdentification();
      await fillPersonal();
      await next();
      fillAdmission();
      const admission = component()['admission'];
      expect(element.querySelector('#health-insurer-field')).toBeNull();

      admission.controls.hasHealthInsurance.setValue(true);
      await fixture.whenStable();
      expect(element.querySelector('#health-insurer-field')).not.toBeNull();
      await next();
      expect(selectedStep()).toBe(2);
      expect(errors()).toContain('Elija la aseguradora o la compañía de medicina prepagada.');

      admission.controls.healthInsurer.setValue('BMI_IGUALAS');
      await fixture.whenStable();
      expect(element.querySelector('#health-plan-type-field')).not.toBeNull();
      expect(element.querySelector('#health-insurer-other-field')).toBeNull();
      await next();
      expect(selectedStep()).toBe(2);
      expect(errors()).toContain(
        'Elija el tipo de plan de BMI Igualas Médicas: Individual o Corporativo.',
      );

      admission.controls.healthInsurer.setValue('OTHER');
      await fixture.whenStable();
      expect(element.querySelector('#health-plan-type-field')).toBeNull();
      await type('#health-insurer-other-field', 'X');
      await next();
      expect(selectedStep()).toBe(2);
      expect(errors()).toContain('Escriba la aseguradora (de 2 a 60 caracteres).');

      await type('#health-insurer-other-field', '  Seguros   del Sur ');
      await next();
      expect(selectedStep()).toBe(3);
      expect(stepContent().textContent).toMatch(/Aseguradora\s*Seguros del Sur/);

      button('button.submit').click();
      await fixture.whenStable();
      const request = backend.expectOne('/api/patients');
      expect(request.request.body).toEqual(
        expect.objectContaining({
          hasHealthInsurance: true,
          healthInsurer: 'OTHER',
          healthInsurerOther: 'Seguros del Sur',
          healthPlanType: null,
        }),
      );
      request.flush(fakePatient(7));
    });

    it('sends BMI Igualas Médicas with its plan and nothing of the insurer when the answer turns to No (MEJ-17)', async () => {
      await passIdentification();
      await fillPersonal();
      await next();
      fillAdmission();
      const admission = component()['admission'];
      admission.patchValue({
        hasHealthInsurance: true,
        healthInsurer: 'BMI_IGUALAS',
        healthPlanType: 'CORPORATE',
      });
      await next();
      expect(stepContent().textContent).toMatch(
        /Aseguradora\s*BMI Igualas Médicas \(Corporativo\)/,
      );

      component()['goTo']('admission');
      await fixture.whenStable();
      admission.controls.hasHealthInsurance.setValue(false);
      await next();
      expect(selectedStep()).toBe(3);
      expect(stepContent().textContent).not.toContain('Aseguradora');

      button('button.submit').click();
      await fixture.whenStable();
      const request = backend.expectOne('/api/patients');
      expect(request.request.body).toEqual(
        expect.objectContaining({
          hasHealthInsurance: false,
          healthInsurer: null,
          healthInsurerOther: null,
          healthPlanType: null,
        }),
      );
      request.flush(fakePatient(7));
    });

    it('reviews every value with "Editar" per section and registers the patient', async () => {
      await passIdentification();
      await fillPersonal();
      await next();
      fillAdmission();
      await next();
      expect(selectedStep()).toBe(3);

      const review = stepContent().textContent ?? '';
      expect(review).toContain('1710034065');
      expect(review).toContain('Pérez de la Torre');
      expect(review).toContain(
        'Av. Ilaló N12-34 y Río Pita, Conocoto, Distrito Metropolitano de Quito, Pichincha. Referencia: Frente al parque central',
      );
      expect(review).toMatch(/Seguro de salud\s*No/);
      expect(stepContent().querySelectorAll('button.edit')).toHaveLength(3);

      button('button.submit').click();
      await fixture.whenStable();
      const request = backend.expectOne('/api/patients');
      expect(request.request.method).toBe('POST');
      expect(request.request.body).toEqual(
        expect.objectContaining({
          identificationType: 'NATIONAL_ID',
          nationalId: '1710034065',
          passportCountry: null,
          passportNumber: null,
          firstName: 'Juan Carlos',
          lastName: 'Pérez de la Torre',
          email: 'juan.perez@correo.ec',
          occupation: 'ENGINEER_OR_ARCHITECT',
          occupationOther: null,
          hasHealthInsurance: false,
          legalRepresentative: null,
        }),
      );
      const created = fakePatient(7);
      request.flush(created);
      expect(dialogRef.close).toHaveBeenCalledWith({ type: 'PATIENT', patient: created });
    });

    it('goes back to step 1 when the server says the national ID is taken', async () => {
      await passIdentification();
      await fillPersonal();
      await next();
      fillAdmission();
      await next();

      button('button.submit').click();
      await fixture.whenStable();
      backend.expectOne('/api/patients').flush(
        {
          status: 409,
          detail: 'Esta cédula pertenece a un miembro del personal registrado.',
          existingStaffId: 4,
          field: 'nationalId',
        },
        { status: 409, statusText: 'Conflict' },
      );
      await fixture.whenStable();

      expect(selectedStep()).toBe(0);
      expect(element.querySelector('.duplicate')?.textContent).toContain(
        'Su registro lo administra la dirección operativa.',
      );
      expect(element.querySelector('.duplicate a')).toBeNull();
    });

    it('announces the consent code instead of asking for signatures (MEJ-16)', async () => {
      await passIdentification();
      await fillPersonal();
      await next();
      fillAdmission();
      await next();

      const review = stepContent().textContent ?? '';
      expect(review).toContain(
        'Al registrar se enviará a juan.perez@correo.ec un solo correo con un código de un solo uso para que el paciente acepte',
      );
      expect(review).toContain('Consentimiento pendiente');
      expect(element.querySelector('.consent-check')).toBeNull();

      button('button.submit').click();
      await fixture.whenStable();
      const request = backend.expectOne('/api/patients');
      expect(request.request.body).not.toHaveProperty('dataProcessingConsentVersion');
      expect(request.request.body).not.toHaveProperty('emailCommunicationsConsentVersion');
      request.flush(fakePatient(8));
    });

    it('registers a patient without email, who signs its consent on paper (MEJ-16, D22)', async () => {
      await passIdentification();
      await fillPersonal();
      component()['personal'].controls.email.setValue('');
      await fixture.whenStable();
      await next();
      expect(selectedStep()).toBe(2);
      fillAdmission();
      await next();

      const review = stepContent().textContent ?? '';
      expect(review).toContain('Sin correo');
      expect(review).toContain('El paciente no tiene correo: después de registrarlo, registre en su ficha');

      button('button.submit').click();
      await fixture.whenStable();
      const request = backend.expectOne('/api/patients');
      expect(request.request.body).toEqual(expect.objectContaining({ email: null }));
      request.flush(fakePatient(9));
    });

    it('asks for the legal representative of a patient under 15 and sends it (MEJ-16, LOPDP art. 21)', async () => {
      await passIdentification();
      await fillPersonal();
      expect(element.querySelector('#representative-title')).toBeNull();
      component()['personal'].controls.birthDate.setValue('2018-06-01');
      await fixture.whenStable();
      await next();
      expect(selectedStep()).toBe(2);
      fillAdmission();
      await fixture.whenStable();
      expect(element.querySelector('#representative-title')?.textContent).toContain(
        'Representante legal',
      );

      await next();
      expect(selectedStep()).toBe(2);

      component()['representative'].patchValue({
        firstName: ' rosa ',
        lastName: 'VEGA',
        nationalId: '1710034065',
        relationship: 'MOTHER',
      });
      await fixture.whenStable();
      await next();
      expect(selectedStep()).toBe(3);
      const review = stepContent().textContent ?? '';
      expect(review).toMatch(/Representante legal\s*Rosa Vega · Cédula 1710034065 · Madre/);
      expect(review).toContain('para que su representante acepte');

      button('button.submit').click();
      await fixture.whenStable();
      const request = backend.expectOne('/api/patients');
      expect(request.request.body).toEqual(
        expect.objectContaining({
          legalRepresentative: {
            firstName: 'Rosa',
            lastName: 'Vega',
            identificationType: 'NATIONAL_ID',
            nationalId: '1710034065',
            passportCountry: null,
            passportNumber: null,
            relationship: 'MOTHER',
          },
        }),
      );
      request.flush(fakePatient(10));
    });
  });

  describe('passport (MEJ-15)', () => {
    beforeEach(async () => create({ type: 'PATIENT' }));

    async function choosePassport(): Promise<void> {
      const toggles = element.querySelectorAll<HTMLButtonElement>('mat-button-toggle button');
      toggles[1].click();
      await fixture.whenStable();
    }

    /** Colombia and a passport number nobody has. */
    async function passPassport(number = 'ab123456'): Promise<void> {
      component()['identification'].controls.passportCountry.setValue('COL');
      await type('#person-passport-number', number);
      await pause();
      answerMatches('passportNumber');
      await fixture.whenStable();
      await next();
    }

    it('asks the country and the number instead of the national ID and validates them', async () => {
      await choosePassport();

      expect(element.querySelector('#person-national-id')).toBeNull();
      expect(element.querySelector('#person-passport-number')).not.toBeNull();
      expect(element.querySelector<HTMLInputElement>('.record-number')?.placeholder).toBe(
        'Se asigna al registrar',
      );
      expect(stepContent().textContent).toContain('EXT y un número correlativo');

      await next();
      expect(selectedStep()).toBe(0);
      expect(errors()).toEqual([
        'Elija el país que emitió el pasaporte.',
        'Ingrese el número de pasaporte.',
      ]);

      component()['identification'].controls.passportCountry.setValue('COL');
      await type('#person-passport-number', 'AB12');
      expect(errors()).toContain(
        'El pasaporte debe tener de 5 a 20 letras o dígitos, sin espacios ni símbolos.',
      );
      backend.expectNone((request) => request.url === '/api/people/matches');
    });

    it('registers the patient with the passport in upper case and without a national ID', async () => {
      await choosePassport();
      await passPassport();
      expect(selectedStep()).toBe(1);
      await fillPersonal();
      await next();
      fillAdmission();
      await next();

      const review = stepContent().textContent ?? '';
      expect(review).toMatch(/Pasaporte\s*Colombia AB123456/);
      expect(review).toContain('EXT y un número correlativo, al registrar');

      button('button.submit').click();
      await fixture.whenStable();
      const request = backend.expectOne('/api/patients');
      expect(request.request.body).toEqual(
        expect.objectContaining({
          identificationType: 'PASSPORT',
          nationalId: null,
          passportCountry: 'COL',
          passportNumber: 'AB123456',
        }),
      );
      request.flush(fakePatient(7));
    });

    it('warns when another patient has the passport and lets the same number of another country through', async () => {
      await choosePassport();
      component()['identification'].controls.passportCountry.setValue('COL');
      await type('#person-passport-number', 'ab123456');
      await pause();
      const lookup = answerMatches('passportNumber', [
        fakeMatch({ field: 'passportNumber' }),
      ]);
      expect(lookup.request.params.get('passportCountry')).toBe('COL');
      expect(lookup.request.params.get('passportNumber')).toBe('AB123456');
      await fixture.whenStable();

      const notice = element.querySelector('.duplicate');
      expect(notice?.textContent).toContain('Ya existe un paciente registrado con este pasaporte');
      expect(notice?.querySelector('a')?.getAttribute('href')).toBe('/admin/patients/15');
      await next();
      expect(selectedStep()).toBe(0);

      component()['identification'].controls.passportCountry.setValue('VEN');
      await pause();
      answerMatches('passportNumber');
      await fixture.whenStable();
      expect(element.querySelector('.duplicate')).toBeNull();
      await next();
      expect(selectedStep()).toBe(1);
    });

    it('goes back to step 1 when the server says the passport is taken', async () => {
      await choosePassport();
      await passPassport();
      await fillPersonal();
      await next();
      fillAdmission();
      await next();

      button('button.submit').click();
      await fixture.whenStable();
      backend.expectOne('/api/patients').flush(
        {
          status: 409,
          detail: 'Este pasaporte ya está registrado para otro paciente.',
          existingPatientId: 15,
          field: 'passportNumber',
        },
        { status: 409, statusText: 'Conflict' },
      );
      await fixture.whenStable();

      expect(selectedStep()).toBe(0);
      expect(element.querySelector('.duplicate')?.textContent).toContain('este pasaporte');
      expect(element.querySelector('.duplicate a')?.getAttribute('href')).toBe(
        '/admin/patients/15',
      );
    });
  });

  describe('staff', () => {
    beforeEach(async () => {
      await create({ type: 'STAFF' });
      await chooseRole('PHYSIOTHERAPIST');
    });

    it('asks the national ID without a medical record number', () => {
      expect(selectedStep()).toBe(1);
      expect(element.querySelector('.record-number')).toBeNull();
    });

    it('asks a staff member for at least 18 years (MEJ-14)', async () => {
      await passIdentification();
      const birthDate = component()['personal'].controls.birthDate;
      const today = component()['today'] as string;
      const seventeen = `${Number(today.slice(0, 4)) - 17}${today.slice(4)}`;

      birthDate.setValue(seventeen);
      birthDate.markAsTouched();
      await fixture.whenStable();

      expect(birthDate.errors).toEqual({ tooYoung: true });
      expect(errors()).toContain('El personal debe tener al menos 18 años.');
    });

    it('stops at an email that a patient already uses', async () => {
      await passIdentification();
      await fillPersonal([
        fakeMatch({ id: 20, fullName: 'Rosa Elena Ortiz Vega', field: 'email' }),
      ]);

      expect(stepContent().querySelector('.email-owner')?.textContent).toContain(
        'Este correo ya es de un paciente: Rosa Elena Ortiz Vega',
      );
      await next();
      expect(selectedStep()).toBe(2);
    });

    it('reviews the role and registers the staff member with its account', async () => {
      await passIdentification();
      await fillPersonal();
      await next();
      expect(selectedStep()).toBe(3);

      const review = stepContent().textContent ?? '';
      expect(review).toMatch(/Rol\s*Fisioterapeuta/);
      expect(review).not.toContain('Datos de admisión');
      expect(stepContent().querySelector('.account-note')?.textContent).toContain(
        'se enviará a juan.perez@correo.ec el enlace para activarla',
      );

      button('button.submit').click();
      await fixture.whenStable();
      const request = backend.expectOne('/api/staff');
      expect(request.request.method).toBe('POST');
      expect(request.request.body).toEqual({
        role: 'PHYSIOTHERAPIST',
        nationalId: '1710034065',
        firstName: 'Juan Carlos',
        lastName: 'Pérez de la Torre',
        birthDate: '1996-03-15',
        sex: 'MALE',
        phone: '0987654321',
        email: 'juan.perez@correo.ec',
        address: {
          provinceCode: '17',
          cantonCode: '1701',
          parishCode: '170156',
          mainStreet: 'Av. Ilaló',
          streetNumber: 'N12-34',
          crossStreet: 'Río Pita',
          reference: 'Frente al parque central',
        },
      });
      const created = fakeStaff(9);
      request.flush(created);
      expect(dialogRef.close).toHaveBeenCalledWith({ type: 'STAFF', staff: created });
    });

    it('shows the 503 of the activation email in the dialog and goes back to the email when it is taken', async () => {
      await passIdentification();
      await fillPersonal();
      await next();

      button('button.submit').click();
      await fixture.whenStable();
      backend.expectOne('/api/staff').flush(
        {
          status: 503,
          detail: 'No se pudo enviar el correo de activación. Intente nuevamente en unos minutos.',
        },
        { status: 503, statusText: 'Service Unavailable' },
      );
      await fixture.whenStable();
      expect(element.querySelector('.error')?.textContent).toContain(
        'No se pudo enviar el correo de activación',
      );
      expect(dialogRef.close).not.toHaveBeenCalled();

      button('button.submit').click();
      await fixture.whenStable();
      backend.expectOne('/api/staff').flush(
        {
          status: 409,
          detail: 'Este correo pertenece a un paciente registrado.',
          existingPatientId: 20,
          field: 'email',
        },
        { status: 409, statusText: 'Conflict' },
      );
      await fixture.whenStable();
      expect(selectedStep()).toBe(2);
      // MEJ-05: the patient's record belongs to the reception
      expect(element.querySelector('.email-owner')?.textContent).toContain(
        'Su ficha la administra la recepción.',
      );
      expect(element.querySelector('.email-owner a')).toBeNull();
    });
  });

  describe('editing', () => {
    it('fills the patient steps, keeps the national ID read-only and warns about the data to complete', async () => {
      await create({
        patient: fakePatient(15, {
          phone: '+593 98 765 4321',
          address: legacyAddress('Calle Antigua N10-01, Quito'),
          needsCompletion: true,
        }),
      });

      expect(element.querySelector('.title')?.textContent).toContain('Editar paciente');
      expect(stepLabels()[0]).toBe('Identificación');
      expect(element.querySelector('.completion')?.textContent).toContain('datos por completar');
      expect(element.querySelector<HTMLInputElement>('#person-national-id')?.disabled).toBe(true);
      expect(errors()).toEqual([]);
      component()['goTo']('review');
      await fixture.whenStable();

      button('button.submit').click();
      await fixture.whenStable();
      backend.expectNone('/api/patients/15');
      expect(selectedStep()).toBe(1);
    });

    it('asks to choose again an occupation registered as free text (MEJ-14)', async () => {
      await create({
        patient: fakePatient(15, {
          occupation: 'Contadora',
          occupationCode: null,
          occupationOther: null,
          needsCompletion: true,
        }),
      });

      expect(component()['admission'].controls.occupation.value).toBeNull();
      component()['goTo']('review');
      await fixture.whenStable();
      button('button.submit').click();
      await fixture.whenStable();

      backend.expectNone('/api/patients/15');
      expect(selectedStep()).toBe(2);
      expect(errors()).toContain('Elija una ocupación de la lista.');
    });

    it('asks a patient with insurance registered before MEJ-17 to choose its insurer (MEJ-17)', async () => {
      await create({
        patient: fakePatient(15, {
          healthInsurer: null,
          healthInsurerName: null,
          needsCompletion: true,
        }),
      });

      expect(component()['admission'].controls.healthInsurer.enabled).toBe(true);
      component()['goTo']('review');
      await fixture.whenStable();
      button('button.submit').click();
      await fixture.whenStable();

      backend.expectNone('/api/patients/15');
      expect(selectedStep()).toBe(2);
      expect(errors()).toContain('Elija la aseguradora o la compañía de medicina prepagada.');
    });

    it('keeps the insurer and the plan of BMI of the patient when saving (MEJ-17)', async () => {
      await create({
        patient: fakePatient(15, {
          healthInsurer: 'BMI_IGUALAS',
          healthPlanType: 'INDIVIDUAL',
          healthInsurerName: 'BMI Igualas Médicas (Individual)',
        }),
      });

      component()['goTo']('review');
      await fixture.whenStable();
      expect(stepContent().textContent).toMatch(
        /Aseguradora\s*BMI Igualas Médicas \(Individual\)/,
      );
      button('button.submit').click();
      await fixture.whenStable();

      const request = backend.expectOne('/api/patients/15');
      expect(request.request.body).toEqual(
        expect.objectContaining({
          hasHealthInsurance: true,
          healthInsurer: 'BMI_IGUALAS',
          healthInsurerOther: null,
          healthPlanType: 'INDIVIDUAL',
        }),
      );
      request.flush(fakePatient(15));
    });

    it('saves a patient with PUT', async () => {
      await create({ patient: fakePatient(15) });

      component()['goTo']('review');
      await fixture.whenStable();
      button('button.submit').click();
      await fixture.whenStable();

      const request = backend.expectOne('/api/patients/15');
      expect(request.request.method).toBe('PUT');
      // MEJ-15: the registered national ID goes as it is; the server never changes it
      expect(request.request.body).toEqual(
        expect.objectContaining({
          identificationType: 'NATIONAL_ID',
          nationalId: '1710034065',
          passportCountry: null,
          passportNumber: null,
        }),
      );
      expect(element.querySelector('mat-button-toggle-group')?.textContent).toContain('Cédula');
      request.flush(fakePatient(15));
      expect(dialogRef.close).toHaveBeenCalledWith({ type: 'PATIENT', patient: fakePatient(15) });
    });

    it('lets a passport patient register its national ID once, keeping the medical record number (MEJ-15)', async () => {
      await create({
        patient: fakePatient(15, {
          identificationType: 'PASSPORT',
          nationalId: null,
          passportCountry: 'COL',
          passportNumber: 'ZZ0000001',
          identification: 'Pasaporte (Colombia) ZZ0000001',
          medicalRecordNumber: 'EXT0000001',
        }),
      });

      // The unchanged passport of the patient is not checked against the registry
      await pause();
      backend.expectNone((request) => request.url === '/api/people/matches');
      expect(element.querySelector<HTMLInputElement>('#person-passport-number')?.value).toBe(
        'ZZ0000001',
      );
      expect(element.querySelector<HTMLInputElement>('.record-number')?.value).toBe('EXT0000001');
      expect(stepContent().textContent).toContain('Puede actualizar el pasaporte renovado');

      element.querySelectorAll<HTMLButtonElement>('mat-button-toggle button')[0].click();
      await fixture.whenStable();
      expect(element.querySelector('.email-change')?.textContent).toContain(
        'no podrá volver al pasaporte',
      );
      await type('#person-national-id', '1702000165');
      await pause();
      answerMatches('nationalId');
      await fixture.whenStable();

      component()['goTo']('review');
      await fixture.whenStable();
      expect(stepContent().textContent).toMatch(/N\.º de historia clínica\s*EXT0000001/);
      button('button.submit').click();
      await fixture.whenStable();

      const request = backend.expectOne('/api/patients/15');
      expect(request.request.body).toEqual(
        expect.objectContaining({
          identificationType: 'NATIONAL_ID',
          nationalId: '1702000165',
          passportCountry: null,
          passportNumber: null,
        }),
      );
      request.flush(fakePatient(15));
    });

    it('explains what the account does with a new email', async () => {
      await create({
        patient: fakePatient(15, { portalAccount: fakeAccount({ status: 'ACTIVE' }) }),
      });

      component()['personal'].controls.email.setValue('nuevo@correo.ec');
      await pause();
      answerMatches('email');
      await fixture.whenStable();

      expect(element.querySelector('.email-change')?.textContent).toContain(
        'Se enviará un enlace de confirmación al nuevo correo y un aviso al correo anterior',
      );
    });

    it('points an inactive account to the registry before changing its email', async () => {
      await create({
        patient: fakePatient(15, { portalAccount: fakeAccount({ status: 'INACTIVE' }) }),
      });

      component()['personal'].controls.email.setValue('nuevo@correo.ec');
      await pause();
      answerMatches('email');
      await fixture.whenStable();

      const notice = element.querySelector('.email-change')?.textContent;
      expect(notice).toContain(
        'La cuenta está desactivada: actívela desde la columna Cuenta o desde la ficha antes de cambiar el correo.',
      );
      expect(notice).not.toContain('Gestión de Usuarios');
    });

    it('lets a staff record to be completed receive its national ID and saves it with PUT', async () => {
      await create({ staff: legacyStaff(5) });

      expect(element.querySelector('.subtitle')?.textContent).toContain(
        'Personal · Dirección operativa',
      );
      expect(element.querySelector('.completion')?.textContent).toContain(
        'Este registro tiene datos por completar',
      );
      const nationalId = element.querySelector<HTMLInputElement>('#person-national-id')!;
      expect(nationalId.disabled).toBe(false);
      expect(stepLabels()).toEqual(['Identificación', 'Datos personales y contacto', 'Revisión']);

      await type('#person-national-id', '1702000322');
      await pause();
      answerMatches('nationalId');
      component()['personal'].patchValue({
        lastName: 'Herrera Vásconez',
        birthDate: '1979-11-25',
        sex: 'FEMALE',
        phone: '022345201',
      });
      component()['personal'].controls.address.patchValue({
        provinceCode: '17',
        cantonCode: '1701',
        parishCode: '170112',
        mainStreet: 'Pasaje Ficticio',
        crossStreet: 'Calle de Prueba',
        reference: 'Frente a la plaza',
      });
      component()['goTo']('review');
      await fixture.whenStable();
      button('button.submit').click();
      await fixture.whenStable();

      const request = backend.expectOne('/api/staff/5');
      expect(request.request.method).toBe('PUT');
      expect(request.request.body.nationalId).toBe('1702000322');
      expect(request.request.body.role).toBeUndefined();
      request.flush(fakeStaff(5));
      expect(dialogRef.close).toHaveBeenCalled();
    });
  });
});
