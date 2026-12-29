import { BadgeTone } from '../../shared/ui/status-badge';
import { AuditAction } from './audit-log-api';

export const AUDIT_ACTIONS: readonly AuditAction[] = [
  'CREATE',
  'READ',
  'UPDATE',
  'STATUS_CHANGE',
  'ACCESS_DENIED',
  'LOGIN',
  'EXPORT',
  'INVITATION_SENT',
  'INVITATION_RESENT',
  'ACTIVATION',
  'RESET_REQUEST',
  'PASSWORD_RESET',
  'EMAIL_CHANGE',
  'EMAIL_CONFIRMATION',
  'ANONYMIZATION',
  'CONSENT_CODE_SENT',
];

export const AUDIT_ACTION_LABELS: Record<AuditAction, string> = {
  CREATE: 'Creación',
  READ: 'Consulta',
  UPDATE: 'Modificación',
  STATUS_CHANGE: 'Cambio de estado',
  ACCESS_DENIED: 'Acceso denegado',
  LOGIN: 'Inicio de sesión',
  // HU-15: the PDF of the operations report
  EXPORT: 'Exportación',
  // MEJ-01: account activation and password reset
  INVITATION_SENT: 'Invitación enviada',
  INVITATION_RESENT: 'Invitación reenviada',
  ACTIVATION: 'Activación de cuenta',
  RESET_REQUEST: 'Solicitud de restablecimiento',
  PASSWORD_RESET: 'Restablecimiento de contraseña',
  // MEJ-02: neither address is recorded
  EMAIL_CHANGE: 'Cambio de correo',
  EMAIL_CONFIRMATION: 'Confirmación de correo',
  // MEJ-06: the erasure of a patient accepted by the operations director
  ANONYMIZATION: 'Anonimización',
  // MEJ-16: never the code nor the link
  CONSENT_CODE_SENT: 'Código de consentimiento enviado',
};

export const AUDIT_ACTION_TONES: Record<AuditAction, BadgeTone> = {
  CREATE: 'success',
  READ: 'info',
  UPDATE: 'warning',
  STATUS_CHANGE: 'purple',
  ACCESS_DENIED: 'danger',
  LOGIN: 'neutral',
  EXPORT: 'teal',
  INVITATION_SENT: 'info',
  INVITATION_RESENT: 'info',
  ACTIVATION: 'success',
  RESET_REQUEST: 'warning',
  PASSWORD_RESET: 'purple',
  EMAIL_CHANGE: 'info',
  EMAIL_CONFIRMATION: 'success',
  ANONYMIZATION: 'danger',
  CONSENT_CODE_SENT: 'info',
};

/** Names of the entities recorded by the services, all of them (AuditLabelCatalogTests compares both sides). */
const ENTITY_LABELS: Record<string, string> = {
  AiSummary: 'Resumen de IA',
  Anamnesis: 'Anamnesis',
  Appointment: 'Cita',
  Assessment: 'Valoración',
  ClinicalBackground: 'Antecedentes',
  ClinicalRecord: 'Historial clínico',
  ConsentRequest: 'Solicitud de consentimiento',
  ContraindicationOverride: 'Contraindicación confirmada',
  DataSubjectRequest: 'Solicitud del titular',
  EquipmentMaintenanceBlock: 'Mantenimiento de equipo',
  EquipmentReservation: 'Reserva de equipo',
  EquipmentUnit: 'Equipo',
  Exam: 'Examen complementario',
  ExamFile: 'Archivo de examen',
  Patient: 'Paciente',
  PatientConsent: 'Consentimiento',
  ProcedureConsent: 'Consentimiento del procedimiento',
  Report: 'Reporte',
  StaffRecord: 'Personal',
  StaffTermsAcceptance: 'Condiciones de uso del personal',
  TherapySession: 'Sesión terapéutica',
  Treatment: 'Tratamiento',
  TreatmentGoal: 'Objetivo del tratamiento',
  TreatmentPlan: 'Plan del tratamiento',
  User: 'Usuario',
};

/**
 * A denied access records the area of the API instead of an entity: the first segment of the route, or the first two
 * when the id comes after the second (`portal/treatments`). AuditAreaLabelsIntegrationTests asks for every area.
 */
const AREA_LABELS: Record<string, string> = {
  admin: 'Recepción',
  'ai-summaries': 'Resúmenes de IA',
  appointments: 'Agenda de citas',
  'audit-logs': 'Auditoría',
  auth: 'Ingreso',
  catalogs: 'Catálogos',
  'clinical-catalogs': 'Catálogos clínicos',
  'clinical-records': 'Historiales clínicos',
  'consent-requests': 'Enlace de consentimiento',
  'data-requests': 'Solicitudes de eliminación',
  'data-requests/erasures': 'Solicitudes de eliminación (una solicitud)',
  equipment: 'Equipos',
  'equipment/maintenance-blocks': 'Mantenimientos de equipos',
  'equipment/units': 'Catálogo de equipos',
  'icd10-diagnoses': 'Catálogo CIE-10',
  legal: 'Textos legales',
  operations: 'Horarios y asignaciones',
  'operations/treatments': 'Reasignación de tratamientos',
  patients: 'Pacientes',
  people: 'Registro de pacientes',
  physio: 'Área del fisioterapeuta',
  'physio/appointments': 'Citas del fisioterapeuta',
  'physio/equipment-reservations': 'Reservas de equipos del fisioterapeuta',
  portal: 'Portal del paciente',
  'portal/treatments': 'Tratamientos del portal',
  reports: 'Reportes',
  staff: 'Gestión de personal',
  'therapy-sessions': 'Sesiones terapéuticas',
  treatments: 'Tratamientos',
  unknown: 'Desconocida',
  users: 'Cuentas de usuario',
};

/** The entity in Spanish, or the area of a denied access ("Área: Pacientes"). */
export function entityLabel(entityType: string): string {
  return ENTITY_LABELS[entityType] ?? `Área: ${AREA_LABELS[entityType] ?? entityType}`;
}

/** The entity filter in the order of what it shows, with the areas of the denied accesses at the end. */
export function sortedByLabel(entityTypes: readonly string[]): string[] {
  const isArea = (entityType: string) => Number(!(entityType in ENTITY_LABELS));
  return [...entityTypes].sort(
    (a, b) => isArea(a) - isArea(b) || entityLabel(a).localeCompare(entityLabel(b), 'es'),
  );
}
