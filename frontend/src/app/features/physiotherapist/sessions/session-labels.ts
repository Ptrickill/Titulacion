import { BadgeTone } from '../../../shared/ui/status-badge';
import {
  MeasurementKind,
  MeasurementSide,
  ProgressStatus,
  SessionComparison,
  SessionStatus,
  SoapDetails,
  Tolerance,
} from './therapy-session-api';

// Shared with the patient portal (HU-13), which must not import from the physiotherapist area
export {
  SESSION_STATUS_LABELS,
  SESSION_STATUS_TONES,
} from '../../../shared/clinical/session-labels';

export const SESSION_STATUSES: readonly SessionStatus[] = ['COMPLETED', 'RESCHEDULED', 'NO_SHOW'];

/** Longer text of the options of the form (prototype 06). */
export const SESSION_STATUS_OPTIONS: Record<SessionStatus, string> = {
  COMPLETED: 'Realizada (Sesión completada normalmente)',
  RESCHEDULED: 'Reprogramada (Se cambió la fecha de la sesión)',
  NO_SHOW: 'No asistió (El paciente no se presentó)',
};

export const PROGRESS_STATUSES: readonly ProgressStatus[] = [
  'IMPROVING',
  'STABLE',
  'NEEDS_ATTENTION',
];

export const PROGRESS_STATUS_LABELS: Record<ProgressStatus, string> = {
  IMPROVING: 'En mejoría',
  STABLE: 'Estable',
  NEEDS_ATTENTION: 'Requiere atención',
};

export const PROGRESS_STATUS_TONES: Record<ProgressStatus, BadgeTone> = {
  IMPROVING: 'success',
  STABLE: 'info',
  NEEDS_ATTENTION: 'warning',
};

/** EVA values 0 to 10 for the select of the form. */
export const PAIN_SCORES: readonly number[] = Array.from({ length: 11 }, (_, score) => score);

/** Intensity of an EVA value, as in the options of prototype 06 ("4 - Dolor moderado"). */
export function painScoreLabel(painScore: number): string {
  if (painScore === 0) {
    return 'Sin dolor';
  }
  if (painScore <= 3) {
    return 'Dolor leve';
  }
  if (painScore <= 6) {
    return 'Dolor moderado';
  }
  return painScore <= 9 ? 'Dolor intenso' : 'Dolor máximo';
}

// ----- MEJ-10: the SOAP blocks -----

export const COMPARISONS: readonly SessionComparison[] = ['BETTER', 'SAME', 'WORSE'];

/** S: compared with the previous session. */
export const COMPARISON_LABELS: Record<SessionComparison, string> = {
  BETTER: 'Mejor',
  SAME: 'Igual',
  WORSE: 'Peor',
};

export const COMPARISON_TONES: Record<SessionComparison, BadgeTone> = {
  BETTER: 'success',
  SAME: 'info',
  WORSE: 'warning',
};

export const TOLERANCES: readonly Tolerance[] = ['GOOD', 'FAIR', 'POOR'];

/** A: the tolerance to the session. */
export const TOLERANCE_LABELS: Record<Tolerance, string> = {
  GOOD: 'Buena',
  FAIR: 'Regular',
  POOR: 'Mala',
};

export const TOLERANCE_TONES: Record<Tolerance, BadgeTone> = {
  GOOD: 'success',
  FAIR: 'warning',
  POOR: 'danger',
};

export const MEASUREMENT_KIND_LABELS: Record<MeasurementKind, string> = {
  ROM: 'Goniometría',
  STRENGTH: 'Fuerza (Daniels)',
};

export const MEASUREMENT_SIDE_LABELS: Record<MeasurementSide, string> = {
  LEFT: 'Izquierdo',
  RIGHT: 'Derecho',
  NONE: 'Sin lado',
};

/** "Rodilla · Flexión izquierdo: 110°" or "Extensores de rodilla derecho: 4/5". */
export function measurementText(measurement: SoapDetails['measurements'][number]): string {
  const side =
    measurement.side === 'NONE'
      ? ''
      : ` ${MEASUREMENT_SIDE_LABELS[measurement.side].toLowerCase()}`;
  const unit = measurement.kind === 'ROM' ? '°' : '/5';
  return `${measurement.label}${side}: ${measurement.value}${unit}`;
}

/** "Terapia manual (15 min)"; MEJ-18: "Fortalecimiento (20 min, material: Pesas, Banda elástica)". */
export function interventionText(intervention: SoapDetails['interventions'][number]): string {
  const equipment = intervention.equipmentLabel ? `, ${intervention.equipmentLabel}` : '';
  const materials = intervention.materials?.length
    ? `, material: ${intervention.materials.map((material) => material.label).join(', ')}`
    : '';
  return `${intervention.label} (${intervention.durationMinutes} min${equipment}${materials})`;
}

/** Whether the session recorded any SOAP detail (a session before MEJ-10 has none). */
export function hasSoap(soap: SoapDetails | null | undefined): soap is SoapDetails {
  return (
    !!soap &&
    (soap.comparedToPrevious !== null ||
      soap.tolerance !== null ||
      soap.measurements.length > 0 ||
      soap.interventions.length > 0 ||
      soap.homeExercises.length > 0)
  );
}
