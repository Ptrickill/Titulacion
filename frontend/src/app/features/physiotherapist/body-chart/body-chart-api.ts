import { HttpClient } from '@angular/common/http';
import { inject, Injectable } from '@angular/core';
import { Observable } from 'rxjs';
import { PainZone } from '../../../shared/body-chart/body-zones';

/** A pain map of the evolution: the initial assessment or a session that recorded one. */
export interface PainMapPoint {
  /** "Evaluación inicial" or "Sesión N". */
  label: string;
  date: string;
  sessionId: number | null;
  sequenceNumber: number | null;
  zones: PainZone[];
}

/** GET /api/treatments/{id}/body-chart. */
export interface BodyChartEvolution {
  treatmentId: number;
  patientId: number;
  active: boolean;
  points: PainMapPoint[];
}

/** The body chart of a treatment and its evolution (MEJ-09); the server audits the read. */
@Injectable({ providedIn: 'root' })
export class BodyChartApi {
  private readonly http = inject(HttpClient);

  evolution(treatmentId: number): Observable<BodyChartEvolution> {
    return this.http.get<BodyChartEvolution>(`/api/treatments/${treatmentId}/body-chart`);
  }
}
