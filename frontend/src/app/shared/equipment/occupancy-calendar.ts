import { Component, computed, inject, input, signal } from '@angular/core';
import { rxResource } from '@angular/core/rxjs-interop';
import { MatButtonModule } from '@angular/material/button';
import { MatButtonToggleModule } from '@angular/material/button-toggle';
import { MatFormFieldModule } from '@angular/material/form-field';
import { MatIconModule } from '@angular/material/icon';
import { MatProgressBarModule } from '@angular/material/progress-bar';
import { MatSelectModule } from '@angular/material/select';
import {
  addDays,
  dayHeading,
  longDate,
  shortDayHeading,
  weekDates,
  weekRangeLabel,
  workDayOf,
} from '../appointments/appointment-labels';
import { EmptyState } from '../ui/empty-state';
import { StatusBadge } from '../ui/status-badge';
import {
  EquipmentApi,
  EquipmentType,
  EquipmentUnitSummary,
  MaintenanceBlock,
  Occupancy,
  OccupancyView,
  OccupiedSlot,
} from './equipment-api';
import { EQUIPMENT_TYPE_LABELS, minutesOf, UNIT_STATUS_TONES } from './equipment-labels';

/** An item of a unit's day: a reservation or a maintenance, positioned on the clinic's hours. */
interface CalendarItem {
  id: string;
  kind: 'reservation' | 'maintenance';
  start: string;
  end: string;
  /** "08:00–08:30 · Juan Pérez" or "13:00–15:00 · Mantenimiento: Calibración". */
  text: string;
  /** Left and width as a percentage of the clinic's hours. */
  left: number;
  width: number;
}

interface UnitRow {
  unit: EquipmentUnitSummary;
  /** Items of each day of the range, in chronological order. */
  days: { date: string; items: CalendarItem[] }[];
}

/**
 * The occupancy calendar of the equipment (MEJ-12): each unit and, for a day or its week (Monday to Saturday), its
 * reservations with the hour and the physiotherapist, and its maintenances. Never the patient. The director, the
 * reception and the physiotherapists share it. On a wide screen, the day is a timeline over the clinic's hours and
 * the week a grid; under 720 px, both are lists per unit.
 */
@Component({
  selector: 'app-occupancy-calendar',
  imports: [
    MatButtonModule,
    MatButtonToggleModule,
    MatFormFieldModule,
    MatIconModule,
    MatProgressBarModule,
    MatSelectModule,
    EmptyState,
    StatusBadge,
  ],
  templateUrl: './occupancy-calendar.html',
  styleUrl: './occupancy-calendar.scss',
})
export class OccupancyCalendar {
  private readonly api = inject(EquipmentApi);

  /** Shown above the calendar: who uses it and that it never shows the patient. */
  readonly note = input<string | null>(null);

  protected readonly view = signal<OccupancyView>('DAY');
  /** The day shown (or a day of the week shown); null for today. */
  protected readonly date = signal<string | null>(null);
  protected readonly typeFilter = signal<EquipmentType | ''>('');
  protected readonly typeLabels = EQUIPMENT_TYPE_LABELS;
  protected readonly statusTones = UNIT_STATUS_TONES;
  /**
   * The narrowest block (in % of the day) that fits its start time; a shorter one is only the color, with its time and
   * physiotherapist in the tooltip and the label for screen readers (a 20-minute reservation would show a cut "0").
   */
  protected readonly minLabelWidth = 6;

  protected readonly occupancy = rxResource({
    params: () => ({ date: this.date(), view: this.view() }),
    stream: ({ params }) => this.api.occupancy(params.date, params.view),
  });
  private readonly loaded = computed<Occupancy | undefined>(() =>
    this.occupancy.hasValue() ? this.occupancy.value() : undefined,
  );

  protected readonly types = computed<EquipmentType[]>(() => {
    const units = this.loaded()?.units ?? [];
    return (Object.keys(EQUIPMENT_TYPE_LABELS) as EquipmentType[]).filter((type) =>
      units.some((unit) => unit.type === type),
    );
  });

  protected readonly rangeLabel = computed(() => {
    const occupancy = this.loaded();
    if (!occupancy) {
      return '';
    }
    return this.view() === 'DAY'
      ? capitalized(longDate(occupancy.from))
      : weekRangeLabel(occupancy.from, occupancy.to);
  });

  protected readonly dates = computed<string[]>(() => {
    const occupancy = this.loaded();
    if (!occupancy) {
      return [];
    }
    return this.view() === 'DAY' ? [occupancy.from] : weekDates(occupancy.from);
  });

  /** The hours of the clinic for the scale of the timeline. */
  protected readonly hours = computed<{ label: string; left: number }[]>(() => {
    const occupancy = this.loaded();
    if (!occupancy) {
      return [];
    }
    const opening = minutesOf(occupancy.openingTime);
    const closing = minutesOf(occupancy.closingTime);
    const marks: { label: string; left: number }[] = [];
    for (let minute = Math.ceil(opening / 60) * 60; minute <= closing; minute += 120) {
      marks.push({
        label: `${String(minute / 60).padStart(2, '0')}:00`,
        left: ((minute - opening) / (closing - opening)) * 100,
      });
    }
    return marks;
  });

  protected readonly rows = computed<UnitRow[]>(() => {
    const occupancy = this.loaded();
    if (!occupancy) {
      return [];
    }
    const filter = this.typeFilter();
    return occupancy.units
      .filter((unit) => !filter || unit.type === filter)
      .map((unit) => ({
        unit,
        days: this.dates().map((date) => ({
          date,
          items: itemsOf(unit.id, date, occupancy),
        })),
      }));
  });

  protected readonly dayHeading = dayHeading;
  protected readonly shortDayHeading = shortDayHeading;

  /** Today stays today in the other view; another day keeps its week, or the Monday of the week shown. */
  protected setView(view: OccupancyView): void {
    const occupancy = this.loaded();
    if (occupancy && this.date() !== null) {
      this.date.set(occupancy.from);
    }
    this.view.set(view);
  }

  protected previous(): void {
    const occupancy = this.loaded();
    if (occupancy) {
      this.date.set(this.view() === 'WEEK' ? addDays(occupancy.from, -7) : clinicDay(occupancy.from, -1));
    }
  }

  protected next(): void {
    const occupancy = this.loaded();
    if (occupancy) {
      this.date.set(this.view() === 'WEEK' ? addDays(occupancy.from, 7) : clinicDay(occupancy.from, 1));
    }
  }

  protected current(): void {
    this.date.set(null);
  }
}

/** The previous or next clinic day: Sunday is skipped. */
function clinicDay(date: string, step: 1 | -1): string {
  let day = addDays(date, step);
  if (workDayOf(day) === null) {
    day = addDays(day, step);
  }
  return day;
}

function capitalized(text: string): string {
  return text.charAt(0).toUpperCase() + text.slice(1);
}

function itemsOf(unitId: number, date: string, occupancy: Occupancy): CalendarItem[] {
  const opening = minutesOf(occupancy.openingTime);
  const span = minutesOf(occupancy.closingTime) - opening;
  const position = (start: string, end: string) => ({
    left: ((minutesOf(start) - opening) / span) * 100,
    width: ((minutesOf(end) - minutesOf(start)) / span) * 100,
  });
  const reservations = occupancy.reservations
    .filter((slot) => slot.unitId === unitId && slot.date === date)
    .map((slot: OccupiedSlot) => ({
      id: `r${slot.id}`,
      kind: 'reservation' as const,
      start: slot.start,
      end: slot.end,
      text: `${slot.start}–${slot.end} · ${slot.physiotherapistName ?? 'Fisioterapeuta'}`,
      ...position(slot.start, slot.end),
    }));
  const blocks = occupancy.blocks
    .filter((block) => block.unitId === unitId && block.date === date && !block.cancelled)
    .map((block: MaintenanceBlock) => ({
      id: `m${block.id}`,
      kind: 'maintenance' as const,
      start: block.start,
      end: block.end,
      text: `${block.start}–${block.end} · Mantenimiento: ${block.reason}`,
      ...position(block.start, block.end),
    }));
  return [...reservations, ...blocks].sort((a, b) => a.start.localeCompare(b.start));
}
