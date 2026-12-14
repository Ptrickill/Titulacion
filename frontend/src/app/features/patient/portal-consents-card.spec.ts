import { provideHttpClient } from '@angular/common/http';
import { HttpTestingController, provideHttpClientTesting } from '@angular/common/http/testing';
import { ComponentFixture, TestBed } from '@angular/core/testing';
import { MatDialog } from '@angular/material/dialog';
import { provideRouter, Router } from '@angular/router';
import { of } from 'rxjs';
import { PatientConsentView } from '../../shared/legal/legal-api';
import { FAKE_CONSENT_TEXTS, FAKE_VERSION, fakeConsents } from '../../shared/legal/legal-testing';
import { AuthService } from '../../core/auth/auth-service';
import { PortalAppointment } from './portal-api';
import { PortalConsentsCard } from './portal-consents-card';

/** MEJ-06, MEJ-16: the patient sees, accepts and revokes its own consents; never an id of the patient. */
describe('PortalConsentsCard', () => {
  let fixture: ComponentFixture<PortalConsentsCard>;
  let element: HTMLElement;
  let backend: HttpTestingController;

  const consents = () => Array.from(element.querySelectorAll('.consent'));
  const buttonIn = (item: Element, text: string) =>
    Array.from(item.querySelectorAll('button')).find((b) => b.textContent?.includes(text));

  async function render(list: PatientConsentView[]): Promise<void> {
    TestBed.configureTestingModule({
      providers: [provideRouter([]), provideHttpClient(), provideHttpClientTesting()],
    });
    backend = TestBed.inject(HttpTestingController);
    fixture = TestBed.createComponent(PortalConsentsCard);
    element = fixture.nativeElement as HTMLElement;
    fixture.detectChanges();
    TestBed.tick();
    backend.expectOne('/api/portal/consents').flush(list);
    backend.expectOne('/api/legal/consents').flush(FAKE_CONSENT_TEXTS);
    await fixture.whenStable();
  }

  afterEach(() => backend.verify());

  it('offers to revoke the data consent and links to the privacy notice (MEJ-16)', async () => {
    await render(fakeConsents());

    const [data] = consents();
    expect(data.textContent).toContain('Vigente');
    expect(data.textContent).not.toContain('recepción de la clínica');
    expect(buttonIn(data, 'Revocar')).toBeTruthy();
    expect(element.querySelector('a.privacy')?.getAttribute('href')).toBe('/privacy-notice');
  });

  it('revokes the data consent, says what it cancels and closes the session (D31)', async () => {
    await render(fakeConsents());
    const confirm = vi.spyOn(TestBed.inject(MatDialog), 'open').mockReturnValue({
      afterClosed: () => of(true),
    } as never);
    const logout = vi.spyOn(TestBed.inject(AuthService), 'logout');
    const navigate = vi.spyOn(TestBed.inject(Router), 'navigate').mockResolvedValue(true);

    buttonIn(consents()[0], 'Revocar')!.click();
    // Only the appointments that have not started yet are cancelled
    backend.expectOne('/api/portal/appointments').flush([
      { date: '2000-01-03', start: '08:00', end: '08:45', type: 'FOLLOW_UP', physiotherapistName: null },
      { date: '2999-01-04', start: '08:00', end: '08:45', type: 'FOLLOW_UP', physiotherapistName: null },
      { date: '2999-01-05', start: '09:00', end: '09:45', type: 'FOLLOW_UP', physiotherapistName: null },
    ] satisfies PortalAppointment[]);
    await fixture.whenStable();

    const message = (confirm.mock.calls[0][1] as { data: { message: string } }).data.message;
    expect(message).toContain('Tu acceso al portal se desactivará ahora');
    expect(message).toContain('Se cancelarán 2 citas agendadas que aún no empiezan.');
    const request = backend.expectOne('/api/portal/consents/DATA_PROCESSING/revocation');
    expect(request.request.method).toBe('POST');
    request.flush(fakeConsents({ status: 'REVOKED', revokedAt: '2026-11-26T15:00:00Z' }));
    await fixture.whenStable();

    expect(logout).toHaveBeenCalled();
    expect(navigate).toHaveBeenCalledWith(['/login'], { queryParams: { reason: 'consent-revoked' } });
  });

  it('does not revoke the data consent when the patient does not confirm', async () => {
    await render(fakeConsents());
    vi.spyOn(TestBed.inject(MatDialog), 'open').mockReturnValue({
      afterClosed: () => of(false),
    } as never);
    const logout = vi.spyOn(TestBed.inject(AuthService), 'logout');

    buttonIn(consents()[0], 'Revocar')!.click();
    backend.expectOne('/api/portal/appointments').flush([]);
    await fixture.whenStable();

    expect(logout).not.toHaveBeenCalled();
  });

  it('accepts the email communications after reading their text', async () => {
    await render(fakeConsents());
    vi.spyOn(TestBed.inject(MatDialog), 'open').mockReturnValue({
      afterClosed: () => of(true),
    } as never);

    buttonIn(consents()[1], 'Aceptar')!.click();
    await fixture.whenStable();

    const request = backend.expectOne('/api/portal/consents');
    expect(request.request.method).toBe('POST');
    expect(request.request.body).toEqual({ type: 'EMAIL_COMMUNICATIONS', version: FAKE_VERSION });
    request.flush(fakeConsents({}, {}));
    await fixture.whenStable();
    expect(consents()[1].textContent).toContain('Vigente');
    expect(buttonIn(consents()[1], 'Revocar')).toBeTruthy();
  });

  it('accepts the new version of a text and revokes the email communications', async () => {
    await render(fakeConsents({ status: 'PREVIOUS_VERSION', textVersion: '0.0-anterior' }, {}));
    expect(buttonIn(consents()[0], 'Aceptar la versión vigente')).toBeTruthy();
    vi.spyOn(TestBed.inject(MatDialog), 'open').mockReturnValue({
      afterClosed: () => of(true),
    } as never);

    buttonIn(consents()[1], 'Revocar')!.click();
    await fixture.whenStable();

    backend
      .expectOne('/api/portal/consents/EMAIL_COMMUNICATIONS/revocation')
      .flush(fakeConsents({}, { status: 'REVOKED', revokedAt: '2026-11-26T15:00:00Z' }));
    await fixture.whenStable();
    expect(consents()[1].textContent).toContain('Revocado');
  });
});
