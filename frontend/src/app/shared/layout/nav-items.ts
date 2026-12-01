import { Role } from '../../core/auth/role';
import { BadgeTone } from '../ui/status-badge';

export interface NavItem {
  label: string;
  icon: string;
  route: string;
  /** Exact match for the role home ("Inicio"), prefix match for the rest. */
  exact?: boolean;
}

/** Sidebar menu per role, as defined in the prototype (docs/prototype). */
export const NAV_ITEMS: Record<Role, readonly NavItem[]> = {
  // MEJ-10: the day, the agenda (with the own schedule as a tab) and the patients, whose record has every part of a
  // treatment. "Equipos" arrives with MEJ-12 and "Asistente Clínico IA" with HU-16: no entry opens an empty page.
  PHYSIOTHERAPIST: [
    { label: 'Inicio', icon: 'home', route: '/physio', exact: true },
    { label: 'Mi Agenda', icon: 'event_note', route: '/physio/agenda' },
    { label: 'Mis Pacientes', icon: 'group', route: '/physio/patients' },
  ],
  ADMINISTRATOR: [
    { label: 'Inicio', icon: 'home', route: '/admin', exact: true },
    // MEJ-05: the reception registers the patients and their portal access; the staff is the director's
    { label: 'Registro de Pacientes', icon: 'group', route: '/admin/patients' },
    // MEJ-07: the weekly agenda of appointments
    { label: 'Agenda', icon: 'calendar_month', route: '/admin/agenda' },
    // No "Reportes Consolidados" (prototype 12): the reports carry clinical data (HU-06, HU-14)
    { label: 'Auditoría', icon: 'policy', route: '/admin/audit' },
  ],
  OPERATIONS_DIRECTOR: [
    { label: 'Reportes Consolidados', icon: 'bar_chart', route: '/director/reports' },
    // MEJ-05: the staff and its accounts (physiotherapists, reception and operations direction)
    { label: 'Gestión de Personal', icon: 'badge', route: '/director/staff' },
    // MEJ-04: weekly schedules board and reassignment of treatments by availability
    { label: 'Horarios y asignaciones', icon: 'event_available', route: '/director/schedules' },
    // MEJ-06: erasure requests of the data subjects (LOPDP)
    {
      label: 'Eliminación de datos',
      icon: 'person_remove',
      route: '/director/data-requests',
    },
    { label: 'Auditoría', icon: 'policy', route: '/director/audit' },
  ],
  PATIENT: [{ label: 'Mi Tratamiento', icon: 'home', route: '/patient', exact: true }],
};

/** Subtitle under the logo in the sidebar. */
export const PANEL_LABELS: Record<Role, string> = {
  PHYSIOTHERAPIST: 'Panel de especialistas',
  ADMINISTRATOR: 'Recepción',
  OPERATIONS_DIRECTOR: 'Dirección operativa',
  PATIENT: 'Portal del paciente',
};

/** Color of the role badge and avatar in the header. */
export const ROLE_TONES: Record<Role, BadgeTone> = {
  PHYSIOTHERAPIST: 'teal',
  ADMINISTRATOR: 'purple',
  OPERATIONS_DIRECTOR: 'info',
  PATIENT: 'success',
};
