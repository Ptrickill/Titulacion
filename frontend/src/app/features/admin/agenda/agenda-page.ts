import { Component, computed, inject, linkedSignal, signal } from '@angular/core';
import { rxResource } from '@angular/core/rxjs-interop';
import { MatButtonModule } from '@angular/material/button';
import { MatChipsModule } from '@angular/material/chips';
import { MatDialog } from '@angular/material/dialog';
import { MatFormFieldModule } from '@angular/material/form-field';
import { MatIconModule } from '@angular/material/icon';
import { MatMenuModule } from '@angular/material/menu';
import { MatProgressBarModule } from '@angular/material/progress-bar';
import { MatSelectModule } from '@angular/material/select';
import { filter, switchMap } from 'rxjs';
import { problemDetailMessage } from '../../../core/http/problem-detail';
import {
  Agenda,
  AgendaPhysiotherapist,
  Appointment,
  AppointmentApi,
} from '../../../shared/appointments/appointment-api';
import {
  addDays,
  APPOINTMENT_STATUS_LABELS,
  APPOINTMENT_STATUS_TONES,
  APPOINTMENT_TYPE_LABELS,
  CANCELLATION_REASON_LABELS,
  dayHeading,
  shortDayHeading,
  weekDates,
} from '../../../shared/appointments/appointment-labels';
import { WeekNavigator } from '../../../shared/appointments/week-navigator';
import { minutesOf } from '../../../shared/schedules/schedule-rules';
import { openConfirmDialog } from '../../../shared/ui/confirm-dialog';
import { EmptyState } from '../../../shared/ui/empty-state';
import { PageHeader } from '../../../shared/ui/page-header';
import { StatusBadge } from '../../../shared/ui/status-badge';
import { FreePhysiotherapist, openAppointmentDialog } from './appointment-dialog';
import { openBookingWizard } from './booking-wizard-dialog';

/** A free time of a day: one start with the physiotherapists free then. */
export interface FreeTime {
  date: string;
  start: string;
  end: string;
  staffIds: number[];
}

export type AgendaItem =
  | { kind: 'appointment'; start: string; appointment: Appointment }
  | { kind: 'cancelled'; start: string; appointment: Appointment }
  | { kind: 'free'; start: string; free: FreeTime };

export interface AgendaDay {
  date: string;
  heading: string;
  shortHeading: string;
  items: AgendaItem[];
}

/**
 * "Agenda" of the reception (MEJ-07): the week from Monday to Saturday, of every physiotherapist ("Todos") or of
 * one. Each day lists its appointments and its free times in order; a free time opens "Agendar cita" (or, while an
 * appointment is being rescheduled, "Reprogramar cita"). Each scheduled appointment has a menu with "Reprogramar" and
 * "Cancelar cita". On wide screens the days are six columns; under 1024 px they become a list by day.
 *
 * TEC-17: the chip "Canceladas por el sistema" adds the appointments the system cancelled that week, with their
 * reason. One of a deactivated physiotherapist offers "Reagendar": the next free time books a new appointment for the
 * same patient and type (the cancelled one stays cancelled).
 */
@Component({
  selector: 'app-agenda-page',
  imports: [
    MatButtonModule,
    MatChipsModule,
    MatFormFieldModule,
    MatIconModule,
    MatMenuModule,
    MatProgressBarModule,
    MatSelectModule,
    EmptyState,
    PageHeader,
    StatusBadge,
    WeekNavigator,
  ],
  templateUrl: './agenda-page.html',
  styleUrl: './agenda-page.scss',
})
export class AgendaPage {
  private readonly api = inject(AppointmentApi);
  private readonly dialog = inject(MatDialog);

  protected readonly typeLabels = APPOINTMENT_TYPE_LABELS;
  protected readonly statusLabels = APPOINTMENT_STATUS_LABELS;
  protected readonly statusTones = APPOINTMENT_STATUS_TONES;
  protected readonly reasonLabels = CANCELLATION_REASON_LABELS;

  /** The Monday shown; null for the current clinic week. */
  protected readonly weekStart = signal<string | null>(null);
  /** '' for "Todos" (mat-select does not show the text of an option whose value is null). */
  protected readonly staffFilter = signal<number | ''>('');
  /** "Canceladas por el sistema" (TEC-17). */
  protected readonly showSystemCancelled = signal(false);

  protected readonly agenda = rxResource({
    params: () => ({
      week: this.weekStart(),
      staff: this.staffFilter(),
      cancelled: this.showSystemCancelled(),
    }),
    stream: ({ params }) =>
      this.api.agenda(params.week, params.staff === '' ? null : params.staff, params.cancelled),
  });

  private readonly loaded = computed<Agenda | undefined>(() =>
    this.agenda.hasValue() ? this.agenda.value() : undefined,
  );

  /** The options of the selector: the active physiotherapists of the last answer for "Todos". */
  protected readonly physiotherapists = linkedSignal<Agenda | undefined, AgendaPhysiotherapist[]>({
    source: this.loaded,
    computation: (agenda, previous) =>
      agenda && this.staffFilter() === '' ? agenda.physiotherapists : (previous?.value ?? []),
  });

  protected readonly days = computed<AgendaDay[]>(() => {
    const agenda = this.loaded();
    return agenda ? daysOf(agenda) : [];
  });

  /** The appointment being moved: while set, a free time reschedules it. */
  protected readonly rescheduling = signal<Appointment | null>(null);
  /** The appointment cancelled by the system being booked again (TEC-17): while set, a free time books it. */
  protected readonly rebooking = signal<Appointment | null>(null);
  protected readonly message = signal<string | null>(null);
  protected readonly errorMessage = signal<string | null>(null);

  protected readonly showsAll = computed(() => this.staffFilter() === '');

  /**
   * MEJ-13 (D96): nobody to book with. Without any schedule among the active physiotherapists, the general notice;
   * with one physiotherapist chosen that has none, the notice with its name.
   */
  protected readonly scheduleNotice = computed<string | null>(() => {
    const agenda = this.loaded();
    if (!agenda) {
      return null;
    }
    const where = 'La dirección operativa lo registra en Gestión de Personal.';
    if (this.staffFilter() === '') {
      return agenda.physiotherapists.every((physiotherapist) => physiotherapist.slots.length === 0)
        ? `Ningún fisioterapeuta tiene horario cargado. ${where}`
        : null;
    }
    const chosen = agenda.physiotherapists[0];
    return chosen && chosen.slots.length === 0
      ? `${chosen.fullName} no tiene horario cargado. ${where}`
      : null;
  });

  /** MEJ-13 (D94, D95): "Agendar cita" and "Agendar serie", with the active physiotherapists of the agenda. */
  protected openWizard(series: boolean): void {
    const agenda = this.loaded();
    if (!agenda) {
      return;
    }
    openBookingWizard(this.dialog, {
      physiotherapists: this.physiotherapists(),
      series,
      today: agenda.today,
    }).subscribe((result) => {
      if (!result) {
        return;
      }
      this.errorMessage.set(null);
      this.message.set(
        result.date && result.start
          ? `Cita agendada para el ${dayHeading(result.date).toLowerCase()} a las ${result.start}.`
          : result.created === 1
            ? 'Se agendó 1 cita de la serie.'
            : `Se agendaron ${result.created} citas de la serie.`,
      );
      this.agenda.reload();
    });
  }

  protected selectPhysiotherapist(value: number | ''): void {
    this.staffFilter.set(value);
  }

  protected toggleSystemCancelled(selected: boolean): void {
    this.showSystemCancelled.set(selected);
    if (!selected) {
      this.rebooking.set(null);
    }
  }

  /** Only an appointment of a deactivated physiotherapist can be booked again: the others' patient cannot. */
  protected canRebook(appointment: Appointment): boolean {
    return appointment.cancellationReason === 'PHYSIOTHERAPIST_INACTIVE';
  }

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

  protected freeLabel(free: FreeTime): string {
    if (!this.showsAll()) {
      return 'Libre';
    }
    return free.staffIds.length === 1 ? '1 libre' : `${free.staffIds.length} libres`;
  }

  protected freeAriaLabel(free: FreeTime): string {
    const action = this.rescheduling()
      ? 'Mover la cita al'
      : this.rebooking()
        ? 'Reagendar la cita el'
        : 'Agendar el';
    const who =
      free.staffIds.length === 1
        ? this.nameOf(free.staffIds[0])
        : `${free.staffIds.length} fisioterapeutas libres`;
    return `${action} ${dayHeading(free.date).toLowerCase()} a las ${free.start} (${who})`;
  }

  protected openFree(free: FreeTime): void {
    const moving = this.rescheduling();
    const rebook = this.rebooking();
    openAppointmentDialog(this.dialog, {
      date: free.date,
      start: free.start,
      end: free.end,
      physiotherapists: free.staffIds.map((staffId): FreePhysiotherapist => ({
        staffId,
        fullName: this.nameOf(staffId),
      })),
      appointment: moving ?? undefined,
      rebook: rebook ?? undefined,
    }).subscribe((saved) => {
      if (!saved) {
        return;
      }
      this.rescheduling.set(null);
      this.rebooking.set(null);
      this.errorMessage.set(null);
      const what = moving ? 'Cita reprogramada' : rebook ? 'Cita reagendada' : 'Cita agendada';
      // MEJ-12: a new time or physiotherapist may release equipment reservations that no longer fit
      const released = saved.releasedEquipmentReservations ?? 0;
      const equipment =
        released === 0
          ? ''
          : released === 1
            ? ' Se liberó 1 reserva de equipos que ya no coincidía con la cita.'
            : ` Se liberaron ${released} reservas de equipos que ya no coincidían con la cita.`;
      this.message.set(
        `${what} para el ${dayHeading(saved.date).toLowerCase()} a las ${saved.start}.${equipment}`,
      );
      this.agenda.reload();
    });
  }

  protected startRescheduling(appointment: Appointment): void {
    this.message.set(null);
    this.errorMessage.set(null);
    this.rebooking.set(null);
    this.rescheduling.set(appointment);
  }

  protected stopRescheduling(): void {
    this.rescheduling.set(null);
  }

  protected startRebooking(appointment: Appointment): void {
    this.message.set(null);
    this.errorMessage.set(null);
    this.rescheduling.set(null);
    this.rebooking.set(appointment);
  }

  protected stopRebooking(): void {
    this.rebooking.set(null);
  }

  protected cancel(appointment: Appointment): void {
    openConfirmDialog(this.dialog, {
      title: 'Cancelar cita',
      message: `La cita de ${appointment.patientName} del ${dayHeading(appointment.date).toLowerCase()} a las ${appointment.start} quedará cancelada y su espacio, libre.`,
      confirmLabel: 'Cancelar cita',
      cancelLabel: 'Volver',
      tone: 'danger',
      icon: 'event_busy',
    })
      .pipe(
        filter(Boolean),
        switchMap(() => this.api.changeStatus(appointment.id, 'CANCELLED')),
      )
      .subscribe({
        next: () => {
          this.errorMessage.set(null);
          this.message.set(`Se canceló la cita de ${appointment.patientName}.`);
          this.agenda.reload();
        },
        error: (error: unknown) => {
          this.message.set(null);
          this.errorMessage.set(
            problemDetailMessage(error, 'No se pudo cancelar la cita. Intente nuevamente.'),
          );
        },
      });
  }

  private nameOf(staffId: number): string {
    const options = [...this.physiotherapists(), ...(this.loaded()?.physiotherapists ?? [])];
    return options.find((option) => option.staffId === staffId)?.fullName ?? 'Fisioterapeuta';
  }
}

/** Order of the items that start at the same time: appointments, then cancelled by the system, then free times. */
const KIND_ORDER: Record<AgendaItem['kind'], number> = { appointment: 0, cancelled: 1, free: 2 };

/**
 * The six days of the week with their appointments, the ones cancelled by the system (when shown) and the free
 * times, in order of start.
 */
export function daysOf(agenda: Agenda): AgendaDay[] {
  return weekDates(agenda.weekStart).map((date) => {
    const items: AgendaItem[] = agenda.appointments
      .filter((appointment) => appointment.date === date)
      .map((appointment) => ({
        kind: 'appointment' as const,
        start: appointment.start,
        appointment,
      }));
    for (const appointment of agenda.systemCancelled.filter(
      (candidate) => candidate.date === date,
    )) {
      items.push({ kind: 'cancelled', start: appointment.start, appointment });
    }
    const free = new Map<string, FreeTime>();
    for (const slot of agenda.freeSlots.filter((candidate) => candidate.date === date)) {
      const time = free.get(slot.start);
      if (time) {
        time.staffIds.push(slot.staffId);
      } else {
        free.set(slot.start, { date, start: slot.start, end: slot.end, staffIds: [slot.staffId] });
      }
    }
    for (const time of free.values()) {
      items.push({ kind: 'free', start: time.start, free: time });
    }
    items.sort(
      (a, b) => minutesOf(a.start) - minutesOf(b.start) || KIND_ORDER[a.kind] - KIND_ORDER[b.kind],
    );
    return { date, heading: dayHeading(date), shortHeading: shortDayHeading(date), items };
  });
}
