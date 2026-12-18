import { Routes } from '@angular/router';
import { layout } from '../../shared/layout/page-layout';
import type { ClinicalRecordFormData } from './clinical-records/clinical-record-form';

/**
 * The area of the physiotherapist. Since MEJ-10 the menu is "Inicio", "Mi Agenda" (with "Mi horario" as a tab) and
 * "Mis Pacientes", which opens the patient record: one page per treatment with the tabs "Resumen", "Valoración",
 * "Mapa del dolor" and "Sesiones y línea de tiempo" (child routes, see record/patient-record-context.ts). The former
 * entries "Historial Clínico" and "Línea de Tiempo" go to "Mis Pacientes", and "Mi Horario" to "Mi Agenda". No route
 * shows an empty placeholder: the AI assistant arrives with HU-16. Since MEJ-12, "Equipos" shows the occupancy of the
 * units.
 */
export const PHYSIO_ROUTES: Routes = [
  {
    path: '',
    title: 'Inicio | Rehab Elite',
    data: layout('board'),
    loadComponent: () => import('./home/physio-home').then((m) => m.PhysioHome),
  },
  {
    path: 'patients',
    title: 'Mis Pacientes | Rehab Elite',
    data: layout('data'),
    loadComponent: () => import('./patients/physio-patient-list').then((m) => m.PhysioPatientList),
  },
  {
    path: 'patients/:patientId/clinical-record',
    title: 'Historial Clínico | Rehab Elite',
    data: layout('form'),
    loadComponent: () =>
      import('./clinical-records/clinical-record-view').then((m) => m.ClinicalRecordView),
  },
  {
    path: 'patients/:patientId/clinical-record/new',
    title: 'Nuevo Historial Clínico | Rehab Elite',
    data: layout('form'),
    loadComponent: () =>
      import('./clinical-records/clinical-record-form').then((m) => m.ClinicalRecordForm),
  },
  {
    path: 'patients/:patientId/clinical-record/edit',
    title: 'Editar Historial Clínico | Rehab Elite',
    data: { mode: 'edit', ...layout('form') } satisfies ClinicalRecordFormData,
    loadComponent: () =>
      import('./clinical-records/clinical-record-form').then((m) => m.ClinicalRecordForm),
  },
  {
    path: 'patients/:patientId/clinical-record/:recordId/treatments/new',
    title: 'Nuevo Tratamiento | Rehab Elite',
    data: layout('form'),
    loadComponent: () =>
      import('./clinical-records/clinical-record-form').then((m) => m.ClinicalRecordForm),
  },
  // MEJ-10: the patient record of a treatment, with its tabs as child routes
  {
    path: 'patients/:patientId/treatments/:treatmentId',
    // TEC-18: the record and all its tabs use the whole width
    data: layout('board'),
    loadComponent: () => import('./record/patient-record').then((m) => m.PatientRecord),
    children: [
      { path: '', pathMatch: 'full', redirectTo: 'summary' },
      {
        path: 'summary',
        title: 'Expediente | Rehab Elite',
        loadComponent: () => import('./record/record-summary').then((m) => m.RecordSummary),
      },
      {
        path: 'plan',
        title: 'Plan Terapéutico | Rehab Elite',
        loadComponent: () =>
          import('./clinical-records/treatment-page').then((m) => m.TreatmentPage),
      },
      // MEJ-08: the structured physiotherapy assessment of the treatment
      {
        path: 'assessment',
        title: 'Valoración Fisioterapéutica | Rehab Elite',
        loadComponent: () => import('./assessment/assessment-page').then((m) => m.AssessmentPage),
      },
      // MEJ-10: the reassessment and the comparison with the initial assessment
      {
        path: 'reassessment',
        title: 'Reevaluación | Rehab Elite',
        loadComponent: () =>
          import('./assessment/reassessment-page').then((m) => m.ReassessmentPage),
      },
      // MEJ-09: the body chart of the treatment and its evolution
      {
        path: 'body-chart',
        title: 'Mapa Corporal del Dolor | Rehab Elite',
        loadComponent: () => import('./body-chart/body-chart-page').then((m) => m.BodyChartPage),
      },
      // MEJ-11: the complementary exams of the patient and their files
      {
        path: 'exams',
        title: 'Exámenes Complementarios | Rehab Elite',
        loadComponent: () => import('./exams/exams-page').then((m) => m.ExamsPage),
      },
      // HU-16: the AI summaries of the sessions of the treatment
      {
        path: 'ai-summaries',
        title: 'Resúmenes IA | Rehab Elite',
        loadComponent: () =>
          import('./ai-summaries/ai-summaries-page').then((m) => m.AiSummariesPage),
      },
      {
        path: 'timeline',
        title: 'Línea de Tiempo | Rehab Elite',
        loadComponent: () => import('./sessions/therapy-timeline').then((m) => m.TherapyTimeline),
      },
      {
        path: 'sessions',
        title: 'Sesiones del Tratamiento | Rehab Elite',
        loadComponent: () =>
          import('./sessions/therapy-session-list').then((m) => m.TherapySessionList),
      },
      {
        path: 'sessions/new',
        title: 'Registrar Sesión | Rehab Elite',
        loadComponent: () =>
          import('./sessions/therapy-session-form').then((m) => m.TherapySessionForm),
      },
      {
        path: 'sessions/:sessionId/edit',
        title: 'Corregir Sesión | Rehab Elite',
        loadComponent: () =>
          import('./sessions/therapy-session-form').then((m) => m.TherapySessionForm),
      },
    ],
  },
  // MEJ-07: the own appointments of the day and the week; since MEJ-10 with "Mi horario" as a tab
  {
    path: 'agenda',
    title: 'Mi Agenda | Rehab Elite',
    data: layout('board'),
    loadComponent: () => import('./agenda/my-agenda').then((m) => m.MyAgenda),
  },
  // MEJ-12: the occupancy calendar of the equipment; the reservations are made from "Mi agenda"
  {
    path: 'equipment',
    title: 'Equipos | Rehab Elite',
    data: layout('board'),
    loadComponent: () =>
      import('../../shared/equipment/equipment-occupancy-page').then(
        (m) => m.EquipmentOccupancyPage,
      ),
  },
  // MEJ-10: the former menu entries open their new place
  // MEJ-20: "Mis datos", the own personal data, from the user menu
  {
    path: 'my-data',
    title: 'Mis datos | Rehab Elite',
    data: layout('form'),
    loadComponent: () =>
      import('../../shared/people/my-personal-data-page').then((m) => m.MyPersonalDataPage),
  },
  { path: 'schedule', redirectTo: 'agenda' },
  { path: 'clinical-records', redirectTo: 'patients' },
  { path: 'timeline', redirectTo: 'patients' },
];
