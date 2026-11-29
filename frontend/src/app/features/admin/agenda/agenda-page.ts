import { Component, computed, inject, linkedSignal, signal } from '@angular/core';
import { rxResource } from '@angular/core/rxjs-interop';
import { MatButtonModule } from '@angular/material/button';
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

/** A free time of a day: one start with the physiotherapists free then. */
export interface FreeTime {
  date: string;
  start: string;
  end: string;
  staffIds: number[];
}

export type AgendaItem =
  | { kind: 'appointment'; start: string; appointment: Appointment }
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
 */
@Component({
  selector: 'app-agenda-page',
  imports: [
    MatButtonModule,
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

  /** The Monday shown; null for the current clinic week. */
  protected readonly weekStart = signal<string | null>(null);
  /** '' for "Todos" (mat-select does not show the text of an option whose value is null). */
  protected readonly staffFilter = signal<number | ''>('');

  protected readonly agenda = rxResource({
    params: () => ({ week: this.weekStart(), staff: this.staffFilter() }),
    stream: ({ params }) => this.api.agenda(params.week, params.staff === '' ? null : params.staff),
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
  protected readonly message = signal<string | null>(null);
  protected readonly errorMessage = signal<string | null>(null);

  protected readonly showsAll = computed(() => this.staffFilter() === '');

  protected selectPhysiotherapist(value: number | ''): void {
    this.staffFilter.set(value);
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
    const action = this.rescheduling() ? 'Mover la cita al' : 'Agendar el';
    const who =
      free.staffIds.length === 1
        ? this.nameOf(free.staffIds[0])
        : `${free.staffIds.length} fisioterapeutas libres`;
    return `${action} ${dayHeading(free.date).toLowerCase()} a las ${free.start} (${who})`;
  }

  protected openFree(free: FreeTime): void {
    const moving = this.rescheduling();
    openAppointmentDialog(this.dialog, {
      date: free.date,
      start: free.start,
      end: free.end,
      physiotherapists: free.staffIds.map(
        (staffId): FreePhysiotherapist => ({ staffId, fullName: this.nameOf(staffId) }),
      ),
      appointment: moving ?? undefined,
    }).subscribe((saved) => {
      if (!saved) {
        return;
      }
      this.rescheduling.set(null);
      this.errorMessage.set(null);
      this.message.set(
        `${moving ? 'Cita reprogramada' : 'Cita agendada'} para el ${dayHeading(saved.date).toLowerCase()} a las ${saved.start}.`,
      );
      this.agenda.reload();
    });
  }

  protected startRescheduling(appointment: Appointment): void {
    this.message.set(null);
    this.errorMessage.set(null);
    this.rescheduling.set(appointment);
  }

  protected stopRescheduling(): void {
    this.rescheduling.set(null);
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

/** The six days of the week with their appointments and free times, in order of start. */
export function daysOf(agenda: Agenda): AgendaDay[] {
  return weekDates(agenda.weekStart).map((date) => {
    const items: AgendaItem[] = agenda.appointments
      .filter((appointment) => appointment.date === date)
      .map((appointment) => ({ kind: 'appointment' as const, start: appointment.start, appointment }));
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
      (a, b) =>
        minutesOf(a.start) - minutesOf(b.start) ||
        (a.kind === b.kind ? 0 : a.kind === 'appointment' ? -1 : 1),
    );
    return { date, heading: dayHeading(date), shortHeading: shortDayHeading(date), items };
  });
}
