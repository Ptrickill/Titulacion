import { provideHttpClient } from '@angular/common/http';
import { HttpTestingController, provideHttpClientTesting } from '@angular/common/http/testing';
import { ComponentFixture, TestBed } from '@angular/core/testing';
import { MatDialog } from '@angular/material/dialog';
import { ActivatedRoute, convertToParamMap, provideRouter } from '@angular/router';
import { of } from 'rxjs';
import { logInForTest } from '../../../core/auth/auth-testing';
import { ConfirmDialog } from '../../../shared/ui/confirm-dialog';
import { PATIENT_RECORD } from '../record/patient-record-context';
import { AiSummariesPage } from './ai-summaries-page';
import { AiSummaryList } from './ai-summary-api';
import {
  fakeAiSummary,
  fakeAiSummaryList,
  fakeFirstFormatSections,
  fakeSections,
  fakeSystemFacts,
} from './ai-summary-testing';
import { DiscardSummaryDialog } from './discard-summary-dialog';
import { SummaryInputDialog } from './summary-input-dialog';

const LIST = '/api/treatments/30/ai-summaries';

describe('AiSummariesPage (HU-16, HU-17)', () => {
  let fixture: ComponentFixture<AiSummariesPage>;
  let backend: HttpTestingController;
  let element: HTMLElement;
  let dialog: { open: ReturnType<typeof vi.fn> };

  beforeEach(() => {
    dialog = { open: vi.fn() };
    TestBed.configureTestingModule({
      providers: [
        provideRouter([]),
        provideHttpClient(),
        provideHttpClientTesting(),
        {
          provide: ActivatedRoute,
          useValue: {
            snapshot: { paramMap: convertToParamMap({ patientId: '15', treatmentId: '30' }) },
          },
        },
        { provide: PATIENT_RECORD, useValue: true },
        { provide: MatDialog, useValue: dialog },
      ],
    });
    backend = TestBed.inject(HttpTestingController);
  });

  afterEach(() => backend.verify());

  async function open(list: AiSummaryList = fakeAiSummaryList(), userId = 7): Promise<void> {
    logInForTest('PHYSIOTHERAPIST', 'Fisioterapeuta de prueba', userId);
    fixture = TestBed.createComponent(AiSummariesPage);
    element = fixture.nativeElement as HTMLElement;
    fixture.detectChanges();
    TestBed.tick();
    backend.expectOne(LIST).flush(list);
    await settle();
  }

  async function settle(): Promise<void> {
    fixture.detectChanges();
    // whenStable waits on a timer, which never comes with fake timers
    await (vi.isFakeTimers() ? vi.advanceTimersByTimeAsync(0) : fixture.whenStable());
    fixture.detectChanges();
  }

  const button = (label: string) =>
    Array.from(element.querySelectorAll<HTMLButtonElement>('button')).find((b) =>
      b.textContent?.includes(label),
    )!;

  it('shows each summary in its nine sections as plain text, with the confidentiality notice', async () => {
    await open(
      fakeAiSummaryList({
        generationBlocked: 'Ya hay un resumen pendiente de revisión para este tratamiento.',
        summaries: [
          fakeAiSummary({
            sections: fakeSections().map((section) =>
              section.key === 'interventions'
                ? { ...section, text: '<b>Terapia manual</b> y **TENS**' }
                : section,
            ),
          }),
        ],
      }),
    );

    const summary = element.querySelector('.summary')!;
    expect(summary.querySelector('.meta')?.textContent?.replace(/\s+/g, ' ').trim()).toBe(
      'Generado por Lucía Andrade · 4 sesiones, hasta la sesión 4',
    );
    expect(summary.textContent).toContain('Pendiente de validación');
    expect(
      Array.from(summary.querySelectorAll('.sections dt')).map((dt) => dt.textContent?.trim()),
    ).toEqual([
      'summarize Síntesis',
      'flag Estado inicial',
      'trending_down Evolución del dolor',
      'accessibility_new Evolución funcional',
      'monitor_heart Respuesta al tratamiento',
      'healing Intervenciones',
      'track_changes Objetivos',
      'event_available Asistencia',
      'fact_check Puntos a revisar',
    ]);
    // Never interpreted: a tag or Markdown from the model stays as text
    const interventions = summary.querySelectorAll('.sections dd')[5];
    expect(interventions.textContent).toBe('<b>Terapia manual</b> y **TENS**');
    expect(interventions.querySelector('b')).toBeNull();
    expect(summary.textContent).toContain('Sugerencia sin validar');
    expect(element.querySelector('.notice.warning')?.textContent).toContain(
      'Ya hay un resumen pendiente de revisión',
    );
    expect(button('Generar resumen').disabled).toBe(true);
    expect(element.querySelector('.confidentiality')?.textContent).toContain(
      'No emite diagnósticos ni reemplaza el criterio del fisioterapeuta',
    );
  });

  it('shows what the system calculated above the text of the model', async () => {
    await open(
      fakeAiSummaryList({
        summaries: [
          fakeAiSummary({
            systemFacts: fakeSystemFacts({
              reassessmentDue: true,
              sessionsSinceAssessment: 7,
              alerts: ['Bandera roja: Fiebre', 'Contraindicación: Marcapasos'],
            }),
          }),
        ],
      }),
    );

    const facts = element.querySelector('.summary app-system-facts-panel')!;
    expect(facts.querySelector('h4')?.textContent).toContain('Calculado por el sistema');
    expect(
      Array.from(facts.querySelectorAll('dl > div')).map((line) =>
        [line.querySelector('dt'), line.querySelector('dd')].map((e) => e?.textContent?.trim()),
      ),
    ).toEqual([
      ['EVA inicial y actual', '7/10 → 4/10'],
      ['Asistencia', '4 de 10 realizadas · 1 reprogramada'],
      ['Objetivos logrados', '1 de 2'],
      ['Reevaluación', 'Pendiente: 7 sesiones desde la última (cada 6)'],
      ['Alertas', 'Bandera roja: Fiebre; Contraindicación: Marcapasos'],
    ]);
  });

  it('shows and edits a summary before MEJ-24 with its five sections and without system facts', async () => {
    await open(
      fakeAiSummaryList({
        summaries: [fakeAiSummary({ sections: fakeFirstFormatSections(), systemFacts: null })],
      }),
    );

    expect(element.querySelectorAll('.summary .sections dt')).toHaveLength(5);
    expect(element.querySelector('app-system-facts-panel')).toBeNull();
    button('Editar').click();
    await settle();
    expect(element.querySelectorAll('app-summary-editor textarea')).toHaveLength(5);
  });

  describe('when the answer is lost on the way (MEJ-24)', () => {
    beforeEach(() => vi.useFakeTimers());
    afterEach(() => vi.useRealTimers());

    const lose = (status: number) => {
      button('Generar resumen').click();
      fixture.detectChanges();
      const request = backend.expectOne(LIST);
      expect(request.request.method).toBe('POST');
      if (status === 0) {
        request.error(new ProgressEvent('error'));
      } else {
        request.flush('', { status, statusText: 'Gateway' });
      }
      fixture.detectChanges();
    };
    const poll = (list: AiSummaryList) => {
      vi.advanceTimersByTime(10_000);
      const request = backend.expectOne(LIST);
      expect(request.request.method).toBe('GET');
      request.flush(list);
      TestBed.tick();
      fixture.detectChanges();
    };

    it.each([0, 502, 504, 524])(
      'keeps synthesizing after a %i and shows the summary',
      async (status) => {
        await open();
        lose(status);
        expect(element.querySelector('.working')).not.toBeNull();
        vi.advanceTimersByTime(9_999);
        backend.expectNone(LIST);
        vi.advanceTimersByTime(1);
        backend.expectOne(LIST).flush(fakeAiSummaryList({ generating: true }));
        TestBed.tick();
        fixture.detectChanges();
        expect(element.querySelector('.working')).not.toBeNull();

        poll(fakeAiSummaryList({ generationBlocked: 'Pendiente', summaries: [fakeAiSummary()] }));

        expect(element.querySelector('.working')).toBeNull();
        expect(element.querySelectorAll('.summary')).toHaveLength(1);
        expect(document.body.textContent).toContain('Resumen generado. Revíselo antes de usarlo.');
        vi.advanceTimersByTime(60_000);
        backend.expectNone(LIST);
      },
    );

    it('says that it failed when the server is no longer writing it and there is no new summary', async () => {
      const old = fakeAiSummary({ id: 70, status: 'APPROVED' });
      await open(fakeAiSummaryList({ summaries: [old] }));
      lose(504);

      poll(fakeAiSummaryList({ summaries: [old] }));

      expect(element.querySelector('.working')).toBeNull();
      expect(document.body.textContent).toContain(
        'No se pudo generar el resumen. Intente nuevamente.',
      );
      expect(button('Generar resumen').disabled).toBe(false);
    });

    it('goes on after a read that fails and gives up after five minutes', async () => {
      await open();
      lose(0);
      for (let read = 1; read <= 30; read++) {
        vi.advanceTimersByTime(10_000);
        const request = backend.expectOne(LIST);
        if (read % 2) {
          request.error(new ProgressEvent('error'));
        } else {
          request.flush(fakeAiSummaryList({ generating: true }));
        }
        TestBed.tick();
      }
      fixture.detectChanges();
      expect(element.querySelector('.working')).not.toBeNull();

      vi.advanceTimersByTime(10_000);
      fixture.detectChanges();

      backend.expectNone(LIST);
      expect(element.querySelector('.working')).toBeNull();
      expect(document.body.textContent).toContain('El resumen está tardando más de lo previsto');
    });

    it('waits for a summary that was already being written when the page opened', async () => {
      await open(
        fakeAiSummaryList({ generating: true, generationBlocked: 'Ya se está generando.' }),
      );

      expect(element.querySelector('.working')).not.toBeNull();
      expect(button('Sintetizando').disabled).toBe(true);
      poll(fakeAiSummaryList({ generationBlocked: 'Pendiente', summaries: [fakeAiSummary()] }));
      expect(element.querySelectorAll('.summary')).toHaveLength(1);
    });

    it('stops reading when the page is left', async () => {
      await open();
      lose(502);
      fixture.destroy();
      vi.advanceTimersByTime(20_000);
      backend.expectNone(LIST);
    });
  });

  it('says when a summary does not include the newer sessions', async () => {
    await open(fakeAiSummaryList({ summaries: [fakeAiSummary({ newerSessions: true })] }));

    expect(element.querySelector('.summary')?.textContent).toContain(
      'Hay sesiones registradas después de este resumen',
    );
  });

  it('generates a summary showing that it is working, then lists it', async () => {
    await open();
    expect(element.textContent).toContain('Aún no hay resúmenes');

    button('Generar resumen').click();
    // The request is pending, so the page is not stable yet: only render it
    fixture.detectChanges();
    expect(element.querySelector('.working')?.textContent).toContain('Sintetizando las sesiones');
    expect(button('Sintetizando').disabled).toBe(true);

    const request = backend.expectOne(LIST);
    expect(request.request.method).toBe('POST');
    request.flush(fakeAiSummary());
    TestBed.tick();
    backend
      .expectOne(LIST)
      .flush(fakeAiSummaryList({ generationBlocked: 'Pendiente', summaries: [fakeAiSummary()] }));
    await settle();

    expect(element.querySelector('.working')).toBeNull();
    expect(element.querySelectorAll('.summary')).toHaveLength(1);
  });

  it('shows the message of the server when the assistant fails', async () => {
    await open();

    button('Generar resumen').click();
    fixture.detectChanges();
    backend.expectOne(LIST).flush(
      {
        detail: 'El asistente de IA no está disponible en este momento. Intente más tarde.',
      },
      { status: 503, statusText: 'Service Unavailable' },
    );
    TestBed.tick();
    backend.expectOne(LIST).flush(fakeAiSummaryList());
    await settle();

    expect(element.querySelector('.working')).toBeNull();
    expect(document.body.textContent).toContain(
      'El asistente de IA no está disponible en este momento',
    );
  });

  it('without the assistant it cannot generate and says so', async () => {
    await open(fakeAiSummaryList({ available: false }));

    expect(element.querySelector('.notice.info')?.textContent).toContain(
      'El asistente de IA no está disponible en este servidor',
    );
    expect(button('Generar resumen').disabled).toBe(true);
  });

  it('opens the data that will be sent', async () => {
    await open();

    button('Ver datos que se enviarán').click();

    expect(dialog.open).toHaveBeenCalledWith(
      SummaryInputDialog,
      expect.objectContaining({ data: 30 }),
    );
  });

  describe('review (HU-17)', () => {
    const APPROVE = '/api/ai-summaries/81/approve';
    const confirmed = () => dialog.open.mockReturnValue({ afterClosed: () => of(true) });

    it('shows who approved a summary, when, and whether it was edited, without review actions', async () => {
      await open(
        fakeAiSummaryList({
          summaries: [
            fakeAiSummary({
              status: 'APPROVED',
              reviewedAt: '2026-12-08T15:00:00Z',
              reviewedBy: { id: 4, fullName: 'Lucía Andrade' },
              edited: true,
              canApprove: false,
              canDiscard: false,
            }),
          ],
        }),
      );

      const summary = element.querySelector('.summary')!;
      expect(summary.textContent).toContain('Validado');
      const reviewed = summary.querySelector('.reviewed')?.textContent?.replace(/\s+/g, ' ').trim();
      expect(reviewed).toMatch(
        /^verified Validado por Lucía Andrade el 08\/12\/2026 a las \d\d:\d\d/,
      );
      expect(reviewed).toMatch(/· editado por el fisioterapeuta$/);
      expect(summary.querySelector('.review')).toBeNull();
    });

    it('approves the summary as it came after confirming that it joins the record', async () => {
      await open(fakeAiSummaryList({ summaries: [fakeAiSummary()] }));
      confirmed();

      button('Validar').click();
      fixture.detectChanges();

      expect(dialog.open).toHaveBeenCalledWith(
        ConfirmDialog,
        expect.objectContaining({
          data: expect.objectContaining({ title: 'Validar el resumen', confirmLabel: 'Validar' }),
        }),
      );
      const request = backend.expectOne(APPROVE);
      expect(request.request.method).toBe('POST');
      expect(request.request.body).toEqual({
        sections: fakeSections().map(({ key, text }) => ({ key, text })),
      });
      request.flush(fakeAiSummary({ status: 'APPROVED', canApprove: false, canDiscard: false }));
      TestBed.tick();
      backend.expectOne(LIST).flush(fakeAiSummaryList());
      await settle();

      expect(document.body.textContent).toContain(
        'Resumen validado y anexado a la historia clínica.',
      );
    });

    it('edits the sections before approving them', async () => {
      await open(fakeAiSummaryList({ summaries: [fakeAiSummary()] }));
      confirmed();

      button('Editar').click();
      await settle();
      const fields = element.querySelectorAll<HTMLTextAreaElement>('app-summary-editor textarea');
      expect(fields).toHaveLength(9);
      expect(fields[0].value).toBe(fakeSections()[0].text);
      fields[0].value = '  La EVA bajó a 4/10 según lo registrado.  ';
      fields[0].dispatchEvent(new Event('input'));
      button('Validar con estos cambios').click();
      fixture.detectChanges();

      const request = backend.expectOne(APPROVE);
      expect(request.request.body).toEqual({
        sections: fakeSections().map(({ key, text }, index) => ({
          key,
          text: index === 0 ? 'La EVA bajó a 4/10 según lo registrado.' : text,
        })),
      });
      request.flush(fakeAiSummary({ status: 'APPROVED', edited: true }));
      TestBed.tick();
      backend.expectOne(LIST).flush(fakeAiSummaryList());
      await settle();
      expect(element.querySelector('app-summary-editor')).toBeNull();
    });

    it('does not approve a section left empty', async () => {
      await open(fakeAiSummaryList({ summaries: [fakeAiSummary()] }));

      button('Editar').click();
      await settle();
      const field = element.querySelector<HTMLTextAreaElement>('app-summary-editor textarea')!;
      field.value = '   ';
      field.dispatchEvent(new Event('input'));
      button('Validar con estos cambios').click();
      await settle();

      expect(element.querySelector('app-summary-editor')?.textContent).toContain(
        'Escriba el texto de la sección.',
      );
      expect(dialog.open).not.toHaveBeenCalled();
      button('Cancelar').click();
      await settle();
      expect(element.querySelector('app-summary-editor')).toBeNull();
    });

    it('shows the message of the server when the approval is rejected', async () => {
      await open(fakeAiSummaryList({ summaries: [fakeAiSummary()] }));
      confirmed();

      button('Validar').click();
      fixture.detectChanges();
      backend
        .expectOne(APPROVE)
        .flush(
          {
            detail:
              'El resumen ya fue revisado: solo se valida o se descarta un resumen pendiente.',
          },
          { status: 422, statusText: 'Unprocessable Content' },
        );
      TestBed.tick();
      backend.expectOne(LIST).flush(fakeAiSummaryList());
      await settle();

      expect(document.body.textContent).toContain('El resumen ya fue revisado');
    });

    it('lets the responsible discard but not approve the summary of another physiotherapist', async () => {
      await open(
        fakeAiSummaryList({
          summaries: [
            fakeAiSummary({
              generatedBy: { id: 9, fullName: 'Andrés Cevallos' },
              canApprove: false,
            }),
          ],
        }),
      );

      const review = element.querySelector('.review')!;
      expect(review.textContent).toContain(
        'Solo Andrés Cevallos puede validarlo. Como responsable del tratamiento, usted puede descartarlo.',
      );
      expect(button('Descartar')).toBeDefined();
      expect(review.textContent).not.toContain('Editar');
      expect(
        Array.from(review.querySelectorAll('button')).map((b) =>
          b.textContent?.replace(/\s+/g, ' ').trim(),
        ),
      ).toEqual(['delete_outline Descartar']);
    });

    it('only says who may approve it when the physiotherapist can do nothing with it', async () => {
      await open(
        fakeAiSummaryList({
          summaries: [
            fakeAiSummary({
              generatedBy: { id: 9, fullName: 'Andrés Cevallos' },
              canApprove: false,
              canDiscard: false,
            }),
          ],
        }),
      );

      const review = element.querySelector('.review')!;
      expect(review.textContent).toContain('solo Andrés Cevallos puede validarla');
      expect(review.querySelectorAll('button')).toHaveLength(0);
    });

    it('tells the author why a summary cannot be approved while the patient cannot receive care', async () => {
      await open(fakeAiSummaryList({ summaries: [fakeAiSummary({ canApprove: false })] }), 4);

      expect(element.querySelector('.review')?.textContent).toContain(
        'No se puede validar mientras el paciente no pueda recibir atención',
      );
    });

    it('discards the summary with the dialog and reloads the list', async () => {
      await open(fakeAiSummaryList({ summaries: [fakeAiSummary()] }));
      confirmed();

      button('Descartar').click();
      expect(dialog.open).toHaveBeenCalledWith(
        DiscardSummaryDialog,
        expect.objectContaining({ data: { summary: fakeAiSummary() } }),
      );
      TestBed.tick();
      backend.expectOne(LIST).flush(fakeAiSummaryList());
      await settle();

      expect(document.body.textContent).toContain(
        'Resumen descartado. Solo queda en la auditoría.',
      );
      expect(element.textContent).toContain('Aún no hay resúmenes');
    });
  });

  it('offers to retry when the list cannot be loaded', async () => {
    logInForTest('PHYSIOTHERAPIST');
    fixture = TestBed.createComponent(AiSummariesPage);
    element = fixture.nativeElement as HTMLElement;
    fixture.detectChanges();
    TestBed.tick();
    backend.expectOne(LIST).flush({}, { status: 500, statusText: 'Error' });
    await settle();

    expect(element.textContent).toContain('No se pudieron cargar los resúmenes');
    button('Reintentar').click();
    TestBed.tick();
    backend.expectOne(LIST).flush(fakeAiSummaryList());
    await settle();
    expect(element.textContent).toContain('Aún no hay resúmenes');
  });
});
