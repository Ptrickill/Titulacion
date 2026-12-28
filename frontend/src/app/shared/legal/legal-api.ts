import { HttpClient } from '@angular/common/http';
import { inject, Injectable } from '@angular/core';
import { map, Observable } from 'rxjs';

/** A legal text in force (MEJ-06), versioned in the backend repository; `content` is Markdown. */
export interface LegalText {
  key: string;
  version: string;
  title: string;
  content: string;
}

export type ConsentType = 'DATA_PROCESSING' | 'EMAIL_COMMUNICATIONS';
export type ConsentStatus = 'CURRENT' | 'PREVIOUS_VERSION' | 'PENDING' | 'REVOKED';
/** MEJ-16: EMAIL_CODE (the code at the desk) and EMAIL_LINK (the link of the email). */
export type ConsentChannel = 'PHYSICAL_SIGNATURE' | 'PORTAL' | 'ERASURE' | 'EMAIL_CODE' | 'EMAIL_LINK';

/** The state of a consent type of a patient (same shape for the reception and the portal). */
export interface PatientConsentView {
  type: ConsentType;
  status: ConsentStatus;
  textVersion: string | null;
  currentTextVersion: string;
  channel: ConsentChannel | null;
  grantedAt: string | null;
  revokedAt: string | null;
  revocationChannel: ConsentChannel | null;
}

export const CONSENT_TEXT_KEYS: Record<ConsentType, string> = {
  DATA_PROCESSING: 'consent-data-processing',
  EMAIL_COMMUNICATIONS: 'consent-email-communications',
};

/** MEJ-22 (D159): the key of the terms of use and confidentiality of the staff. */
export const STAFF_TERMS_KEY = 'staff-terms';

/** The privacy notice, since MEJ-16 the consent texts and, since MEJ-22, the terms of the staff: all public. */
@Injectable({ providedIn: 'root' })
export class LegalApi {
  private readonly http = inject(HttpClient);

  privacyNotice(): Observable<LegalText> {
    return this.http.get<LegalText>('/api/legal/privacy-notice');
  }

  consentTexts(): Observable<LegalText[]> {
    return this.http.get<LegalText[]>('/api/legal/consents');
  }

  /** MEJ-22: the terms of the staff in force (the API sends them without a key). */
  staffTerms(): Observable<LegalText> {
    return this.http
      .get<Omit<LegalText, 'key'>>('/api/legal/staff-terms')
      .pipe(map((terms) => ({ ...terms, key: STAFF_TERMS_KEY })));
  }
}
