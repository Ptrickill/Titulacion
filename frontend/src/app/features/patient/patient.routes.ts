import { Routes } from '@angular/router';
import { layout } from '../../shared/layout/page-layout';

export const PATIENT_ROUTES: Routes = [
  {
    path: '',
    title: 'Mi Tratamiento | Rehab Elite',
    data: layout('board'),
    loadComponent: () => import('./patient-dashboard').then((m) => m.PatientDashboard),
  },
  // MEJ-20: "Mis datos", the own personal data, from the user menu
  {
    path: 'my-data',
    title: 'Mis datos | Rehab Elite',
    data: layout('form'),
    loadComponent: () =>
      import('../../shared/people/my-personal-data-page').then((m) => m.MyPersonalDataPage),
  },
];
