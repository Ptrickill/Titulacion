import { BrowserPlatformLocation, Location, PlatformLocation } from '@angular/common';
import { provideHttpClient } from '@angular/common/http';
import { HttpTestingController, provideHttpClientTesting } from '@angular/common/http/testing';
import { TestBed } from '@angular/core/testing';
import { provideRouter } from '@angular/router';
import { RouterTestingHarness } from '@angular/router/testing';
import { FAKE_CONSENT_TEXTS, FAKE_VERSION } from '../../../shared/legal/legal-testing';
import { ConsentLink } from './consent-link-api';
import { ConsentLinkPage, INVALID_CONSENT_LINK_MESSAGE } from './consent-link-page';

/** MEJ-16 (D21): the public consent link, accepted only with a click and with the token protected. */
describe('ConsentLinkPage (MEJ-16)', () => {
  let harness: RouterTestingHarness;
  let backend: HttpTestingController;
  let element: HTMLElement;

  const TOKEN = 'c0nS3ntL1nkT0k3nAbCdEfGhIjKlMnOpQrStUvWxYz1';
  const acceptButton = () => element.querySelector<HTMLButtonElement>('button.submit');
  const checkboxes = () =>
    Array.from(element.querySelectorAll<HTMLInputElement>('mat-checkbox input'));

  function fakeLink(overrides: Partial<ConsentLink> = {}): ConsentLink {
    return {
      firstName: 'Rosa',
      forRepresentative: false,
      dataProcessingCurrent: false,
      emailCommunicationsCurrent: false,
      texts: FAKE_CONSENT_TEXTS,
      expiresAt: '2026-12-15T14:00:00Z',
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

  it('shows the texts to the patient and accepts nothing when the page opens', async () => {
    await open(`/consentimiento?token=${TOKEN}`);

    expect(element.textContent).toContain('Hola, Rosa.');
    expect(element.textContent).toContain('Lea los textos y acepte los que autoriza.');
    expect(element.textContent).toContain(FAKE_CONSENT_TEXTS[0].title);
    // The data consent is checked; the email communications are opt-in
    expect(checkboxes().map((box) => box.checked)).toEqual([true, false]);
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

  it('accepts the checked texts with the versions shown', async () => {
    await open(`/consentimiento?token=${TOKEN}`);
    checkboxes()[1].click();
    await harness.fixture.whenStable();

    acceptButton()!.click();
    const request = backend.expectOne('/api/consent-requests/acceptance');
    expect(request.request.body).toEqual({
      token: TOKEN,
      dataProcessingVersion: FAKE_VERSION,
      emailCommunicationsVersion: FAKE_VERSION,
    });
    request.flush(null);
    await harness.fixture.whenStable();

    expect(element.querySelector('.success')?.textContent).toContain('Registramos su aceptación');
    expect(acceptButton()).toBeNull();
  });

  it('speaks to the legal representative and leaves alone what is already current', async () => {
    await open(
      `/consentimiento?token=${TOKEN}`,
      fakeLink({ forRepresentative: true, dataProcessingCurrent: true }),
    );

    expect(element.textContent).toContain('Como representante legal del paciente');
    expect(element.textContent).toContain('Este consentimiento ya está vigente.');
    expect(checkboxes()).toHaveLength(1);
    // Nothing checked that is not current yet
    expect(acceptButton()!.disabled).toBe(true);

    checkboxes()[0].click();
    await harness.fixture.whenStable();
    acceptButton()!.click();
    const request = backend.expectOne('/api/consent-requests/acceptance');
    expect(request.request.body).toEqual({
      token: TOKEN,
      dataProcessingVersion: null,
      emailCommunicationsVersion: FAKE_VERSION,
    });
    request.flush(null);
    await harness.fixture.whenStable();
  });

  it('shows the message of the API when the acceptance fails', async () => {
    await open(`/consentimiento?token=${TOKEN}`);

    acceptButton()!.click();
    backend
      .expectOne('/api/consent-requests/acceptance')
      .flush(
        { status: 400, detail: INVALID_CONSENT_LINK_MESSAGE },
        { status: 400, statusText: 'Bad Request' },
      );
    await harness.fixture.whenStable();

    expect(element.querySelector('.error')?.textContent).toContain(INVALID_CONSENT_LINK_MESSAGE);
    expect(acceptButton()).toBeTruthy();
  });

  it('says the link does not work when the API rejects it or there is no token', async () => {
    await open(`/consentimiento?token=${TOKEN}`, 'invalid');
    expect(element.querySelector('.error')?.textContent).toContain(INVALID_CONSENT_LINK_MESSAGE);
    expect(acceptButton()).toBeNull();

    await open('/consentimiento', null);
    expect(element.querySelector('.error')?.textContent).toContain(INVALID_CONSENT_LINK_MESSAGE);
  });
});
