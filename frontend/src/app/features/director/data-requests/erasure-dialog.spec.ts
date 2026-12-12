import { provideHttpClient } from '@angular/common/http';
import { HttpTestingController, provideHttpClientTesting } from '@angular/common/http/testing';
import { ComponentFixture, TestBed } from '@angular/core/testing';
import { MAT_DIALOG_DATA, MatDialogRef } from '@angular/material/dialog';
import { fakeDataRequest } from '../../../shared/legal/legal-testing';
import { ErasureDialog, ErasureDialogData } from './erasure-dialog';

/** MEJ-06: accepting is irreversible, so it needs the patient's national ID typed again. */
describe('ErasureDialog', () => {
  let fixture: ComponentFixture<ErasureDialog>;
  let element: HTMLElement;
  let backend: HttpTestingController;
  const ref = { close: vi.fn() };

  /** TEC-17: accepting asks how many appointments it cancels; `count` answers it (none when rejecting). */
  async function open(decision: 'accept' | 'reject', count = 0, passport = false): Promise<void> {
    const data: ErasureDialogData = {
      decision,
      erasure: passport
        ? {
            request: fakeDataRequest(9, { type: 'ERASURE' }),
            patientId: 25,
            patientName: 'Valentina Restrepo Gómez',
            nationalId: null,
            identificationType: 'PASSPORT',
            identificationNumber: 'AB123456',
            identification: 'Pasaporte (Colombia) AB123456',
          }
        : {
            request: fakeDataRequest(9, { type: 'ERASURE' }),
            patientId: 25,
            patientName: 'Rosa Elena Ortiz Vega',
            nationalId: '1710034065',
            identificationType: 'NATIONAL_ID',
            identificationNumber: '1710034065',
            identification: 'Cédula 1710034065',
          },
    };
    TestBed.configureTestingModule({
      providers: [
        provideHttpClient(),
        provideHttpClientTesting(),
        { provide: MatDialogRef, useValue: ref },
        { provide: MAT_DIALOG_DATA, useValue: data },
      ],
    });
    backend = TestBed.inject(HttpTestingController);
    fixture = TestBed.createComponent(ErasureDialog);
    element = fixture.nativeElement as HTMLElement;
    if (decision === 'accept') {
      const preview = backend.expectOne(
        (req) => req.url === '/api/appointments/cancellation-preview',
      );
      expect(preview.request.params.get('patientId')).toBe('25');
      preview.flush({ count });
    }
    await fixture.whenStable();
  }

  afterEach(() => backend.verify());

  it('says how many appointments the acceptance cancels (TEC-17)', async () => {
    await open('accept', 2);
    expect(element.querySelector('.appointments')?.textContent).toContain(
      'Se cancelarán 2 citas agendadas que aún no empiezan.',
    );
  });

  async function type(selector: string, value: string): Promise<void> {
    const input = element.querySelector<HTMLInputElement | HTMLTextAreaElement>(selector)!;
    input.value = value;
    input.dispatchEvent(new Event('input'));
    await fixture.whenStable();
  }

  const confirm = () =>
    Array.from(element.querySelectorAll<HTMLButtonElement>('mat-dialog-actions button')).at(-1)!;

  beforeEach(() => ref.close.mockReset());

  it('enables the acceptance only with the same national ID and closes with the decision', async () => {
    await open('accept');
    expect(element.textContent).toContain('Es irreversible');
    expect(element.textContent).toContain('La historia clínica se conserva');
    expect(confirm().disabled).toBe(true);

    await type('#erasure-identification-number', '1710034066');
    expect(confirm().disabled).toBe(true);
    await type('#erasure-identification-number', '1710034065');
    await type('#erasure-response', '  Se bloquearon sus datos.  ');
    expect(confirm().disabled).toBe(false);
    confirm().click();

    expect(ref.close).toHaveBeenCalledWith({
      decision: 'accept',
      identificationNumber: '1710034065',
      response: 'Se bloquearon sus datos.',
    });
  });

  it('confirms the erasure of a passport patient with its number, in any case (MEJ-15)', async () => {
    await open('accept', 0, true);
    expect(element.textContent).toContain('N.º de pasaporte del paciente');
    expect(element.textContent).toContain('Escriba AB123456 para confirmar.');

    await type('#erasure-identification-number', 'ab123456');
    await type('#erasure-response', 'Se bloquearon sus datos.');
    expect(confirm().disabled).toBe(false);
    confirm().click();

    expect(ref.close).toHaveBeenCalledWith({
      decision: 'accept',
      identificationNumber: 'ab123456',
      response: 'Se bloquearon sus datos.',
    });
  });

  it('rejects with the response and without the national ID', async () => {
    await open('reject');
    expect(element.querySelector('#erasure-identification-number')).toBeNull();

    confirm().click();
    expect(ref.close).not.toHaveBeenCalled();
    await type('#erasure-response', 'Obligación legal de conservar.');
    confirm().click();

    expect(ref.close).toHaveBeenCalledWith({
      decision: 'reject',
      response: 'Obligación legal de conservar.',
    });
  });
});
