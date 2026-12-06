import { formatNumber } from '@angular/common';
import { Component, computed, DestroyRef, inject, signal } from '@angular/core';
import { rxResource, takeUntilDestroyed } from '@angular/core/rxjs-interop';
import { FormControl, FormGroup, ReactiveFormsModule } from '@angular/forms';
import { MatButtonModule } from '@angular/material/button';
import { MatFormFieldModule } from '@angular/material/form-field';
import { MatIconModule } from '@angular/material/icon';
import { MatInputModule } from '@angular/material/input';
import { MatProgressBarModule } from '@angular/material/progress-bar';
import { APP_LOCALE } from '../../../core/locale';
import { EquipmentApi, Usage, UnitUsage } from '../../../shared/equipment/equipment-api';
import {
  UNIT_STATUS_LABELS,
  UNIT_STATUS_TONES,
} from '../../../shared/equipment/equipment-labels';
import { EmptyState } from '../../../shared/ui/empty-state';
import { StatusBadge } from '../../../shared/ui/status-badge';
import { DATE_RANGE_MESSAGE, dateRangeValidator } from '../../../shared/validation/date-range';

interface UsageRow {
  unit: UnitUsage;
  hours: string;
  percent: string;
  /** The bar, relative to the most used unit. */
  width: number;
}

/**
 * "Uso" of the director's "Equipos" (MEJ-12): for each unit, the hours of its active reservations in attended
 * appointments of the period against the clinic's hours, the most used first. One series of horizontal bars, with
 * the values written beside them and a table for screen readers.
 */
@Component({
  selector: 'app-equipment-usage',
  imports: [
    ReactiveFormsModule,
    MatButtonModule,
    MatFormFieldModule,
    MatIconModule,
    MatInputModule,
    MatProgressBarModule,
    EmptyState,
    StatusBadge,
  ],
  templateUrl: './equipment-usage.html',
  styleUrl: './equipment-usage.scss',
})
export class EquipmentUsage {
  private readonly api = inject(EquipmentApi);
  protected readonly rangeMessage = DATE_RANGE_MESSAGE;
  protected readonly statusTones = UNIT_STATUS_TONES;
  protected readonly statusLabels = UNIT_STATUS_LABELS;

  /** yyyy-MM-dd, '' when empty: without dates, from the first day of the month to today. */
  protected readonly filters = new FormGroup(
    {
      from: new FormControl('', { nonNullable: true }),
      to: new FormControl('', { nonNullable: true }),
    },
    { validators: dateRangeValidator },
  );
  protected readonly invalidRange = signal(false);
  private readonly applied = signal<{ from: string | null; to: string | null }>({
    from: null,
    to: null,
  });

  protected readonly usage = rxResource({
    params: () => this.applied(),
    stream: ({ params }) => this.api.usage(params.from, params.to),
  });
  private readonly loaded = computed<Usage | undefined>(() =>
    this.usage.hasValue() ? this.usage.value() : undefined,
  );

  protected readonly period = computed(() => {
    const usage = this.loaded();
    return usage ? `Del ${dayLabel(usage.from)} al ${dayLabel(usage.to)}` : '';
  });

  protected readonly rows = computed<UsageRow[]>(() => {
    const units = this.loaded()?.units ?? [];
    const max = Math.max(0, ...units.map((unit) => unit.usedMinutes));
    return units.map((unit) => ({
      unit,
      hours: `${formatNumber(unit.usedHours, APP_LOCALE, '1.1-1')} h`,
      percent: `${formatNumber(unit.occupancyPercent, APP_LOCALE, '1.1-1')} %`,
      width: max === 0 ? 0 : (unit.usedMinutes / max) * 100,
    }));
  });

  constructor() {
    this.filters.valueChanges.pipe(takeUntilDestroyed(inject(DestroyRef))).subscribe(() => {
      this.invalidRange.set(this.filters.hasError('range'));
      if (!this.invalidRange()) {
        const { from, to } = this.filters.getRawValue();
        this.applied.set({ from: from || null, to: to || null });
      }
    });
  }

  protected clear(): void {
    this.filters.setValue({ from: '', to: '' });
  }
}

/** "01/12/2026" */
function dayLabel(date: string): string {
  const [year, month, day] = date.split('-');
  return `${day}/${month}/${year}`;
}
