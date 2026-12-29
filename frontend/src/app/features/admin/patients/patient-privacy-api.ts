import { HttpClient } from '@angular/common/http';
import { inject, Injectable } from '@angular/core';
import { Observable } from 'rxjs';
import { ConsentChannel, ConsentType, PatientConsentView } from '../../../shared/legal/legal-api';
import {
  DataRequest,
  DataRequestStatus,
  DataRequestType,
} from '../../../shared/legal/privacy-labels';

/** One consent of the history of a patient (MEJ-06), never deleted. */
export interface ConsentHistoryEntry {
  id: number;
  type: ConsentType;
  textVersion: string;
  channel: ConsentChannel;
  grantedAt: string;
  replacedAt: string | null;
  revokedAt: string | null;
  revocationChannel: ConsentChannel | null;
  /** MEJ-16: why a patient without email signed on paper, or null. */
  exceptionReason: string | null;
  /** MEJ-16: why the reception recorded the revocation of a patient without email, or null. */
  revocationReason: string | null;
  /** MEJ-16: given by the legal representative of a patient under 15, kept as it was then. */
  givenByRepresentative: boolean;
  representativeLabel: string | null;
}

/** MEJ-16: the code sent to the patient that still works. */
export interface SentCode {
  sentAt: string;
  codeExpiresAt: string;
  linkExpiresAt: string;
  attemptsLeft: number;
  /** MEJ-22 (D152): the patient accepted with the code; the link still works to create its portal access. */
  codeUsed: boolean;
}

/** GET /api/patients/{id}/consents: the status of each type, the history and the open code. */
export interface PatientConsents {
  consents: PatientConsentView[];
  history: ConsentHistoryEntry[];
  openRequest: SentCode | null;
}

export type ExportFormat = 'pdf' | 'json';

/**
 * The reception's API of the rights of the data subject (MEJ-06): the consents of a patient, its requests and the
 * export of its personal data (never clinical data).
 */
@Injectable({ providedIn: 'root' })
export class PatientPrivacyApi {
  private readonly http = inject(HttpClient);

  consents(patientId: number): Observable<PatientConsents> {
    return this.http.get<PatientConsents>(`/api/patients/${patientId}/consents`);
  }

  /** MEJ-16: emails the patient (or its representative) a new code and link; the previous ones stop working. */
  sendCode(patientId: number): Observable<PatientConsents> {
    return this.http.post<PatientConsents>(`/api/patients/${patientId}/consents/code`, null);
  }

  /**
   * MEJ-16: at the desk, the patient types its code and accepts the consents chosen (the version shown, or null to
   * leave it as it is).
   */
  acceptWithCode(
    patientId: number,
    code: string,
    dataProcessingVersion: string | null,
    emailCommunicationsVersion: string | null,
  ): Observable<PatientConsents> {
    return this.http.post<PatientConsents>(`/api/patients/${patientId}/consents/code-acceptance`, {
      code,
      dataProcessingVersion,
      emailCommunicationsVersion,
    });
  }

  /** MEJ-16: only for a patient without email, the paper signature of DATA_PROCESSING with its reason. */
  signOnPaper(patientId: number, version: string, reason: string): Observable<PatientConsents> {
    return this.http.post<PatientConsents>(
      `/api/patients/${patientId}/consents/physical-signature`,
      { version, reason },
    );
  }

  /** MEJ-16: only for a patient without email, the revocation it asked for, with its reason. */
  revoke(patientId: number, type: ConsentType, reason: string): Observable<PatientConsents> {
    return this.http.post<PatientConsents>(
      `/api/patients/${patientId}/consents/${type}/revocation`,
      { reason },
    );
  }

  requests(patientId: number): Observable<DataRequest[]> {
    return this.http.get<DataRequest[]>(`/api/patients/${patientId}/data-requests`);
  }

  registerRequest(
    patientId: number,
    type: DataRequestType,
    receivedOn: string,
  ): Observable<DataRequest> {
    return this.http.post<DataRequest>(`/api/patients/${patientId}/data-requests`, {
      type,
      receivedOn,
    });
  }

  changeRequest(
    patientId: number,
    requestId: number,
    status: DataRequestStatus,
    response: string | null,
  ): Observable<DataRequest> {
    return this.http.patch<DataRequest>(`/api/patients/${patientId}/data-requests/${requestId}`, {
      status,
      response,
    });
  }

  /** The file with the personal data, the consents and the requests (audited as EXPORT by the API). */
  exportData(patientId: number, format: ExportFormat): Observable<Blob> {
    return this.http.get(`/api/patients/${patientId}/data-export.${format}`, {
      responseType: 'blob',
    });
  }
}
