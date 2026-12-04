import { provideHttpClient } from '@angular/common/http';
import { HttpTestingController, provideHttpClientTesting } from '@angular/common/http/testing';
import { ComponentFixture, TestBed } from '@angular/core/testing';
import { MAT_DIALOG_DATA, MatDialogRef } from '@angular/material/dialog';
import { provideEcDates } from '../../../shared/forms/ec-date-adapter';
import { fakeBlock, fakeUnit } from '../../../shared/equipment/equipment-testing';
import { MaintenanceDialog } from './maintenance-dialog';

describe('MaintenanceDialog (MEJ-12)', () => {
  let fixture: ComponentFixture<MaintenanceDialog>;
  let element: HTMLElement;
  let backend: HttpTestingController;
  const close = vi.fn();

  const submitButton = () =>
    element.querySelector<HTMLButtonElement>('mat-dialog-actions button[type="submit"]')!;

  beforeEach(async () => {
    close.mockReset();
    TestBed.configureTestingModule({
      providers: [
        provideHttpClient(),
        provideHttpClientTesting(),
        provideEcDates(),
        { provide: MAT_DIALOG_DATA, useValue: { unit: fakeUnit() } },
        { provide: MatDialogRef, useValue: { close } },
      ],
    });
    backend = TestBed.inject(HttpTestingController);
    fixture = TestBed.createComponent(MaintenanceDialog);
    element = fixture.nativeElement as HTMLElement;
    await fixture.whenStable();
    const reason = element.querySelector<HTMLInputElement>('input[formcontrolname="reason"]')!;
    reason.value = 'Calibración preventiva';
    reason.dispatchEvent(new Event('input'));
    await fixture.whenStable();
  });

  afterEach(() => backend.verify());

  it('says how many reservations the window would release and releases them once confirmed', async () => {
    submitButton().click();
    const first = backend.expectOne('/api/equipment/units/1/maintenance-blocks');
    expect(first.request.body).toEqual(
      expect.objectContaining({
        start: '13:00',
        end: '15:00',
        reason: 'Calibración preventiva',
        releaseReservations: false,
      }),
    );
    first.flush(
      { detail: 'El mantenimiento se cruza con 1 reserva.', affectedReservations: 1 },
      { status: 422, statusText: 'Unprocessable Entity' },
    );
    await fixture.whenStable();

    expect(element.querySelector('.warning')?.textContent).toContain(
      'El mantenimiento se cruza con una reserva.',
    );
    expect(submitButton().textContent).toContain('Liberar 1 reserva y programar');

    submitButton().click();
    const second = backend.expectOne('/api/equipment/units/1/maintenance-blocks');
    expect(second.request.body.releaseReservations).toBe(true);
    const change = { block: fakeBlock(), releasedReservations: 1 };
    second.flush(change);
    expect(close).toHaveBeenCalledWith(change);
  });
});
