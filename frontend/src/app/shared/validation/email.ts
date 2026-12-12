import { AbstractControl, ValidationErrors, ValidatorFn } from '@angular/forms';

/** Which rule an invalid email breaks (MEJ-14). */
export type EmailError = 'length' | 'format';

export const EMAIL_MIN_LENGTH = 6;
export const EMAIL_MAX_LENGTH = 100;

const LABEL = '[a-z0-9](?:[a-z0-9-]*[a-z0-9])?';
const FORMAT = new RegExp(
  "^[a-z0-9!#$%&'*+/=?^_`{|}~-]+(?:\\.[a-z0-9!#$%&'*+/=?^_`{|}~-]+)*@" +
    `${LABEL}(?:\\.${LABEL})*\\.[a-z]{2,}$`,
);

/** Without spaces at the ends and in lower case, as every email is stored (the backend's EmailAddress.normalize). */
export function normalizeEmail(value: string | null | undefined): string {
  return (value ?? '').trim().toLowerCase();
}

/**
 * The rule of the emails of the registration and edition forms, the same as the backend's EmailAddress: from 6 to
 * 100 characters and local@domain.tld, with a dot in the domain. Returns null when the email follows it.
 */
export function emailError(value: string | null | undefined): EmailError | null {
  const normalized = normalizeEmail(value);
  if (normalized.length < EMAIL_MIN_LENGTH || normalized.length > EMAIL_MAX_LENGTH) {
    return 'length';
  }
  return FORMAT.test(normalized) ? null : 'format';
}

/** Form validator: `{ emailAddress: EmailError }`; empty values are left to `required`. */
export const emailValidator: ValidatorFn = (control: AbstractControl): ValidationErrors | null => {
  const value = (control.value as string | null) ?? '';
  if (!value.trim()) {
    return null;
  }
  const error = emailError(value);
  return error ? { emailAddress: error } : null;
};

/** Spanish message of each rule, the same as the API's. */
export const EMAIL_MESSAGES: Record<EmailError, string> = {
  length: 'El correo debe tener entre 6 y 100 caracteres.',
  format: 'Ingrese un correo válido, por ejemplo nombre@dominio.com.',
};
