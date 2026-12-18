import { provideHttpClient } from '@angular/common/http';
import { HttpTestingController, provideHttpClientTesting } from '@angular/common/http/testing';
import { ComponentFixture, TestBed } from '@angular/core/testing';
import { ExamStorageCard } from './exam-storage-card';
import { formatStorage } from './exam-storage';
import { fakeExamStorage } from './report-testing';

describe('ExamStorageCard (MEJ-11)', () => {
  let fixture: ComponentFixture<ExamStorageCard>;
  let backend: HttpTestingController;
  let element: HTMLElement;

  beforeEach(() => {
    TestBed.configureTestingModule({
      providers: [provideHttpClient(), provideHttpClientTesting()],
    });
    backend = TestBed.inject(HttpTestingController);
  });

  afterEach(() => backend.verify());

  async function open(answer: (request: ReturnType<HttpTestingController['expectOne']>) => void) {
    fixture = TestBed.createComponent(ExamStorageCard);
    element = fixture.nativeElement as HTMLElement;
    fixture.detectChanges();
    TestBed.tick();
    answer(backend.expectOne('/api/operations/exam-storage'));
    await fixture.whenStable();
    fixture.detectChanges();
  }

  it('shows the space used against the budget and the alert threshold', async () => {
    await open((request) => request.flush(fakeExamStorage()));

    expect(element.querySelector('.figures')?.textContent?.replace(/\s+/g, ' ').trim()).toBe(
      '312 MB de 800 MB (39 %) · 1204 archivos',
    );
    const meter = element.querySelector('[role="progressbar"]')!;
    expect(meter.getAttribute('aria-valuenow')).toBe('39');
    expect(meter.classList).not.toContain('alert');
    expect(element.textContent).toContain('Aviso al llegar al 80 % del presupuesto.');
    expect(element.querySelector('.warning')).toBeNull();
  });

  it('warns once the alert is reached and never draws past the end', async () => {
    await open((request) =>
      request.flush(
        fakeExamStorage({ usedBytes: 900 * 1024 * 1024, usedPercent: 112, alert: true }),
      ),
    );

    expect(element.querySelector('[role="progressbar"]')?.getAttribute('aria-valuenow')).toBe(
      '100',
    );
    expect(element.querySelector('.meter')?.classList).toContain('alert');
    expect(element.querySelector('.warning')?.textContent).toContain(
      'Se alcanzó el 80 % del presupuesto.',
    );
  });

  it('says so when the storage cannot be read', async () => {
    await open((request) => request.flush(null, { status: 500, statusText: 'Error' }));

    expect(element.textContent).toContain('No se pudo consultar el almacenamiento.');
  });

  it('writes the sizes with the decimal comma', () => {
    expect(formatStorage(1536 * 1024 * 1024)).toBe('1,5 GB');
    expect(formatStorage(800 * 1024 * 1024)).toBe('800 MB');
    expect(formatStorage(35 * 1024)).toBe('35 KB');
    expect(formatStorage(12)).toBe('12 B');
  });
});
