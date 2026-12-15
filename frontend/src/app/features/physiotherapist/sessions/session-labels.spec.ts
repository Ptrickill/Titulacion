import { interventionText } from './session-labels';

describe('interventionText', () => {
  it('names the duration, the unit of equipment and the material used (MEJ-12, MEJ-18)', () => {
    expect(
      interventionText({ code: 'MANUAL_THERAPY', label: 'Terapia manual', durationMinutes: 15 }),
    ).toBe('Terapia manual (15 min)');
    expect(
      interventionText({
        code: 'TENS',
        label: 'Corrientes analgésicas (TENS)',
        durationMinutes: 10,
        equipmentLabel: 'Electroestimulador TENS (TENS-01)',
        materials: [],
      }),
    ).toBe('Corrientes analgésicas (TENS) (10 min, Electroestimulador TENS (TENS-01))');
    expect(
      interventionText({
        code: 'STRENGTHENING',
        label: 'Fortalecimiento',
        durationMinutes: 20,
        materials: [
          { code: 'WEIGHTS', label: 'Pesas' },
          { code: 'ELASTIC_BAND', label: 'Banda elástica' },
        ],
      }),
    ).toBe('Fortalecimiento (20 min, material: Pesas, Banda elástica)');
  });
});
