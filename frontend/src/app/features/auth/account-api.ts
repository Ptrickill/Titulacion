import { HttpClient } from '@angular/common/http';
import { inject, Injectable } from '@angular/core';
import { Observable } from 'rxjs';

/** Body of POST /api/auth/activate and POST /api/auth/reset-password (MEJ-01). */
export interface SetPasswordRequest {
  token: string;
  password: string;
  passwordConfirmation: string;
  /** MEJ-22 (D159): the terms of the staff accepted when the account activates; never for a patient. */
  staffTermsVersion?: string;
}

/** The terms of use and confidentiality of the staff (MEJ-22). */
export interface StaffTerms {
  version: string;
  title: string;
  content: string;
}

/** POST /api/auth/activation/lookup (MEJ-22): what the activation asks for, without spending the link. */
export interface ActivationLookup {
  /** The terms a staff account accepts to activate itself; null for a patient. */
  staffTerms: StaffTerms | null;
}

/** Answer of POST /api/auth/forgot-password: always the same message, whether or not the account exists. */
export interface ForgotPasswordResponse {
  message: string;
}

/** Public account links (MEJ-01): no session is needed for any of them. */
@Injectable({ providedIn: 'root' })
export class AccountApi {
  private readonly http = inject(HttpClient);

  activationLookup(token: string): Observable<ActivationLookup> {
    return this.http.post<ActivationLookup>('/api/auth/activation/lookup', { token });
  }

  activate(request: SetPasswordRequest): Observable<void> {
    return this.http.post<void>('/api/auth/activate', request);
  }

  resetPassword(request: SetPasswordRequest): Observable<void> {
    return this.http.post<void>('/api/auth/reset-password', request);
  }

  forgotPassword(email: string): Observable<ForgotPasswordResponse> {
    return this.http.post<ForgotPasswordResponse>('/api/auth/forgot-password', { email });
  }

  /** POST /api/auth/confirm-email (MEJ-02): confirms the new email of the account. */
  confirmEmail(token: string): Observable<void> {
    return this.http.post<void>('/api/auth/confirm-email', { token });
  }
}
