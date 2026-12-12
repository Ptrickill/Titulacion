import { FormControl } from '@angular/forms';
import { normalizePersonName, personNameError, personNameValidator } from './person-name';

describe('person name (MEJ-14)', () => {
  it('accepts Latin letters with accents and the three separators', () => {
    for (const name of ['María José', 'Ñusta Güilcapi', "O'Brien", 'Pérez-Gómez', 'de la Torre', 'Lí']) {
      expect(personNameError(name)).toBeNull();
    }
  });

  it('normalizes the spaces, the typographic apostrophe and the decomposed accents', () => {
    expect(normalizePersonName('  María   José ')).toBe('María José');
    expect(normalizePersonName('O’Brien')).toBe("O'Brien");
    expect(normalizePersonName('José')).toBe('José');
    expect(personNameError('José')).toBeNull();
  });

  it('asks for 2 to 50 characters', () => {
    expect(personNameError('A')).toBe('length');
    expect(personNameError('a'.repeat(50))).toBeNull();
    expect(personNameError('a'.repeat(51))).toBe('length');
  });

  it('rejects digits, symbols, repeated separators and other scripts', () => {
    for (const name of ['Juan2', 'Ana.', 'Ana--María', '-Ana', "Ana'", 'Иван', '李娜', 'Ana 😀']) {
      expect(personNameError(name)).toBe('characters');
    }
  });

  it('leaves an empty value to required', () => {
    expect(personNameValidator(new FormControl('  '))).toBeNull();
    expect(personNameValidator(new FormControl('J'))).toEqual({ personName: 'length' });
  });
});
