import { provideHttpClient } from '@angular/common/http';
import { HttpTestingController, provideHttpClientTesting } from '@angular/common/http/testing';
import { Type } from '@angular/core';
import { ComponentFixture, TestBed } from '@angular/core/testing';
import { MAT_DIALOG_DATA, MatDialogRef } from '@angular/material/dialog';
import { FAKE_CONSENT_TEXTS, FAKE_VERSION, fakeConsents } from '../../../shared/legal/legal-testing';
import {
  AcceptCodeData,
  AcceptCodeDialog,
  ConsentReasonData,
  ConsentReasonDialog,
} from './consent-dialogs';

/** MEJ-16: the dialogs of the reception for the consents (the code at the desk, and the reason without email). */
describe('Consent dialogs (MEJ-16)', () => {
  const dialogRef = { close: vi.fn() };
  let element: HTMLElement;
  let backend: HttpTestingController;

  async function open<T>(component: Type<T>, data: unknown): Promise<ComponentFixture<T>> {
    TestBed.configureTestingModule({
      providers: [
        provideHttpClient(),
        provideHttpClientTesting(),
        { provide: MatDialogRef, useValue: dialogRef },
        { provide: MAT_DIALOG_DATA, useValue: data },
      ],
    });
    backend = TestBed.inject(HttpTestingController);
    const fixture = TestBed.createComponent(component);
    element = fixture.nativeElement as HTMLElement;
    await fixture.whenStable();
    return fixture;
  }

  const actionButton = (text: string) =>
    Array.from(element.querySelectorAll<HTMLButtonElement>('mat-dialog-actions button')).find(
      (b) => b.textContent?.includes(text),
    )!;

  async function type(fixture: ComponentFixture<unknown>, selector: string, value: string) {
    const input = element.querySelector<HTMLInputElement | HTMLTextAreaElement>(selector)!;
    input.value = value;
    input.dispatchEvent(new Event('input'));
    input.dispatchEvent(new Event('blur'));
    await fixture.whenStable();
  }

  beforeEach(() => dialogRef.close.mockReset());
  afterEach(() => backend.verify());

  describe('reason', () => {
    const signature: ConsentReasonData = {
      title: 'Registrar firma física',
      message: 'El paciente no tiene correo.',
      confirmLabel: 'Registrar firma',
      text: FAKE_CONSENT_TEXTS[0],
    };

    it('asks to confirm the signed text and a reason of at least 10 characters', async () => {
      const fixture = await open(ConsentReasonDialog, signature);

      expect(element.textContent).toContain(`El paciente leyó y firmó este texto (versión ${FAKE_VERSION})`);
      expect(actionButton('Registrar firma').disabled).toBe(true);

      element.querySelector<HTMLInputElement>('mat-checkbox input')!.click();
      await fixture.whenStable();
      await type(fixture, '#consent-reason', 'Corto');
      actionButton('Registrar firma').click();
      await fixture.whenStable();
      expect(dialogRef.close).not.toHaveBeenCalled();
      expect(element.textContent).toContain('El motivo debe tener entre 10 y 300 caracteres.');

      await type(fixture, '#consent-reason', '  No usa correo electrónico.  ');
      actionButton('Registrar firma').click();
      expect(dialogRef.close).toHaveBeenCalledWith('No usa correo electrónico.');
    });

    it('asks only for the reason of a revocation', async () => {
      const fixture = await open(ConsentReasonDialog, {
        title: 'Revocar',
        message: 'Su acceso al portal se desactivará.',
        confirmLabel: 'Revocar',
        danger: true,
      } satisfies ConsentReasonData);

      expect(element.querySelector('mat-checkbox')).toBeNull();
      expect(actionButton('Revocar').classList).toContain('danger');
      await type(fixture, '#consent-reason', '          ');
      actionButton('Revocar').click();
      await fixture.whenStable();
      expect(dialogRef.close).not.toHaveBeenCalled();
      expect(element.textContent).toContain('Escriba el motivo.');
    });
  });

  describe('code', () => {
    const data: AcceptCodeData = {
      patientId: 25,
      patientName: 'Rosa Ortiz',
      pending: [
        { type: 'DATA_PROCESSING', text: FAKE_CONSENT_TEXTS[0] },
        { type: 'EMAIL_COMMUNICATIONS', text: FAKE_CONSENT_TEXTS[1] },
      ],
    };
    const checkboxes = () =>
      Array.from(element.querySelectorAll<HTMLInputElement>('mat-checkbox input'));

    it('accepts the chosen consents with the code and closes with them', async () => {
      const fixture = await open(AcceptCodeDialog, data);
      expect(checkboxes().map((box) => box.checked)).toEqual([true, false]);

      // An incomplete code is not sent
      await type(fixture, '#consent-code', '1234');
      actionButton('Aceptar consentimientos').click();
      await fixture.whenStable();
      backend.expectNone('/api/patients/25/consents/code-acceptance');
      expect(element.textContent).toContain('Escriba los 6 dígitos del código.');

      checkboxes()[1].click();
      await type(fixture, '#consent-code', '123456');
      actionButton('Aceptar consentimientos').click();
      const request = backend.expectOne('/api/patients/25/consents/code-acceptance');
      expect(request.request.body).toEqual({
        code: '123456',
        dataProcessingVersion: FAKE_VERSION,
        emailCommunicationsVersion: FAKE_VERSION,
      });
      const accepted = { consents: fakeConsents({}, {}), history: [], openRequest: null };
      request.flush(accepted);
      expect(dialogRef.close).toHaveBeenCalledWith(accepted);
    });

    it('stays open with the message of the API when the code is wrong', async () => {
      const fixture = await open(AcceptCodeDialog, data);
      await type(fixture, '#consent-code', '000000');

      actionButton('Aceptar consentimientos').click();
      backend.expectOne('/api/patients/25/consents/code-acceptance').flush(
        { status: 422, detail: 'El código no es correcto. Le quedan 3 intentos.' },
        { status: 422, statusText: 'Unprocessable Content' },
      );
      await fixture.whenStable();

      expect(element.querySelector('.error')?.textContent).toContain('Le quedan 3 intentos');
      expect(dialogRef.close).not.toHaveBeenCalled();
    });

    it('accepts nothing when no consent is chosen', async () => {
      const fixture = await open(AcceptCodeDialog, data);
      checkboxes()[0].click();
      await fixture.whenStable();

      expect(actionButton('Aceptar consentimientos').disabled).toBe(true);
    });
  });
});
