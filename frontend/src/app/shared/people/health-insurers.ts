/** Code of the private insurer of a patient (MEJ-17), the same as the backend's HealthInsurer. */
export type HealthInsurer =
  | 'CONFIAMED'
  | 'BMI_IGUALAS'
  | 'ECUASANITAS'
  | 'INMEDICAL'
  | 'SALUDSA'
  | 'OTHER';

/** The type of plan of BMI Igualas Médicas, the same as the backend's HealthPlanType. */
export type HealthPlanType = 'INDIVIDUAL' | 'CORPORATE';

export interface HealthInsurerOption {
  code: HealthInsurer;
  label: string;
}

export interface HealthPlanTypeOption {
  code: HealthPlanType;
  label: string;
}

function insurer(code: HealthInsurer, label: string): HealthInsurerOption {
  return { code, label };
}

function plan(code: HealthPlanType, label: string): HealthPlanTypeOption {
  return { code, label };
}

/**
 * The closed list of private insurers (MEJ-17), in the same order and with the same labels as the backend's
 * HealthInsurer enum; `HealthInsurerCatalogTests` compares both. No public social security (IESS, ISSFA, ISSPOL) and
 * no international insurer: they go as "Otra (especifique)", with a short text.
 */
export const HEALTH_INSURERS: readonly HealthInsurerOption[] = [
  insurer('CONFIAMED', 'Confiamed'),
  insurer('BMI_IGUALAS', 'BMI Igualas Médicas'),
  insurer('ECUASANITAS', 'Ecuasanitas'),
  insurer('INMEDICAL', 'Inmedical'),
  insurer('SALUDSA', 'Saludsa'),
  insurer('OTHER', 'Otra (especifique)'),
];

/** Only BMI Igualas Médicas asks for the type of plan. */
export const HEALTH_PLAN_TYPES: readonly HealthPlanTypeOption[] = [
  plan('INDIVIDUAL', 'Individual'),
  plan('CORPORATE', 'Corporativo'),
];

export const HEALTH_INSURER_OTHER_MIN_LENGTH = 2;
export const HEALTH_INSURER_OTHER_MAX_LENGTH = 60;

/** The messages of the backend's PatientInsurer. */
export const HEALTH_INSURER_MESSAGES = {
  required: 'Elija la aseguradora o la compañía de medicina prepagada.',
  other: 'Escriba la aseguradora (de 2 a 60 caracteres).',
  planType: 'Elija el tipo de plan de BMI Igualas Médicas: Individual o Corporativo.',
} as const;

const INSURER_LABELS = new Map(HEALTH_INSURERS.map((option) => [option.code, option.label]));
const PLAN_LABELS = new Map(HEALTH_PLAN_TYPES.map((option) => [option.code, option.label]));

/** Whether the insurer asks for the type of plan. */
export function needsPlanType(code: HealthInsurer | null): boolean {
  return code === 'BMI_IGUALAS';
}

/** The text of "Otra" without extra spaces. */
export function collapseInsurerText(text: string | null | undefined): string {
  return (text ?? '').trim().replace(/\s+/g, ' ');
}

/**
 * The insurer as the backend shows it: its name, with the plan for BMI ("BMI Igualas Médicas (Corporativo)"), or the
 * text of "Otra"; '' without one.
 */
export function healthInsurerLabel(
  code: HealthInsurer | null,
  other: string | null | undefined,
  planType: HealthPlanType | null,
): string {
  if (!code) {
    return '';
  }
  if (code === 'OTHER') {
    return collapseInsurerText(other);
  }
  const name = INSURER_LABELS.get(code) ?? code;
  return needsPlanType(code) && planType ? `${name} (${PLAN_LABELS.get(planType) ?? planType})` : name;
}
