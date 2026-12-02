import { InjectionToken } from '@angular/core';

/**
 * Provided by the patient record (MEJ-10): the pages shown inside one of its tabs (the assessment, the body chart,
 * the timeline) leave out their own page header, because the record already shows the patient, the treatment and the
 * tabs. Outside the record (an old link) they keep it.
 */
export const PATIENT_RECORD = new InjectionToken<true>('PATIENT_RECORD');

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
 * The tabs of the patient record, in their order. Part E (MEJ-11, "Exámenes") and HU-16 ("Resúmenes IA") add theirs
 * here, with their child route in physio.routes.ts.
 */
export const RECORD_TABS: readonly RecordTab[] = [
  { label: 'Resumen', icon: 'dashboard', path: 'summary', also: ['plan'] },
  { label: 'Valoración', icon: 'assignment', path: 'assessment', also: ['reassessment'] },
  { label: 'Mapa del dolor', icon: 'accessibility_new', path: 'body-chart' },
  { label: 'Sesiones y línea de tiempo', icon: 'timeline', path: 'timeline', also: ['sessions'] },
];
