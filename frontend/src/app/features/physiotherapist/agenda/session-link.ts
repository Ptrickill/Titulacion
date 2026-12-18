import { PhysioAppointment } from '../../../shared/appointments/appointment-api';

/** Where "Registrar sesión" of an appointment goes, and what it carries (MEJ-10, D61). */
export interface SessionLink {
  link: (string | number)[];
  queryParams: Record<string, string | number>;
}

/**
 * The session form of the patient's active treatment, from the appointment: the server marks it attended and the
 * session takes its day and time; the form shows them read-only.
 */
export function sessionFromAppointment(appointment: PhysioAppointment): SessionLink | null {
  if (!appointment.canRegisterSession || appointment.activeTreatmentId === null) {
    return null;
  }
  return {
    link: [
      '/physio/patients',
      appointment.patientId,
      'treatments',
      appointment.activeTreatmentId,
      'sessions',
      'new',
    ],
    queryParams: { appointment: appointment.id, date: appointment.date, time: appointment.start },
  };
}

/** The record of the patient of the appointment: its treatment when it has an active one, its history otherwise. */
export function recordOf(appointment: PhysioAppointment): (string | number)[] {
  return appointment.activeTreatmentId === null
    ? ['/physio/patients', appointment.patientId, 'clinical-record']
    : ['/physio/patients', appointment.patientId, 'treatments', appointment.activeTreatmentId];
}
