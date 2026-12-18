import { NgTemplateOutlet } from '@angular/common';
import { HttpErrorResponse } from '@angular/common/http';
import { Component, computed, inject, signal } from '@angular/core';
import { rxResource } from '@angular/core/rxjs-interop';
import { MatButtonModule } from '@angular/material/button';
import { MatDialog } from '@angular/material/dialog';
import { MatIconModule } from '@angular/material/icon';
import { MatProgressBarModule } from '@angular/material/progress-bar';
import { MatTabsModule } from '@angular/material/tabs';
import { ActivatedRoute, RouterLink } from '@angular/router';
import { problemDetailMessage } from '../../../core/http/problem-detail';
import {
  AppointmentApi,
  PhysioAgenda,
  PhysioAppointment,
} from '../../../shared/appointments/appointment-api';
import {
  addDays,
  APPOINTMENT_STATUS_LABELS,
  APPOINTMENT_STATUS_TONES,
  APPOINTMENT_TYPE_LABELS,
  dayHeading,
  weekDates,
} from '../../../shared/appointments/appointment-labels';
import { WeekNavigator } from '../../../shared/appointments/week-navigator';
import {
  EquipmentApi,
  EquipmentReservation,
  WeekReservations,
} from '../../../shared/equipment/equipment-api';
import { openConfirmDialog } from '../../../shared/ui/confirm-dialog';
import { EmptyState } from '../../../shared/ui/empty-state';
import { PageHeader } from '../../../shared/ui/page-header';
import { BadgeTone, StatusBadge } from '../../../shared/ui/status-badge';
import { MySchedule } from '../schedule/my-schedule';
import { openReserveEquipmentDialog } from './reserve-equipment-dialog';
import { recordOf, sessionFromAppointment } from './session-link';

interface AgendaDay {
  date: string;
  heading: string;
  appointments: PhysioAppointment[];
}

/**
 * "Mi agenda" (MEJ-07): the appointments of the authenticated physiotherapist, today first and then the week. From
 * its start, a scheduled appointment can be marked "Atendida" or "No asistió". An initial assessment of a patient
 * without a clinical record offers "Crear historial" (D31): the physiotherapist who opens it becomes the responsible
 * of the first treatment (HU-07). A patient with a record opens its record.
 *
 * MEJ-10: "Registrar sesión" opens the session form of the patient's active treatment from the appointment (D61);
 * once registered, "Ver sesión". "Mi horario" is the second tab (`?tab=schedule` opens it).
 *
 * MEJ-12: a scheduled appointment that has not ended offers "Reservar equipo"; each one shows its reservations, the
 * active ones with "Liberar" and those the system released with their reason. The reservations load on their own:
 * if they fail, the agenda still shows.
 */
@Component({
  selector: 'app-my-agenda',
  imports: [
    NgTemplateOutlet,
    MatButtonModule,
    MatIconModule,
    MatProgressBarModule,
    MatTabsModule,
    MySchedule,
    RouterLink,
    EmptyState,
    PageHeader,
    StatusBadge,
    WeekNavigator,
  ],
  templateUrl: './my-agenda.html',
  styleUrl: './my-agenda.scss',
})
export class MyAgenda {
  private readonly api = inject(AppointmentApi);
  protected readonly sessionLink = sessionFromAppointment;
  protected readonly recordOf = recordOf;
  /** MEJ-10: "Mi horario" is the second tab; `?tab=schedule` opens it. */
  protected readonly selectedTab = signal(
    inject(ActivatedRoute).snapshot.queryParamMap.get('tab') === 'schedule' ? 1 : 0,
  );

  /** The Monday shown; null for the current clinic week. */
  protected readonly weekStart = signal<string | null>(null);
  protected readonly agenda = rxResource({
    params: () => this.weekStart(),
    stream: ({ params }) => this.api.own(params),
  });
  private readonly loaded = computed<PhysioAgenda | undefined>(() =>
    this.agenda.hasValue() ? this.agenda.value() : undefined,
  );

  private readonly equipmentApi = inject(EquipmentApi);
  private readonly dialog = inject(MatDialog);
  /** MEJ-12: the equipment reservations of the week, by appointment. */
  protected readonly reservations = rxResource({
    params: () => this.weekStart(),
    stream: ({ params }) => this.equipmentApi.ownWeek(params),
  });
  private readonly reservationsByAppointment = computed(() => {
    const week: WeekReservations | undefined = this.reservations.hasValue()
      ? this.reservations.value()
      : undefined;
    const byAppointment = new Map<number, EquipmentReservation[]>();
    for (const reservation of week?.reservations ?? []) {
      byAppointment.set(reservation.appointmentId, [
        ...(byAppointment.get(reservation.appointmentId) ?? []),
        reservation,
      ]);
    }
    return byAppointment;
  });

  protected readonly notFound = computed(() => {
    const error = this.agenda.error();
    const http = error instanceof HttpErrorResponse ? error : error?.cause;
    return http instanceof HttpErrorResponse && http.status === 404;
  });

  /** Today's appointments, when the week shown is the current one. */
  protected readonly todayAppointments = computed<PhysioAppointment[] | null>(() => {
    const agenda = this.loaded();
    if (!agenda || agenda.today < agenda.weekStart || agenda.today > agenda.weekEnd) {
      return null;
    }
    return agenda.appointments.filter((appointment) => appointment.date === agenda.today);
  });
  protected readonly todayHeading = computed(() => {
    const agenda = this.loaded();
    return agenda ? dayHeading(agenda.today) : '';
  });

  protected readonly days = computed<AgendaDay[]>(() => {
    const agenda = this.loaded();
    if (!agenda) {
      return [];
    }
    return weekDates(agenda.weekStart).map((date) => ({
      date,
      heading: dayHeading(date),
      appointments: agenda.appointments.filter((appointment) => appointment.date === date),
    }));
  });

  protected readonly saving = signal<number | null>(null);
  protected readonly message = signal<string | null>(null);
  protected readonly errorMessage = signal<string | null>(null);

  protected previousWeek(): void {
    const agenda = this.loaded();
    if (agenda) {
      this.weekStart.set(addDays(agenda.weekStart, -7));
    }
  }

  protected nextWeek(): void {
    const agenda = this.loaded();
    if (agenda) {
      this.weekStart.set(addDays(agenda.weekStart, 7));
    }
  }

  protected currentWeek(): void {
    this.weekStart.set(null);
  }

  protected typeLabel(appointment: PhysioAppointment): string {
    return APPOINTMENT_TYPE_LABELS[appointment.type];
  }

  protected statusLabel(appointment: PhysioAppointment): string {
    return APPOINTMENT_STATUS_LABELS[appointment.status];
  }

  protected statusTone(appointment: PhysioAppointment): BadgeTone {
    return APPOINTMENT_STATUS_TONES[appointment.status];
  }

  protected offersNewRecord(appointment: PhysioAppointment): boolean {
    return (
      appointment.type === 'INITIAL_ASSESSMENT' &&
      !appointment.hasClinicalRecord &&
      appointment.status !== 'NO_SHOW'
    );
  }

  /** MEJ-13: an initial assessment of a patient with a record but no open treatment opens a new one. */
  protected offersNewTreatment(appointment: PhysioAppointment): boolean {
    return (
      appointment.type === 'INITIAL_ASSESSMENT' &&
      appointment.hasClinicalRecord &&
      appointment.activeTreatmentId === null &&
      appointment.status !== 'NO_SHOW'
    );
  }

  /** MEJ-12: the reservations of an appointment, the active ones and those the system released. */
  protected reservationsOf(appointment: PhysioAppointment): EquipmentReservation[] {
    return this.reservationsByAppointment().get(appointment.id) ?? [];
  }

  /** MEJ-12: a scheduled appointment that has not ended (the API checks it again). */
  protected offersReservation(appointment: PhysioAppointment): boolean {
    const agenda = this.loaded();
    if (!agenda || appointment.status !== 'SCHEDULED' || appointment.date < agenda.today) {
      return false;
    }
    return appointment.date > agenda.today || appointment.end > currentTime();
  }

  protected reserveEquipment(appointment: PhysioAppointment): void {
    openReserveEquipmentDialog(this.dialog, { appointment }).subscribe((reservation) => {
      if (reservation) {
        this.errorMessage.set(null);
        this.message.set(
          `Se reservó ${reservation.unitName} de ${reservation.start} a ${reservation.end} para la cita de ` +
            `${appointment.patientName}.`,
        );
        this.reservations.reload();
      }
    });
  }

  protected releaseReservation(appointment: PhysioAppointment, reservation: EquipmentReservation): void {
    openConfirmDialog(this.dialog, {
      title: 'Liberar reserva',
      message: `Se liberará ${reservation.unitName} de ${reservation.start} a ${reservation.end} para que otro fisioterapeuta lo use.`,
      confirmLabel: 'Liberar',
      cancelLabel: 'Volver',
    }).subscribe((confirmed) => {
      if (!confirmed) {
        return;
      }
      this.saving.set(appointment.id);
      this.message.set(null);
      this.errorMessage.set(null);
      this.equipmentApi.release(reservation.id).subscribe({
        next: () => {
          this.saving.set(null);
          this.message.set(`Se liberó ${reservation.unitName} de la cita de ${appointment.patientName}.`);
          this.reservations.reload();
        },
        error: (error: unknown) => {
          this.saving.set(null);
          this.errorMessage.set(problemDetailMessage(error, 'No se pudo liberar la reserva.'));
        },
      });
    });
  }

  protected record(appointment: PhysioAppointment, status: 'ATTENDED' | 'NO_SHOW'): void {
    if (this.saving() !== null) {
      return;
    }
    this.saving.set(appointment.id);
    this.message.set(null);
    this.errorMessage.set(null);
    this.api.changeStatus(appointment.id, status).subscribe({
      next: () => {
        this.saving.set(null);
        this.message.set(
          status === 'ATTENDED'
            ? `La cita de ${appointment.patientName} quedó como atendida.`
            : `La cita de ${appointment.patientName} quedó como no asistida.`,
        );
        this.agenda.reload();
      },
      error: (error: unknown) => {
        this.saving.set(null);
        this.errorMessage.set(
          problemDetailMessage(error, 'No se pudo registrar la asistencia. Intente nuevamente.'),
        );
      },
    });
  }
}

/** The local time of the browser as HH:mm, to hide "Reservar equipo" once an appointment of today has ended. */
function currentTime(): string {
  const now = new Date();
  return `${String(now.getHours()).padStart(2, '0')}:${String(now.getMinutes()).padStart(2, '0')}`;
}
