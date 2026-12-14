import { HttpClient } from '@angular/common/http';
import { inject, Injectable } from '@angular/core';
import { Observable } from 'rxjs';
import { LegalText } from '../../../shared/legal/legal-api';

/**
 * POST /api/consent-requests/lookup (MEJ-16): who accepts (only the first names of the patient, or of its legal
 * representative for a patient under 15; never the email) and the texts in force.
 */
export interface ConsentLink {
  firstName: string;
  forRepresentative: boolean;
  dataProcessingCurrent: boolean;
  emailCommunicationsCurrent: boolean;
  /** DATA_PROCESSING first. */
  texts: LegalText[];
  expiresAt: string;
}

/** The public consent link (MEJ-16): no session; the token goes in the body, never in a URL of the API. */
@Injectable({ providedIn: 'root' })
export class ConsentLinkApi {
  private readonly http = inject(HttpClient);

  lookup(token: string): Observable<ConsentLink> {
    return this.http.post<ConsentLink>('/api/consent-requests/lookup', { token });
  }

  /** The versions accepted (the one shown), or null to leave a consent as it is. */
  accept(
    token: string,
    dataProcessingVersion: string | null,
    emailCommunicationsVersion: string | null,
  ): Observable<void> {
    return this.http.post<void>('/api/consent-requests/acceptance', {
      token,
      dataProcessingVersion,
      emailCommunicationsVersion,
    });
  }
}
