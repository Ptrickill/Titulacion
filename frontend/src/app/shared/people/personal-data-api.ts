import { HttpClient } from '@angular/common/http';
import { inject, Injectable } from '@angular/core';
import { map, Observable } from 'rxjs';
import { Role } from '../../core/auth/role';
import { AddressValue } from '../forms/location-catalog';
import { Occupation } from './occupations';
import { PatientAddress, Sex } from './patient-api';
import { AccountStatus } from './user-api';

/** MEJ-20: what every person sees of its own data; the editable part is the phone, the email and the address. */
export interface OwnPersonalDataBase {
  firstName: string;
  lastName: string;
  birthDate: string | null;
  sex: Sex | null;
  accountStatus: AccountStatus | null;
  emailChangePending: boolean;
  phone: string | null;
  email: string | null;
  address: PatientAddress | null;
  reviewedAt: string | null;
  /** The review is offered at login: never reviewed, or something the person can complete is missing. */
  reviewPending: boolean;
}

/** GET /api/portal/personal-data: the patient also completes its occupation, education and optional data. */
export interface OwnPatientData extends OwnPersonalDataBase {
  kind: 'PATIENT';
  identification: string;
  hasHealthInsurance: boolean;
  healthInsurerName: string | null;
  occupation: Occupation | null;
  occupationOther: string | null;
  educationLevel: string | null;
  ethnicSelfIdentification: string | null;
  religion: string | null;
  /** Why the patient cannot edit (blocked by an erasure, MEJ-06), or null. */
  editBlocked: string | null;
}

/** GET /api/staff/me/personal-data. */
export interface OwnStaffData extends OwnPersonalDataBase {
  kind: 'STAFF';
  nationalId: string | null;
  role: Exclude<Role, 'PATIENT'> | null;
}

export type OwnPersonalData = OwnPatientData | OwnStaffData;

/** PUT body: the current password only when the email changes. */
export interface OwnPersonalDataRequest {
  phone: string;
  email: string;
  currentPassword?: string;
  address: AddressValue;
  occupation?: Occupation | null;
  occupationOther?: string | null;
  educationLevel?: string;
  ethnicSelfIdentification?: string | null;
  religion?: string | null;
}

export const PORTAL_PERSONAL_DATA_URL = '/api/portal/personal-data';
export const STAFF_PERSONAL_DATA_URL = '/api/staff/me/personal-data';

/**
 * MEJ-20: the own personal data of the authenticated person. The person is always the one of the token: the patient
 * in the portal, a staff member in its area; no id is ever sent.
 */
@Injectable({ providedIn: 'root' })
export class PersonalDataApi {
  private readonly http = inject(HttpClient);

  get(role: Role): Observable<OwnPersonalData> {
    return role === 'PATIENT'
      ? this.http.get<PatientBody>(PORTAL_PERSONAL_DATA_URL).pipe(map(asPatient))
      : this.http.get<StaffBody>(STAFF_PERSONAL_DATA_URL).pipe(map(asStaff));
  }

  update(role: Role, request: OwnPersonalDataRequest): Observable<OwnPersonalData> {
    return role === 'PATIENT'
      ? this.http.put<PatientBody>(PORTAL_PERSONAL_DATA_URL, request).pipe(map(asPatient))
      : this.http.put<StaffBody>(STAFF_PERSONAL_DATA_URL, request).pipe(map(asStaff));
  }
}

type PatientBody = Omit<OwnPatientData, 'kind'>;
type StaffBody = Omit<OwnStaffData, 'kind'>;

const asPatient = (body: PatientBody): OwnPersonalData => ({ ...body, kind: 'PATIENT' });
const asStaff = (body: StaffBody): OwnPersonalData => ({ ...body, kind: 'STAFF' });
