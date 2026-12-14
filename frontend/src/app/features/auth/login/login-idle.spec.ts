import { provideHttpClient } from '@angular/common/http';
import { provideHttpClientTesting } from '@angular/common/http/testing';
import { TestBed } from '@angular/core/testing';
import { ActivatedRoute, convertToParamMap, provideRouter } from '@angular/router';
import { CONSENT_REVOKED_LOGOUT_REASON } from '../../../core/auth/logout-reason';
import { Login } from './login';

/** MEJ-06, MEJ-16: after a close by inactivity or a revoked consent the login page says why. */
describe('Login after the session was closed', () => {
  async function open(reason: string): Promise<HTMLElement> {
    sessionStorage.clear();
    localStorage.clear();
    TestBed.configureTestingModule({
      providers: [
        provideRouter([]),
        provideHttpClient(),
        provideHttpClientTesting(),
        {
          provide: ActivatedRoute,
          useValue: { snapshot: { queryParamMap: convertToParamMap({ reason }) } },
        },
      ],
    });
    const fixture = TestBed.createComponent(Login);
    await fixture.whenStable();
    return fixture.nativeElement as HTMLElement;
  }

  it('tells that the session was closed for inactivity', async () => {
    const element = await open('idle');

    expect(element.querySelectorAll('.info')).toHaveLength(1);
    expect(element.querySelector('.info')?.textContent).toContain(
      'Su sesión se cerró por inactividad. Ingrese de nuevo.',
    );
  });

  it('tells that the patient revoked its consent and lost the portal (MEJ-16, D31)', async () => {
    const element = await open(CONSENT_REVOKED_LOGOUT_REASON);

    expect(element.querySelectorAll('.info')).toHaveLength(1);
    expect(element.querySelector('.info')?.textContent).toContain(
      'Revocó el consentimiento. Su acceso al portal se desactivó.',
    );
  });
});
