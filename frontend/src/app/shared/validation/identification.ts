import { AbstractControl, ValidationErrors, ValidatorFn } from '@angular/forms';
import { isPassportCountry } from '../people/countries';

/** MEJ-15: the same limits and messages as `Passport` of the backend. */
export const PASSPORT_NUMBER_MIN_LENGTH = 5;
export const PASSPORT_NUMBER_MAX_LENGTH = 20;

export const PASSPORT_MESSAGES = {
  country: 'Elija el país que emitió el pasaporte.',
  required: 'Ingrese el número de pasaporte.',
  number: 'El pasaporte debe tener de 5 a 20 letras o dígitos, sin espacios ni símbolos.',
} as const;

/** Without spaces at the ends and in upper case, as the API stores it. */
export function normalizePassportNumber(value: string | null | undefined): string {
  return (value ?? '').trim().toUpperCase();
}

/**
 * Whether a passport number follows the rule: 5 to 20 letters (A–Z) or digits once normalized. The characters are
 * checked one by one, without a regular expression that could backtrack.
 */
export function isValidPassportNumber(value: string | null | undefined): boolean {
  const normalized = normalizePassportNumber(value);
  if (
    normalized.length < PASSPORT_NUMBER_MIN_LENGTH ||
    normalized.length > PASSPORT_NUMBER_MAX_LENGTH
  ) {
    return false;
  }
  for (const char of normalized) {
    const isLetter = char >= 'A' && char <= 'Z';
    const isDigit = char >= '0' && char <= '9';
    if (!isLetter && !isDigit) {
      return false;
    }
  }
  return true;
}

/** `{ passportNumber: true }` when the number breaks the rule; an empty value is left to `Validators.required`. */
export const passportNumberValidator: ValidatorFn = (
  control: AbstractControl,
): ValidationErrors | null => {
  const value = control.value as string | null;
  if (!value || !value.trim()) {
    return null;
  }
  return isValidPassportNumber(value) ? null : { passportNumber: true };
};

/** `{ passportCountry: true }` when the value is not an alpha-3 code of the list; empty is left to required. */
export const passportCountryValidator: ValidatorFn = (
  control: AbstractControl,
): ValidationErrors | null => {
  const value = control.value as string | null;
  return !value || isPassportCountry(value) ? null : { passportCountry: true };
};
