import { AbstractControl, ValidationErrors, ValidatorFn } from '@angular/forms';

/** Which rule an invalid first name or last name breaks (MEJ-14). */
export type PersonNameError = 'length' | 'characters';

export const PERSON_NAME_MIN_LENGTH = 2;
export const PERSON_NAME_MAX_LENGTH = 50;

const LETTERS = /^\p{Script=Latin}+(?:[ '-]\p{Script=Latin}+)*$/u;

/**
 * Composed characters, the typographic apostrophe (’) as a plain one and single spaces without spaces at the ends:
 * the value as the backend checks it (PersonName.normalize).
 */
export function normalizePersonName(value: string | null | undefined): string {
  return (value ?? '').normalize('NFC').replace(/’/g, "'").trim().replace(/\s+/g, ' ');
}

/**
 * The rule of the first names and the last names of patients and staff, the same as the backend's PersonName: from 2
 * to 50 characters, only letters of the Latin script (with accents, ñ and diaeresis) separated by one space,
 * apostrophe or hyphen. Returns null when the value follows it.
 */
export function personNameError(value: string | null | undefined): PersonNameError | null {
  const normalized = normalizePersonName(value);
  if (normalized.length < PERSON_NAME_MIN_LENGTH || normalized.length > PERSON_NAME_MAX_LENGTH) {
    return 'length';
  }
  return LETTERS.test(normalized) ? null : 'characters';
}

/** Form validator: `{ personName: PersonNameError }`; empty values are left to `required`. */
export const personNameValidator: ValidatorFn = (
  control: AbstractControl,
): ValidationErrors | null => {
  const value = (control.value as string | null) ?? '';
  if (!value.trim()) {
    return null;
  }
  const error = personNameError(value);
  return error ? { personName: error } : null;
};

/** Spanish message of each rule, the same as the API's. */
export const PERSON_NAME_MESSAGES: Record<PersonNameError, string> = {
  length: 'Escriba entre 2 y 50 caracteres.',
  characters: "Use solo letras, espacios, apóstrofo (') o guion (-).",
};
