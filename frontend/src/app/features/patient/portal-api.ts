import { HttpClient } from '@angular/common/http';
import { inject, Injectable } from '@angular/core';
import { Observable } from 'rxjs';
import { AppointmentType } from '../../shared/appointments/appointment-api';
import { SessionStatus } from '../../shared/clinical/session-labels';
import { ConsentType, PatientConsentView } from '../../shared/legal/legal-api';
import { TreatmentStatus } from '../../shared/clinical/treatment-labels';

/** An upcoming appointment of the authenticated patient (GET /api/portal/appointments, MEJ-07). */
export interface PortalAppointment {
  /** yyyy-MM-dd */
  date: string;
  /** HH:mm, Quito */
  start: string;
  end: string;
  type: AppointmentType;
  physiotherapistName: string | null;
}

/** A treatment of the authenticated patient (GET /api/portal/treatments, HU-12). */
export interface PortalTreatment {
  id: number;
  /** Null in a treatment abandoned during its assessment (MEJ-13): "Sin diagnóstico (valoración no completada)". */
  diagnosis: { code: string; description: string } | null;
  status: TreatmentStatus;
  active: boolean;
  /** `yyyy-MM-dd`: the day of the initial evaluation. */
  startDate: string;
  /** Current responsible physiotherapist; null if the treatment has none. */
  responsibleName: string | null;
  /** Null without a plan (MEJ-13: abandoned during its assessment). */
  plannedSessions: number | null;
  /** Sessions that took place (COMPLETED). */
  completedSessions: number;
}

/** A point of the pain evolution: the initial evaluation or a session that took place. */
export interface PortalPainPoint {
  /** "Evaluación inicial" or "Sesión N". */
  label: string;
  /** `yyyy-MM-dd`. */
  date: string;
  /** EVA, 0 to 10. */
  painScore: number;
  /** Null for the initial evaluation. */
  sequenceNumber: number | null;
}

/** Progress of one treatment (GET /api/portal/treatments/{id}/progress). */
export interface TreatmentProgress {
  treatmentId: number;
  completedSessions: number;
  /** Null without a plan (MEJ-13: abandoned during its assessment). */
  plannedSessions: number | null;
  /** Completed over planned, rounded down, 0 to 100. */
  percentage: number;
  /** Null without the initial pain map (MEJ-13); the curve then has no initial point. */
  initialPainScore: number | null;
  /** EVA of the last session that took place; null when there is none yet. */
  lastPainScore: number | null;
  /** Initial EVA minus the last one: positive when the pain went down. Null without sessions. */
  painReduction: number | null;
  /** Initial evaluation followed by the sessions that took place, in chronological order. */
  painCurve: PortalPainPoint[];
}

/**
 * A session as its patient reads it (GET /api/portal/treatments/{id}/sessions, HU-13). The API never sends the
 * clinical observations nor the progress status, which are internal notes of the physiotherapy team.
 */
export interface PortalSession {
  sequenceNumber: number;
  /** `yyyy-MM-dd`. */
  sessionDate: string;
  /** `HH:mm:ss`. */
  sessionTime: string;
  sessionType: string;
  /** Physiotherapist who registered the session; null if the account no longer exists. */
  responsibleName: string | null;
  /** EVA, 0 to 10. */
  painScore: number;
  activitiesPerformed: string;
  status: SessionStatus;
  /** Instructions for the patient; null when the session has none. */
  patientInstructions: string | null;
  /** MEJ-10: the home exercises of the session with their dose, e.g. "3 series de 10 repeticiones, 2 veces al día". */
  homeExercises: { name: string; dosage: string }[];
}

/**
 * A pain map of the evolution as the patient sees it (GET /api/portal/treatments/{id}/body-chart, MEJ-09): only each
 * painful zone and its intensity, never the kinds of pain nor where it radiates.
 */
export interface PortalPainMap {
  /** "Evaluación inicial" or "Sesión N". */
  label: string;
  /** `yyyy-MM-dd`. */
  date: string;
  zones: { zone: string; intensity: number }[];
}

/** The last instructions written for the patient (GET /api/portal/treatments/{id}/instructions). */
export interface PortalInstruction {
  instructions: string;
  /** `yyyy-MM-dd`: day of the session they were written in. */
  sessionDate: string;
  sequenceNumber: number;
  responsibleName: string | null;
}

/**
 * Read-only patient portal. The server takes the patient from the authenticated account, so no call carries a
 * patient id; a treatment of another patient answers 403.
 */
@Injectable({ providedIn: 'root' })
export class PortalApi {
  private readonly http = inject(HttpClient);

  /** MEJ-06: the patient's own consents, DATA_PROCESSING first. */
  consents(): Observable<PatientConsentView[]> {
    return this.http.get<PatientConsentView[]>('/api/portal/consents');
  }

  /** MEJ-06: the patient accepts the text in force of a consent. */
  acceptConsent(type: ConsentType, version: string): Observable<PatientConsentView[]> {
    return this.http.post<PatientConsentView[]>('/api/portal/consents', { type, version });
  }

  /** MEJ-06: only EMAIL_COMMUNICATIONS; the consent to process the data is revoked at the reception. */
  revokeConsent(type: ConsentType): Observable<PatientConsentView[]> {
    return this.http.post<PatientConsentView[]>(`/api/portal/consents/${type}/revocation`, null);
  }

  /** "Mis próximas citas" (MEJ-07): the scheduled appointments that have not ended, the nearest first. */
  appointments(): Observable<PortalAppointment[]> {
    return this.http.get<PortalAppointment[]>('/api/portal/appointments');
  }

  /** The active treatment first, then the others from the most recent to the oldest. */
  treatments(): Observable<PortalTreatment[]> {
    return this.http.get<PortalTreatment[]>('/api/portal/treatments');
  }

  progress(treatmentId: number): Observable<TreatmentProgress> {
    return this.http.get<TreatmentProgress>(`/api/portal/treatments/${treatmentId}/progress`);
  }

  /** Every session of the treatment in chronological order, whatever its status. */
  sessions(treatmentId: number): Observable<PortalSession[]> {
    return this.http.get<PortalSession[]>(`/api/portal/treatments/${treatmentId}/sessions`);
  }

  /** The last instructions for the patient; null when no session has any (200 without a body). */
  /** MEJ-09: the evolution of the body chart, only zones and intensities; empty when there are no maps. */
  bodyChart(treatmentId: number): Observable<PortalPainMap[]> {
    return this.http.get<PortalPainMap[]>(`/api/portal/treatments/${treatmentId}/body-chart`);
  }

  instructions(treatmentId: number): Observable<PortalInstruction | null> {
    return this.http.get<PortalInstruction | null>(
      `/api/portal/treatments/${treatmentId}/instructions`,
    );
  }
}
