import { Component, computed, inject } from '@angular/core';
import { rxResource } from '@angular/core/rxjs-interop';
import { MatButtonModule } from '@angular/material/button';
import { MatDialog } from '@angular/material/dialog';
import { MatIconModule } from '@angular/material/icon';
import { MatProgressBarModule } from '@angular/material/progress-bar';
import { MatSnackBar } from '@angular/material/snack-bar';
import { Router, RouterLink } from '@angular/router';
import { AuthService } from '../../core/auth/auth-service';
import { Appointment, AppointmentApi } from '../../shared/appointments/appointment-api';
import {
  APPOINTMENT_STATUS_LABELS,
  APPOINTMENT_STATUS_TONES,
  APPOINTMENT_TYPE_LABELS,
  longDate,
} from '../../shared/appointments/appointment-labels';
import { PeopleApi, personLink } from '../../shared/people/people-api';
import { openPersonFormDialog } from '../../shared/people/person-form-dialog';
import { HeroBanner } from '../../shared/ui/hero-banner';
import { StatCard } from '../../shared/ui/stat-card';
import { StatusBadge } from '../../shared/ui/status-badge';

/**
 * "Inicio" of the reception (RHE-61): the appointments of today of every physiotherapist, the indicators of the
 * patients and their portal access, and the shortcuts to its tasks. It reads what the agenda and the patient registry
 * already show, never clinical data; each part loads on its own, so a failure of one never hides the other.
 */
@Component({
  selector: 'app-admin-dashboard',
  imports: [
    RouterLink,
    MatButtonModule,
    MatIconModule,
    MatProgressBarModule,
    HeroBanner,
    StatCard,
    StatusBadge,
  ],
  templateUrl: './admin-dashboard.html',
  styleUrl: '../../shared/ui/home-page.scss',
})
export class AdminDashboard {
  private readonly auth = inject(AuthService);
  private readonly appointmentApi = inject(AppointmentApi);
  private readonly peopleApi = inject(PeopleApi);
  private readonly dialog = inject(MatDialog);
  private readonly snackBar = inject(MatSnackBar);
  private readonly router = inject(Router);

  protected readonly typeLabels = APPOINTMENT_TYPE_LABELS;
  protected readonly statusLabels = APPOINTMENT_STATUS_LABELS;
  protected readonly statusTones = APPOINTMENT_STATUS_TONES;

  protected readonly agenda = rxResource({ stream: () => this.appointmentApi.agenda(null, null) });
  protected readonly stats = rxResource({ stream: () => this.peopleApi.stats() });

  protected readonly greeting = computed(() => {
    const name = this.auth.user()?.fullName.split(' ')[0] ?? '';
    return name ? `Hola, ${name}` : 'Hola';
  });

  protected readonly message = computed(() =>
    this.agenda.hasValue()
      ? `La clínica hoy: ${longDate(this.agenda.value().today)}`
      : 'La clínica hoy',
  );

  /** The appointments of today, in order. On Sunday the agenda already shows the next week, so there are none. */
  protected readonly today = computed<Appointment[]>(() => {
    if (!this.agenda.hasValue()) {
      return [];
    }
    const agenda = this.agenda.value();
    return agenda.appointments
      .filter((appointment) => appointment.date === agenda.today)
      .sort((a, b) => a.start.localeCompare(b.start));
  });

  /** The same form of "Registro de Pacientes"; the new patient's record opens after it. */
  protected registerPatient(): void {
    openPersonFormDialog(this.dialog, { type: 'PATIENT' }).subscribe((result) => {
      if (result?.type === 'PATIENT') {
        this.snackBar.open('Paciente registrado correctamente.', 'Cerrar', { duration: 5000 });
        void this.router.navigate(personLink('PATIENT', result.patient.id));
      }
    });
  }
}
