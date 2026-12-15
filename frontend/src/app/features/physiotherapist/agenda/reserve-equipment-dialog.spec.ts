import { provideHttpClient } from '@angular/common/http';
import { HttpTestingController, provideHttpClientTesting } from '@angular/common/http/testing';
import { ComponentFixture, TestBed } from '@angular/core/testing';
import { MAT_DIALOG_DATA, MatDialogRef } from '@angular/material/dialog';
import { fakePhysioAppointment } from '../../../shared/appointments/appointment-testing';
import { ReservationOptions } from '../../../shared/equipment/equipment-api';
import { fakeOptions, fakeReservation } from '../../../shared/equipment/equipment-testing';
import { ReserveEquipmentDialog } from './reserve-equipment-dialog';

describe('ReserveEquipmentDialog (MEJ-12)', () => {
  let fixture: ComponentFixture<ReserveEquipmentDialog>;
  let element: HTMLElement;
  let backend: HttpTestingController;
  const close = vi.fn();

  const appointment = fakePhysioAppointment(11, {
    date: '2026-12-02',
    start: '08:00',
    end: '08:45',
  });
  const reserveButton = () =>
    Array.from(element.querySelectorAll<HTMLButtonElement>('mat-dialog-actions button')).find((b) =>
      b.textContent?.includes('Reservar'),
    )!;

  async function open(options: ReservationOptions): Promise<void> {
    close.mockReset();
    TestBed.configureTestingModule({
      providers: [
        provideHttpClient(),
        provideHttpClientTesting(),
        { provide: MAT_DIALOG_DATA, useValue: { appointment } },
        { provide: MatDialogRef, useValue: { close } },
      ],
    });
    backend = TestBed.inject(HttpTestingController);
    fixture = TestBed.createComponent(ReserveEquipmentDialog);
    element = fixture.nativeElement as HTMLElement;
    const request = backend.expectOne(
      (req) => req.url === '/api/physio/appointments/11/equipment-options',
    );
    expect(request.request.params.keys()).toEqual([]);
    request.flush(options);
    await fixture.whenStable();
  }

  afterEach(() => backend.verify());

  it('chooses the type of the plan and the first available unit, and says why the others are busy', async () => {
    await open(fakeOptions());

    const chips = Array.from(element.querySelectorAll('mat-chip-option')).map((chip) =>
      chip.textContent?.trim(),
    );
    expect(chips[0]).toContain('Electroterapia (corrientes analgésicas y de estimulación)');
    expect(element.textContent).toContain('Del plan de tratamiento.');
    expect(element.textContent).toContain('Reservado de 08:00 a 08:30');
    const radios = element.querySelectorAll<HTMLInputElement>('mat-radio-button input');
    expect(radios.length).toBe(2);
    expect(radios[0].checked).toBe(true);
    expect(radios[1].disabled).toBe(true);
    expect(element.textContent).toContain('08:00 – 08:45');
    expect(reserveButton().disabled).toBe(false);
  });

  it('asks to confirm the contraindications that affect the type before reserving', async () => {
    await open(
      fakeOptions({
        contraindications: [{ code: 'PACEMAKER', label: 'Marcapasos' }],
        warnings: [
          {
            type: 'ELECTROTHERAPY',
            typeLabel: 'Electroterapia (corrientes analgésicas y de estimulación)',
            contraindications: [{ code: 'PACEMAKER', label: 'Marcapasos' }],
          },
        ],
      }),
    );

    expect(element.querySelector('.warning')?.textContent).toContain('Marcapasos');
    expect(reserveButton().disabled).toBe(true);

    element.querySelector<HTMLInputElement>('mat-checkbox input')!.click();
    await fixture.whenStable();
    expect(reserveButton().disabled).toBe(false);

    reserveButton().click();
    const post = backend.expectOne('/api/physio/appointments/11/equipment-reservations');
    expect(post.request.body).toEqual({
      unitId: 1,
      start: '08:00',
      end: '08:45',
      contraindicationsConfirmed: true,
    });
    const reservation = fakeReservation({ contraindicationConfirmed: true });
    post.flush(reservation);
    expect(close).toHaveBeenCalledWith(reservation);
  });

  it('reads the availability again when the unit was taken meanwhile', async () => {
    await open(fakeOptions());

    reserveButton().click();
    backend
      .expectOne('/api/physio/appointments/11/equipment-reservations')
      .flush(
        { detail: 'Ese equipo acaba de ser reservado en ese horario. Elija otro.' },
        { status: 409, statusText: 'Conflict' },
      );
    const again = backend.expectOne(
      (req) => req.url === '/api/physio/appointments/11/equipment-options',
    );
    expect(again.request.params.get('start')).toBe('08:00');
    expect(again.request.params.get('end')).toBe('08:45');
    again.flush(fakeOptions());
    await fixture.whenStable();

    expect(element.textContent).toContain('Ese equipo acaba de ser reservado en ese horario.');
    expect(close).not.toHaveBeenCalled();
  });
});
