import { provideHttpClient } from '@angular/common/http';
import { HttpTestingController, provideHttpClientTesting } from '@angular/common/http/testing';
import { Component, signal } from '@angular/core';
import { ComponentFixture, TestBed } from '@angular/core/testing';
import { By } from '@angular/platform-browser';
import { provideRouter } from '@angular/router';
import { PainZone } from '../../../shared/body-chart/body-zones';
import { fakeCatalog, fakePainZone } from '../assessment/assessment-testing';
import { PainMapTab } from './pain-map-tab';

@Component({
  imports: [PainMapTab],
  template: `<app-pain-map-tab
    [patientId]="15"
    [treatmentId]="30"
    [catalog]="catalog"
    [value]="value()"
    [editable]="editable()"
    (saved)="saved.push($event)"
  />`,
})
class Host {
  readonly catalog = fakeCatalog();
  readonly value = signal<PainZone[] | null>(null);
  readonly editable = signal(true);
  readonly saved: PainZone[][] = [];
}

describe('PainMapTab', () => {
  let fixture: ComponentFixture<Host>;
  let host: Host;
  let element: HTMLElement;
  let backend: HttpTestingController;

  async function settle(): Promise<void> {
    fixture.detectChanges();
    await fixture.whenStable();
  }

  async function render(value: PainZone[] | null, editable = true): Promise<void> {
    fixture = TestBed.createComponent(Host);
    host = fixture.componentInstance;
    host.value.set(value);
    host.editable.set(editable);
    element = fixture.nativeElement as HTMLElement;
    await settle();
  }

  const tab = () => fixture.debugElement.query(By.directive(PainMapTab)).componentInstance as PainMapTab;
  const saveButton = () => element.querySelector<HTMLButtonElement>('.actions button')!;

  beforeEach(() => {
    TestBed.configureTestingModule({
      providers: [provideHttpClient(), provideHttpClientTesting(), provideRouter([])],
    });
    backend = TestBed.inject(HttpTestingController);
  });

  afterEach(() => backend.verify());

  it('records that nothing hurts when the map was never recorded', async () => {
    await render(null);

    expect(element.textContent).toContain('Aún no se registra el mapa.');
    expect(tab().dirty()).toBe(false);
    expect(saveButton().textContent).toContain('Guardar sin dolor');
    expect(saveButton().disabled).toBe(false);
    expect(element.querySelector('a')?.getAttribute('href')).toBe(
      '/physio/patients/15/treatments/30/body-chart',
    );

    saveButton().click();
    const request = backend.expectOne('/api/treatments/30/initial-assessment/pain-map');
    expect(request.request.method).toBe('PUT');
    expect(request.request.body).toEqual({ zones: [] });
    request.flush([]);
    await settle();
    expect(host.saved).toEqual([[]]);
  });

  it('saves the zones touched in the order of the catalog, and only when they changed', async () => {
    await render([fakePainZone({ zone: 'LUMBAR_SPINE' })]);
    expect(tab().dirty()).toBe(false);
    expect(saveButton().disabled).toBe(true);

    element.querySelector('polygon[data-zone="KNEE_FRONT_LEFT"]')!.dispatchEvent(new MouseEvent('click'));
    await settle();
    expect(tab().dirty()).toBe(true);
    expect(saveButton().textContent).toContain('Guardar mapa');

    saveButton().click();
    const request = backend.expectOne('/api/treatments/30/initial-assessment/pain-map');
    expect(request.request.body.zones.map((zone: PainZone) => zone.zone)).toEqual([
      'KNEE_FRONT_LEFT',
      'LUMBAR_SPINE',
    ]);
    request.flush(request.request.body.zones);
    await settle();
    expect(host.saved).toHaveLength(1);
  });

  it('drops the changes not saved and shows the error of the API', async () => {
    await render([]);
    element.querySelector('polygon[data-zone="SACRUM"]')!.dispatchEvent(new MouseEvent('click'));
    await settle();
    expect(tab().dirty()).toBe(true);
    tab().discard();
    await settle();
    expect(tab().dirty()).toBe(false);

    element.querySelector('polygon[data-zone="SACRUM"]')!.dispatchEvent(new MouseEvent('click'));
    await settle();
    saveButton().click();
    backend
      .expectOne('/api/treatments/30/initial-assessment/pain-map')
      .flush(
        { status: 422, detail: 'Solo se edita la valoración de un tratamiento activo.' },
        { status: 422, statusText: 'Unprocessable Content' },
      );
    await settle();
    expect(element.querySelector('.error')?.textContent).toContain(
      'Solo se edita la valoración de un tratamiento activo.',
    );
  });

  it('has no save button when read-only', async () => {
    await render([fakePainZone()], false);
    expect(element.querySelector('.actions')).toBeNull();
  });
});
