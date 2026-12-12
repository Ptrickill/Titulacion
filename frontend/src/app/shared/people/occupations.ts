/** Code of the occupation of a patient (MEJ-14), the same as the backend's Occupation. */
export type Occupation =
  | 'ARMED_FORCES'
  | 'MANAGER'
  | 'HEALTH_PROFESSIONAL'
  | 'TEACHER'
  | 'ENGINEER_OR_ARCHITECT'
  | 'LAWYER'
  | 'ACCOUNTANT_OR_ADMINISTRATOR'
  | 'IT_PROFESSIONAL'
  | 'OTHER_PROFESSIONAL'
  | 'TECHNICIAN'
  | 'ATHLETE'
  | 'OFFICE_CLERK'
  | 'SALESPERSON'
  | 'SERVICE_WORKER'
  | 'POLICE_OR_SECURITY'
  | 'CAREGIVER'
  | 'FARMER_OR_FISHER'
  | 'CONSTRUCTION_WORKER'
  | 'MECHANIC'
  | 'CRAFT_WORKER'
  | 'PROFESSIONAL_DRIVER'
  | 'MACHINE_OPERATOR'
  | 'CLEANER_OR_DOMESTIC_WORKER'
  | 'LABORER'
  | 'STUDENT'
  | 'HOMEMAKER'
  | 'RETIRED'
  | 'UNEMPLOYED'
  | 'CHILD'
  | 'OTHER';

/** Major groups of ISCO-08 (CIUO-08), the situations without a paid occupation and "Otra". */
export type OccupationGroup =
  | 'ARMED_FORCES'
  | 'MANAGERS'
  | 'PROFESSIONALS'
  | 'TECHNICIANS'
  | 'CLERICAL_SUPPORT'
  | 'SERVICE_AND_SALES'
  | 'AGRICULTURE'
  | 'CRAFT_AND_TRADES'
  | 'OPERATORS'
  | 'ELEMENTARY'
  | 'NOT_PAID'
  | 'OTHER';

export interface OccupationGroupOption {
  code: OccupationGroup;
  label: string;
}

export interface OccupationOption {
  code: Occupation;
  group: OccupationGroup;
  label: string;
}

function group(code: OccupationGroup, label: string): OccupationGroupOption {
  return { code, label };
}

function occupation(code: Occupation, groupCode: OccupationGroup, label: string): OccupationOption {
  return { code, group: groupCode, label };
}

/** The groups in the order of the list. */
export const OCCUPATION_GROUPS: readonly OccupationGroupOption[] = [
  group('ARMED_FORCES', 'Ocupaciones militares'),
  group('MANAGERS', 'Directores y gerentes'),
  group('PROFESSIONALS', 'Profesionales científicos e intelectuales'),
  group('TECHNICIANS', 'Técnicos y profesionales de nivel medio'),
  group('CLERICAL_SUPPORT', 'Personal de apoyo administrativo'),
  group('SERVICE_AND_SALES', 'Trabajadores de los servicios y vendedores'),
  group('AGRICULTURE', 'Agricultores y trabajadores calificados agropecuarios, forestales y pesqueros'),
  group('CRAFT_AND_TRADES', 'Oficiales, operarios y artesanos'),
  group('OPERATORS', 'Operadores de instalaciones y máquinas y ensambladores'),
  group('ELEMENTARY', 'Ocupaciones elementales'),
  group('NOT_PAID', 'Sin ocupación remunerada'),
  group('OTHER', 'Otra'),
];

/**
 * The closed list of occupations (MEJ-14), in the same order and with the same labels as the backend's Occupation
 * enum; `OccupationCatalogTests` compares both. Only OTHER takes a short text ("¿Cuál?", 2 to 60 characters).
 */
export const OCCUPATIONS: readonly OccupationOption[] = [
  occupation('ARMED_FORCES', 'ARMED_FORCES', 'Fuerzas Armadas'),
  occupation('MANAGER', 'MANAGERS', 'Director o gerente'),
  occupation('HEALTH_PROFESSIONAL', 'PROFESSIONALS', 'Profesional de la salud'),
  occupation('TEACHER', 'PROFESSIONALS', 'Docente'),
  occupation('ENGINEER_OR_ARCHITECT', 'PROFESSIONALS', 'Ingeniero o arquitecto'),
  occupation('LAWYER', 'PROFESSIONALS', 'Abogado'),
  occupation('ACCOUNTANT_OR_ADMINISTRATOR', 'PROFESSIONALS', 'Contador o administrador'),
  occupation('IT_PROFESSIONAL', 'PROFESSIONALS', 'Profesional de tecnologías de la información'),
  occupation('OTHER_PROFESSIONAL', 'PROFESSIONALS', 'Otro profesional'),
  occupation('TECHNICIAN', 'TECHNICIANS', 'Técnico de nivel medio'),
  occupation('ATHLETE', 'TECHNICIANS', 'Deportista'),
  occupation('OFFICE_CLERK', 'CLERICAL_SUPPORT', 'Oficinista o personal administrativo'),
  occupation('SALESPERSON', 'SERVICE_AND_SALES', 'Comerciante o vendedor'),
  occupation('SERVICE_WORKER', 'SERVICE_AND_SALES', 'Trabajador de servicios'),
  occupation('POLICE_OR_SECURITY', 'SERVICE_AND_SALES', 'Policía o guardia de seguridad'),
  occupation('CAREGIVER', 'SERVICE_AND_SALES', 'Cuidador de personas'),
  occupation('FARMER_OR_FISHER', 'AGRICULTURE', 'Agricultor, ganadero o pescador'),
  occupation('CONSTRUCTION_WORKER', 'CRAFT_AND_TRADES', 'Albañil o trabajador de la construcción'),
  occupation('MECHANIC', 'CRAFT_AND_TRADES', 'Mecánico'),
  occupation('CRAFT_WORKER', 'CRAFT_AND_TRADES', 'Artesano u operario'),
  occupation('PROFESSIONAL_DRIVER', 'OPERATORS', 'Chofer profesional'),
  occupation('MACHINE_OPERATOR', 'OPERATORS', 'Operador de maquinaria'),
  occupation('CLEANER_OR_DOMESTIC_WORKER', 'ELEMENTARY', 'Trabajador de limpieza o doméstico'),
  occupation('LABORER', 'ELEMENTARY', 'Jornalero o peón'),
  occupation('STUDENT', 'NOT_PAID', 'Estudiante'),
  occupation('HOMEMAKER', 'NOT_PAID', 'Trabajo del hogar no remunerado'),
  occupation('RETIRED', 'NOT_PAID', 'Jubilado o pensionista'),
  occupation('UNEMPLOYED', 'NOT_PAID', 'Desempleado'),
  occupation('CHILD', 'NOT_PAID', 'No aplica (niño o niña)'),
  occupation('OTHER', 'OTHER', 'Otra'),
];

export const OCCUPATION_OTHER_MIN_LENGTH = 2;
export const OCCUPATION_OTHER_MAX_LENGTH = 60;

export const OCCUPATION_MESSAGES = {
  required: 'Elija una ocupación de la lista.',
  other: 'Escriba la ocupación (de 2 a 60 caracteres).',
} as const;

const LABELS = new Map(OCCUPATIONS.map((option) => [option.code, option.label]));

/** The label of a code, or the code itself if it is unknown. */
export function occupationLabel(code: Occupation): string {
  return LABELS.get(code) ?? code;
}

/** Lower case without accents, to search the list as the user types. */
export function foldText(text: string): string {
  return text
    .normalize('NFD')
    .replace(/\p{M}/gu, '')
    .toLowerCase()
    .trim()
    .replace(/\s+/g, ' ');
}

/** The groups with the options whose label contains every typed word, ignoring accents and case. */
export function filterOccupations(
  query: string,
): { group: OccupationGroupOption; options: OccupationOption[] }[] {
  const words = foldText(query).split(' ').filter(Boolean);
  return OCCUPATION_GROUPS.map((groupOption) => ({
    group: groupOption,
    options: OCCUPATIONS.filter(
      (option) =>
        option.group === groupOption.code &&
        words.every((word) => foldText(option.label).includes(word)),
    ),
  })).filter((entry) => entry.options.length > 0);
}
