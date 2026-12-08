import { provideHttpClient } from '@angular/common/http';
import { HttpTestingController, provideHttpClientTesting } from '@angular/common/http/testing';
import { ComponentFixture, TestBed } from '@angular/core/testing';
import { MatDialog } from '@angular/material/dialog';
import { ActivatedRoute, convertToParamMap, provideRouter } from '@angular/router';
import { logInForTest } from '../../../core/auth/auth-testing';
import { PATIENT_RECORD } from '../record/patient-record-context';
import { AiSummariesPage } from './ai-summaries-page';
import { AiSummaryList } from './ai-summary-api';
import { fakeAiSummary, fakeAiSummaryList } from './ai-summary-testing';
import { SummaryInputDialog } from './summary-input-dialog';

const LIST = '/api/treatments/30/ai-summaries';

describe('AiSummariesPage (HU-16)', () => {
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

  async function open(list: AiSummaryList = fakeAiSummaryList()): Promise<void> {
    logInForTest('PHYSIOTHERAPIST');
    fixture = TestBed.createComponent(AiSummariesPage);
    element = fixture.nativeElement as HTMLElement;
    fixture.detectChanges();
    TestBed.tick();
    backend.expectOne(LIST).flush(list);
    await settle();
  }

  async function settle(): Promise<void> {
    fixture.detectChanges();
    await fixture.whenStable();
    fixture.detectChanges();
  }

  const button = (label: string) =>
    Array.from(element.querySelectorAll<HTMLButtonElement>('button')).find((b) =>
      b.textContent?.includes(label),
    )!;

  it('shows each summary in its five sections as plain text, with the confidentiality notice', async () => {
    await open(
      fakeAiSummaryList({
        generationBlocked: 'Ya hay un resumen pendiente de revisión para este tratamiento.',
        summaries: [
          fakeAiSummary({
            sections: {
              ...fakeAiSummary().sections,
              interventions: '<b>Terapia manual</b> y **TENS**',
            },
          }),
        ],
      }),
    );

    const summary = element.querySelector('.summary')!;
    expect(summary.querySelector('.meta')?.textContent?.replace(/\s+/g, ' ').trim()).toBe(
      'Generado por Lucía Andrade · 4 sesiones, hasta la sesión 4',
    );
    expect(summary.textContent).toContain('Pendiente de validación');
    expect(Array.from(summary.querySelectorAll('dt')).map((dt) => dt.textContent?.trim())).toEqual([
      'trending_down Evolución del dolor',
      'monitor_heart Respuesta al tratamiento',
      'healing Intervenciones',
      'event_available Asistencia',
      'fact_check Puntos a revisar',
    ]);
    // Never interpreted: a tag or Markdown from the model stays as text
    const interventions = summary.querySelectorAll('dd')[2];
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
    expect(document.body.textContent).toContain('El asistente de IA no está disponible en este momento');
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

    expect(dialog.open).toHaveBeenCalledWith(SummaryInputDialog, expect.objectContaining({ data: 30 }));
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
