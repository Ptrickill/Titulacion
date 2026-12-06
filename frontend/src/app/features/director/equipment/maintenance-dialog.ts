import { Component, inject, signal } from '@angular/core';
import { FormControl, FormGroup, ReactiveFormsModule, Validators } from '@angular/forms';
import { MatButtonModule } from '@angular/material/button';
import {
  MAT_DIALOG_DATA,
  MatDialog,
  MatDialogModule,
  MatDialogRef,
} from '@angular/material/dialog';
import { MatFormFieldModule } from '@angular/material/form-field';
import { MatIconModule } from '@angular/material/icon';
import { MatInputModule } from '@angular/material/input';
import { MatTimepickerModule } from '@angular/material/timepicker';
import { Observable } from 'rxjs';
import { problemDetailMessage } from '../../../core/http/problem-detail';
import {
  BlockChange,
  EquipmentApi,
  EquipmentUnit,
} from '../../../shared/equipment/equipment-api';
import {
  affectedReservations,
  reservationCount,
} from '../../../shared/equipment/equipment-labels';
import { DateField } from '../../../shared/forms/date-field';
import { fromHourMinute, toHourMinute } from '../../../shared/forms/ec-date-adapter';
import { todayIsoDate } from '../../../shared/people/patient-age';

export interface MaintenanceDialogData {
  unit: EquipmentUnit;
  /** HH:mm, the clinic's hours: the bounds of the time pickers. */
  openingTime?: string;
  closingTime?: string;
}

/**
 * "Programar mantenimiento" (MEJ-12): a clinic day, a window inside the clinic's hours and the reason. When the
 * window overlaps reservations, the API answers how many: the dialog says so and, confirmed, releases them (the
 * physiotherapists see them as "Mantenimiento del equipo"). It closes with the block and the released count.
 */
@Component({
  selector: 'app-maintenance-dialog',
  imports: [
    ReactiveFormsModule,
    MatButtonModule,
    MatDialogModule,
    MatFormFieldModule,
    MatIconModule,
    MatInputModule,
    MatTimepickerModule,
    DateField,
  ],
  template: `
    <header class="header">
      <div class="icon-tile" aria-hidden="true">
        <mat-icon>build</mat-icon>
      </div>
      <div>
        <h2 mat-dialog-title class="title">Programar mantenimiento</h2>
        <p class="subtitle">{{ data.unit.name }} · {{ data.unit.code }}</p>
      </div>
    </header>
    <form [formGroup]="form" (ngSubmit)="submit()" novalidate>
      <mat-dialog-content class="fields">
        <div class="window">
          <app-date-field
            [control]="form.controls.date"
            label="Día"
            [min]="today"
            [messages]="{ required: 'Indique el día.' }"
          />
          <mat-form-field appearance="fill" subscriptSizing="dynamic">
            <mat-label>Desde</mat-label>
            <input
              matInput
              formControlName="start"
              [matTimepicker]="startPicker"
              [matTimepickerMin]="minTime"
              [matTimepickerMax]="maxTime"
            />
            <mat-timepicker-toggle matIconSuffix [for]="startPicker" />
            <mat-timepicker #startPicker interval="30m" />
          </mat-form-field>
          <mat-form-field appearance="fill" subscriptSizing="dynamic">
            <mat-label>Hasta</mat-label>
            <input
              matInput
              formControlName="end"
              [matTimepicker]="endPicker"
              [matTimepickerMin]="minTime"
              [matTimepickerMax]="maxTime"
            />
            <mat-timepicker-toggle matIconSuffix [for]="endPicker" />
            <mat-timepicker #endPicker interval="30m" />
          </mat-form-field>
        </div>
        @if (inverted()) {
          <p class="error" role="alert">La hora de inicio debe ser anterior a la de fin.</p>
        }
        <mat-form-field appearance="fill">
          <mat-label>Motivo</mat-label>
          <input matInput formControlName="reason" maxlength="150" autocomplete="off" />
          <mat-hint align="end">{{ form.controls.reason.value.length }} / 150</mat-hint>
          <mat-error>Indique el motivo del mantenimiento, hasta 150 caracteres.</mat-error>
        </mat-form-field>
        @if (toRelease(); as count) {
          <p class="warning" role="alert">
            <mat-icon aria-hidden="true">warning</mat-icon>
            <span
              >El mantenimiento se cruza con {{ count === 1 ? 'una reserva' : count + ' reservas' }}.
              Si continúa, se liberarán y cada fisioterapeuta verá el motivo "Mantenimiento del
              equipo".</span
            >
          </p>
        }
        @if (errorMessage(); as text) {
          <p class="error" role="alert">{{ text }}</p>
        }
      </mat-dialog-content>
      <mat-dialog-actions align="end">
        <button mat-stroked-button type="button" mat-dialog-close [disabled]="saving()">
          Cancelar
        </button>
        <button mat-flat-button type="submit" [disabled]="saving()">
          @if (saving()) {
            Guardando…
          } @else if (toRelease(); as count) {
            Liberar {{ reservationCount(count) }} y programar
          } @else {
            Programar
          }
        </button>
      </mat-dialog-actions>
    </form>
  `,
  styleUrl: './equipment-dialogs.scss',
})
export class MaintenanceDialog {
  private readonly api = inject(EquipmentApi);
  private readonly dialogRef = inject<MatDialogRef<MaintenanceDialog, BlockChange>>(MatDialogRef);
  protected readonly data = inject<MaintenanceDialogData>(MAT_DIALOG_DATA);
  protected readonly today = todayIsoDate();
  protected readonly minTime = fromHourMinute(this.data.openingTime ?? '07:00');
  protected readonly maxTime = fromHourMinute(this.data.closingTime ?? '20:00');
  protected readonly reservationCount = reservationCount;

  protected readonly saving = signal(false);
  protected readonly errorMessage = signal<string | null>(null);
  /** The reservations the window would release, once the API said so; confirming the submit releases them. */
  protected readonly toRelease = signal<number | null>(null);
  protected readonly inverted = signal(false);

  protected readonly form = new FormGroup({
    date: new FormControl(this.today, { nonNullable: true, validators: Validators.required }),
    start: new FormControl<Date | null>(fromHourMinute('13:00'), Validators.required),
    end: new FormControl<Date | null>(fromHourMinute('15:00'), Validators.required),
    reason: new FormControl('', {
      nonNullable: true,
      validators: [Validators.required, Validators.maxLength(150)],
    }),
  });

  constructor() {
    // Another window may overlap other reservations: the confirmation is asked again
    this.form.valueChanges.subscribe(() => {
      this.toRelease.set(null);
      this.inverted.set(false);
    });
  }

  protected submit(): void {
    if (this.form.invalid || this.saving()) {
      this.form.markAllAsTouched();
      return;
    }
    const value = this.form.getRawValue();
    const start = toHourMinute(value.start);
    const end = toHourMinute(value.end);
    if (start >= end) {
      this.inverted.set(true);
      return;
    }
    const release = this.toRelease() !== null;
    this.saving.set(true);
    this.errorMessage.set(null);
    this.api
      .planMaintenance(this.data.unit.id, {
        date: value.date,
        start,
        end,
        reason: value.reason.trim(),
        releaseReservations: release,
      })
      .subscribe({
        next: (change) => this.dialogRef.close(change),
        error: (error: unknown) => {
          this.saving.set(false);
          const count = affectedReservations(error);
          if (count !== null && !release) {
            this.toRelease.set(count);
            return;
          }
          this.errorMessage.set(
            problemDetailMessage(error, 'No se pudo programar el mantenimiento.'),
          );
        },
      });
  }
}

export function openMaintenanceDialog(
  dialog: MatDialog,
  data: MaintenanceDialogData,
): Observable<BlockChange | undefined> {
  return dialog
    .open<MaintenanceDialog, MaintenanceDialogData, BlockChange>(MaintenanceDialog, {
      data,
      width: '560px',
      maxWidth: 'calc(100vw - 32px)',
      autoFocus: 'first-tabbable',
    })
    .afterClosed();
}
