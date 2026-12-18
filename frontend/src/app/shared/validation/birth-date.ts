import { AbstractControl, ValidationErrors, ValidatorFn } from '@angular/forms';

/** Age limits of MEJ-14, the same as the backend's PersonAge. */
export const MAX_AGE = 100;
export const PATIENT_MIN_AGE = 0;
export const STAFF_MIN_AGE = 18;

export const TOO_OLD_MESSAGE = 'La edad no puede ser mayor de 100 años. Revise la fecha de nacimiento.';
export const STAFF_TOO_YOUNG_MESSAGE = 'El personal debe tener al menos 18 años.';

/** Completed years on `today` of someone born on `birthDate` (both yyyy-MM-dd). */
export function completedYears(birthDate: string, today: string): number {
  const [by, bm, bd] = birthDate.split('-').map(Number);
  const [ty, tm, td] = today.split('-').map(Number);
  return ty - by - (tm < bm || (tm === bm && td < bd) ? 1 : 0);
}

/**
 * Validator of the age on `today`: at most 100 completed years (`{ tooOld: true }`) and at least `minAge()`
 * (`{ tooYoung: true }`). The minimum is a function, because a staff member needs 18 and a patient none, and the
 * type of person can change in the same form. Empty and future dates are left to other validators.
 */
export function ageLimitsValidator(today: string, minAge: () => number): ValidatorFn {
  return (control: AbstractControl): ValidationErrors | null => {
    const value = control.value as string | null;
    if (!value || !/^\d{4}-\d{2}-\d{2}$/.test(value) || value > today) {
      return null;
    }
    const age = completedYears(value, today);
    if (age > MAX_AGE) {
      return { tooOld: true };
    }
    return age < minAge() ? { tooYoung: true } : null;
  };
}
