import { HttpClient, HttpParams } from '@angular/common/http';
import { inject, Injectable } from '@angular/core';
import { Observable } from 'rxjs';
import { ScheduleSlot } from '../schedules/schedule-api';

/** Type of an appointment (MEJ-07). */
export type AppointmentType = 'INITIAL_ASSESSMENT' | 'FOLLOW_UP';

/** Status of an appointment (MEJ-07); only SCHEDULED changes. */
export type AppointmentStatus = 'SCHEDULED' | 'ATTENDED' | 'CANCELLED' | 'NO_SHOW';

/** An appointment of the reception's agenda; dates as yyyy-MM-dd and hours as HH:mm (Quito). */
export interface Appointment {
  id: number;
  patientId: number;
  patientName: string;
  /** The physiotherapist's staff record. */
  staffId: number;
  physiotherapistName: string | null;
  date: string;
  start: string;
  end: string;
  type: AppointmentType;
  status: AppointmentStatus;
}

/** An active physiotherapist of the agenda, with its weekly schedule. */
export interface AgendaPhysiotherapist {
  staffId: number;
  fullName: string;
  slots: ScheduleSlot[];
}

/** A free slot: a whole appointment fits in the schedule and overlaps nothing. */
export interface FreeSlot {
  staffId: number;
  date: string;
  start: string;
  end: string;
}

/** The reception's week, Monday to Saturday. */
export interface Agenda {
  weekStart: string;
  /** Saturday. */
  weekEnd: string;
  /** Today in Quito. */
  today: string;
  openingTime: string;
  closingTime: string;
  durationMinutes: number;
  physiotherapists: AgendaPhysiotherapist[];
  /** Scheduled, attended and no-show appointments, in chronological order; never the cancelled ones. */
  appointments: Appointment[];
  freeSlots: FreeSlot[];
}

export interface BookAppointmentRequest {
  patientId: number;
  staffId: number;
  date: string;
  start: string;
  type: AppointmentType;
}

export interface RescheduleAppointmentRequest {
  staffId: number;
  date: string;
  start: string;
  type: AppointmentType;
}

/** An appointment of "Mi agenda". */
export interface PhysioAppointment {
  id: number;
  patientId: number;
  patientName: string;
  date: string;
  start: string;
  end: string;
  type: AppointmentType;
  status: AppointmentStatus;
  /** The patient already has a clinical record. */
  hasClinicalRecord: boolean;
  /** Scheduled and already started: it can be marked as attended or as a no-show. */
  canRecordAttendance: boolean;
}

/** "Mi agenda": the week of the authenticated physiotherapist. */
export interface PhysioAgenda {
  weekStart: string;
  weekEnd: string;
  today: string;
  staffId: number;
  fullName: string;
  appointments: PhysioAppointment[];
}

/**
 * The agenda (MEJ-07): the reception reads the week, books, reschedules and cancels; the physiotherapist reads its
 * own week and records the attendance. The patient's upcoming appointments are in `PortalApi`.
 */
@Injectable({ providedIn: 'root' })
export class AppointmentApi {
  private readonly http = inject(HttpClient);

  /** The week of the given Monday (the current one without it), of every physiotherapist or of one. */
  agenda(weekStart: string | null, staffId: number | null): Observable<Agenda> {
    let params = new HttpParams();
    if (weekStart) {
      params = params.set('weekStart', weekStart);
    }
    if (staffId !== null) {
      params = params.set('staffId', staffId);
    }
    return this.http.get<Agenda>('/api/appointments/agenda', { params });
  }

  book(request: BookAppointmentRequest): Observable<Appointment> {
    return this.http.post<Appointment>('/api/appointments', request);
  }

  reschedule(id: number, request: RescheduleAppointmentRequest): Observable<Appointment> {
    return this.http.put<Appointment>(`/api/appointments/${id}`, request);
  }

  changeStatus(id: number, status: AppointmentStatus): Observable<Appointment> {
    return this.http.patch<Appointment>(`/api/appointments/${id}/status`, { status });
  }

  /** "Mi agenda" of the authenticated physiotherapist. */
  own(weekStart: string | null): Observable<PhysioAgenda> {
    const params = weekStart ? new HttpParams().set('weekStart', weekStart) : new HttpParams();
    return this.http.get<PhysioAgenda>('/api/physio/appointments', { params });
  }
}
