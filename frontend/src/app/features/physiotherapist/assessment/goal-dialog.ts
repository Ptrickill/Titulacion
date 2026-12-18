import { Component, computed, inject } from '@angular/core';
import { toSignal } from '@angular/core/rxjs-interop';
import {
  FormControl,
  NonNullableFormBuilder,
  ReactiveFormsModule,
  Validators,
} from '@angular/forms';
import { MatButtonModule } from '@angular/material/button';
import { MatButtonToggleModule } from '@angular/material/button-toggle';
import {
  MAT_DIALOG_DATA,
  MatDialog,
  MatDialogModule,
  MatDialogRef,
} from '@angular/material/dialog';
import { MatFormFieldModule } from '@angular/material/form-field';
import { MatInputModule } from '@angular/material/input';
import { MatSelectModule } from '@angular/material/select';
import { Observable, startWith } from 'rxjs';
import { ClinicalCatalog, Goal, GoalRequest } from './assessment-api';
import { labelOf } from './assessment-rules';

export interface GoalDialogData {
  catalog: ClinicalCatalog;
  /** The goal to edit (with its status), or none to add one. */
  goal?: Goal;
}

/**
 * "Objetivo SMART" (MEJ-08): the term, a template or a short text, what it measures (the movement or the scale), the
 * target and the weeks; when editing, also whether it was achieved. A template fixes the metric. Closes with the
 * request, which the plan tab sends.
 */
@Component({
  selector: 'app-goal-dialog',
  imports: [
    ReactiveFormsModule,
    MatButtonModule,
    MatButtonToggleModule,
    MatDialogModule,
    MatFormFieldModule,
    MatInputModule,
    MatSelectModule,
  ],
  template: `
    <h2 mat-dialog-title>{{ data.goal ? 'Editar objetivo' : 'Agregar objetivo' }}</h2>
    <mat-dialog-content>
      <form class="form" [formGroup]="form" novalidate>
        <mat-button-toggle-group
          formControlName="term"
          aria-label="Plazo"
          hideSingleSelectionIndicator
        >
          @for (term of data.catalog.goalTerms; track term.code) {
            <mat-button-toggle [value]="term.code">{{ term.label }}</mat-button-toggle>
          }
        </mat-button-toggle-group>

        <mat-form-field appearance="fill" subscriptSizing="dynamic">
          <mat-label>Objetivo</mat-label>
          <mat-select formControlName="template">
            @for (template of data.catalog.goalTemplates; track template.code) {
              <mat-option [value]="template.code">{{ template.label }}</mat-option>
            }
            <mat-option [value]="null">Otro (texto corto)</mat-option>
          </mat-select>
        </mat-form-field>

        @if (!value().template) {
          <mat-form-field appearance="fill" subscriptSizing="dynamic">
            <mat-label>Describa el objetivo</mat-label>
            <input matInput formControlName="description" maxlength="200" autocomplete="off" />
          </mat-form-field>
          <mat-form-field appearance="fill" subscriptSizing="dynamic">
            <mat-label>Qué mide</mat-label>
            <mat-select formControlName="metric">
              @for (metric of data.catalog.goalMetrics; track metric.code) {
                <mat-option [value]="metric.code">{{ metric.label }}</mat-option>
              }
            </mat-select>
          </mat-form-field>
        }

        @if (metric() === 'ROM_DEGREES') {
          <mat-form-field appearance="fill" subscriptSizing="dynamic">
            <mat-label>Movimiento</mat-label>
            <mat-select formControlName="metricReference">
              @for (movement of data.catalog.movements; track movement.code) {
                <mat-option [value]="movement.code">
                  {{ regionLabel(movement.region) }} · {{ movement.label }}
                </mat-option>
              }
            </mat-select>
          </mat-form-field>
        }
        @if (metric() === 'SCALE_SCORE') {
          <mat-form-field appearance="fill" subscriptSizing="dynamic">
            <mat-label>Escala</mat-label>
            <mat-select formControlName="metricReference">
              @for (scale of data.catalog.scales; track scale.code) {
                <mat-option [value]="scale.code">{{ scale.label }}</mat-option>
              }
            </mat-select>
          </mat-form-field>
        }

        <div class="pair">
          @if (metric() !== 'OTHER') {
            <mat-form-field appearance="fill" subscriptSizing="dynamic">
              <mat-label>{{
                metric() === 'PAIN_SCORE' ? 'EVA meta (0 a 10)' : 'Valor meta'
              }}</mat-label>
              <input matInput type="number" formControlName="targetValue" step="0.5" />
            </mat-form-field>
          }
          <mat-form-field appearance="fill" subscriptSizing="dynamic">
            <mat-label>Plazo (semanas)</mat-label>
            <input matInput type="number" formControlName="targetWeeks" min="1" max="104" />
          </mat-form-field>
        </div>

        @if (data.goal) {
          <mat-button-toggle-group
            formControlName="status"
            aria-label="Estado del objetivo"
            hideSingleSelectionIndicator
          >
            @for (status of data.catalog.goalStatuses; track status.code) {
              <mat-button-toggle [value]="status.code">{{ status.label }}</mat-button-toggle>
            }
          </mat-button-toggle-group>
        }
      </form>
    </mat-dialog-content>
    <mat-dialog-actions align="end">
      <button mat-button type="button" mat-dialog-close>Cancelar</button>
      <button mat-flat-button type="button" (click)="save()">Guardar objetivo</button>
    </mat-dialog-actions>
  `,
  styles: `
    .form {
      display: grid;
      gap: var(--re-space-3);
      padding-top: var(--re-space-2);
    }
    .pair {
      display: grid;
      grid-template-columns: repeat(auto-fit, minmax(176px, 1fr));
      gap: var(--re-space-3);
    }
    mat-button-toggle-group {
      --mat-standard-button-toggle-height: 36px;
      flex-wrap: wrap;
    }
  `,
})
export class GoalDialog {
  protected readonly data = inject<GoalDialogData>(MAT_DIALOG_DATA);
  private readonly ref = inject<MatDialogRef<GoalDialog, GoalRequest>>(MatDialogRef);

  protected readonly form = inject(NonNullableFormBuilder).group({
    term: [this.data.goal?.term ?? 'SHORT', Validators.required],
    template: new FormControl<string | null>(
      this.data.goal ? this.data.goal.template : 'REDUCE_PAIN',
    ),
    description: [this.data.goal?.description ?? '', Validators.maxLength(200)],
    metric: [this.data.goal?.metric ?? 'PAIN_SCORE'],
    metricReference: new FormControl<string | null>(this.data.goal?.metricReference ?? null),
    targetValue: new FormControl<number | null>(this.data.goal?.targetValue ?? null),
    targetWeeks: new FormControl<number | null>(this.data.goal?.targetWeeks ?? 4, [
      Validators.required,
      Validators.min(1),
      Validators.max(104),
    ]),
    status: [this.data.goal?.status ?? 'IN_PROGRESS'],
  });

  protected readonly value = toSignal(
    this.form.valueChanges.pipe(startWith(this.form.getRawValue())),
    { initialValue: this.form.getRawValue() },
  );

  /** A template fixes what the goal measures. */
  protected readonly metric = computed(() => {
    const value = this.value();
    const template = this.data.catalog.goalTemplates.find((t) => t.code === value.template);
    return template?.metric ?? value.metric ?? 'OTHER';
  });

  protected regionLabel(code: string): string {
    return labelOf(this.data.catalog.bodyRegions, code);
  }

  protected save(): void {
    this.form.markAllAsTouched();
    if (this.form.invalid) {
      return;
    }
    const value = this.form.getRawValue();
    const metric = this.metric();
    this.ref.close({
      term: value.term,
      template: value.template,
      description: value.template ? null : value.description.trim() || null,
      metric,
      metricReference:
        metric === 'ROM_DEGREES' || metric === 'SCALE_SCORE' ? value.metricReference : null,
      targetValue: metric === 'OTHER' ? null : value.targetValue,
      targetWeeks: value.targetWeeks!,
      status: this.data.goal ? value.status : undefined,
    });
  }
}

export function openGoalDialog(
  dialog: MatDialog,
  data: GoalDialogData,
): Observable<GoalRequest | undefined> {
  return dialog
    .open<GoalDialog, GoalDialogData, GoalRequest>(GoalDialog, {
      data,
      width: '520px',
      maxWidth: 'calc(100vw - 32px)',
    })
    .afterClosed();
}
