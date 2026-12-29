import { randomInt } from 'node:crypto';

/** Synthetic people with values that never repeat: the tests share one database and run in any order. */
const LETTERS = 'abcdefghijklmnopqrstuvwxyz';

export function letters(length: number): string {
  return Array.from({ length }, () => LETTERS[randomInt(LETTERS.length)]).join('');
}

/** A word as NameCase stores it, so the pages show it as it was typed. */
function word(length = 8): string {
  const value = letters(length);
  return value.charAt(0).toUpperCase() + value.slice(1);
}

/** The modulo 10 check digit of an Ecuadorian national ID. */
function checkDigit(firstNine: string): number {
  const sum = [...firstNine].reduce((total, digit, index) => {
    const product = Number(digit) * (index % 2 === 0 ? 2 : 1);
    return total + (product > 9 ? product - 9 : product);
  }, 0);
  return (10 - (sum % 10)) % 10;
}

export function nationalId(): string {
  const province = String(randomInt(1, 25)).padStart(2, '0');
  const firstNine = `${province}${randomInt(6)}${String(randomInt(1_000_000)).padStart(6, '0')}`;
  return `${firstNine}${checkDigit(firstNine)}`;
}

/** Ten digits whose check digit is wrong. */
export function wrongNationalId(): string {
  const valid = nationalId();
  return `${valid.slice(0, 9)}${(Number(valid[9]) + 1) % 10}`;
}

/** Follows the rule of the application: letters and numbers, 8 characters or more. */
export function newPassword(): string {
  return `${word(10)}${randomInt(1000, 10_000)}`;
}

export interface Person {
  nationalId: string;
  firstName: string;
  lastName: string;
  fullName: string;
  email: string;
  phone: string;
}

export function newPerson(): Person {
  const firstName = word();
  const lastName = `${word()} ${word()}`;
  return {
    nationalId: nationalId(),
    firstName,
    lastName,
    fullName: `${firstName} ${lastName}`,
    email: `${firstName}.${letters(8)}@example.com`.toLowerCase(),
    phone: `09${String(randomInt(100_000_000)).padStart(8, '0')}`,
  };
}

/** An address of the INEC catalog: a parish of Quito. */
export const ADDRESS = {
  provinceCode: '17',
  cantonCode: '1701',
  parishCode: '170156',
  mainStreet: 'Calle Ficticia',
  streetNumber: 'N10-20',
  crossStreet: 'Avenida de Prueba',
  reference: 'Edificio de prueba',
};
