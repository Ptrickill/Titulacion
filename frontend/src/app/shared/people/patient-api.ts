import { HttpClient, HttpParams } from '@angular/common/http';
import { inject, Injectable } from '@angular/core';
import { Observable } from 'rxjs';
import { Page } from '../../core/http/page';
import { AddressValue } from '../forms/location-catalog';
import { HealthInsurer, HealthPlanType } from './health-insurers';
import { Occupation } from './occupations';
import { PersonAccount } from './people-api';

export type Sex = 'MALE' | 'FEMALE';

/** MEJ-15: a patient is identified by its national ID (also a resident foreigner's) or by a passport. */
export type IdentificationType = 'NATIONAL_ID' | 'PASSPORT';

/** The identification sent to the API: the fields of the other type go null. */
export interface IdentificationRequest {
  identificationType: IdentificationType;
  nationalId: string | null;
  /** ISO 3166-1 alpha-3 ("COL"), with PASSPORT. */
  passportCountry: string | null;
  /** 5 to 20 letters or digits in upper case, with PASSPORT. */
  passportNumber: string | null;
}

/** Body of POST /api/patients: admission and personal data only (the server assigns the record number). */
export interface RegisterPatientRequest extends IdentificationRequest {
  /** ISO date (yyyy-MM-dd). */
  admissionDate: string;
  firstName: string;
  lastName: string;
  /** ISO date (yyyy-MM-dd). */
  birthDate: string;
  sex: Sex;
  /** Mobile 09XXXXXXXX or landline with its province code (MEJ-03). */
  phone: string;
  /**
   * MEJ-16: optional. With it, the patient receives the code and the link to accept its consents; without it, the
   * reception records the paper signature with its reason.
   */
  email: string | null;
  /** Structured address (MEJ-03): codes of INEC's catalog and the streets. */
  address: AddressValue;
  /** MEJ-14: a code of the occupation list, and its short text only for OTHER. */
  occupation: Occupation;
  occupationOther: string | null;
  educationLevel: string;
  /** "¿Tiene seguro de salud?" (MEJ-03). */
  hasHealthInsurance: boolean;
  /**
   * MEJ-17: with health insurance, the private insurer (required), the text of "Otra (especifique)" only with OTHER
   * and the type of plan only with BMI Igualas Médicas; without insurance, all three null.
   */
  healthInsurer: HealthInsurer | null;
  healthInsurerOther: string | null;
  healthPlanType: HealthPlanType | null;
  ethnicSelfIdentification: string | null;
  religion: string | null;
  /** MEJ-16: required under 15 (LOPDP art. 21), null otherwise. */
  legalRepresentative: LegalRepresentativeRequest | null;
}

/** MEJ-16: who gives and revokes the consents of a patient under 15. */
export type RepresentativeRelationship = 'MOTHER' | 'FATHER' | 'LEGAL_GUARDIAN';

/** The legal representative sent to the API; its identification is only checked in format. */
export interface LegalRepresentativeRequest extends IdentificationRequest {
  firstName: string;
  lastName: string;
  relationship: RepresentativeRelationship;
}

/** The legal representative as the API returns it. */
export interface LegalRepresentative extends LegalRepresentativeRequest {
  /** "Cédula 1710034065" or "Pasaporte (Colombia) AB123456". */
  identification: string;
}

/** The personal data of the form, without the identification (which only goes with the registration). */
type PersonalDataRequest = Omit<RegisterPatientRequest, keyof IdentificationRequest>;

/** Address of a patient as the API returns it, with the place names and the composed text (MEJ-03). */
export interface PatientAddress {
  /** Null while the address of a patient registered before MEJ-03 is incomplete. */
  provinceCode: string | null;
  provinceName: string | null;
  cantonCode: string | null;
  cantonName: string | null;
  parishCode: string | null;
  parishName: string | null;
  mainStreet: string | null;
  streetNumber: string | null;
  crossStreet: string | null;
  /** For a patient registered before MEJ-03, its former free-text address. */
  reference: string | null;
  formatted: string;
  complete: boolean;
}

/** Patient as returned by the API; never includes clinical data. */
export interface Patient
  extends Omit<
    PersonalDataRequest,
    | 'address'
    | 'phone'
    | 'email'
    | 'occupation'
    | 'occupationOther'
    | 'educationLevel'
    | 'hasHealthInsurance'
    | 'legalRepresentative'
  > {
  id: number;
  /** MEJ-15: the national ID (null with a passport), or the passport's country and number. */
  identificationType: IdentificationType;
  nationalId: string | null;
  passportCountry: string | null;
  passportNumber: string | null;
  /** As shown: "Cédula 1710034065" or "Pasaporte (Colombia) AB123456". */
  identification: string;
  /** Null only after an accepted erasure request (MEJ-06), like occupation, education level and insurance. */
  phone: string | null;
  email: string | null;
  /**
   * The occupation as text: the label of its code, the text of "Otra" or, before MEJ-14, the free text that was
   * registered (then `occupationCode` is null and the patient needs completion).
   */
  occupation: string | null;
  occupationCode: Occupation | null;
  occupationOther: string | null;
  educationLevel: string | null;
  hasHealthInsurance: boolean | null;
  /**
   * MEJ-17: the insurer as shown ("BMI Igualas Médicas (Corporativo)", the text of "Otra"), or null without one (no
   * insurance, or a patient registered before MEJ-17 whose insurer is still to be recorded).
   */
  healthInsurerName: string | null;
  address: PatientAddress;
  /**
   * "Datos por completar": incomplete address, phone outside the rule (MEJ-03), data outside the rules of MEJ-14 or,
   * since MEJ-17, health insurance without its insurer.
   */
  needsCompletion: boolean;
  /** Equal to the national ID; EXT and 7 digits for a patient registered with a passport (MEJ-15). */
  medicalRecordNumber: string;
  /** Portal account (MEJ-02), created from the record; null while the patient has none. */
  portalAccount: PersonAccount | null;
  /** Completed years, calculated by the server from the birth date. */
  age: number;
  createdAt: string;
  /** Last update of the data (HU-06), or null if it was never updated. */
  updatedAt: string | null;
  /**
   * MEJ-06, MEJ-16: "Consentimiento pendiente": the patient never accepted the consent to process its data, so no new
   * care nor portal (it may be booked).
   */
  consentPending: boolean;
  /** MEJ-16: the day it is pending since (its registration) and the days it has been pending; null otherwise. */
  consentPendingSince: string | null;
  consentPendingDays: number | null;
  /** MEJ-16: the patient revoked the consent to process its data: no new care nor appointments. */
  consentRevoked: boolean;
  /** MEJ-16: under 15, its legal representative gives and revokes its consents. */
  needsRepresentative: boolean;
  legalRepresentative: LegalRepresentative | null;
  /** MEJ-06: blocked by an accepted erasure request: nobody edits it and its contact data was cleared. */
  blocked: boolean;
  blockedAt: string | null;
}

/**
 * Body of PUT /api/patients/{id}: the medical record number never changes. MEJ-15: the identification is optional
 * (without it the registered one is kept); a national ID never changes, and a passport is renewed or replaced once by
 * a national ID.
 */
export type UpdatePatientRequest = PersonalDataRequest & Partial<IdentificationRequest>;

/** Search result row (GET /api/patients): identification and contact data only. */
export interface PatientSummary {
  id: number;
  /** Null for a patient identified by a passport (MEJ-15). */
  nationalId: string | null;
  /** "Cédula 1710034065" or "Pasaporte (Colombia) AB123456" (MEJ-15). */
  identification: string;
  medicalRecordNumber: string;
  firstName: string;
  lastName: string;
  age: number;
  phone: string;
  email: string | null;
  /** "Datos por completar" (MEJ-03). */
  needsCompletion: boolean;
  /** MEJ-16: never accepted the consent to process its data: it is booked, but receives no care until it does. */
  consentPending: boolean;
}

/** Property of the 409 problem response with the id of the patient that has the national ID. */
export const EXISTING_PATIENT_ID = 'existingPatientId';

@Injectable({ providedIn: 'root' })
export class PatientApi {
  private readonly http = inject(HttpClient);

  /**
   * Partial search by name (accents and case ignored), by the beginning of the national ID or, MEJ-15, by the
   * beginning of the passport number.
   */
  search(query: string, page: number, size: number): Observable<Page<PatientSummary>> {
    return this.http.get<Page<PatientSummary>>('/api/patients', {
      params: new HttpParams().set('q', query).set('page', page).set('size', size),
    });
  }

  register(request: RegisterPatientRequest): Observable<Patient> {
    return this.http.post<Patient>('/api/patients', request);
  }

  findById(id: number): Observable<Patient> {
    return this.http.get<Patient>(`/api/patients/${id}`);
  }

  update(id: number, request: UpdatePatientRequest): Observable<Patient> {
    return this.http.put<Patient>(`/api/patients/${id}`, request);
  }

  /**
   * POST /api/patients/{id}/portal-account (MEJ-02): creates the portal account with the patient's email and names
   * (nothing is typed) and emails the activation link.
   */
  createPortalAccount(id: number): Observable<PersonAccount> {
    return this.http.post<PersonAccount>(`/api/patients/${id}/portal-account`, null);
  }
}
