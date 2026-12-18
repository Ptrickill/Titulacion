import { HttpErrorResponse } from '@angular/common/http';
import { BadgeTone } from '../ui/status-badge';
import { EquipmentType, EquipmentUnitStatus } from './equipment-api';

/** The same labels as `EquipmentType.label()` of the backend, in the order of the catalog. */
export const EQUIPMENT_TYPE_LABELS: Record<EquipmentType, string> = {
  ELECTROTHERAPY: 'Electroterapia (corrientes analgésicas y de estimulación)',
  ULTRASOUND: 'Ultrasonido',
  LASER: 'Láser',
  MAGNETOTHERAPY: 'Magnetoterapia',
  THERMOTHERAPY: 'Termoterapia',
  CRYOTHERAPY: 'Crioterapia',
  TRACTION: 'Tracción',
  PERCUSSION: 'Percutor de alta intensidad',
  MASSAGER: 'Masajeador',
  VIRTUAL_REALITY: 'Realidad virtual',
  ROCHER_CAGE: 'Jaula de Rocher',
  TREADMILL: 'Caminadora',
  STATIONARY_BIKE: 'Bicicleta estática',
};

export const EQUIPMENT_TYPES = Object.keys(EQUIPMENT_TYPE_LABELS) as EquipmentType[];

export const UNIT_STATUS_LABELS: Record<EquipmentUnitStatus, string> = {
  AVAILABLE: 'Disponible',
  MAINTENANCE: 'En mantenimiento',
  OUT_OF_SERVICE: 'Fuera de servicio',
};

export const UNIT_STATUSES = Object.keys(UNIT_STATUS_LABELS) as EquipmentUnitStatus[];

export const UNIT_STATUS_TONES: Record<EquipmentUnitStatus, BadgeTone> = {
  AVAILABLE: 'success',
  MAINTENANCE: 'warning',
  OUT_OF_SERVICE: 'danger',
};

/** "1 reserva" or "3 reservas". */
export function reservationCount(count: number): string {
  return count === 1 ? '1 reserva' : `${count} reservas`;
}

/**
 * The number of reservations a change would release, from the 422 of the API (`affectedReservations`), or null when
 * the error is another one.
 */
export function affectedReservations(error: unknown): number | null {
  if (!(error instanceof HttpErrorResponse) || error.status !== 422) {
    return null;
  }
  const count = (error.error as { affectedReservations?: unknown } | null)?.affectedReservations;
  return typeof count === 'number' ? count : null;
}

/** The contraindications to confirm, from the 422 of a reservation (`contraindications`), or null. */
export function contraindicationsToConfirm(error: unknown): string[] | null {
  if (!(error instanceof HttpErrorResponse) || error.status !== 422) {
    return null;
  }
  const codes = (error.error as { contraindications?: unknown } | null)?.contraindications;
  return Array.isArray(codes) ? (codes as string[]) : null;
}

/** "HH:mm" as minutes from midnight. */
export function minutesOf(time: string): number {
  const [hours, minutes] = time.split(':').map(Number);
  return hours * 60 + minutes;
}

/** Minutes from midnight as "HH:mm". */
export function timeOf(minutes: number): string {
  const hours = Math.floor(minutes / 60);
  return `${String(hours).padStart(2, '0')}:${String(minutes % 60).padStart(2, '0')}`;
}
