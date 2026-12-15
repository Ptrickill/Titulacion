import { alertsOf, rangeReading, scaleReading } from './assessment-rules';
import { fakeCatalog } from './assessment-testing';

describe('assessment rules (MEJ-08)', () => {
  const catalog = fakeCatalog();
  const movement = (code: string) => catalog.movements.find((m) => m.code === code)!;
  const scale = (code: string) => catalog.scales.find((s) => s.code === code)!;

  it('reads a range as a percentage of the normal with its grade, as the API does', () => {
    const flexion = movement('SHOULDER_FLEXION');
    expect(rangeReading(flexion, 180, catalog.romThresholds)).toEqual({
      label: '100 %',
      tone: 'success',
      gradeLabel: 'Normal',
    });
    expect(rangeReading(flexion, 150, catalog.romThresholds)?.label).toBe('83 %');
    expect(rangeReading(flexion, 150, catalog.romThresholds)?.gradeLabel).toBe('Limitación leve');
    expect(rangeReading(flexion, 100, catalog.romThresholds)?.tone).toBe('warning');
    expect(rangeReading(flexion, 50, catalog.romThresholds)?.tone).toBe('danger');
    expect(rangeReading(flexion, null, catalog.romThresholds)).toBeNull();
  });

  it('shows the extension deficit when the normal is 0°', () => {
    const extension = movement('KNEE_EXTENSION');
    expect(rangeReading(extension, -10, catalog.romThresholds)?.label).toBe('Déficit de 10°');
    expect(rangeReading(extension, 0, catalog.romThresholds)?.label).toBe('Extensión completa');
    expect(rangeReading(extension, 5, catalog.romThresholds)?.label).toBe('Hiperextensión de 5°');
  });

  it('reads a score by its band, or with the minimal important change of a scale without bands', () => {
    expect(scaleReading(scale('OSWESTRY'), 32)?.label).toBe('Discapacidad moderada');
    expect(scaleReading(scale('OSWESTRY'), 20)?.label).toBe('Discapacidad mínima');
    expect(scaleReading(scale('OSWESTRY'), 120)?.tone).toBe('danger');
    expect(scaleReading(scale('QUICK_DASH'), 40)?.label).toBe(
      'Cambio mínimo importante: 8 puntos (a validar)',
    );
  });

  it('builds the alerts from the history and the flags saved', () => {
    const alerts = alertsOf(
      {
        physicalActivity: null,
        smoking: null,
        sleepQuality: null,
        workDemand: null,
        hasAllergies: true,
        allergyDetails: 'Penicilina',
        pacemaker: true,
        pregnancy: false,
        metalImplants: null,
        activeCancer: null,
        impairedSensation: null,
        anticoagulation: null,
        deepVeinThrombosis: null,
        epilepsy: true,
        note: null,
        conditions: [],
        surgeries: [],
        medications: [],
      },
      [
        { flag: 'FEVER', positive: false },
        { flag: 'SADDLE_ANESTHESIA', positive: true },
        { flag: 'FEAR_AVOIDANCE', positive: true },
      ],
      catalog,
    );
    expect(alerts.medicalReferralSuggested).toBe(true);
    expect(alerts.redFlags).toEqual([
      { code: 'SADDLE_ANESTHESIA', label: 'Anestesia en silla de montar' },
    ]);
    expect(alerts.contraindications).toEqual([
      { code: 'PACEMAKER', label: 'Marcapasos' },
      { code: 'EPILEPSY', label: 'Epilepsia o crisis convulsivas' },
    ]);
    expect(alerts.allergyDetails).toBe('Penicilina');
    expect(alertsOf(null, [], catalog).medicalReferralSuggested).toBe(false);
  });
});
