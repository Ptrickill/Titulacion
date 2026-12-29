import { InjectionToken } from '@angular/core';
import { TreatmentStatus } from '../../../shared/clinical/treatment-labels';

/** What the header of the record shows of a treatment, as a page inside the record just left it (RHE-61). */
export interface TreatmentChange {
  id: number;
  status: TreatmentStatus;
  /** Only when the page changed or read it; null while it is not defined. */
  diagnosis?: { code: string; description: string } | null;
}

export interface PatientRecordContext {
  /** Updates the header and its actions without loading the record, nor the page inside it, again. */
  treatmentChanged(change: TreatmentChange): void;
}

/**
 * Provided by the patient record (MEJ-10): the pages shown inside one of its tabs (the assessment, the body chart,
 * the timeline) leave out their own page header, because the record already shows the patient, the treatment and the
 * tabs. Outside the record (an old link) they keep it. A page that changes the treatment tells the record.
 */
export const PATIENT_RECORD = new InjectionToken<PatientRecordContext>('PATIENT_RECORD');

/** A tab of the patient record: its label, its icon and the child routes that belong to it. */
export interface RecordTab {
  label: string;
  icon: string;
  /** The child route the tab opens, relative to the treatment. */
  path: string;
  /** Other child routes shown under the same tab (e.g. the reassessment under "Valoración"). */
  also?: readonly string[];
}

/**
 * The tabs of the patient record, in their order. A new tab goes here, with its child route in physio.routes.ts, as
 * MEJ-11 did with "Exámenes" and HU-16 with "Resúmenes IA".
 */
export const RECORD_TABS: readonly RecordTab[] = [
  { label: 'Resumen', icon: 'dashboard', path: 'summary', also: ['plan'] },
  { label: 'Valoración', icon: 'assignment', path: 'assessment', also: ['reassessment'] },
  { label: 'Mapa del dolor', icon: 'accessibility_new', path: 'body-chart' },
  { label: 'Sesiones y línea de tiempo', icon: 'timeline', path: 'timeline', also: ['sessions'] },
  { label: 'Exámenes', icon: 'attach_file', path: 'exams' },
  { label: 'Resúmenes IA', icon: 'auto_awesome', path: 'ai-summaries' },
];
