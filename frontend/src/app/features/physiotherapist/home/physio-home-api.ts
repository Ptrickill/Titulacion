import { HttpClient } from '@angular/common/http';
import { inject, Injectable } from '@angular/core';
import { Observable } from 'rxjs';
import { Labeled } from '../assessment/assessment-api';

/** An active treatment of the physiotherapist in "Inicio". */
export interface HomeTreatment {
  patientId: number;
  patientName: string;
  treatmentId: number;
  diagnosisCode: string;
  diagnosisDescription: string;
}

/** GET /api/physio/home (MEJ-10): what is pending among the own active treatments. */
export interface PhysioHomeData {
  pendingReassessments: {
    treatment: HomeTreatment;
    sinceLastAssessment: number;
    every: number;
    lastAssessedOn: string | null;
  }[];
  /** Patients with red flags answered Sí ("Derivación médica sugerida"). */
  redFlags: { treatment: HomeTreatment; flags: Labeled[] }[];
}

/** "Inicio" of the physiotherapist; the server audits each listed treatment as READ. */
@Injectable({ providedIn: 'root' })
export class PhysioHomeApi {
  private readonly http = inject(HttpClient);

  home(): Observable<PhysioHomeData> {
    return this.http.get<PhysioHomeData>('/api/physio/home');
  }
}
