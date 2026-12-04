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
import { MatSelectModule } from '@angular/material/select';
import { Observable } from 'rxjs';
import { problemDetailMessage } from '../../../core/http/problem-detail';
import {
  EquipmentApi,
  EquipmentType,
  EquipmentUnit,
} from '../../../shared/equipment/equipment-api';
import { EQUIPMENT_TYPE_LABELS, EQUIPMENT_TYPES } from '../../../shared/equipment/equipment-labels';

export interface UnitDialogData {
  /** The unit to edit; none to register one. */
  unit?: EquipmentUnit;
}

/** The same rule as the backend: letters, digits and hyphens, 2 to 20. */
const CODE_PATTERN = /^[A-Za-z0-9-]{2,20}$/;

/**
 * "Registrar equipo" / "Editar equipo" (MEJ-12): name, unique code and type. The type does not change while the unit
 * has reservations that have not ended (the API answers 422). The dialog saves and closes with the unit.
 */
@Component({
  selector: 'app-unit-dialog',
  imports: [
    ReactiveFormsModule,
    MatButtonModule,
    MatDialogModule,
    MatFormFieldModule,
    MatIconModule,
    MatInputModule,
    MatSelectModule,
  ],
  template: `
    <header class="header">
      <div class="icon-tile" aria-hidden="true">
        <mat-icon>precision_manufacturing</mat-icon>
      </div>
      <h2 mat-dialog-title class="title">{{ unit ? 'Editar equipo' : 'Registrar equipo' }}</h2>
    </header>
    <form [formGroup]="form" (ngSubmit)="submit()" novalidate>
      <mat-dialog-content class="fields">
        <mat-form-field appearance="fill">
          <mat-label>Nombre</mat-label>
          <input matInput formControlName="name" maxlength="80" autocomplete="off" />
          <mat-error>Indique el nombre del equipo, hasta 80 caracteres.</mat-error>
        </mat-form-field>
        <mat-form-field appearance="fill">
          <mat-label>Código</mat-label>
          <input matInput formControlName="code" maxlength="20" autocomplete="off" />
          <mat-hint>Letras, números y guiones, por ejemplo US-02</mat-hint>
          <mat-error>El código tiene de 2 a 20 letras, números o guiones.</mat-error>
        </mat-form-field>
        <mat-form-field appearance="fill">
          <mat-label>Tipo</mat-label>
          <mat-select formControlName="type">
            @for (type of types; track type) {
              <mat-option [value]="type">{{ typeLabels[type] }}</mat-option>
            }
          </mat-select>
          <mat-error>Elija el tipo de equipo.</mat-error>
        </mat-form-field>
        @if (errorMessage(); as text) {
          <p class="error" role="alert">{{ text }}</p>
        }
      </mat-dialog-content>
      <mat-dialog-actions align="end">
        <button mat-stroked-button type="button" mat-dialog-close [disabled]="saving()">
          Cancelar
        </button>
        <button mat-flat-button type="submit" [disabled]="saving()">
          {{ saving() ? 'Guardando…' : 'Guardar' }}
        </button>
      </mat-dialog-actions>
    </form>
  `,
  styleUrl: './equipment-dialogs.scss',
})
export class UnitDialog {
  private readonly api = inject(EquipmentApi);
  private readonly dialogRef = inject<MatDialogRef<UnitDialog, EquipmentUnit>>(MatDialogRef);
  protected readonly unit = inject<UnitDialogData>(MAT_DIALOG_DATA).unit;
  protected readonly types = EQUIPMENT_TYPES;
  protected readonly typeLabels = EQUIPMENT_TYPE_LABELS;
  protected readonly saving = signal(false);
  protected readonly errorMessage = signal<string | null>(null);

  protected readonly form = new FormGroup({
    name: new FormControl(this.unit?.name ?? '', {
      nonNullable: true,
      validators: [Validators.required, Validators.maxLength(80)],
    }),
    code: new FormControl(this.unit?.code ?? '', {
      nonNullable: true,
      validators: [Validators.required, Validators.pattern(CODE_PATTERN)],
    }),
    type: new FormControl<EquipmentType | null>(this.unit?.type ?? null, Validators.required),
  });

  protected submit(): void {
    if (this.form.invalid || this.saving()) {
      this.form.markAllAsTouched();
      return;
    }
    const value = this.form.getRawValue();
    const request = { name: value.name.trim(), code: value.code.trim(), type: value.type! };
    this.saving.set(true);
    this.errorMessage.set(null);
    const call = this.unit ? this.api.update(this.unit.id, request) : this.api.create(request);
    call.subscribe({
      next: (unit) => this.dialogRef.close(unit),
      error: (error: unknown) => {
        this.saving.set(false);
        this.errorMessage.set(problemDetailMessage(error, 'No se pudo guardar el equipo.'));
      },
    });
  }
}

export function openUnitDialog(
  dialog: MatDialog,
  data: UnitDialogData = {},
): Observable<EquipmentUnit | undefined> {
  return dialog
    .open<UnitDialog, UnitDialogData, EquipmentUnit>(UnitDialog, {
      data,
      width: '460px',
      maxWidth: 'calc(100vw - 32px)',
      autoFocus: 'first-tabbable',
    })
    .afterClosed();
}
