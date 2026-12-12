import { FormControl } from '@angular/forms';
import { ageLimitsValidator, completedYears, PATIENT_MIN_AGE, STAFF_MIN_AGE } from './birth-date';

describe('age limits (MEJ-14)', () => {
  const today = '2026-12-11';
  const patient = ageLimitsValidator(today, () => PATIENT_MIN_AGE);
  const staff = ageLimitsValidator(today, () => STAFF_MIN_AGE);

  it('counts completed years', () => {
    expect(completedYears('1926-12-12', today)).toBe(99);
    expect(completedYears('1926-12-11', today)).toBe(100);
  });

  it('accepts a patient from birth to 100 completed years', () => {
    expect(patient(new FormControl('2026-12-10'))).toBeNull();
    expect(patient(new FormControl('1925-12-12'))).toBeNull();
    expect(patient(new FormControl('1925-12-11'))).toEqual({ tooOld: true });
  });

  it('asks a staff member for at least 18 years', () => {
    expect(staff(new FormControl('2008-12-11'))).toBeNull();
    expect(staff(new FormControl('2008-12-12'))).toEqual({ tooYoung: true });
  });

  it('leaves empty and future dates to the other validators', () => {
    expect(staff(new FormControl(''))).toBeNull();
    expect(staff(new FormControl('2027-01-01'))).toBeNull();
  });
});
