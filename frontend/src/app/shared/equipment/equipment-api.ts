import { HttpClient, HttpParams } from '@angular/common/http';
import { inject, Injectable } from '@angular/core';
import { Observable } from 'rxjs';

/** Type of a unit of equipment (MEJ-08, `shared.domain.EquipmentType`; the last six since MEJ-18). */
export type EquipmentType =
  | 'ELECTROTHERAPY'
  | 'ULTRASOUND'
  | 'LASER'
  | 'MAGNETOTHERAPY'
  | 'THERMOTHERAPY'
  | 'CRYOTHERAPY'
  | 'TRACTION'
  | 'PERCUSSION'
  | 'MASSAGER'
  | 'VIRTUAL_REALITY'
  | 'ROCHER_CAGE'
  | 'TREADMILL'
  | 'STATIONARY_BIKE';

/** Status of a unit (MEJ-12): only an available one is reserved. */
export type EquipmentUnitStatus = 'AVAILABLE' | 'MAINTENANCE' | 'OUT_OF_SERVICE';

/** Status of a reservation: an active one holds its time; a released one frees it. */
export type ReservationStatus = 'ACTIVE' | 'RELEASED';

/** Why a reservation was released: by the physiotherapist, or by the system. */
export type ReleaseReason =
  | 'PHYSIOTHERAPIST'
  | 'APPOINTMENT_CANCELLED'
  | 'APPOINTMENT_RESCHEDULED'
  | 'MAINTENANCE'
  | 'UNIT_UNAVAILABLE';

/** A scheduled maintenance of a unit; dates yyyy-MM-dd and hours HH:mm (Quito). */
export interface MaintenanceBlock {
  id: number;
  unitId: number;
  date: string;
  start: string;
  end: string;
  reason: string;
  cancelled: boolean;
}

/** A unit without its reservations. */
export interface EquipmentUnitSummary {
  id: number;
  name: string;
  code: string;
  type: EquipmentType;
  typeLabel: string;
  status: EquipmentUnitStatus;
  statusLabel: string;
}

/** A unit of the director's catalog. */
export interface EquipmentUnit extends EquipmentUnitSummary {
  /** Active reservations that have not ended. */
  upcomingReservations: number;
  /** Maintenances that have not ended. */
  upcomingBlocks: MaintenanceBlock[];
}

export interface EquipmentUnitRequest {
  name: string;
  code: string;
  type: EquipmentType;
}

export interface UnitChange {
  unit: EquipmentUnit;
  releasedReservations: number;
}

export interface BlockChange {
  block: MaintenanceBlock;
  releasedReservations: number;
}

export interface MaintenanceBlockRequest {
  date: string;
  start: string;
  end: string;
  reason: string;
  releaseReservations?: boolean;
}

/** A reservation of a unit for an appointment of the physiotherapist. */
export interface EquipmentReservation {
  id: number;
  appointmentId: number;
  unitId: number;
  unitName: string;
  unitCode: string;
  type: EquipmentType;
  typeLabel: string;
  date: string;
  start: string;
  end: string;
  status: ReservationStatus;
  releaseReason: ReleaseReason | null;
  releaseReasonLabel: string | null;
  contraindicationConfirmed: boolean;
}

export interface WeekReservations {
  weekStart: string;
  weekEnd: string;
  /** The active ones and those the system released. */
  reservations: EquipmentReservation[];
}

export interface Labeled {
  code: string;
  label: string;
}

/** The patient's contraindications that affect a type of equipment: they warn, never block. */
export interface TypeWarning {
  type: EquipmentType;
  typeLabel: string;
  contraindications: Labeled[];
}

/** A unit and whether it can be reserved in the window. */
export interface UnitOption {
  id: number;
  name: string;
  code: string;
  type: EquipmentType;
  typeLabel: string;
  status: EquipmentUnitStatus;
  available: boolean;
  unavailableReason: string | null;
}

/** GET /api/physio/appointments/{id}/equipment-options. */
export interface ReservationOptions {
  appointmentId: number;
  date: string;
  appointmentStart: string;
  appointmentEnd: string;
  /** The window asked for (the whole appointment without one). */
  start: string;
  end: string;
  /** The types of the interventions of the plan. */
  suggestedTypes: EquipmentType[];
  contraindications: Labeled[];
  warnings: TypeWarning[];
  units: UnitOption[];
  /** The active reservations of the appointment. */
  reservations: EquipmentReservation[];
}

export interface ReserveRequest {
  unitId: number;
  start: string;
  end: string;
  contraindicationsConfirmed?: boolean;
}

/** A reservation of the occupancy calendar: never the patient. */
export interface OccupiedSlot {
  id: number;
  unitId: number;
  date: string;
  start: string;
  end: string;
  physiotherapistName: string | null;
}

export type OccupancyView = 'DAY' | 'WEEK';

/** GET /api/equipment/occupancy. */
export interface Occupancy {
  from: string;
  to: string;
  openingTime: string;
  closingTime: string;
  units: EquipmentUnitSummary[];
  reservations: OccupiedSlot[];
  blocks: MaintenanceBlock[];
}

export interface UnitUsage {
  unitId: number;
  name: string;
  code: string;
  type: EquipmentType;
  typeLabel: string;
  status: EquipmentUnitStatus;
  usedMinutes: number;
  usedHours: number;
  reservations: number;
  availableMinutes: number;
  occupancyPercent: number;
}

/** GET /api/equipment/usage: the most used first. */
export interface Usage {
  from: string;
  to: string;
  clinicDays: number;
  units: UnitUsage[];
}

/**
 * The equipment (MEJ-12): the director's catalog, maintenance and usage; the occupancy calendar of the director, the
 * reception and the physiotherapists; and the physiotherapist's reservations in its appointments.
 */
@Injectable({ providedIn: 'root' })
export class EquipmentApi {
  private readonly http = inject(HttpClient);

  units(): Observable<EquipmentUnit[]> {
    return this.http.get<EquipmentUnit[]>('/api/equipment/units');
  }

  create(request: EquipmentUnitRequest): Observable<EquipmentUnit> {
    return this.http.post<EquipmentUnit>('/api/equipment/units', request);
  }

  update(id: number, request: EquipmentUnitRequest): Observable<EquipmentUnit> {
    return this.http.put<EquipmentUnit>(`/api/equipment/units/${id}`, request);
  }

  /** Without `releaseReservations`, a unit with reservations answers 422 with `affectedReservations`. */
  changeStatus(
    id: number,
    status: EquipmentUnitStatus,
    releaseReservations = false,
  ): Observable<UnitChange> {
    return this.http.patch<UnitChange>(`/api/equipment/units/${id}/status`, {
      status,
      releaseReservations,
    });
  }

  planMaintenance(unitId: number, request: MaintenanceBlockRequest): Observable<BlockChange> {
    return this.http.post<BlockChange>(
      `/api/equipment/units/${unitId}/maintenance-blocks`,
      request,
    );
  }

  cancelMaintenance(blockId: number): Observable<MaintenanceBlock> {
    return this.http.post<MaintenanceBlock>(
      `/api/equipment/maintenance-blocks/${blockId}/cancellation`,
      {},
    );
  }

  /** The day (today without it) or its week, Monday to Saturday. */
  occupancy(date: string | null, view: OccupancyView): Observable<Occupancy> {
    let params = new HttpParams().set('view', view);
    if (date) {
      params = params.set('date', date);
    }
    return this.http.get<Occupancy>('/api/equipment/occupancy', { params });
  }

  /** From the first day of the month to today without dates. */
  usage(from: string | null, to: string | null): Observable<Usage> {
    let params = new HttpParams();
    if (from) {
      params = params.set('from', from);
    }
    if (to) {
      params = params.set('to', to);
    }
    return this.http.get<Usage>('/api/equipment/usage', { params });
  }

  /** The physiotherapist's view of the units, to choose the one of an intervention. */
  physioUnits(): Observable<EquipmentUnitSummary[]> {
    return this.http.get<EquipmentUnitSummary[]>('/api/physio/equipment-units');
  }

  ownWeek(weekStart: string | null): Observable<WeekReservations> {
    const params = weekStart ? new HttpParams().set('weekStart', weekStart) : new HttpParams();
    return this.http.get<WeekReservations>('/api/physio/equipment-reservations', { params });
  }

  /** The server audits it as a read of the clinical record when the patient has one. */
  options(
    appointmentId: number,
    start: string | null,
    end: string | null,
  ): Observable<ReservationOptions> {
    let params = new HttpParams();
    if (start && end) {
      params = params.set('start', start).set('end', end);
    }
    return this.http.get<ReservationOptions>(
      `/api/physio/appointments/${appointmentId}/equipment-options`,
      { params },
    );
  }

  ofAppointment(appointmentId: number): Observable<EquipmentReservation[]> {
    return this.http.get<EquipmentReservation[]>(
      `/api/physio/appointments/${appointmentId}/equipment-reservations`,
    );
  }

  /** Unconfirmed contraindications answer 422 with `contraindications`. */
  reserve(appointmentId: number, request: ReserveRequest): Observable<EquipmentReservation> {
    return this.http.post<EquipmentReservation>(
      `/api/physio/appointments/${appointmentId}/equipment-reservations`,
      request,
    );
  }

  release(reservationId: number): Observable<EquipmentReservation> {
    return this.http.post<EquipmentReservation>(
      `/api/physio/equipment-reservations/${reservationId}/release`,
      {},
    );
  }
}
