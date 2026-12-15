import { provideHttpClient } from '@angular/common/http';
import { HttpTestingController, provideHttpClientTesting } from '@angular/common/http/testing';
import { ComponentFixture, TestBed } from '@angular/core/testing';
import { provideRouter } from '@angular/router';
import { logInForTest } from '../../core/auth/auth-testing';
import { Role } from '../../core/auth/role';
import { MyPersonalDataPage } from './my-personal-data-page';
import { FAKE_LOCATIONS } from './patient-testing';
import { PORTAL_PERSONAL_DATA_URL, STAFF_PERSONAL_DATA_URL } from './personal-data-api';

const ADDRESS = {
  provinceCode: '17',
  provinceName: 'Pichincha',
  cantonCode: '1701',
  cantonName: 'Distrito Metropolitano de Quito',
  parishCode: '170156',
  parishName: 'Conocoto',
  mainStreet: 'Av. Ilaló',
  streetNumber: 'N12-34',
  crossStreet: 'Río Pita',
  reference: 'Frente al parque',
  formatted: 'Av. Ilaló N12-34 y Río Pita, Conocoto',
  complete: true,
};

function patientData(overrides: Record<string, unknown> = {}) {
  return {
    identification: 'Cédula 1710034065',
    firstName: 'Rosa Elena',
    lastName: 'Ortiz Vega',
    birthDate: '1985-04-12',
    sex: 'FEMALE',
    hasHealthInsurance: true,
    healthInsurerName: 'Saludsa',
    accountStatus: 'ACTIVE',
    emailChangePending: false,
    phone: '0990000000',
    email: 'rosa@correo.ec',
    address: ADDRESS,
    occupation: 'TEACHER',
    occupationOther: null,
    educationLevel: 'Superior',
    ethnicSelfIdentification: null,
    religion: null,
    reviewedAt: null,
    reviewPending: true,
    editBlocked: null,
    ...overrides,
  };
}

function staffData(overrides: Record<string, unknown> = {}) {
  return {
    nationalId: null,
    firstName: 'Lucía',
    lastName: 'Mora Paz',
    birthDate: null,
    sex: null,
    role: 'PHYSIOTHERAPIST',
    accountStatus: 'ACTIVE',
    emailChangePending: false,
    phone: '0987654321',
    email: 'lucia@correo.ec',
    address: ADDRESS,
    reviewedAt: '2026-12-01T15:00:00Z',
    reviewPending: false,
    ...overrides,
  };
}

describe('MyPersonalDataPage (MEJ-20)', () => {
  let fixture: ComponentFixture<MyPersonalDataPage>;
  let element: HTMLElement;
  let backend: HttpTestingController;

  async function render(role: Role, url: string, data: object): Promise<void> {
    TestBed.configureTestingModule({
      providers: [provideHttpClient(), provideHttpClientTesting(), provideRouter([])],
    });
    backend = TestBed.inject(HttpTestingController);
    logInForTest(role);
    fixture = TestBed.createComponent(MyPersonalDataPage);
    element = fixture.nativeElement as HTMLElement;
    backend.expectOne(url).flush(data);
    await fixture.whenStable();
    backend.match('/api/catalogs/locations').forEach((request) => request.flush(FAKE_LOCATIONS));
    await fixture.whenStable();
  }

  async function type(selector: string, value: string): Promise<void> {
    const input = element.querySelector<HTMLInputElement>(selector)!;
    input.value = value;
    input.dispatchEvent(new Event('input'));
    input.dispatchEvent(new Event('blur'));
    await fixture.whenStable();
  }

  async function submit(): Promise<void> {
    element.querySelector<HTMLButtonElement>('button[type="submit"]')!.click();
    await fixture.whenStable();
  }

  const readOnly = () => element.querySelector('.read-only')?.textContent?.replace(/\s+/g, ' ');

  afterEach(() => {
    backend.verify();
    fixture.destroy();
  });

  it('shows the patient what only the reception changes and saves what it completes', async () => {
    await render('PATIENT', PORTAL_PERSONAL_DATA_URL, patientData());

    expect(readOnly()).toContain('Cédula 1710034065');
    expect(readOnly()).toContain('Rosa Elena');
    expect(readOnly()).toContain('12/04/1985');
    expect(readOnly()).toContain('Sí · Saludsa');
    expect(element.textContent).toContain('pida a la recepción de la clínica que lo corrija');
    expect(element.textContent).toContain('Aún no ha revisado sus datos');
    // The read-only data are not fields of the form
    expect(element.querySelector('form')?.textContent).not.toContain('Rosa Elena');
    expect(element.querySelector('#occupation-field')).not.toBeNull();
    expect(element.querySelector('#own-current-password')).toBeNull();

    await type('#own-phone', '0987001122');
    await submit();

    const request = backend.expectOne(PORTAL_PERSONAL_DATA_URL);
    expect(request.request.method).toBe('PUT');
    expect(request.request.body).toEqual({
      phone: '0987001122',
      email: 'rosa@correo.ec',
      address: {
        provinceCode: '17',
        cantonCode: '1701',
        parishCode: '170156',
        mainStreet: 'Av. Ilaló',
        streetNumber: 'N12-34',
        crossStreet: 'Río Pita',
        reference: 'Frente al parque',
      },
      occupation: 'TEACHER',
      occupationOther: null,
      educationLevel: 'Superior',
      ethnicSelfIdentification: null,
      religion: null,
    });
    request.flush(
      patientData({
        phone: '0987001122',
        reviewPending: false,
        reviewedAt: '2026-12-15T15:00:00Z',
      }),
    );
    await fixture.whenStable();

    expect(element.textContent).not.toContain('Aún no ha revisado sus datos');
    expect(element.textContent).toContain('Última revisión: 15 de diciembre de 2026');
    expect(document.body.textContent).toContain('Sus datos quedaron revisados.');
  });

  it('asks for the current password only when the email changes', async () => {
    await render('PATIENT', PORTAL_PERSONAL_DATA_URL, patientData());

    await type('#own-email', 'Rosa.Nueva@Correo.ec ');
    expect(element.textContent).toContain('Para cambiar el correo, escriba su contraseña actual');
    await submit();
    backend.expectNone(PORTAL_PERSONAL_DATA_URL);
    expect(element.textContent).toContain('Escriba su contraseña actual para cambiar el correo.');

    await type('#own-current-password', 'Clave.Propia2026');
    await submit();
    const request = backend.expectOne(PORTAL_PERSONAL_DATA_URL);
    expect(request.request.body.email).toBe('rosa.nueva@correo.ec');
    expect(request.request.body.currentPassword).toBe('Clave.Propia2026');
    request.flush(
      { detail: 'La contraseña actual no es correcta.' },
      { status: 422, statusText: 'Unprocessable Content' },
    );
    await fixture.whenStable();

    expect(element.querySelector('[role="alert"]')?.textContent).toContain(
      'La contraseña actual no es correcta.',
    );

    // Back to the stored email: no password
    await type('#own-email', 'rosa@correo.ec');
    expect(element.querySelector('#own-current-password')).toBeNull();
  });

  it('shows the staff member its role and lets it complete only its contact and address', async () => {
    await render('PHYSIOTHERAPIST', STAFF_PERSONAL_DATA_URL, staffData());

    expect(readOnly()).toContain('Fisioterapeuta');
    expect(readOnly()).toContain('CédulaPor registrar');
    expect(element.textContent).toContain('pida a la dirección operativa que lo corrija');
    expect(element.querySelector('#occupation-field')).toBeNull();
    expect(element.textContent).not.toContain('Aún no ha revisado');

    await submit();
    const request = backend.expectOne(STAFF_PERSONAL_DATA_URL);
    expect(Object.keys(request.request.body as object)).toEqual(['phone', 'email', 'address']);
    request.flush(staffData());
    await fixture.whenStable();
  });

  it('tells a blocked patient why it cannot edit and offers no save', async () => {
    await render(
      'PATIENT',
      PORTAL_PERSONAL_DATA_URL,
      patientData({
        reviewPending: false,
        editBlocked: 'Los datos del paciente están bloqueados por una solicitud de eliminación.',
      }),
    );

    expect(element.querySelector('[role="alert"]')?.textContent).toContain(
      'bloqueados por una solicitud de eliminación',
    );
    expect(element.querySelector<HTMLInputElement>('#own-phone')!.disabled).toBe(true);
    expect(element.querySelector('button[type="submit"]')).toBeNull();
  });

  it('offers to retry when the data cannot be loaded', async () => {
    TestBed.configureTestingModule({
      providers: [provideHttpClient(), provideHttpClientTesting(), provideRouter([])],
    });
    backend = TestBed.inject(HttpTestingController);
    logInForTest('ADMINISTRATOR');
    fixture = TestBed.createComponent(MyPersonalDataPage);
    element = fixture.nativeElement as HTMLElement;
    backend
      .expectOne(STAFF_PERSONAL_DATA_URL)
      .flush(
        { detail: 'Su cuenta no tiene un registro del personal.' },
        { status: 404, statusText: 'Not Found' },
      );
    await fixture.whenStable();

    expect(element.textContent).toContain('Su cuenta no tiene un registro del personal.');
    Array.from(element.querySelectorAll('button'))
      .find((button) => button.textContent?.includes('Reintentar'))!
      .click();
    backend.expectOne(STAFF_PERSONAL_DATA_URL).flush(staffData());
    await fixture.whenStable();
    backend.match('/api/catalogs/locations').forEach((request) => request.flush(FAKE_LOCATIONS));
    await fixture.whenStable();
    expect(element.querySelector('form')).not.toBeNull();
  });
});
