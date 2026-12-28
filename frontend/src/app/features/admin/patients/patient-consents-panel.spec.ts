import { provideHttpClient } from '@angular/common/http';
import { HttpTestingController, provideHttpClientTesting } from '@angular/common/http/testing';
import { ComponentFixture, TestBed } from '@angular/core/testing';
import { MatDialog } from '@angular/material/dialog';
import { of } from 'rxjs';
import {
  FAKE_CONSENT_TEXTS,
  FAKE_VERSION,
  fakeConsent,
  fakeConsents,
} from '../../../shared/legal/legal-testing';
import { PatientConsentView } from '../../../shared/legal/legal-api';
import { PatientConsentsPanel } from './patient-consents-panel';
import { ConsentHistoryEntry, PatientConsents, SentCode } from './patient-privacy-api';

const PENDING = { status: 'PENDING', textVersion: null, channel: null, grantedAt: null } as const;
const SENT: SentCode = {
  sentAt: '2026-12-10T15:00:00Z',
  codeExpiresAt: '2026-12-10T15:10:00Z',
  linkExpiresAt: '2026-12-12T15:00:00Z',
  attemptsLeft: 4,
  codeUsed: false,
};

function entry(overrides: Partial<ConsentHistoryEntry>): ConsentHistoryEntry {
  return {
    id: 1,
    type: 'DATA_PROCESSING',
    textVersion: FAKE_VERSION,
    channel: 'PHYSICAL_SIGNATURE',
    grantedAt: '2026-12-10T15:00:00Z',
    replacedAt: null,
    revokedAt: null,
    revocationChannel: null,
    exceptionReason: null,
    revocationReason: null,
    givenByRepresentative: false,
    representativeLabel: null,
    ...overrides,
  };
}

describe('PatientConsentsPanel (MEJ-06, MEJ-16)', () => {
  let fixture: ComponentFixture<PatientConsentsPanel>;
  let element: HTMLElement;
  let backend: HttpTestingController;

  const consents = () =>
    Array.from(element.querySelectorAll('.consent')).map((item) => item.textContent ?? '');
  const button = (text: string) =>
    Array.from(element.querySelectorAll('button')).find((b) => b.textContent?.includes(text));
  const buttonTexts = () =>
    Array.from(element.querySelectorAll('button')).map((b) => b.textContent?.trim());

  async function render(
    data: Partial<PatientConsents>,
    options: { blocked?: boolean; hasEmail?: boolean } = {},
  ): Promise<void> {
    TestBed.configureTestingModule({
      providers: [provideHttpClient(), provideHttpClientTesting()],
    });
    backend = TestBed.inject(HttpTestingController);
    fixture = TestBed.createComponent(PatientConsentsPanel);
    fixture.componentRef.setInput('patientId', 25);
    fixture.componentRef.setInput('patientName', 'Rosa Ortiz');
    fixture.componentRef.setInput('blocked', options.blocked ?? false);
    fixture.componentRef.setInput('hasEmail', options.hasEmail ?? true);
    element = fixture.nativeElement as HTMLElement;
    fixture.detectChanges();
    TestBed.tick();
    backend.expectOne('/api/patients/25/consents').flush({
      consents: fakeConsents(),
      history: [],
      openRequest: null,
      ...data,
    } satisfies PatientConsents);
    backend.expectOne('/api/legal/consents').flush(FAKE_CONSENT_TEXTS);
    await fixture.whenStable();
  }

  afterEach(() => backend.verify());

  it('shows each consent with its state, version, channel and reasons', async () => {
    await render({
      consents: fakeConsents(
        { status: 'PREVIOUS_VERSION', textVersion: '0.0-anterior' },
        { status: 'REVOKED', revokedAt: '2026-11-22T15:00:00Z', revocationChannel: 'PORTAL' },
      ),
      history: [
        entry({ exceptionReason: 'Paciente adulto mayor sin correo.' }),
        entry({ id: 2, type: 'EMAIL_COMMUNICATIONS', channel: 'EMAIL_CODE' }),
      ],
    });

    const [data, email] = consents();
    expect(data).toContain('Tratamiento de datos personales y de salud');
    expect(data).toContain('Versión anterior');
    expect(data).toContain('Versión 0.0-anterior · firma física');
    expect(data).toContain(`Hay una versión nueva del texto (${FAKE_VERSION})`);
    expect(data).toContain('Firma física sin correo. Motivo: Paciente adulto mayor sin correo.');
    expect(email).toContain('Revocado');
    expect(email).toContain('(portal del paciente)');
  });

  it('with email, sends the code and never records a signature or a revocation (D16)', async () => {
    await render({ consents: fakeConsents(PENDING) });

    expect(buttonTexts()).toHaveLength(1);
    expect(button('Enviar código')).toBeDefined();
    expect(element.textContent).toContain('Los revoca desde su portal');

    button('Enviar código')!.click();
    const request = backend.expectOne('/api/patients/25/consents/code');
    expect(request.request.method).toBe('POST');
    request.flush({
      consents: fakeConsents(PENDING),
      history: [],
      openRequest: SENT,
    } satisfies PatientConsents);
    await fixture.whenStable();

    expect(element.querySelector('.sent')?.textContent).toContain('le quedan 4 intentos');
    expect(buttonTexts()).toHaveLength(2);
    expect(button('Aceptar con el código')).toBeDefined();
    expect(button('Reenviar código')).toBeDefined();
  });

  it('opens the code dialog with the consents that are still pending', async () => {
    await render({
      consents: fakeConsents(PENDING, { status: 'PENDING', textVersion: null, channel: null }),
      openRequest: SENT,
    });
    const dialog = vi
      .spyOn(TestBed.inject(MatDialog), 'open')
      .mockReturnValue({ afterClosed: () => of(undefined) } as never);

    button('Aceptar con el código')!.click();
    TestBed.tick();

    expect(dialog).toHaveBeenCalledWith(
      expect.anything(),
      expect.objectContaining({
        data: expect.objectContaining({
          patientId: 25,
          pending: [
            { type: 'DATA_PROCESSING', text: FAKE_CONSENT_TEXTS[0] },
            { type: 'EMAIL_COMMUNICATIONS', text: FAKE_CONSENT_TEXTS[1] },
          ],
        }),
      }),
    );
    // Closed without accepting: a wrong code may have used an attempt, so the consents are read again
    backend.expectOne('/api/patients/25/consents').flush({
      consents: fakeConsents(PENDING),
      history: [],
      openRequest: { ...SENT, attemptsLeft: 3 },
    });
    await fixture.whenStable();
    expect(element.querySelector('.sent')?.textContent).toContain('le quedan 3 intentos');
  });

  it('without email, records the paper signature with its reason (D22)', async () => {
    await render({ consents: fakeConsents(PENDING) }, { hasEmail: false });
    expect(button('Enviar código')).toBeUndefined();
    const dialog = vi
      .spyOn(TestBed.inject(MatDialog), 'open')
      .mockReturnValue({ afterClosed: () => of('No usa correo electrónico.') } as never);
    const changed = vi.fn();
    fixture.componentInstance.changed.subscribe(changed);

    button('Registrar firma física')!.click();
    await fixture.whenStable();

    expect(dialog).toHaveBeenCalledWith(
      expect.anything(),
      expect.objectContaining({
        data: expect.objectContaining({ text: FAKE_CONSENT_TEXTS[0] }),
      }),
    );
    const request = backend.expectOne('/api/patients/25/consents/physical-signature');
    expect(request.request.body).toEqual({
      version: FAKE_VERSION,
      reason: 'No usa correo electrónico.',
    });
    request.flush({ consents: fakeConsents(), history: [], openRequest: null });
    await fixture.whenStable();

    expect(consents()[0]).toContain('Vigente');
    expect(changed).toHaveBeenCalled();
  });

  it('without email, revokes with a reason and warns what it does to the appointments (D23)', async () => {
    await render({}, { hasEmail: false });
    const confirm = vi
      .spyOn(TestBed.inject(MatDialog), 'open')
      .mockReturnValue({ afterClosed: () => of('Lo pidió por escrito.') } as never);

    element.querySelectorAll('.consent')[0].querySelector<HTMLButtonElement>('button')!.click();
    // TEC-17: the confirmation says how many appointments the revocation cancels
    const preview = backend.expectOne(
      (req) => req.url === '/api/appointments/cancellation-preview',
    );
    expect(preview.request.params.get('patientId')).toBe('25');
    preview.flush({ count: 2 });
    await fixture.whenStable();

    const message = (confirm.mock.calls[0][1] as { data: { message: string } }).data.message;
    expect(message).toContain('Su acceso al portal se desactivará');
    expect(message).toContain('Se cancelarán 2 citas agendadas que aún no empiezan.');
    const request = backend.expectOne('/api/patients/25/consents/DATA_PROCESSING/revocation');
    expect(request.request.body).toEqual({ reason: 'Lo pidió por escrito.' });
    request.flush({
      consents: fakeConsents({
        status: 'REVOKED',
        revokedAt: '2026-11-26T15:00:00Z',
        revocationChannel: 'PHYSICAL_SIGNATURE',
      }),
      history: [],
      openRequest: null,
    });
    await fixture.whenStable();
    expect(consents()[0]).toContain('Revocado');
  });

  it('offers no action on a blocked patient', async () => {
    await render(
      {
        consents: [
          fakeConsent('DATA_PROCESSING', {
            status: 'REVOKED',
            revokedAt: '2026-11-26T15:00:00Z',
            revocationChannel: 'ERASURE',
          }),
          fakeConsent('EMAIL_COMMUNICATIONS', {
            status: 'REVOKED',
            revokedAt: '2026-11-26T15:00:00Z',
            revocationChannel: 'ERASURE',
          }),
        ] satisfies PatientConsentView[],
      },
      { blocked: true },
    );

    expect(element.querySelectorAll('button')).toHaveLength(0);
    expect(consents()[0]).toContain('(solicitud de eliminación)');
  });
});
