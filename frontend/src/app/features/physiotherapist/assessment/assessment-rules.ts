import { BadgeTone } from '../../../shared/ui/status-badge';
import {
  AssessmentAlerts,
  Background,
  ClinicalCatalog,
  FlagAnswer,
  MovementOption,
  Option,
  ScaleOption,
} from './assessment-api';

/** What the screen shows next to a measured range while it is typed (the same rule as the API). */
export interface RangeReading {
  label: string;
  tone: BadgeTone;
  gradeLabel: string;
}

/**
 * The range against the normal of its movement (MEJ-08), as the API computes it: the percentage, rounded down, with
 * its grade (thresholds of the catalog); for a movement whose normal is 0° (elbow and knee extension), the extension
 * deficit or the hyperextension. Null without a value.
 */
export function rangeReading(
  movement: MovementOption,
  degrees: number | null | undefined,
  thresholds: ClinicalCatalog['romThresholds'],
): RangeReading | null {
  if (degrees === null || degrees === undefined || Number.isNaN(degrees)) {
    return null;
  }
  if (movement.normalDegrees === 0) {
    if (degrees < 0) {
      return {
        label: `Déficit de ${-degrees}°`,
        tone: 'warning',
        gradeLabel: 'Déficit de extensión',
      };
    }
    return degrees === 0
      ? { label: 'Extensión completa', tone: 'success', gradeLabel: 'Extensión completa' }
      : { label: `Hiperextensión de ${degrees}°`, tone: 'info', gradeLabel: 'Hiperextensión' };
  }
  const percent = Math.max(0, Math.floor((degrees * 100) / movement.normalDegrees));
  if (percent >= thresholds.normalFrom) {
    return { label: `${percent} %`, tone: 'success', gradeLabel: 'Normal' };
  }
  if (percent >= thresholds.mildFrom) {
    return { label: `${percent} %`, tone: 'info', gradeLabel: 'Limitación leve' };
  }
  if (percent >= thresholds.moderateFrom) {
    return { label: `${percent} %`, tone: 'warning', gradeLabel: 'Limitación moderada' };
  }
  return { label: `${percent} %`, tone: 'danger', gradeLabel: 'Limitación severa' };
}

/** The reading of a score: its band, or the minimal important change of a scale without bands. */
export interface ScaleScoreReading {
  label: string;
  tone: BadgeTone;
}

export function scaleReading(
  scale: ScaleOption,
  score: number | null | undefined,
): ScaleScoreReading | null {
  if (score === null || score === undefined || Number.isNaN(score)) {
    return null;
  }
  if (score < scale.min || score > scale.max) {
    return { label: `Fuera del rango (${scale.min} a ${scale.max})`, tone: 'danger' };
  }
  if (scale.bands.length > 0) {
    const rounded = Math.round(score * 10) / 10;
    const band = scale.bands.find((b) => rounded >= b.min && rounded <= b.max);
    return band ? { label: band.label, tone: band.tone } : null;
  }
  return {
    label: `Cambio mínimo importante: ${scale.minimalImportantChange} puntos (a validar)`,
    tone: 'neutral',
  };
}

/** A group of the interventions of the catalog (MEJ-18) with its options, in the order of the catalog. */
export interface InterventionGroup<T extends { group: string }> {
  code: string;
  label: string;
  options: T[];
}

/** The given interventions by the groups of the catalog (MEJ-18), leaving out the groups without any. */
export function groupInterventions<T extends { group: string }>(
  groups: Option[],
  options: T[],
): InterventionGroup<T>[] {
  return groups
    .map((group) => ({
      ...group,
      options: options.filter((option) => option.group === group.code),
    }))
    .filter((group) => group.options.length > 0);
}

/** The label of a code in a catalog, or the code itself when it is not there. */
export function labelOf(options: Option[], code: string | null | undefined): string {
  if (!code) {
    return '';
  }
  return options.find((option) => option.code === code)?.label ?? code;
}

const CONTRAINDICATIONS: [keyof Background, string][] = [
  ['pacemaker', 'PACEMAKER'],
  ['pregnancy', 'PREGNANCY'],
  ['metalImplants', 'METAL_IMPLANTS'],
  ['activeCancer', 'ACTIVE_CANCER'],
  ['impairedSensation', 'IMPAIRED_SENSATION'],
  ['anticoagulation', 'ANTICOAGULATION'],
  ['deepVeinThrombosis', 'DEEP_VEIN_THROMBOSIS'],
  ['epilepsy', 'EPILEPSY'],
];

/**
 * The alerts of the header from what is saved now: allergies, the red flags answered Yes and the contraindications
 * answered Yes. Any red flag suggests a medical referral.
 */
export function alertsOf(
  background: Background | null,
  flags: FlagAnswer[],
  catalog: ClinicalCatalog,
): AssessmentAlerts {
  const redCodes = new Set(catalog.flags.filter((f) => f.group === 'RED').map((f) => f.code));
  const redFlags = flags
    .filter((answer) => answer.positive && redCodes.has(answer.flag))
    .map((answer) => ({ code: answer.flag, label: labelOf(catalog.flags, answer.flag) }));
  const contraindications = background
    ? CONTRAINDICATIONS.filter(([field]) => background[field] === true).map(([, code]) => ({
        code,
        label: labelOf(catalog.contraindications, code),
      }))
    : [];
  return {
    hasAllergies: background?.hasAllergies ?? null,
    allergyDetails: background?.allergyDetails ?? null,
    redFlags,
    contraindications,
    medicalReferralSuggested: redFlags.length > 0,
  };
}

/** yyyy-MM-dd of today in the browser's time zone (the clinic and its users are in Quito). */
export function todayIso(): string {
  const now = new Date();
  const month = String(now.getMonth() + 1).padStart(2, '0');
  const day = String(now.getDate()).padStart(2, '0');
  return `${now.getFullYear()}-${month}-${day}`;
}
