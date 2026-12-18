import { HttpErrorResponse } from '@angular/common/http';
import { Component, computed, DestroyRef, inject, signal } from '@angular/core';
import { takeUntilDestroyed } from '@angular/core/rxjs-interop';
import { MatButtonModule } from '@angular/material/button';
import { MatCheckboxModule } from '@angular/material/checkbox';
import { MatChipsModule } from '@angular/material/chips';
import {
  MAT_DIALOG_DATA,
  MatDialog,
  MatDialogModule,
  MatDialogRef,
} from '@angular/material/dialog';
import { MatIconModule } from '@angular/material/icon';
import { MatProgressBarModule } from '@angular/material/progress-bar';
import { MatRadioModule } from '@angular/material/radio';
import { MatSliderModule } from '@angular/material/slider';
import { catchError, Observable, of, Subject, switchMap, tap } from 'rxjs';
import { problemDetailMessage } from '../../../core/http/problem-detail';
import { PhysioAppointment } from '../../../shared/appointments/appointment-api';
import { longDate } from '../../../shared/appointments/appointment-labels';
import {
  EquipmentApi,
  EquipmentReservation,
  EquipmentType,
  ReservationOptions,
} from '../../../shared/equipment/equipment-api';
import {
  contraindicationsToConfirm,
  EQUIPMENT_TYPE_LABELS,
  minutesOf,
  timeOf,
} from '../../../shared/equipment/equipment-labels';

export interface ReserveEquipmentData {
  appointment: PhysioAppointment;
}

/** The slider moves in steps of 5 minutes. */
const STEP = 5;

/**
 * "Reservar equipo" (MEJ-12): for a window of an own appointment (the whole appointment by default, in steps of 5
 * minutes), the physiotherapist picks a type (those of the plan's interventions come first and the first one is
 * chosen) and an available unit; a busy one says why. When the patient has contraindications that affect the type,
 * the dialog shows them and asks to confirm before reserving: it warns, it never blocks, and the API audits the
 * confirmation. It closes with the reservation.
 */
@Component({
  selector: 'app-reserve-equipment-dialog',
  imports: [
    MatButtonModule,
    MatCheckboxModule,
    MatChipsModule,
    MatDialogModule,
    MatIconModule,
    MatProgressBarModule,
    MatRadioModule,
    MatSliderModule,
  ],
  templateUrl: './reserve-equipment-dialog.html',
  styleUrl: './reserve-equipment-dialog.scss',
})
export class ReserveEquipmentDialog {
  private readonly api = inject(EquipmentApi);
  private readonly dialogRef =
    inject<MatDialogRef<ReserveEquipmentDialog, EquipmentReservation>>(MatDialogRef);
  protected readonly appointment = inject<ReserveEquipmentData>(MAT_DIALOG_DATA).appointment;
  protected readonly step = STEP;
  protected readonly typeLabels = EQUIPMENT_TYPE_LABELS;
  protected readonly dayLabel = longDate(this.appointment.date);
  protected readonly min = minutesOf(this.appointment.start);
  protected readonly max = minutesOf(this.appointment.end);
  protected readonly timeOf = timeOf;

  /** The window in minutes from midnight; the whole appointment at first. */
  protected readonly start = signal(this.min);
  protected readonly end = signal(this.max);
  protected readonly options = signal<ReservationOptions | null>(null);
  protected readonly loading = signal(true);
  protected readonly loadError = signal<string | null>(null);

  protected readonly type = signal<EquipmentType | null>(null);
  protected readonly unitId = signal<number | null>(null);
  protected readonly confirmed = signal(false);
  protected readonly saving = signal(false);
  protected readonly errorMessage = signal<string | null>(null);

  private readonly window$ = new Subject<{ start: string | null; end: string | null }>();

  /** The types of the units, those of the plan first, in the order of the catalog. */
  protected readonly types = computed<EquipmentType[]>(() => {
    const options = this.options();
    if (!options) {
      return [];
    }
    const present = (Object.keys(EQUIPMENT_TYPE_LABELS) as EquipmentType[]).filter((type) =>
      options.units.some((unit) => unit.type === type),
    );
    return [
      ...present.filter((type) => options.suggestedTypes.includes(type)),
      ...present.filter((type) => !options.suggestedTypes.includes(type)),
    ];
  });

  protected readonly units = computed(() =>
    (this.options()?.units ?? []).filter((unit) => unit.type === this.type()),
  );

  protected readonly noneAvailable = computed(
    () => this.units().length > 0 && !this.units().some((unit) => unit.available),
  );

  /** The patient's contraindications that affect the chosen type. */
  protected readonly warnings = computed(
    () =>
      this.options()?.warnings.find((warning) => warning.type === this.type())?.contraindications ??
      [],
  );

  protected readonly canReserve = computed(
    () =>
      !this.saving() &&
      !this.loading() &&
      this.unitId() !== null &&
      this.end() > this.start() &&
      (this.warnings().length === 0 || this.confirmed()),
  );

  constructor() {
    this.window$
      .pipe(
        tap(() => {
          this.loading.set(true);
          this.loadError.set(null);
        }),
        switchMap((window) =>
          this.api.options(this.appointment.id, window.start, window.end).pipe(
            catchError((error: unknown) => {
              this.loadError.set(
                problemDetailMessage(error, 'No se pudieron cargar los equipos. Intente nuevamente.'),
              );
              return of(null);
            }),
          ),
        ),
        takeUntilDestroyed(inject(DestroyRef)),
      )
      .subscribe((options) => {
        this.loading.set(false);
        if (options) {
          this.loaded(options);
        }
      });
    this.window$.next({ start: null, end: null });
  }

  protected suggested(type: EquipmentType): boolean {
    return this.options()?.suggestedTypes.includes(type) ?? false;
  }

  protected setStart(value: number): void {
    this.start.set(value);
    this.reload();
  }

  protected setEnd(value: number): void {
    this.end.set(value);
    this.reload();
  }

  protected chooseType(type: EquipmentType | null): void {
    if (type && type !== this.type()) {
      this.type.set(type);
      this.unitId.set(null);
      this.confirmed.set(false);
      this.chooseFirstAvailable();
    }
  }

  protected reserve(): void {
    const unitId = this.unitId();
    if (!this.canReserve() || unitId === null) {
      return;
    }
    this.saving.set(true);
    this.errorMessage.set(null);
    this.api
      .reserve(this.appointment.id, {
        unitId,
        start: timeOf(this.start()),
        end: timeOf(this.end()),
        contraindicationsConfirmed: this.warnings().length > 0 && this.confirmed(),
      })
      .subscribe({
        next: (reservation) => this.dialogRef.close(reservation),
        error: (error: unknown) => {
          this.saving.set(false);
          // The patient's record changed meanwhile: the warning is read again
          if (contraindicationsToConfirm(error)) {
            this.confirmed.set(false);
            this.reload();
          } else if (error instanceof HttpErrorResponse && error.status === 409) {
            // Someone took the unit meanwhile: the availability is read again
            this.reload();
          }
          this.errorMessage.set(problemDetailMessage(error, 'No se pudo reservar el equipo.'));
        },
      });
  }

  private reload(): void {
    if (this.end() <= this.start()) {
      return;
    }
    this.window$.next({ start: timeOf(this.start()), end: timeOf(this.end()) });
  }

  private loaded(options: ReservationOptions): void {
    this.options.set(options);
    if (this.type() === null || !this.types().includes(this.type()!)) {
      this.type.set(this.types()[0] ?? null);
    }
    const chosen = options.units.find((unit) => unit.id === this.unitId());
    if (!chosen?.available) {
      this.unitId.set(null);
      this.chooseFirstAvailable();
    }
  }

  private chooseFirstAvailable(): void {
    const unit = this.units().find((candidate) => candidate.available);
    this.unitId.set(unit?.id ?? null);
  }
}

export function openReserveEquipmentDialog(
  dialog: MatDialog,
  data: ReserveEquipmentData,
): Observable<EquipmentReservation | undefined> {
  return dialog
    .open<ReserveEquipmentDialog, ReserveEquipmentData, EquipmentReservation>(
      ReserveEquipmentDialog,
      {
        data,
        width: '600px',
        maxWidth: 'calc(100vw - 32px)',
        autoFocus: 'dialog',
      },
    )
    .afterClosed();
}
