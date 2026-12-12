import { HttpClient } from '@angular/common/http';
import { inject, Injectable } from '@angular/core';
import { Observable } from 'rxjs';
import { DataRequest } from '../../../shared/legal/privacy-labels';
import { IdentificationType } from '../../../shared/people/patient-api';

/**
 * An open erasure request with the patient's name and identification (MEJ-06); its number (the national ID or, MEJ-15,
 * the passport number) is typed to confirm.
 */
export interface ErasureRequest {
  request: DataRequest;
  patientId: number;
  patientName: string;
  /** Null for a patient identified by a passport (MEJ-15). */
  nationalId: string | null;
  identificationType: IdentificationType;
  /** The national ID or the passport number, typed to confirm. */
  identificationNumber: string;
  /** "Cédula 1710034065" or "Pasaporte (Colombia) AB123456". */
  identification: string;
}

/** The operations director's API of the erasure requests (MEJ-06). */
@Injectable({ providedIn: 'root' })
export class ErasureApi {
  private readonly http = inject(HttpClient);

  openRequests(): Observable<ErasureRequest[]> {
    return this.http.get<ErasureRequest[]>('/api/data-requests/erasures');
  }

  /** Accepts the request, confirmed with the patient's national ID or passport number (MEJ-15); irreversible. */
  accept(requestId: number, identificationNumber: string, response: string): Observable<DataRequest> {
    return this.http.post<DataRequest>(`/api/data-requests/erasures/${requestId}/acceptance`, {
      identificationNumber,
      response,
    });
  }

  reject(requestId: number, response: string): Observable<DataRequest> {
    return this.http.post<DataRequest>(`/api/data-requests/erasures/${requestId}/rejection`, {
      response,
    });
  }
}
