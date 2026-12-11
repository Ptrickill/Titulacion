import { Routes } from '@angular/router';
import { layout } from '../../shared/layout/page-layout';

export const PATIENT_ROUTES: Routes = [
  {
    path: '',
    title: 'Mi Tratamiento | Rehab Elite',
    data: layout('board'),
    loadComponent: () => import('./patient-dashboard').then((m) => m.PatientDashboard),
  },
];
