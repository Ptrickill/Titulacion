import {
  AUDIT_ACTION_LABELS,
  AUDIT_ACTION_TONES,
  AUDIT_ACTIONS,
  entityLabel,
  sortedByLabel,
} from './audit-labels';

describe('audit labels (RHE-61)', () => {
  it('offers in the filter every action that has a label and a tone', () => {
    expect([...AUDIT_ACTIONS].sort()).toEqual(Object.keys(AUDIT_ACTION_LABELS).sort());
    expect([...AUDIT_ACTIONS].sort()).toEqual(Object.keys(AUDIT_ACTION_TONES).sort());
  });

  it('names the entities and the areas of a denied access in Spanish', () => {
    expect(entityLabel('EquipmentReservation')).toBe('Reserva de equipo');
    expect(entityLabel('AiSummary')).toBe('Resumen de IA');
    expect(entityLabel('portal/treatments')).toBe('Área: Tratamientos del portal');
    expect(entityLabel('unknown')).toBe('Área: Desconocida');
    // Something recorded before this version, or a new area, is still readable
    expect(entityLabel('something-new')).toBe('Área: something-new');
  });

  it('sorts the filter by what it shows, with the areas at the end', () => {
    expect(sortedByLabel(['patients', 'User', 'Appointment', 'admin', 'Report'])).toEqual([
      'Appointment',
      'Report',
      'User',
      'patients',
      'admin',
    ]);
  });
});
