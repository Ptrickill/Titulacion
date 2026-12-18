import { HttpClient, HttpParams } from '@angular/common/http';
import { inject, Injectable } from '@angular/core';
import { Observable } from 'rxjs';
import { Page } from '../../../core/http/page';
import type { PainZone } from '../../../shared/body-chart/body-zones';
import type { SessionStatus } from '../../../shared/clinical/session-labels';

export type { SessionStatus };
export type ProgressStatus = 'STABLE' | 'IMPROVING' | 'NEEDS_ATTENTION';
/** MEJ-10, S: compared with the previous session. */
export type SessionComparison = 'BETTER' | 'SAME' | 'WORSE';
/** MEJ-10, A: the tolerance to the session. */
export type Tolerance = 'GOOD' | 'FAIR' | 'POOR';
export type MeasurementKind = 'ROM' | 'STRENGTH';
export type MeasurementSide = 'LEFT' | 'RIGHT' | 'NONE';

/** MEJ-10, O: a key measurement, range of motion in degrees or strength in the Daniels scale (0 to 5). */
export interface SessionMeasurement {
  kind: MeasurementKind;
  /** A movement or a muscle group of the catalog. */
  code: string;
  side: MeasurementSide;
  value: number;
  /** In the responses only. */
  label?: string;
}

/** MEJ-10, P: an intervention of the catalog applied for 1 to 120 minutes. */
export interface AppliedIntervention {
  intervention: string;
  durationMinutes: number;
  /** MEJ-12, optional: the unit used, only for an intervention that uses equipment, of its type. */
  equipmentUnitId?: number | null;
  /** MEJ-18, optional: the codes of the material used (weights, bosu...), not reservable equipment. */
  materials?: string[];
}

/** MEJ-10, P: a home exercise of a template with its dose. */
export interface HomeExercise {
  exercise: string;
  sets: number;
  repetitions: number;
  timesPerDay: number;
}

/** MEJ-10: the SOAP details of a session as the API answers them, with their labels. */
export interface SoapDetails {
  comparedToPrevious: SessionComparison | null;
  tolerance: Tolerance | null;
  measurements: Required<SessionMeasurement>[];
  interventions: {
    code: string;
    label: string;
    durationMinutes: number;
    /** MEJ-12: the unit used, and its "name · code", or null. */
    equipmentUnitId?: number | null;
    equipmentLabel?: string | null;
    /** MEJ-18: the material used, in the order of its catalog. */
    materials?: { code: string; label: string }[];
  }[];
  homeExercises: {
    code: string;
    label: string;
    sets: number;
    repetitions: number;
    timesPerDay: number;
    dosage: string;
  }[];
}

/**
 * Body of POST /api/treatments/{id}/therapy-sessions and PUT /api/therapy-sessions/{id} (HU-10). There is no
 * responsible nor sequence number: the server assigns both.
 */
export interface TherapySessionRequest {
  /** `yyyy-MM-dd`, not after today. */
  sessionDate: string;
  /** `HH:mm`. */
  sessionTime: string;
  sessionType: string;
  /** Optional since MEJ-10 when the session names its interventions; null when empty. */
  activitiesPerformed: string | null;
  /** Internal note for the physiotherapy team. */
  clinicalObservations: string;
  /** Optional; null when empty. */
  patientInstructions: string | null;
  /** EVA, 0 to 10. */
  painScore: number;
  progressStatus: ProgressStatus;
  status: SessionStatus;
  /**
   * MEJ-09, optional and only on a completed session: the zones of the pain map (empty: nothing hurts), or null when
   * the map is not recorded. The lists and the timeline never bring it.
   */
  painMap?: PainZone[] | null;
  /** MEJ-10, registration only: the appointment of "Mi agenda"; the session takes its day and time. */
  appointmentId?: number | null;
  comparedToPrevious?: SessionComparison | null;
  tolerance?: Tolerance | null;
  measurements?: SessionMeasurement[];
  interventions?: AppliedIntervention[];
  homeExercises?: HomeExercise[];
}

/** A staff member as the sessions API returns it; the name is null if the account no longer exists. */
export interface StaffRef {
  id: number;
  fullName: string | null;
}

export interface TherapySession extends Omit<
  TherapySessionRequest,
  | 'patientInstructions'
  | 'comparedToPrevious'
  | 'tolerance'
  | 'measurements'
  | 'interventions'
  | 'homeExercises'
> {
  id: number;
  treatmentId: number;
  /** Assigned by the server; never changes. */
  sequenceNumber: number;
  patientInstructions: string | null;
  /** The physiotherapist who registered the session, the only one who may correct it. */
  responsible: StaffRef;
  createdAt: string;
  updatedBy: number | null;
  updatedAt: string | null;
  /** MEJ-10: the appointment it was registered from, or null. */
  appointmentId?: number | null;
  /** MEJ-10: the SOAP details; null in a page of the session list. */
  soap?: SoapDetails | null;
}

/** One version kept by Hibernate Envers: the session as it was after that revision. */
export interface TherapySessionVersion {
  revision: number;
  /** CREATE: registration; UPDATE: correction. */
  type: 'CREATE' | 'UPDATE' | 'DELETE';
  changedAt: string;
  /** Null when there was no authenticated user. */
  changedBy: StaffRef | null;
  session: TherapySession;
}

/** A point of the pain curve (HU-11): the initial evaluation or a COMPLETED session. */
export interface PainPoint {
  /** "Evaluación inicial" or "Sesión N". */
  label: string;
  /** `yyyy-MM-dd`. */
  date: string;
  painScore: number;
  /** Null for the initial evaluation. */
  sessionId: number | null;
  sequenceNumber: number | null;
}

/** Starting point and plan of the treatment of a timeline. */
export interface TimelineTreatment {
  id: number;
  patientId: number;
  /** Sessions are only registered on active treatments. */
  active: boolean;
  startDate: string;
  initialPainScore: number;
  plannedSessions: number;
  /** COMPLETED sessions of the whole treatment, whatever the filter. */
  completedSessions: number;
  diagnosis: { code: string; description: string };
}

/** GET /api/treatments/{id}/timeline (HU-11). */
export interface TherapyTimeline {
  treatment: TimelineTreatment;
  from: string | null;
  to: string | null;
  /** Chronological order: date, time and sequence number. */
  sessions: TherapySession[];
  /** The initial evaluation followed by the COMPLETED sessions of the range. */
  painCurve: PainPoint[];
}

/** Optional days (`yyyy-MM-dd`, Quito), both included. */
export interface TimelineRange {
  from: string | null;
  to: string | null;
}

/** Same limit as the backend for the free-text columns. */
export const SESSION_TEXT_MAX = 4000;
export const SESSION_TYPE_MAX = 50;

/** Therapy sessions of a treatment (HU-10); the server audits every read and change. */
@Injectable({ providedIn: 'root' })
export class TherapySessionApi {
  private readonly http = inject(HttpClient);

  /** Ordered by sequence number. */
  list(treatmentId: number, page: number, size: number): Observable<Page<TherapySession>> {
    return this.http.get<Page<TherapySession>>(`/api/treatments/${treatmentId}/therapy-sessions`, {
      params: new HttpParams().set('page', page).set('size', size),
    });
  }

  /** The timeline of the treatment; an empty bound is not sent. The server audits it as READ of the treatment. */
  timeline(treatmentId: number, range: TimelineRange): Observable<TherapyTimeline> {
    let params = new HttpParams();
    if (range.from) {
      params = params.set('from', range.from);
    }
    if (range.to) {
      params = params.set('to', range.to);
    }
    return this.http.get<TherapyTimeline>(`/api/treatments/${treatmentId}/timeline`, { params });
  }

  find(sessionId: number): Observable<TherapySession> {
    return this.http.get<TherapySession>(`/api/therapy-sessions/${sessionId}`);
  }

  register(treatmentId: number, request: TherapySessionRequest): Observable<TherapySession> {
    return this.http.post<TherapySession>(
      `/api/treatments/${treatmentId}/therapy-sessions`,
      request,
    );
  }

  correct(sessionId: number, request: TherapySessionRequest): Observable<TherapySession> {
    return this.http.put<TherapySession>(`/api/therapy-sessions/${sessionId}`, request);
  }

  /** Most recent first. */
  versions(sessionId: number): Observable<TherapySessionVersion[]> {
    return this.http.get<TherapySessionVersion[]>(`/api/therapy-sessions/${sessionId}/versions`);
  }
}
