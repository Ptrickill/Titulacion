import { provideHttpClient } from '@angular/common/http';
import { HttpTestingController, provideHttpClientTesting } from '@angular/common/http/testing';
import { ComponentFixture, TestBed } from '@angular/core/testing';
import { MAT_DIALOG_DATA, MatDialogRef } from '@angular/material/dialog';
import { AiSummary } from './ai-summary-api';
import { fakeAiSummary } from './ai-summary-testing';
import { DiscardSummaryDialog } from './discard-summary-dialog';

const DISCARD = '/api/ai-summaries/81/discard';

describe('DiscardSummaryDialog (HU-17)', () => {
  let fixture: ComponentFixture<DiscardSummaryDialog>;
  let backend: HttpTestingController;
  let element: HTMLElement;
  let dialogRef: { close: ReturnType<typeof vi.fn> };

  async function open(summary: AiSummary = fakeAiSummary()): Promise<void> {
    dialogRef = { close: vi.fn() };
    TestBed.configureTestingModule({
      providers: [
        provideHttpClient(),
        provideHttpClientTesting(),
        { provide: MAT_DIALOG_DATA, useValue: { summary } },
        { provide: MatDialogRef, useValue: dialogRef },
      ],
    });
    backend = TestBed.inject(HttpTestingController);
    fixture = TestBed.createComponent(DiscardSummaryDialog);
    element = fixture.nativeElement as HTMLElement;
    fixture.detectChanges();
    await fixture.whenStable();
  }

  afterEach(() => backend.verify());

  const submitButton = () =>
    Array.from(element.querySelectorAll<HTMLButtonElement>('button')).find((b) =>
      b.textContent?.includes('Descartar resumen'),
    )!;

  const radio = (label: string) =>
    Array.from(element.querySelectorAll<HTMLElement>('mat-radio-button'))
      .find((r) => r.textContent?.includes(label))!
      .querySelector('input')!;

  it('offers the three coded reasons and says that only the audit keeps the summary', async () => {
    await open();

    expect(
      Array.from(element.querySelectorAll('.reason-label')).map((l) => l.textContent?.trim()),
    ).toEqual(['Desactualizado', 'No refleja lo registrado', 'Su autor no puede revisarlo']);
    expect(element.querySelector('.notice')?.textContent).toContain('solo queda en la auditoría');
  });

  it('asks for a reason before discarding', async () => {
    await open();

    submitButton().click();
    fixture.detectChanges();

    expect(element.querySelector('.field-error')?.textContent).toContain('Elija el motivo.');
    backend.expectNone(DISCARD);
  });

  it('discards with the chosen reason and closes', async () => {
    await open();

    radio('No refleja lo registrado').click();
    submitButton().click();
    fixture.detectChanges();

    const request = backend.expectOne(DISCARD);
    expect(request.request.method).toBe('POST');
    expect(request.request.body).toEqual({ reason: 'INACCURATE' });
    request.flush(null, { status: 204, statusText: 'No Content' });
    expect(dialogRef.close).toHaveBeenCalledWith(true);
  });

  it('chooses "Desactualizado" when there are newer sessions', async () => {
    await open(fakeAiSummary({ newerSessions: true }));

    submitButton().click();
    fixture.detectChanges();

    expect(backend.expectOne(DISCARD).request.body).toEqual({ reason: 'OUTDATED' });
  });

  it('shows the message of the server and stays open', async () => {
    await open();

    radio('Desactualizado').click();
    submitButton().click();
    fixture.detectChanges();
    backend
      .expectOne(DISCARD)
      .flush(
        {
          detail:
            'Solo el fisioterapeuta que generó el resumen o el responsable del tratamiento puede descartarlo.',
        },
        { status: 403, statusText: 'Forbidden' },
      );
    fixture.detectChanges();

    expect(element.querySelector('.error')?.textContent).toContain(
      'responsable del tratamiento puede descartarlo',
    );
    expect(dialogRef.close).not.toHaveBeenCalled();
    expect(submitButton().disabled).toBe(false);
  });
});
