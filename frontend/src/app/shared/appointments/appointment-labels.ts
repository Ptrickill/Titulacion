import { WorkDay } from '../schedules/schedule-api';
import { DAY_LABELS, DAY_SHORT_LABELS, WORK_DAYS } from '../schedules/schedule-rules';
import { BadgeTone } from '../ui/status-badge';
import { AppointmentStatus, AppointmentType, CancellationReason } from './appointment-api';

export const APPOINTMENT_TYPE_LABELS: Record<AppointmentType, string> = {
  INITIAL_ASSESSMENT: 'Evaluación inicial',
  FOLLOW_UP: 'Seguimiento',
};

export const APPOINTMENT_STATUS_LABELS: Record<AppointmentStatus, string> = {
  SCHEDULED: 'Agendada',
  ATTENDED: 'Atendida',
  CANCELLED: 'Cancelada',
  NO_SHOW: 'No asistió',
};

export const APPOINTMENT_STATUS_TONES: Record<AppointmentStatus, BadgeTone> = {
  SCHEDULED: 'info',
  ATTENDED: 'success',
  CANCELLED: 'neutral',
  NO_SHOW: 'warning',
};

/** Why the system cancelled an appointment (TEC-17). */
export const CANCELLATION_REASON_LABELS: Record<CancellationReason, string> = {
  PHYSIOTHERAPIST_INACTIVE: 'Fisioterapeuta desactivado',
  CONSENT_REVOKED: 'Consentimiento revocado',
  PATIENT_BLOCKED: 'Datos bloqueados',
};

/**
 * TEC-17: the sentence of a confirmation that tells how many appointments the system will cancel; empty for none.
 */
export function appointmentsToCancel(count: number): string {
  if (count <= 0) {
    return '';
  }
  return count === 1
    ? 'Se cancelará 1 cita agendada que aún no empieza.'
    : `Se cancelarán ${count} citas agendadas que aún no empiezan.`;
}

const MONTHS = [
  'enero',
  'febrero',
  'marzo',
  'abril',
  'mayo',
  'junio',
  'julio',
  'agosto',
  'septiembre',
  'octubre',
  'noviembre',
  'diciembre',
];

/** A yyyy-MM-dd date as a local date at midnight, without time zone shifts. */
function parse(date: string): Date {
  const [year, month, day] = date.split('-').map(Number);
  return new Date(year, month - 1, day);
}

function format(date: Date): string {
  const month = String(date.getMonth() + 1).padStart(2, '0');
  const day = String(date.getDate()).padStart(2, '0');
  return `${date.getFullYear()}-${month}-${day}`;
}

/** The date some days later (or earlier, with a negative number). */
export function addDays(date: string, days: number): string {
  const value = parse(date);
  value.setDate(value.getDate() + days);
  return format(value);
}

/** Monday to Saturday of the week that starts on the given Monday. */
export function weekDates(weekStart: string): string[] {
  return WORK_DAYS.map((_, index) => addDays(weekStart, index));
}

/** The work day of a date (Monday to Saturday); null on Sunday. */
export function workDayOf(date: string): WorkDay | null {
  const day = parse(date).getDay();
  return day === 0 ? null : WORK_DAYS[day - 1];
}

/** "30/11" */
export function shortDate(date: string): string {
  const [, month, day] = date.split('-');
  return `${day}/${month}`;
}

/** "Lunes 30/11" */
export function dayHeading(date: string): string {
  const day = workDayOf(date);
  return `${day ? DAY_LABELS[day] : 'Domingo'} ${shortDate(date)}`;
}

/** "Lun 30/11" */
export function shortDayHeading(date: string): string {
  const day = workDayOf(date);
  return `${day ? DAY_SHORT_LABELS[day] : 'Dom'} ${shortDate(date)}`;
}

/** "lunes 30 de noviembre" */
export function longDate(date: string): string {
  const value = parse(date);
  const day = workDayOf(date);
  const weekday = day ? DAY_LABELS[day].toLowerCase() : 'domingo';
  return `${weekday} ${value.getDate()} de ${MONTHS[value.getMonth()]}`;
}

/** "30/11 – 05/12/2026" */
export function weekRangeLabel(weekStart: string, weekEnd: string): string {
  return `${shortDate(weekStart)} – ${shortDate(weekEnd)}/${weekEnd.slice(0, 4)}`;
}
