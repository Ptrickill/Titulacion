import { HttpClient, HttpParams } from '@angular/common/http';
import { inject, Injectable } from '@angular/core';
import { Observable } from 'rxjs';
import { Page } from '../../../core/http/page';
import type { TreatmentStatus } from '../../../shared/clinical/treatment-labels';
import { Sex } from '../../../shared/people/patient-api';
import type { ResponsiblePeriod } from './treatment-api';

export type { TreatmentStatus };
export type Severity = 'MILD' | 'MODERATE' | 'SEVERE';

/** ICD-10 catalog entry (GET /api/icd10-diagnoses). */
export interface Icd10Diagnosis {
  code: string;
  description: string;
  /** MEJ-23: frequent in physiotherapy; only the search sends it, and offers those first. */
  frequent?: boolean;
}

/**
 * Body of a new treatment (MEJ-13): only the chief complaint and, optionally, the referring physician. The treatment
 * starts "En valoración"; the ICD-10 diagnosis, the severity and the estimated sessions are recorded in "Diagnóstico y
 * plan", and the initial EVA comes from the pain map of the initial assessment.
 */
export interface TreatmentRequest {
  /** Up to 200. */
  chiefComplaint: string;
  /** Optional, up to 150. */
  referringPhysician?: string | null;
}

/**
 * What a treatment carries. Since MEJ-13 the diagnosis, the severity, the initial EVA and the planned sessions are null
 * while the treatment is in assessment, and in one abandoned during it.
 */
export interface TreatmentFields {
  chiefComplaint: string;
  currentIllness?: string | null;
  referringPhysician: string | null;
  complementaryTests?: string | null;
  severity: Severity | null;
  painType?: string | null;
  painLocation?: string | null;
  /** EVA, 0 to 10, or null. */
  initialPainScore: number | null;
  painFrequency?: string | null;
  sessionFrequency?: string | null;
  goal?: string | null;
  plannedSessions: number | null;
}

/**
 * Body of POST /api/patients/{patientId}/clinical-record. Since MEJ-08 the habits and history are recorded in the
 * structured assessment ("Antecedentes"): their free text is optional and the form sends only the treatment.
 */
export interface CreateClinicalRecordRequest {
  habits?: string | null;
  physicalActivity?: string | null;
  allergies?: string | null;
  currentMedication?: string | null;
  personalHistory?: string | null;
  surgicalHistory?: string | null;
  familyHistory?: string | null;
  treatment: TreatmentRequest;
}

export interface Treatment extends TreatmentFields {
  id: number;
  clinicalRecordId: number;
  patientId: number;
  /** Null until "Diagnóstico y plan" is saved (MEJ-13). */
  diagnosis: Icd10Diagnosis | null;
  status: TreatmentStatus;
  startDate: string;
  responsiblePhysiotherapistId: number | null;
  createdAt: string;
}

export interface ClinicalRecord extends Omit<CreateClinicalRecordRequest, 'treatment'> {
  id: number;
  patientId: number;
  createdAt: string;
  treatments: Treatment[];
}

/**
 * Current treatment of a patient: the open one (active or, since MEJ-13, in assessment), otherwise the most recent.
 * The diagnosis, the severity and the sessions are null while it is in assessment.
 */
export interface CurrentTreatment {
  id: number;
  diagnosisCode: string | null;
  diagnosisDescription: string | null;
  severity: Severity | null;
  plannedSessions: number | null;
  status: TreatmentStatus;
}

/** Row of the physiotherapist's patient list (GET /api/physio/patients). */
export interface PhysioPatient {
  id: number;
  /** Null for a patient identified by a passport (MEJ-15). */
  nationalId: string | null;
  /** "Cédula 1710034065" or "Pasaporte (Colombia) AB123456" (MEJ-15). */
  identification: string;
  medicalRecordNumber: string;
  firstName: string;
  lastName: string;
  age: number;
  clinicalRecordId: number | null;
  currentTreatment: CurrentTreatment | null;
  /** MEJ-13: assigned by an initial assessment and without an open treatment yet ("Pendiente de valoración"). */
  pendingAssessment: boolean;
  /** MEJ-13: the name of the assigned specialist, or null. */
  assignedSpecialistName: string | null;
}

/** Body of PUT /api/patients/{patientId}/clinical-record (HU-09): the treatments are not touched. */
export type ClinicalHistoryRequest = Required<Omit<CreateClinicalRecordRequest, 'treatment'>>;

/** Habits and medical history of a clinical record. */
export interface ClinicalHistory extends ClinicalHistoryRequest {
  id: number;
  patientId: number;
  createdAt: string;
  /** Last edit of the habits and medical history, or null if they were never edited. */
  updatedAt: string | null;
}

/** Personal and contact data of the patient in the clinical record view. */
export interface PatientProfile {
  id: number;
  /** Null for a patient identified by a passport (MEJ-15). */
  nationalId: string | null;
  /** "Cédula 1710034065" or "Pasaporte (Colombia) AB123456" (MEJ-15). */
  identification: string;
  medicalRecordNumber: string;
  firstName: string;
  lastName: string;
  birthDate: string;
  /** Completed years, calculated by the server. */
  age: number;
  sex: Sex;
  phone: string;
  email: string;
  /** Composed with the place names of INEC's catalog; the former text for an incomplete address (MEJ-03). */
  address: string;
  addressComplete: boolean;
  /** Occupation, education level and insurance are null after an accepted erasure request (MEJ-06). */
  occupation: string | null;
  educationLevel: string | null;
  hasHealthInsurance: boolean | null;
  /**
   * MEJ-17: the name of the private insurer ("BMI Igualas Médicas (Corporativo)", the text of "Otra"), or null without
   * insurance or while the reception has not recorded it.
   */
  healthInsurer: string | null;
  /** MEJ-21: what the record offers for the reimbursement of that insurer, or null without one. */
  reimbursement: ReimbursementOption | null;
  admissionDate: string;
}

/**
 * MEJ-21: the official form of the insurer can be printed (PRINTABLE_FORM), Saludsa handles the reimbursement online
 * (ONLINE), or the patient asks another insurer for its form (FROM_INSURER).
 */
export type ReimbursementOption = 'PRINTABLE_FORM' | 'ONLINE' | 'FROM_INSURER';

/** The open treatment of the record view (active or, since MEJ-13, in assessment), with its current responsible. */
export interface ActiveTreatment extends TreatmentFields {
  id: number;
  /** Null while the treatment is in assessment (MEJ-13). */
  diagnosis: Icd10Diagnosis | null;
  status: TreatmentStatus;
  startDate: string;
  currentResponsible: ResponsiblePeriod | null;
}

/** A completed or abandoned treatment of the record view. */
export interface PreviousTreatment {
  id: number;
  /** Null in a treatment abandoned during its assessment (MEJ-13). */
  diagnosis: Icd10Diagnosis | null;
  severity: Severity | null;
  status: TreatmentStatus;
  startDate: string;
  plannedSessions: number | null;
  /** Last change of the treatment (e.g. when it was closed), or null. */
  updatedAt: string | null;
  /** Last responsible physiotherapist, or null. */
  responsible: ResponsiblePeriod | null;
}

/** GET /api/patients/{patientId}/clinical-record (HU-09): the full record, read before a session. */
export interface PatientClinicalRecord {
  patient: PatientProfile;
  clinicalRecord: ClinicalHistory;
  activeTreatment: ActiveTreatment | null;
  /** Most recent first. */
  previousTreatments: PreviousTreatment[];
}

/** Property of the 409 problem response with the id of the record the patient already has. */
export const EXISTING_CLINICAL_RECORD_ID = 'existingClinicalRecordId';

@Injectable({ providedIn: 'root' })
export class ClinicalRecordApi {
  private readonly http = inject(HttpClient);

  /**
   * MEJ-06: the whole clinical record as a file (PDF or JSON) to hand to the data subject; the API audits it as
   * EXPORT and sends it with no-store.
   */
  exportRecord(patientId: number, format: 'pdf' | 'json'): Observable<Blob> {
    return this.http.get(`/api/patients/${patientId}/clinical-record/export.${format}`, {
      responseType: 'blob',
    });
  }

  /**
   * MEJ-21: the official blank reimbursement form of the patient's insurer, exactly as the insurer publishes it; the
   * API audits it as EXPORT Patient and sends it with no-store.
   */
  reimbursementForm(patientId: number): Observable<Blob> {
    return this.http.get(`/api/patients/${patientId}/clinical-record/reimbursement-form`, {
      responseType: 'blob',
    });
  }

  searchDiagnoses(query: string): Observable<Icd10Diagnosis[]> {
    return this.http.get<Icd10Diagnosis[]>('/api/icd10-diagnoses', {
      params: new HttpParams().set('q', query),
    });
  }

  /** MEJ-13: with `assignedToMe`, only the patients of the authenticated physiotherapist ("Asignados a mí"). */
  listPatients(
    query: string,
    page: number,
    size: number,
    assignedToMe = false,
  ): Observable<Page<PhysioPatient>> {
    let params = new HttpParams().set('q', query).set('page', page).set('size', size);
    if (assignedToMe) {
      params = params.set('assignedToMe', true);
    }
    return this.http.get<Page<PhysioPatient>>('/api/physio/patients', { params });
  }

  createRecord(
    patientId: number,
    request: CreateClinicalRecordRequest,
  ): Observable<ClinicalRecord> {
    return this.http.post<ClinicalRecord>(`/api/patients/${patientId}/clinical-record`, request);
  }

  /** The full record of the patient; every read is audited by the server. */
  findRecord(patientId: number): Observable<PatientClinicalRecord> {
    return this.http.get<PatientClinicalRecord>(`/api/patients/${patientId}/clinical-record`);
  }

  updateHistory(patientId: number, request: ClinicalHistoryRequest): Observable<ClinicalHistory> {
    return this.http.put<ClinicalHistory>(`/api/patients/${patientId}/clinical-record`, request);
  }

  openTreatment(clinicalRecordId: number, request: TreatmentRequest): Observable<Treatment> {
    return this.http.post<Treatment>(
      `/api/clinical-records/${clinicalRecordId}/treatments`,
      request,
    );
  }
}
