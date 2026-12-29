import { provideHttpClient } from '@angular/common/http';
import { HttpTestingController, provideHttpClientTesting } from '@angular/common/http/testing';
import { TestBed } from '@angular/core/testing';
import { MAT_DIALOG_DATA } from '@angular/material/dialog';
import { fakeSummaryInput } from './ai-summary-testing';
import { SummaryInputDialog } from './summary-input-dialog';

describe('SummaryInputDialog (HU-16)', () => {
  let backend: HttpTestingController;

  beforeEach(() => {
    TestBed.configureTestingModule({
      providers: [
        provideHttpClient(),
        provideHttpClientTesting(),
        { provide: MAT_DIALOG_DATA, useValue: 30 },
      ],
    });
    backend = TestBed.inject(HttpTestingController);
  });

  afterEach(() => backend.verify());

  it('shows exactly the text the server would send', async () => {
    const fixture = TestBed.createComponent(SummaryInputDialog);
    fixture.detectChanges();
    TestBed.tick();
    backend.expectOne('/api/treatments/30/ai-summaries/input').flush(fakeSummaryInput());
    fixture.detectChanges();
    await fixture.whenStable();
    fixture.detectChanges();

    const element = fixture.nativeElement as HTMLElement;
    expect(element.querySelector('pre')?.textContent).toBe(fakeSummaryInput().text);
    expect(element.textContent).toContain('sin nombres, identificación, fechas, datos de contacto');
  });

  it('says when the data cannot be loaded', async () => {
    const fixture = TestBed.createComponent(SummaryInputDialog);
    fixture.detectChanges();
    TestBed.tick();
    backend
      .expectOne('/api/treatments/30/ai-summaries/input')
      .flush({}, { status: 500, statusText: 'Error' });
    fixture.detectChanges();
    await fixture.whenStable();
    fixture.detectChanges();

    expect(
      (fixture.nativeElement as HTMLElement).querySelector('[role="alert"]')?.textContent,
    ).toContain('No se pudieron cargar los datos');
  });
});
