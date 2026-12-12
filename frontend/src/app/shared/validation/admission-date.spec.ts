import { FormControl } from '@angular/forms';
import { admissionDateValidator, daysBefore } from './admission-date';

describe('admission date (MEJ-14)', () => {
  const today = '2026-12-11';

  it('counts days back across months and years', () => {
    expect(daysBefore('2026-12-11', 5)).toBe('2026-12-06');
    expect(daysBefore('2027-01-03', 5)).toBe('2026-12-29');
  });

  it('accepts a new patient from 5 days ago to today', () => {
    const validator = admissionDateValidator(today);
    expect(validator(new FormControl('2026-12-11'))).toBeNull();
    expect(validator(new FormControl('2026-12-06'))).toBeNull();
    expect(validator(new FormControl('2026-12-05'))).toEqual({ tooOld: true });
    expect(validator(new FormControl('2026-12-12'))).toEqual({ future: true });
  });

  it('keeps the unchanged date of a registered patient and limits a changed one to its registration', () => {
    const validator = admissionDateValidator(today, {
      registeredOn: '2026-11-20',
      original: '2025-03-10',
    });
    expect(validator(new FormControl('2025-03-10'))).toBeNull();
    expect(validator(new FormControl('2026-11-15'))).toBeNull();
    expect(validator(new FormControl('2026-11-14'))).toEqual({ beforeRegistration: true });
    expect(validator(new FormControl('2026-11-21'))).toEqual({ beforeRegistration: true });
    expect(validator(new FormControl('2026-12-12'))).toEqual({ future: true });
  });
});
