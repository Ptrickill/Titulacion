import { FormControl } from '@angular/forms';
import { healthInsurerOtherValidator } from './health-insurer-field';
import {
  collapseInsurerText,
  HEALTH_INSURERS,
  healthInsurerLabel,
  needsPlanType,
} from './health-insurers';

describe('health insurers (MEJ-17)', () => {
  it('is the closed list of private insurers, without the public social security', () => {
    expect(HEALTH_INSURERS.map((option) => option.label)).toEqual([
      'Confiamed',
      'BMI Igualas Médicas',
      'Ecuasanitas',
      'Inmedical',
      'Saludsa',
      'Otra (especifique)',
    ]);
    const labels = HEALTH_INSURERS.map((option) => option.label.toUpperCase()).join(' ');
    for (const excluded of ['IESS', 'ISSFA', 'ISSPOL']) {
      expect(labels).not.toContain(excluded);
    }
  });

  it('asks the type of plan only for BMI Igualas Médicas', () => {
    expect(HEALTH_INSURERS.filter((option) => needsPlanType(option.code)).map((o) => o.code)).toEqual(
      ['BMI_IGUALAS'],
    );
    expect(needsPlanType(null)).toBe(false);
  });

  it('shows the insurer as the backend does', () => {
    expect(healthInsurerLabel('SALUDSA', null, null)).toBe('Saludsa');
    expect(healthInsurerLabel('BMI_IGUALAS', null, 'CORPORATE')).toBe(
      'BMI Igualas Médicas (Corporativo)',
    );
    expect(healthInsurerLabel('BMI_IGUALAS', null, 'INDIVIDUAL')).toBe(
      'BMI Igualas Médicas (Individual)',
    );
    expect(healthInsurerLabel('OTHER', '  Seguros   del Sur ', null)).toBe('Seguros del Sur');
    expect(healthInsurerLabel(null, null, null)).toBe('');
    expect(collapseInsurerText(null)).toBe('');
  });

  it('accepts the text of "Otra" from 2 to 60 characters and leaves the empty one to required', () => {
    const control = new FormControl('', { nonNullable: true, validators: healthInsurerOtherValidator });
    expect(control.errors).toBeNull();
    control.setValue(' X ');
    expect(control.errors).toEqual({ other: true });
    control.setValue('Seguros del Sur');
    expect(control.errors).toBeNull();
    control.setValue('A'.repeat(61));
    expect(control.errors).toEqual({ other: true });
  });
});
