import { HttpClient } from '@angular/common/http';
import { inject, Injectable } from '@angular/core';
import { Observable } from 'rxjs';
import { LegalText } from '../../../shared/legal/legal-api';

/**
 * MEJ-22 (D151): what the page can do with the portal access. Only CAN_CREATE and CAN_ACTIVATE ask for a password.
 */
export type PortalAccess = 'CAN_CREATE' | 'CAN_ACTIVATE' | 'ALREADY_ACTIVE' | 'INACTIVE' | 'EMAIL_TAKEN';

/**
 * POST /api/consent-requests/lookup (MEJ-16): who accepts (only the first names of the patient, or of its legal
 * representative for a patient under 15; never the email), the texts in force and, since MEJ-22, the portal access.
 */
export interface ConsentLink {
  firstName: string;
  /** MEJ-22 (D154): the patient's first names, named when its representative accepts. */
  patientFirstName: string;
  forRepresentative: boolean;
  dataProcessingCurrent: boolean;
  emailCommunicationsCurrent: boolean;
  /** DATA_PROCESSING first. */
  texts: LegalText[];
  expiresAt: string;
  portalAccess: PortalAccess;
}

/** What the page sends (MEJ-22): the versions accepted, or null, and the password of the portal, or null. */
export interface ConsentLinkAcceptance {
  dataProcessingVersion: string | null;
  emailCommunicationsVersion: string | null;
  password: string | null;
  passwordConfirmation: string | null;
}

/** The public consent link (MEJ-16): no session; the token goes in the body, never in a URL of the API. */
@Injectable({ providedIn: 'root' })
export class ConsentLinkApi {
  private readonly http = inject(HttpClient);

  lookup(token: string): Observable<ConsentLink> {
    return this.http.post<ConsentLink>('/api/consent-requests/lookup', { token });
  }

  /** One request: the consents and, with a password, the portal account (MEJ-22, D150). */
  accept(token: string, acceptance: ConsentLinkAcceptance): Observable<void> {
    return this.http.post<void>('/api/consent-requests/acceptance', { token, ...acceptance });
  }
}
