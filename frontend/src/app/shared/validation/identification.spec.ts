import { FormControl } from '@angular/forms';
import { countryName, PASSPORT_COUNTRIES } from '../people/countries';
import {
  isValidPassportNumber,
  normalizePassportNumber,
  passportCountryValidator,
  passportNumberValidator,
} from './identification';

describe('passport rules (MEJ-15)', () => {
  it('accepts 5 to 20 letters or digits in any case', () => {
    for (const value of ['AB123', 'ab123456', ' ZZ0000001 ', '12345678901234567890', 'A1B2C3']) {
      expect(isValidPassportNumber(value), value).toBe(true);
    }
  });

  it('rejects short, long or symbol numbers', () => {
    for (const value of ['AB12', '123456789012345678901', 'AB 12345', 'AB-12345', 'ÑA12345', 'AB.1234']) {
      expect(isValidPassportNumber(value), value).toBe(false);
    }
  });

  it('normalizes to upper case without outer spaces', () => {
    expect(normalizePassportNumber('  ab123456 ')).toBe('AB123456');
    expect(normalizePassportNumber(null)).toBe('');
  });

  it('leaves an empty number to required and marks a broken one', () => {
    expect(passportNumberValidator(new FormControl(''))).toBeNull();
    expect(passportNumberValidator(new FormControl('ab-1'))).toEqual({ passportNumber: true });
    expect(passportNumberValidator(new FormControl('ab12345'))).toBeNull();
  });

  it('accepts only alpha-3 codes of the list', () => {
    expect(passportCountryValidator(new FormControl('COL'))).toBeNull();
    expect(passportCountryValidator(new FormControl(null))).toBeNull();
    expect(passportCountryValidator(new FormControl('XXX'))).toEqual({ passportCountry: true });
  });

  it('names the countries in Spanish, ordered by name', () => {
    expect(countryName('COL')).toBe('Colombia');
    expect(countryName('ESP')).toBe('España');
    expect(countryName('XXX')).toBe('XXX');
    expect(PASSPORT_COUNTRIES.length).toBe(249);
    const names = PASSPORT_COUNTRIES.map((entry) => entry.name);
    expect(names).toEqual(
      [...names].sort((a, b) => a.localeCompare(b, 'es', { sensitivity: 'base' })),
    );
  });
});
