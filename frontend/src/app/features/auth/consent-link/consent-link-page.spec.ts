import { BrowserPlatformLocation, Location, PlatformLocation } from '@angular/common';
import { provideHttpClient } from '@angular/common/http';
import { HttpTestingController, provideHttpClientTesting } from '@angular/common/http/testing';
import { TestBed } from '@angular/core/testing';
import { MatStepper } from '@angular/material/stepper';
import { By } from '@angular/platform-browser';
import { provideRouter } from '@angular/router';
import { RouterTestingHarness } from '@angular/router/testing';
import { FAKE_CONSENT_TEXTS, FAKE_VERSION } from '../../../shared/legal/legal-testing';
import { ConsentLink } from './consent-link-api';
import {
  ConsentLinkPage,
  INVALID_CONSENT_LINK_MESSAGE,
  PORTAL_ACCESS_NOTES,
} from './consent-link-page';

/**
 * MEJ-16 (D21), MEJ-22 (D149, D150): the public consent link in three steps, accepted only with the last click, with
 * the password of the portal in the same request, and with the token protected.
 */
describe('ConsentLinkPage (MEJ-16, MEJ-22)', () => {
  let harness: RouterTestingHarness;
  let backend: HttpTestingController;
  let element: HTMLElement;

  const TOKEN = 'c0nS3ntL1nkT0k3nAbCdEfGhIjKlMnOpQrStUvWxYz1';
  const PASSWORD = 'Clave.Portal2026';
  const checkboxes = () =>
    Array.from(element.querySelectorAll<HTMLInputElement>('mat-checkbox input'));
  const nextButtons = () =>
    Array.from(element.querySelectorAll<HTMLButtonElement>('button[matStepperNext]'));
  const createButton = () => element.querySelector<HTMLButtonElement>('form button.submit');
  const withoutPortalButton = () =>
    element.querySelector<HTMLButtonElement>('button.without-portal');
  const stepper = () =>
    harness.fixture.debugElement.query(By.directive(MatStepper)).componentInstance as MatStepper;

  function fakeLink(overrides: Partial<ConsentLink> = {}): ConsentLink {
    return {
      firstName: 'Rosa',
      patientFirstName: 'Rosa',
      forRepresentative: false,
      dataProcessingCurrent: false,
      emailCommunicationsCurrent: false,
      texts: FAKE_CONSENT_TEXTS,
      expiresAt: '2026-12-15T14:00:00Z',
      portalAccess: 'CAN_CREATE',
      ...overrides,
    };
  }

  async function open(url: string, link: ConsentLink | 'invalid' | null = fakeLink()): Promise<void> {
    await harness.navigateByUrl(url);
    harness.fixture.detectChanges();
    if (link !== null) {
      const lookup = backend.expectOne('/api/consent-requests/lookup');
      expect(lookup.request.method).toBe('POST');
      expect(lookup.request.body).toEqual({ token: TOKEN });
      if (link === 'invalid') {
        lookup.flush(
          { status: 400, detail: INVALID_CONSENT_LINK_MESSAGE },
          { status: 400, statusText: 'Bad Request' },
        );
      } else {
        lookup.flush(link);
      }
    }
    await harness.fixture.whenStable();
    element = harness.routeNativeElement as HTMLElement;
  }

  async function goToStep(index: number): Promise<void> {
    stepper().selectedIndex = index;
    harness.fixture.detectChanges();
    await harness.fixture.whenStable();
  }

  async function type(id: string, value: string): Promise<void> {
    const input = element.querySelector<HTMLInputElement>(`#${id}`)!;
    input.value = value;
    input.dispatchEvent(new Event('input'));
    await harness.fixture.whenStable();
  }

  async function checkDataProcessing(): Promise<void> {
    checkboxes()[0].click();
    await harness.fixture.whenStable();
  }

  beforeEach(async () => {
    TestBed.configureTestingModule({
      providers: [
        provideRouter([{ path: 'consentimiento', component: ConsentLinkPage }]),
        provideHttpClient(),
        provideHttpClientTesting(),
        // The real browser history (jsdom), to see history.replaceState
        { provide: PlatformLocation, useClass: BrowserPlatformLocation },
      ],
    });
    backend = TestBed.inject(HttpTestingController);
    harness = await RouterTestingHarness.create();
  });

  afterEach(() => backend.verify());

  it('shows the texts first, checks nothing and accepts nothing when the page opens', async () => {
    await open(`/consentimiento?token=${TOKEN}`);

    expect(element.textContent).toContain('Hola, Rosa.');
    expect(element.textContent).toContain(FAKE_CONSENT_TEXTS[0].title);
    expect(element.textContent).toContain('Ver el aviso de privacidad');
    expect(stepper().selectedIndex).toBe(0);
    // D149: neither consent is checked
    expect(checkboxes().map((box) => box.checked)).toEqual([false, false]);
    backend.expectNone('/api/consent-requests/acceptance');
  });

  it('protects the token: out of the address bar, no Referer, no storage', async () => {
    await open(`/consentimiento?token=${TOKEN}`);

    expect(TestBed.inject(Location).path()).toBe('/consentimiento');
    expect(window.location.search).toBe('');
    expect(document.head.querySelector('meta[name="referrer"]')?.getAttribute('content')).toBe(
      'no-referrer',
    );
    expect(JSON.stringify({ ...sessionStorage, ...localStorage })).not.toContain(TOKEN);
  });

  it('asks for the data consent before the password', async () => {
    await open(`/consentimiento?token=${TOKEN}`);
    await goToStep(1);

    expect(nextButtons()[1].disabled).toBe(true);
    expect(element.textContent).toContain('Marque el tratamiento de datos para continuar.');

    await checkDataProcessing();
    expect(nextButtons()[1].disabled).toBe(false);
  });

  it('accepts the consents and creates the portal access in one request', async () => {
    await open(`/consentimiento?token=${TOKEN}`);
    await goToStep(1);
    await checkDataProcessing();
    checkboxes()[1].click();
    await goToStep(2);

    expect(element.textContent).toContain('Cree la contraseña de su acceso al portal');
    await type('consent-password', PASSWORD);
    await type('consent-password-confirmation', PASSWORD);
    createButton()!.click();

    const request = backend.expectOne('/api/consent-requests/acceptance');
    expect(request.request.body).toEqual({
      token: TOKEN,
      dataProcessingVersion: FAKE_VERSION,
      emailCommunicationsVersion: FAKE_VERSION,
      password: PASSWORD,
      passwordConfirmation: PASSWORD,
    });
    request.flush(null);
    await harness.fixture.whenStable();

    expect(element.querySelector('.success')?.textContent).toContain(
      'su acceso al portal está listo',
    );
    expect(element.textContent).toContain('Ir a iniciar sesión');
  });

  it('does not send a password that breaks the rules', async () => {
    await open(`/consentimiento?token=${TOKEN}`);
    await goToStep(1);
    await checkDataProcessing();
    await goToStep(2);

    await type('consent-password', 'corta');
    await type('consent-password-confirmation', 'otra');
    createButton()!.click();
    await harness.fixture.whenStable();

    backend.expectNone('/api/consent-requests/acceptance');
  });

  it('accepts without creating the portal access', async () => {
    await open(`/consentimiento?token=${TOKEN}`);
    await goToStep(1);
    await checkDataProcessing();
    await goToStep(2);

    withoutPortalButton()!.click();
    const request = backend.expectOne('/api/consent-requests/acceptance');
    expect(request.request.body).toEqual({
      token: TOKEN,
      dataProcessingVersion: FAKE_VERSION,
      emailCommunicationsVersion: null,
      password: null,
      passwordConfirmation: null,
    });
    request.flush(null);
    await harness.fixture.whenStable();

    expect(element.querySelector('.success')?.textContent).toContain('Registramos su aceptación');
  });

  it('after the code at the desk, only creates the password (D152)', async () => {
    await open(
      `/consentimiento?token=${TOKEN}`,
      fakeLink({ dataProcessingCurrent: true, emailCommunicationsCurrent: true }),
    );
    await goToStep(1);

    expect(element.textContent).toContain('Ya aceptado');
    expect(checkboxes().every((box) => box.disabled)).toBe(true);
    expect(nextButtons()[1].disabled).toBe(false);

    await goToStep(2);
    // Nothing left to accept: only the password
    expect(withoutPortalButton()).toBeNull();
    await type('consent-password', PASSWORD);
    await type('consent-password-confirmation', PASSWORD);
    createButton()!.click();
    const request = backend.expectOne('/api/consent-requests/acceptance');
    expect(request.request.body).toEqual({
      token: TOKEN,
      dataProcessingVersion: null,
      emailCommunicationsVersion: null,
      password: PASSWORD,
      passwordConfirmation: PASSWORD,
    });
    request.flush(null);
    await harness.fixture.whenStable();
  });

  it('tells the legal representative for whom it accepts (D154)', async () => {
    await open(
      `/consentimiento?token=${TOKEN}`,
      fakeLink({ firstName: 'María', patientFirstName: 'Ana Lucía', forRepresentative: true }),
    );

    expect(element.textContent).toContain('Hola, María.');
    expect(element.textContent).toContain('Está aceptando por Ana Lucía');
    await goToStep(1);
    await checkDataProcessing();
    await goToStep(2);
    expect(element.textContent).toContain('Cree la contraseña del acceso de Ana Lucía');
  });

  it('explains why there is no password and offers only to accept (D151)', async () => {
    await open(`/consentimiento?token=${TOKEN}`, fakeLink({ portalAccess: 'EMAIL_TAKEN' }));
    await goToStep(1);
    await checkDataProcessing();
    await goToStep(2);

    expect(element.textContent).toContain(PORTAL_ACCESS_NOTES.EMAIL_TAKEN);
    expect(element.querySelector('#consent-password')).toBeNull();
    element.querySelector<HTMLButtonElement>('button.submit')!.click();
    const request = backend.expectOne('/api/consent-requests/acceptance');
    expect(request.request.body.password).toBeNull();
    request.flush(null);
    await harness.fixture.whenStable();
  });

  it('shows the message of the API when the acceptance fails', async () => {
    await open(`/consentimiento?token=${TOKEN}`);
    await goToStep(1);
    await checkDataProcessing();
    await goToStep(2);
    await type('consent-password', PASSWORD);
    await type('consent-password-confirmation', PASSWORD);

    createButton()!.click();
    const detail = 'Este correo ya tiene acceso al portal con otra cuenta.';
    backend
      .expectOne('/api/consent-requests/acceptance')
      .flush({ status: 409, detail }, { status: 409, statusText: 'Conflict' });
    await harness.fixture.whenStable();

    expect(element.querySelector('.error')?.textContent).toContain(detail);
    expect(createButton()).toBeTruthy();
  });

  it('says the link does not work when the API rejects it or there is no token', async () => {
    await open(`/consentimiento?token=${TOKEN}`, 'invalid');
    expect(element.querySelector('.error')?.textContent).toContain(INVALID_CONSENT_LINK_MESSAGE);
    expect(element.querySelector('mat-stepper')).toBeNull();

    await open('/consentimiento', null);
    expect(element.querySelector('.error')?.textContent).toContain(INVALID_CONSENT_LINK_MESSAGE);
  });
});
