import { provideHttpClient } from '@angular/common/http';
import { HttpTestingController, provideHttpClientTesting } from '@angular/common/http/testing';
import { ComponentFixture, TestBed } from '@angular/core/testing';
import { MatDialog } from '@angular/material/dialog';
import { of } from 'rxjs';
import { EquipmentUnit } from '../../../shared/equipment/equipment-api';
import { fakeBlock, fakeUnit } from '../../../shared/equipment/equipment-testing';
import { EquipmentCatalog } from './equipment-catalog';

describe('EquipmentCatalog (MEJ-12)', () => {
  let fixture: ComponentFixture<EquipmentCatalog>;
  let element: HTMLElement;
  let backend: HttpTestingController;

  const clean = (node: Element | null | undefined) =>
    node?.textContent?.replace(/\s+/g, ' ').trim();
  const menuItem = (text: string) =>
    Array.from(document.querySelectorAll<HTMLButtonElement>('[mat-menu-item]')).find((b) =>
      b.textContent?.includes(text),
    );

  async function answerUnits(units: EquipmentUnit[]) {
    TestBed.tick();
    backend.expectOne('/api/equipment/units').flush(units);
    await fixture.whenStable();
  }

  beforeEach(async () => {
    TestBed.configureTestingModule({
      providers: [provideHttpClient(), provideHttpClientTesting()],
    });
    backend = TestBed.inject(HttpTestingController);
    fixture = TestBed.createComponent(EquipmentCatalog);
    element = fixture.nativeElement as HTMLElement;
    fixture.detectChanges();
    await answerUnits([
      fakeUnit({ upcomingReservations: 2, upcomingBlocks: [fakeBlock()] }),
      fakeUnit({
        id: 2,
        name: 'Ultrasonido terapéutico',
        code: 'US-01',
        type: 'ULTRASOUND',
        typeLabel: 'Ultrasonido',
        status: 'OUT_OF_SERVICE',
        statusLabel: 'Fuera de servicio',
      }),
    ]);
  });

  afterEach(() => backend.verify());

  it('lists each unit with its status, its reservations and its planned maintenances', () => {
    const units = element.querySelectorAll('.unit');
    expect(units.length).toBe(2);
    expect(clean(units[0])).toContain('Electroestimulador TENS');
    expect(clean(units[0])).toContain(
      'TENS-01 · Electroterapia (corrientes analgésicas y de estimulación)',
    );
    expect(clean(units[0])).toContain('2 reservas que aún no terminan');
    expect(clean(units[0].querySelector('.block'))).toContain(
      'miércoles 2 de diciembre, 13:00–15:00 · Calibración preventiva',
    );
    expect(clean(units[1])).toContain('Fuera de servicio');
    expect(clean(units[1])).toContain('Sin reservas próximas');
  });

  it('asks before releasing the reservations of a unit taken out of use', async () => {
    element
      .querySelector<HTMLButtonElement>('[aria-label="Acciones de Electroestimulador TENS"]')!
      .click();
    await fixture.whenStable();
    const confirm = vi
      .spyOn(TestBed.inject(MatDialog), 'open')
      .mockReturnValue({ afterClosed: () => of(true) } as never);
    menuItem('Fuera de servicio')!.click();

    const first = backend.expectOne('/api/equipment/units/1/status');
    expect(first.request.body).toEqual({ status: 'OUT_OF_SERVICE', releaseReservations: false });
    first.flush(
      { detail: 'El equipo tiene 2 reservas. Confirme para liberarlas.', affectedReservations: 2 },
      { status: 422, statusText: 'Unprocessable Entity' },
    );
    expect(confirm).toHaveBeenCalled();
    const data = confirm.mock.calls[0][1]?.data as { message: string; confirmLabel: string };
    expect(data.message).toContain('tiene 2 reservas que aún no terminan');
    expect(data.confirmLabel).toBe('Liberar 2 reservas');

    const second = backend.expectOne('/api/equipment/units/1/status');
    expect(second.request.body).toEqual({ status: 'OUT_OF_SERVICE', releaseReservations: true });
    second.flush({
      unit: fakeUnit({ status: 'OUT_OF_SERVICE', statusLabel: 'Fuera de servicio' }),
      releasedReservations: 2,
    });
    await answerUnits([fakeUnit({ status: 'OUT_OF_SERVICE', statusLabel: 'Fuera de servicio' })]);

    expect(element.textContent).toContain(
      'Electroestimulador TENS quedó "fuera de servicio" y se liberaron 2 reservas.',
    );
  });

  it('shows the message of the API when the change fails for another reason', async () => {
    element
      .querySelector<HTMLButtonElement>('[aria-label="Acciones de Electroestimulador TENS"]')!
      .click();
    await fixture.whenStable();
    menuItem('En mantenimiento')!.click();

    backend
      .expectOne('/api/equipment/units/1/status')
      .flush({ detail: 'El equipo no existe.' }, { status: 404, statusText: 'Not Found' });
    await fixture.whenStable();

    expect(element.querySelector('.message.error')?.textContent).toContain('El equipo no existe.');
  });

  it('cancels a planned maintenance after confirming', async () => {
    vi.spyOn(TestBed.inject(MatDialog), 'open').mockReturnValue({
      afterClosed: () => of(true),
    } as never);
    element
      .querySelector<HTMLButtonElement>(
        '[aria-label="Cancelar el mantenimiento del miércoles 2 de diciembre"]',
      )!
      .click();

    const request = backend.expectOne('/api/equipment/maintenance-blocks/7/cancellation');
    expect(request.request.method).toBe('POST');
    request.flush(fakeBlock({ cancelled: true }));
    await answerUnits([fakeUnit()]);

    expect(element.textContent).toContain(
      'Se canceló el mantenimiento de Electroestimulador TENS.',
    );
  });
});
