import { Routes } from '@angular/router';
import { layout } from '../../shared/layout/page-layout';

export const DIRECTOR_ROUTES: Routes = [
  { path: '', pathMatch: 'full', redirectTo: 'reports' },
  // MEJ-20: "Mis datos", the own personal data, from the user menu
  {
    path: 'my-data',
    title: 'Mis datos | Rehab Elite',
    data: layout('form'),
    loadComponent: () =>
      import('../../shared/people/my-personal-data-page').then((m) => m.MyPersonalDataPage),
  },
  {
    path: 'reports',
    title: 'Reportes de Dirección Operativa | Rehab Elite',
    data: layout('data'),
    loadComponent: () => import('./reports/operations-report').then((m) => m.OperationsReport),
  },
  // MEJ-05: "Gestión de Personal", the staff and its accounts, and each member's record (with the schedule)
  {
    path: 'staff',
    title: 'Gestión de Personal | Rehab Elite',
    data: layout('data'),
    loadComponent: () => import('./staff/staff-list').then((m) => m.StaffList),
  },
  {
    path: 'staff/:id',
    title: 'Personal | Rehab Elite',
    data: layout('form'),
    loadComponent: () => import('./staff/staff-detail').then((m) => m.StaffDetail),
  },
  {
    path: 'schedules',
    title: 'Horarios y asignaciones | Rehab Elite',
    data: layout('board'),
    loadComponent: () => import('./schedules/schedules-page').then((m) => m.SchedulesPage),
  },
  // MEJ-12: the catalog, the maintenance, the occupancy and the usage of the equipment
  {
    path: 'equipment',
    title: 'Equipos | Rehab Elite',
    data: layout('board'),
    loadComponent: () => import('./equipment/equipment-page').then((m) => m.EquipmentPage),
  },
  // MEJ-06: the erasure requests of the data subjects, which only the operations director accepts
  {
    path: 'data-requests',
    title: 'Solicitudes de eliminación | Rehab Elite',
    data: layout('data'),
    loadComponent: () => import('./data-requests/erasure-requests').then((m) => m.ErasureRequests),
  },
  {
    path: 'audit',
    title: 'Auditoría | Rehab Elite',
    data: layout('data'),
    loadComponent: () => import('../audit/audit-log-list').then((m) => m.AuditLogList),
  },
];
