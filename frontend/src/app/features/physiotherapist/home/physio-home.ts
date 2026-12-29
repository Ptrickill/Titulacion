import { Component, computed, inject } from '@angular/core';
import { rxResource } from '@angular/core/rxjs-interop';
import { MatButtonModule } from '@angular/material/button';
import { MatIconModule } from '@angular/material/icon';
import { MatProgressBarModule } from '@angular/material/progress-bar';
import { RouterLink } from '@angular/router';
import { AuthService } from '../../../core/auth/auth-service';
import { AppointmentApi, PhysioAppointment } from '../../../shared/appointments/appointment-api';
import {
  APPOINTMENT_STATUS_LABELS,
  APPOINTMENT_STATUS_TONES,
  APPOINTMENT_TYPE_LABELS,
  longDate,
} from '../../../shared/appointments/appointment-labels';
import { HeroBanner } from '../../../shared/ui/hero-banner';
import { StatusBadge } from '../../../shared/ui/status-badge';
import { recordOf, sessionFromAppointment } from '../agenda/session-link';
import { PhysioHomeApi } from './physio-home-api';

/**
 * "Inicio" of the physiotherapist (MEJ-10): the day at a glance. The appointments of today from "Mi agenda", with
 * "Registrar sesión" when the patient has an active treatment; the reassessments due and the patients with red flags
 * among the own active treatments (GET /api/physio/home, audited); and the quick links. Each part loads on its own, so
 * a failure of one never hides the others.
 */
@Component({
  selector: 'app-physio-home',
  imports: [RouterLink, MatButtonModule, MatIconModule, MatProgressBarModule, HeroBanner, StatusBadge],
  templateUrl: './physio-home.html',
  styleUrl: '../../../shared/ui/home-page.scss',
})
export class PhysioHome {
  private readonly auth = inject(AuthService);
  private readonly appointmentApi = inject(AppointmentApi);
  private readonly homeApi = inject(PhysioHomeApi);

  protected readonly typeLabels = APPOINTMENT_TYPE_LABELS;
  protected readonly statusLabels = APPOINTMENT_STATUS_LABELS;
  protected readonly statusTones = APPOINTMENT_STATUS_TONES;
  protected readonly sessionLink = sessionFromAppointment;
  protected readonly recordOf = recordOf;

  protected readonly agenda = rxResource({ stream: () => this.appointmentApi.own(null) });
  protected readonly home = rxResource({ stream: () => this.homeApi.home() });

  protected readonly greeting = computed(() => {
    const name = this.auth.user()?.fullName.split(' ')[0] ?? '';
    return name ? `Hola, ${name}` : 'Hola';
  });

  protected readonly todayLabel = computed(() =>
    this.agenda.hasValue() ? longDate(this.agenda.value().today) : '',
  );

  /** The appointments of today, in order. */
  protected readonly today = computed<PhysioAppointment[]>(() => {
    if (!this.agenda.hasValue()) {
      return [];
    }
    const agenda = this.agenda.value();
    return agenda.appointments
      .filter((appointment) => appointment.date === agenda.today)
      .sort((a, b) => a.start.localeCompare(b.start));
  });

  protected treatmentLink(patientId: number, treatmentId: number, tab: string): (string | number)[] {
    return ['/physio/patients', patientId, 'treatments', treatmentId, tab];
  }
}
