import { FormControl } from '@angular/forms';
import { emailError, emailValidator, normalizeEmail } from './email';

describe('email (MEJ-14)', () => {
  it('normalizes spaces and case', () => {
    expect(normalizeEmail('  Rosa.Ortiz@Correo.EC ')).toBe('rosa.ortiz@correo.ec');
    expect(normalizeEmail(null)).toBe('');
  });

  it('accepts the usual addresses', () => {
    for (const email of ['a@b.ec', 'rosa.ortiz+citas@correo.com.ec', ' ROSA@MI-DOMINIO.COM ']) {
      expect(emailError(email)).toBeNull();
    }
  });

  it('asks for 6 to 100 characters', () => {
    expect(emailError('a@b.e')).toBe('length');
    expect(emailError(`${'a'.repeat(64)}@${'b'.repeat(32)}.ec`)).toBeNull();
    expect(emailError(`${'a'.repeat(64)}@${'b'.repeat(33)}.ec`)).toBe('length');
  });

  it('rejects an address without a dot in the domain or with spaces', () => {
    for (const email of ['rosa@correo', 'rosa@@correo.ec', 'rosa correo@x.ec', 'rosa@correo.e', '.rosa@correo.ec', 'rosa..o@correo.ec']) {
      expect(emailError(email)).toBe('format');
    }
  });

  it('leaves an empty value to required', () => {
    expect(emailValidator(new FormControl(''))).toBeNull();
    expect(emailValidator(new FormControl('rosa@correo'))).toEqual({ emailAddress: 'format' });
  });
});
