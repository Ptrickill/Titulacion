import { Agenda, Appointment, FreeSlot, PhysioAgenda, PhysioAppointment } from './appointment-api';

/** Test data of the agenda (MEJ-07). The week of Monday 30/11/2026 to Saturday 05/12/2026. */
export const WEEK_START = '2026-11-30';
export const WEEK_END = '2026-12-05';

export function fakeAppointment(id: number, overrides: Partial<Appointment> = {}): Appointment {
  return {
    id,
    patientId: 100 + id,
    patientName: 'Rosa Elena Ortiz Vega',
    staffId: 4,
    physiotherapistName: 'Valeria Andrade Ruiz',
    date: WEEK_START,
    start: '08:00',
    end: '08:45',
    type: 'FOLLOW_UP',
    status: 'SCHEDULED',
    cancellationReason: null,
    consentPending: false,
    ...overrides,
  };
}

export function freeSlot(staffId: number, date: string, start: string, end: string): FreeSlot {
  return { staffId, date, start, end };
}

export function fakeAgenda(overrides: Partial<Agenda> = {}): Agenda {
  return {
    weekStart: WEEK_START,
    weekEnd: WEEK_END,
    today: '2026-11-28',
    openingTime: '07:00',
    closingTime: '20:00',
    durationMinutes: 45,
    physiotherapists: [
      {
        staffId: 4,
        fullName: 'Valeria Andrade Ruiz',
        slots: [{ day: 'MONDAY', start: '08:00', end: '10:15' }],
      },
      {
        staffId: 5,
        fullName: 'Mateo Cevallos Lara',
        slots: [{ day: 'MONDAY', start: '08:00', end: '09:30' }],
      },
    ],
    appointments: [fakeAppointment(1)],
    freeSlots: [
      freeSlot(4, WEEK_START, '08:45', '09:30'),
      freeSlot(4, WEEK_START, '09:30', '10:15'),
      freeSlot(5, WEEK_START, '08:00', '08:45'),
      freeSlot(5, WEEK_START, '08:45', '09:30'),
    ],
    systemCancelled: [],
    ...overrides,
  };
}

export function fakePhysioAppointment(
  id: number,
  overrides: Partial<PhysioAppointment> = {},
): PhysioAppointment {
  return {
    id,
    patientId: 100 + id,
    patientName: 'Rosa Elena Ortiz Vega',
    date: WEEK_START,
    start: '08:00',
    end: '08:45',
    type: 'FOLLOW_UP',
    status: 'SCHEDULED',
    hasClinicalRecord: true,
    activeTreatmentId: null,
    canRecordAttendance: false,
    sessionId: null,
    canRegisterSession: false,
    treatmentInAssessment: false,
    consentPending: false,
    ...overrides,
  };
}

export function fakePhysioAgenda(overrides: Partial<PhysioAgenda> = {}): PhysioAgenda {
  return {
    weekStart: WEEK_START,
    weekEnd: WEEK_END,
    today: WEEK_START,
    staffId: 4,
    fullName: 'Valeria Andrade Ruiz',
    appointments: [],
    ...overrides,
  };
}
