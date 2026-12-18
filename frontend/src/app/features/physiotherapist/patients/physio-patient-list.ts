import { Component } from '@angular/core';
import { MatButtonModule } from '@angular/material/button';
import { MatFormFieldModule } from '@angular/material/form-field';
import { MatIconModule } from '@angular/material/icon';
import { MatInputModule } from '@angular/material/input';
import { MatButtonToggleModule } from '@angular/material/button-toggle';
import { MatMenuModule } from '@angular/material/menu';
import { MatProgressBarModule } from '@angular/material/progress-bar';
import { MatTooltipModule } from '@angular/material/tooltip';
import { RouterLink } from '@angular/router';
import { DataTable, DataTableColumn } from '../../../shared/ui/data-table/data-table';
import { DataTableCell } from '../../../shared/ui/data-table/data-table-cell';
import { EmptyState } from '../../../shared/ui/empty-state';
import { PageHeader } from '../../../shared/ui/page-header';
import { StatusBadge } from '../../../shared/ui/status-badge';
import { formatAge } from '../../../shared/people/patient-age';
import {
  patientInitials,
  SEVERITY_LABELS,
  SEVERITY_TONES,
  TREATMENT_STATUS_LABELS,
  TREATMENT_STATUS_TONES,
} from '../clinical-records/clinical-labels';
import { NO_DIAGNOSIS_LABEL } from '../../../shared/clinical/treatment-labels';
import { PhysioPatient } from '../clinical-records/clinical-record-api';
import { PhysioPatientSearch } from './physio-patient-search';

const PAGE_SIZE = 10;

/**
 * "Mis Pacientes" of the physiotherapist (HU-07, prototype 03; named so since MEJ-10): patients with the summary of
 * their current treatment, searched by name or national ID and paginated in the server. The name opens the patient
 * record of the current treatment (MEJ-10), or the creation of the clinical record.
 *
 * MEJ-13: "Asignados a mí" (the default) lists only the patients whose open treatment the physiotherapist is the
 * responsible of, or who are assigned to it by an initial assessment ("Pendiente de valoración"); "Todos" lists every
 * patient, as HU-07.
 *
 * The actions of a row do not fit next to the other columns, so they live in a menu (SCRUM-51): patients without a
 * clinical record offer "Crear historial"; records without an open treatment offer "Nuevo tratamiento"; every
 * patient with a treatment links to its plan and to its timeline (HU-11). The name of the patient is the one-click
 * way to the main action: the record, or its creation.
 */
@Component({
  selector: 'app-physio-patient-list',
  imports: [
    RouterLink,
    MatButtonModule,
    MatFormFieldModule,
    MatIconModule,
    MatInputModule,
    MatButtonToggleModule,
    MatMenuModule,
    MatProgressBarModule,
    MatTooltipModule,
    PageHeader,
    DataTable,
    DataTableCell,
    EmptyState,
    StatusBadge,
  ],
  templateUrl: './physio-patient-list.html',
  styleUrl: './physio-patient-list.scss',
})
export class PhysioPatientList {
  /** MEJ-13 (D92): "Asignados a mí" by default. */
  protected readonly patients = new PhysioPatientSearch(PAGE_SIZE, true);
  protected readonly noDiagnosis = NO_DIAGNOSIS_LABEL;

  protected readonly pageSize = PAGE_SIZE;
  protected readonly formatAge = formatAge;
  protected readonly initials = patientInitials;
  protected readonly severityLabels = SEVERITY_LABELS;
  protected readonly severityTones = SEVERITY_TONES;
  protected readonly statusLabels = TREATMENT_STATUS_LABELS;
  protected readonly statusTones = TREATMENT_STATUS_TONES;

  /** Every column has its own cell template; the keys only name them. */
  protected readonly columns: DataTableColumn<PhysioPatient>[] = [
    { key: 'lastName', header: 'Paciente' },
    { key: 'currentTreatment', header: 'Diagnóstico principal' },
    { key: 'nationalId', header: 'Sesiones', align: 'center' },
    { key: 'age', header: 'Estado' },
    { key: 'id', header: 'Acciones', align: 'end' },
  ];

  protected fullName(patient: PhysioPatient): string {
    return `${patient.firstName} ${patient.lastName}`;
  }

  /**
   * Main action of the row: the patient record of the current treatment (MEJ-10), the clinical record of a patient
   * without treatments, or its creation when the patient has none.
   */
  protected recordAction(patient: PhysioPatient): string {
    return patient.clinicalRecordId === null ? 'Crear historial' : 'Abrir expediente';
  }

  protected recordLink(patient: PhysioPatient): (string | number)[] {
    if (patient.currentTreatment) {
      return ['/physio/patients', patient.id, 'treatments', patient.currentTreatment.id, 'summary'];
    }
    const record = ['/physio/patients', patient.id, 'clinical-record'];
    return patient.clinicalRecordId === null ? [...record, 'new'] : record;
  }
}
