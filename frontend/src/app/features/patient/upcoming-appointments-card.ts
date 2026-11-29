import { Component, inject } from '@angular/core';
import { rxResource } from '@angular/core/rxjs-interop';
import { MatButtonModule } from '@angular/material/button';
import { MatIconModule } from '@angular/material/icon';
import {
  APPOINTMENT_TYPE_LABELS,
  longDate,
} from '../../shared/appointments/appointment-labels';
import { PortalApi } from './portal-api';

/**
 * "Mis próximas citas" of the patient portal (MEJ-07), read only: the scheduled appointments that have not ended,
 * the nearest first, with the day, the hours, the type and the physiotherapist. The reception books, moves and
 * cancels them; the card says so instead of offering an action.
 */
@Component({
  selector: 'app-upcoming-appointments-card',
  imports: [MatButtonModule, MatIconModule],
  template: `
    <section class="card" aria-labelledby="upcoming-title">
      <h2 id="upcoming-title" class="title">Mis próximas citas</h2>
      @if (appointments.error()) {
        <p class="error" role="alert">
          <mat-icon aria-hidden="true">error_outline</mat-icon>
          <span>No se pudieron cargar tus citas.</span>
          <button mat-stroked-button type="button" (click)="appointments.reload()">
            Reintentar
          </button>
        </p>
      } @else if (appointments.hasValue()) {
        @if (appointments.value().length === 0) {
          <p class="empty">No tienes citas agendadas.</p>
        } @else {
          <ul class="list">
            @for (appointment of appointments.value(); track appointment.date + appointment.start) {
              <li class="item">
                <span class="date-tile" aria-hidden="true">
                  <mat-icon>event</mat-icon>
                </span>
                <span class="body">
                  <span class="when">{{ dateLabel(appointment.date) }}</span>
                  <span class="hours">{{ appointment.start }} – {{ appointment.end }}</span>
                  <span class="meta">
                    {{ typeLabels[appointment.type] }}
                    @if (appointment.physiotherapistName) {
                      · {{ appointment.physiotherapistName }}
                    }
                  </span>
                </span>
              </li>
            }
          </ul>
        }
      }
      <p class="note">Para agendar, mover o cancelar una cita, comunícate con la recepción.</p>
    </section>
  `,
  styles: `
    @use './portal-card' as portal;

    .card {
      @include portal.card;
      gap: 12px;
    }

    .title {
      @include portal.title;
    }

    .list {
      display: flex;
      flex-direction: column;
      gap: 8px;
      margin: 0;
      padding: 0;
      list-style: none;
    }

    .item {
      display: flex;
      gap: 12px;
      align-items: flex-start;
      padding: 10px 12px;
      background: var(--re-field);
      border-radius: var(--re-radius-sm);
    }

    .date-tile {
      display: grid;
      flex-shrink: 0;
      place-items: center;
      width: 36px;
      height: 36px;
      color: var(--re-text-teal);
      background: var(--re-teal-50);
      border-radius: var(--re-radius-sm);
    }

    .body {
      display: flex;
      flex-direction: column;
      gap: 2px;
      min-width: 0;
    }

    .when {
      color: var(--re-text);
      font-weight: 700;

      &::first-letter {
        text-transform: uppercase;
      }
    }

    .hours {
      color: var(--re-text);
      font-size: 13px;
    }

    .meta {
      color: var(--re-text-muted);
      font-size: 12px;
      overflow-wrap: anywhere;
    }

    .empty,
    .note {
      margin: 0;
      color: var(--re-text-muted);
      font-size: 13px;
    }

    .error {
      display: flex;
      flex-wrap: wrap;
      gap: 8px;
      align-items: center;
      margin: 0;
      color: var(--re-danger);
      font-size: 13px;
    }
  `,
})
export class UpcomingAppointmentsCard {
  private readonly api = inject(PortalApi);

  protected readonly typeLabels = APPOINTMENT_TYPE_LABELS;
  protected readonly appointments = rxResource({ stream: () => this.api.appointments() });
  protected readonly dateLabel = longDate;
}
