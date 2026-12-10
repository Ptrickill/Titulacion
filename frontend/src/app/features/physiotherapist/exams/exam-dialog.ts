import { DatePipe } from '@angular/common';
import { Component, inject, signal } from '@angular/core';
import {
  FormControl,
  NonNullableFormBuilder,
  ReactiveFormsModule,
  Validators,
} from '@angular/forms';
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
import { BODY_ZONES, VIEW_LABELS, zoneLabelWithView } from '../../../shared/body-chart/body-zones';
import { DateField } from '../../../shared/forms/date-field';
import { TREATMENT_STATUS_LABELS } from '../../../shared/clinical/treatment-labels';
import { todayIso } from '../assessment/assessment-rules';
import {
  Exam,
  EXAM_TYPE_LABELS,
  EXAM_TYPES,
  ExamApi,
  ExamRequest,
  ExamTreatmentOption,
  ExamType,
} from './exam-api';

export interface ExamDialogData {
  patientId: number;
  treatments: ExamTreatmentOption[];
  /** The treatment of the record page, chosen for a new exam. */
  treatmentId: number | null;
  /** The exam to edit, or none to register one. */
  exam?: Exam;
}

export const FINDINGS_MAX = 500;

/**
 * "Registrar examen" / "Editar examen" (MEJ-11): type, date (today or before), treatment, body zone and short findings.
 * Saves by itself and closes with the stored exam; the files are attached afterwards in the list.
 */
@Component({
  selector: 'app-exam-dialog',
  imports: [
    DatePipe,
    ReactiveFormsModule,
    MatButtonModule,
    MatDialogModule,
    MatFormFieldModule,
    MatIconModule,
    MatInputModule,
    MatSelectModule,
    DateField,
  ],
  template: `
    <h2 mat-dialog-title>{{ data.exam ? 'Editar examen' : 'Registrar examen' }}</h2>
    <form [formGroup]="form" (ngSubmit)="save()" novalidate>
      <mat-dialog-content class="form">
        <mat-form-field appearance="fill" subscriptSizing="dynamic">
          <mat-label>Tipo de examen</mat-label>
          <mat-select formControlName="type">
            @for (type of types; track type) {
              <mat-option [value]="type">{{ typeLabels[type] }}</mat-option>
            }
          </mat-select>
          @if (form.controls.type.hasError('required')) {
            <mat-error>Elija el tipo de examen.</mat-error>
          }
        </mat-form-field>

        <app-date-field
          [control]="form.controls.examDate"
          label="Fecha del examen"
          [max]="today"
          [messages]="{ required: 'Indique la fecha del examen.' }"
        />

        <mat-form-field appearance="fill" subscriptSizing="dynamic" class="re-wrap-select">
          <mat-label>Tratamiento</mat-label>
          <mat-select formControlName="treatmentId">
            <mat-option [value]="null">Sin tratamiento</mat-option>
            @for (treatment of data.treatments; track treatment.id) {
              <mat-option [value]="treatment.id">
                Tratamiento {{ treatment.number }} · desde
                {{ treatment.startDate | date: 'dd/MM/yyyy' }} · {{ statusLabel(treatment.status) }}
              </mat-option>
            }
          </mat-select>
        </mat-form-field>

        <mat-form-field appearance="fill" subscriptSizing="dynamic">
          <mat-label>Región estudiada (opcional)</mat-label>
          <mat-select formControlName="zoneCode">
            <mat-option [value]="null">Sin región</mat-option>
            @for (group of zoneGroups; track group.view) {
              <mat-optgroup [label]="group.label">
                @for (zone of group.zones; track zone.code) {
                  <mat-option [value]="zone.code">{{ zone.label }}</mat-option>
                }
              </mat-optgroup>
            }
          </mat-select>
        </mat-form-field>

        <mat-form-field appearance="fill" subscriptSizing="dynamic">
          <mat-label>Hallazgos (opcional)</mat-label>
          <textarea
            matInput
            formControlName="findings"
            rows="3"
            [maxlength]="findingsMax"
          ></textarea>
          <mat-hint align="end"
            >{{ form.controls.findings.value.length }} / {{ findingsMax }}</mat-hint
          >
        </mat-form-field>

        @if (error(); as message) {
          <p class="error" role="alert">
            <mat-icon aria-hidden="true">error</mat-icon>
            <span>{{ message }}</span>
          </p>
        }
      </mat-dialog-content>
      <mat-dialog-actions align="end">
        <button mat-stroked-button type="button" mat-dialog-close [disabled]="saving()">
          Cancelar
        </button>
        <button mat-flat-button type="submit" [disabled]="saving()">
          {{ data.exam ? 'Guardar cambios' : 'Registrar' }}
        </button>
      </mat-dialog-actions>
    </form>
  `,
  styles: `
    .form {
      display: flex;
      flex-direction: column;
      gap: var(--re-space-3);
    }

    .error {
      display: flex;
      gap: var(--re-space-2);
      align-items: center;
      margin: 0;
      color: var(--re-danger);
      font-size: 13px;
    }
  `,
})
export class ExamDialog {
  protected readonly data = inject<ExamDialogData>(MAT_DIALOG_DATA);
  private readonly dialogRef = inject<MatDialogRef<ExamDialog, Exam>>(MatDialogRef);
  private readonly api = inject(ExamApi);

  protected readonly types = EXAM_TYPES;
  protected readonly typeLabels = EXAM_TYPE_LABELS;
  protected readonly findingsMax = FINDINGS_MAX;
  protected readonly today = todayIso();
  protected readonly zoneGroups = (['FRONT', 'BACK'] as const).map((view) => ({
    view,
    label: VIEW_LABELS[view],
    zones: BODY_ZONES.filter((zone) => zone.view === view).map((zone) => ({
      code: zone.code,
      label: zoneLabelWithView(zone.code),
    })),
  }));

  protected readonly form = inject(NonNullableFormBuilder).group({
    type: new FormControl<ExamType | null>(this.data.exam?.type ?? null, Validators.required),
    examDate: [this.data.exam?.examDate ?? this.today, Validators.required],
    treatmentId: new FormControl<number | null>(
      this.data.exam ? this.data.exam.treatmentId : this.data.treatmentId,
    ),
    zoneCode: new FormControl<string | null>(this.data.exam?.zoneCode ?? null),
    findings: [this.data.exam?.findings ?? '', Validators.maxLength(FINDINGS_MAX)],
  });

  protected readonly saving = signal(false);
  protected readonly error = signal<string | null>(null);

  protected statusLabel(status: string): string {
    return (TREATMENT_STATUS_LABELS as Record<string, string>)[status] ?? status;
  }

  protected save(): void {
    this.form.markAllAsTouched();
    if (this.form.invalid || this.saving()) {
      return;
    }
    const value = this.form.getRawValue();
    if (value.examDate > this.today) {
      this.error.set('La fecha del examen no puede ser posterior a hoy.');
      return;
    }
    const request: ExamRequest = {
      type: value.type!,
      examDate: value.examDate,
      treatmentId: value.treatmentId,
      zoneCode: value.zoneCode,
      findings: value.findings.trim() === '' ? null : value.findings.trim(),
    };
    this.saving.set(true);
    this.error.set(null);
    const call = this.data.exam
      ? this.api.update(this.data.patientId, this.data.exam.id, request)
      : this.api.create(this.data.patientId, request);
    call.subscribe({
      next: (exam) => this.dialogRef.close(exam),
      error: (error) => {
        this.saving.set(false);
        this.error.set(
          problemDetailMessage(error, 'No se pudo guardar el examen. Intente nuevamente.'),
        );
      },
    });
  }
}

export function openExamDialog(
  dialog: MatDialog,
  data: ExamDialogData,
): Observable<Exam | undefined> {
  return dialog
    .open<ExamDialog, ExamDialogData, Exam>(ExamDialog, {
      data,
      width: '560px',
      maxWidth: 'calc(100vw - 32px)',
      autoFocus: 'first-tabbable',
    })
    .afterClosed();
}
