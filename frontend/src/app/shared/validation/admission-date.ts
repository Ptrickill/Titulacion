import { AbstractControl, ValidationErrors, ValidatorFn } from '@angular/forms';

/** Days an admission date may go back (MEJ-14), the same as the backend. */
export const ADMISSION_WINDOW_DAYS = 5;

export const ADMISSION_MESSAGES = {
  future: 'La fecha de ingreso no puede ser futura.',
  tooOld: 'La fecha de ingreso puede ser de hasta 5 días atrás.',
  beforeRegistration: 'La fecha de ingreso puede ser de hasta 5 días antes del registro del paciente.',
} as const;

/** The yyyy-MM-dd date `days` days before the given one. */
export function daysBefore(date: string, days: number): string {
  const [year, month, day] = date.split('-').map(Number);
  const result = new Date(Date.UTC(year, month - 1, day - days));
  return result.toISOString().slice(0, 10);
}

/**
 * The admission date of a patient (MEJ-14). When registering: from 5 days ago to today. When editing, an unchanged
 * date is always accepted (a patient registered before the rule keeps its own) and a changed one goes from 5 days
 * before the registration day to that day. Errors: `{ future }`, `{ tooOld }` and `{ beforeRegistration }`.
 */
export function admissionDateValidator(
  today: string,
  edit?: { registeredOn: string; original: string },
): ValidatorFn {
  return (control: AbstractControl): ValidationErrors | null => {
    const value = control.value as string | null;
    if (!value || (edit && value === edit.original)) {
      return null;
    }
    if (value > today) {
      return { future: true };
    }
    if (!edit) {
      return value < daysBefore(today, ADMISSION_WINDOW_DAYS) ? { tooOld: true } : null;
    }
    return value > edit.registeredOn || value < daysBefore(edit.registeredOn, ADMISSION_WINDOW_DAYS)
      ? { beforeRegistration: true }
      : null;
  };
}
