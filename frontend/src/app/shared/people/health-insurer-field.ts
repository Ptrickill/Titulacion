import { Component, input } from '@angular/core';
import {
  AbstractControl,
  FormControl,
  ReactiveFormsModule,
  ValidationErrors,
  ValidatorFn,
} from '@angular/forms';
import { MatFormFieldModule } from '@angular/material/form-field';
import { MatInputModule } from '@angular/material/input';
import { MatSelectModule } from '@angular/material/select';
import {
  collapseInsurerText,
  HEALTH_INSURER_MESSAGES,
  HEALTH_INSURER_OTHER_MAX_LENGTH,
  HEALTH_INSURER_OTHER_MIN_LENGTH,
  HEALTH_INSURERS,
  HEALTH_PLAN_TYPES,
  HealthInsurer,
  HealthPlanType,
} from './health-insurers';

/** The text of "Otra (especifique)": from 2 to 60 characters (`{ other: true }`); empty is left to `required`. */
export const healthInsurerOtherValidator: ValidatorFn = (
  control: AbstractControl,
): ValidationErrors | null => {
  const text = collapseInsurerText(control.value as string | null);
  return text &&
    (text.length < HEALTH_INSURER_OTHER_MIN_LENGTH || text.length > HEALTH_INSURER_OTHER_MAX_LENGTH)
    ? { other: true }
    : null;
};

/**
 * The private insurer of a patient with health insurance (MEJ-17): a select of the closed list, "¿Cuál?" for "Otra
 * (especifique)" and "Tipo de plan" (Individual or Corporativo) for BMI Igualas Médicas. The form enables only the
 * controls that apply, so the hidden ones neither validate nor block the step.
 */
@Component({
  selector: 'app-health-insurer-field',
  imports: [ReactiveFormsModule, MatFormFieldModule, MatInputModule, MatSelectModule],
  template: `
    <mat-form-field appearance="fill" subscriptSizing="dynamic">
      <mat-label>Aseguradora</mat-label>
      <mat-select id="health-insurer-field" [formControl]="insurer()">
        @for (option of insurers; track option.code) {
          <mat-option [value]="option.code">{{ option.label }}</mat-option>
        }
      </mat-select>
      <mat-hint>Medicina prepagada; cualquier otra, con "Otra (especifique)"</mat-hint>
      <mat-error>{{ messages.required }}</mat-error>
    </mat-form-field>
    @if (insurer().value === 'OTHER') {
      <mat-form-field appearance="fill" subscriptSizing="dynamic">
        <mat-label>¿Cuál?</mat-label>
        <input
          matInput
          id="health-insurer-other-field"
          [formControl]="other()"
          autocomplete="off"
          [attr.maxlength]="maxLength"
        />
        <mat-hint align="end">{{ other().value.length }}/{{ maxLength }}</mat-hint>
        <mat-error>{{ messages.other }}</mat-error>
      </mat-form-field>
    }
    @if (insurer().value === 'BMI_IGUALAS') {
      <mat-form-field appearance="fill" subscriptSizing="dynamic">
        <mat-label>Tipo de plan</mat-label>
        <mat-select id="health-plan-type-field" [formControl]="planType()">
          @for (option of planTypes; track option.code) {
            <mat-option [value]="option.code">{{ option.label }}</mat-option>
          }
        </mat-select>
        <mat-error>{{ messages.planType }}</mat-error>
      </mat-form-field>
    }
  `,
  styles: `
    :host {
      display: grid;
      gap: var(--re-space-3, 12px);
    }
    mat-form-field {
      width: 100%;
    }
  `,
})
export class HealthInsurerField {
  readonly insurer = input.required<FormControl<HealthInsurer | null>>();
  readonly other = input.required<FormControl<string>>();
  readonly planType = input.required<FormControl<HealthPlanType | null>>();

  protected readonly insurers = HEALTH_INSURERS;
  protected readonly planTypes = HEALTH_PLAN_TYPES;
  protected readonly messages = HEALTH_INSURER_MESSAGES;
  protected readonly maxLength = HEALTH_INSURER_OTHER_MAX_LENGTH;
}
