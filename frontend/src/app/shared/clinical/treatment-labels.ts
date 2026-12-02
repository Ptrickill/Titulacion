import { BadgeTone } from '../ui/status-badge';

/** Values of `treatments.status`; IN_ASSESSMENT since MEJ-13. */
export type TreatmentStatus = 'IN_ASSESSMENT' | 'ACTIVE' | 'COMPLETED' | 'ABANDONED';

export const TREATMENT_STATUS_LABELS: Record<TreatmentStatus, string> = {
  IN_ASSESSMENT: 'En valoración',
  ACTIVE: 'Activo',
  COMPLETED: 'Finalizado',
  ABANDONED: 'Abandonado',
};

export const TREATMENT_STATUS_TONES: Record<TreatmentStatus, BadgeTone> = {
  IN_ASSESSMENT: 'warning',
  ACTIVE: 'success',
  COMPLETED: 'info',
  ABANDONED: 'neutral',
};

/** Tone of an EVA value: 7 or more is severe pain, 4 to 6 moderate. */
export function painScoreTone(painScore: number): BadgeTone {
  if (painScore >= 7) {
    return 'danger';
  }
  return painScore >= 4 ? 'warning' : 'success';
}

/**
 * MEJ-13: what the reports, the portal and the record show where a treatment has no diagnosis (abandoned during its
 * assessment, or still in it).
 */
export const NO_DIAGNOSIS_LABEL = 'Sin diagnóstico (valoración no completada)';

/** MEJ-13: a value the assessment has not set yet. */
export const TO_BE_DEFINED_LABEL = 'Por definir';
