import { Component, computed, input, output } from '@angular/core';
import { MatButtonModule } from '@angular/material/button';
import { MatIconModule } from '@angular/material/icon';
import { addDays, weekRangeLabel } from './appointment-labels';

/**
 * The week of an agenda (MEJ-07): "30/11 – 05/12/2026" with the previous week, the current one and the next one.
 * The reception's agenda and "Mi agenda" share it.
 */
@Component({
  selector: 'app-week-navigator',
  imports: [MatButtonModule, MatIconModule],
  host: { class: 'week-navigator', role: 'group', 'aria-label': 'Semana' },
  template: `
    <button
      mat-icon-button
      type="button"
      aria-label="Semana anterior"
      [disabled]="disabled()"
      (click)="previous.emit()"
    >
      <mat-icon>chevron_left</mat-icon>
    </button>
    <span class="range" aria-live="polite">
      <span class="caption">Semana</span>
      {{ label() }}
    </span>
    <button
      mat-icon-button
      type="button"
      aria-label="Semana siguiente"
      [disabled]="disabled()"
      (click)="next.emit()"
    >
      <mat-icon>chevron_right</mat-icon>
    </button>
    <button
      mat-stroked-button
      type="button"
      class="current"
      [disabled]="disabled() || isCurrent()"
      (click)="current.emit()"
    >
      Esta semana
    </button>
  `,
  styles: `
    :host {
      display: inline-flex;
      flex-wrap: wrap;
      gap: 4px 8px;
      align-items: center;
    }

    .range {
      display: inline-flex;
      flex-direction: column;
      min-width: 140px;
      color: var(--re-text);
      font-size: 15px;
      font-weight: 700;
      text-align: center;
    }

    .caption {
      color: var(--re-text-muted);
      font-size: 11px;
      font-weight: 600;
      text-transform: uppercase;
      letter-spacing: 0.04em;
    }
  `,
})
export class WeekNavigator {
  /** Monday, yyyy-MM-dd. */
  readonly weekStart = input.required<string>();
  /** Saturday, yyyy-MM-dd. */
  readonly weekEnd = input.required<string>();
  /** Today in Quito, yyyy-MM-dd: "Esta semana" is disabled while it is shown. */
  readonly today = input.required<string>();
  readonly disabled = input(false);

  readonly previous = output<void>();
  readonly next = output<void>();
  readonly current = output<void>();

  protected readonly label = computed(() => weekRangeLabel(this.weekStart(), this.weekEnd()));
  protected readonly isCurrent = computed(() => {
    const today = this.today();
    // Sunday belongs to the next clinic week
    return today >= addDays(this.weekStart(), -1) && today <= this.weekEnd();
  });
}
