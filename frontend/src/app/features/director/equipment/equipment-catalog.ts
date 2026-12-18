import { Component, computed, inject, signal } from '@angular/core';
import { rxResource } from '@angular/core/rxjs-interop';
import { MatButtonModule } from '@angular/material/button';
import { MatDialog } from '@angular/material/dialog';
import { MatIconModule } from '@angular/material/icon';
import { MatMenuModule } from '@angular/material/menu';
import { MatProgressBarModule } from '@angular/material/progress-bar';
import { filter, switchMap } from 'rxjs';
import { problemDetailMessage } from '../../../core/http/problem-detail';
import { longDate } from '../../../shared/appointments/appointment-labels';
import {
  EquipmentApi,
  EquipmentUnit,
  EquipmentUnitStatus,
  MaintenanceBlock,
} from '../../../shared/equipment/equipment-api';
import {
  affectedReservations,
  reservationCount,
  UNIT_STATUS_LABELS,
  UNIT_STATUS_TONES,
  UNIT_STATUSES,
} from '../../../shared/equipment/equipment-labels';
import { openConfirmDialog } from '../../../shared/ui/confirm-dialog';
import { EmptyState } from '../../../shared/ui/empty-state';
import { StatusBadge } from '../../../shared/ui/status-badge';
import { openMaintenanceDialog } from './maintenance-dialog';
import { openUnitDialog } from './unit-dialog';

/**
 * "Catálogo" of the director's "Equipos" (MEJ-12): each unit with its type, status, reservations that have not ended
 * and planned maintenances. Taking a unit out of use, or planning a maintenance over reservations, asks before
 * releasing them; the physiotherapists then see the reason in "Mi agenda".
 */
@Component({
  selector: 'app-equipment-catalog',
  imports: [MatButtonModule, MatIconModule, MatMenuModule, MatProgressBarModule, EmptyState, StatusBadge],
  templateUrl: './equipment-catalog.html',
  styleUrl: './equipment-catalog.scss',
})
export class EquipmentCatalog {
  private readonly api = inject(EquipmentApi);
  private readonly dialog = inject(MatDialog);

  protected readonly units = rxResource({ stream: () => this.api.units() });
  protected readonly list = computed<EquipmentUnit[]>(() =>
    this.units.hasValue() ? this.units.value() : [],
  );
  protected readonly statuses = UNIT_STATUSES;
  protected readonly statusLabels = UNIT_STATUS_LABELS;
  protected readonly statusTones = UNIT_STATUS_TONES;
  protected readonly reservationCount = reservationCount;
  protected readonly longDate = longDate;

  protected readonly busy = signal(false);
  protected readonly message = signal<string | null>(null);
  protected readonly errorMessage = signal<string | null>(null);

  protected register(): void {
    openUnitDialog(this.dialog).subscribe((unit) => {
      if (unit) {
        this.done(`Se registró ${unit.name} (${unit.code}).`);
      }
    });
  }

  protected edit(unit: EquipmentUnit): void {
    openUnitDialog(this.dialog, { unit }).subscribe((saved) => {
      if (saved) {
        this.done(`Se guardó ${saved.name} (${saved.code}).`);
      }
    });
  }

  protected planMaintenance(unit: EquipmentUnit): void {
    openMaintenanceDialog(this.dialog, { unit }).subscribe((change) => {
      if (change) {
        this.done(
          `Se programó el mantenimiento de ${unit.name}${released(change.releasedReservations)}.`,
        );
      }
    });
  }

  /** A unit with reservations that have not ended asks before releasing them (the API answers 422 with the count). */
  protected changeStatus(unit: EquipmentUnit, status: EquipmentUnitStatus): void {
    if (this.busy()) {
      return;
    }
    this.start();
    this.api.changeStatus(unit.id, status).subscribe({
      next: (change) => this.done(statusMessage(unit, status, change.releasedReservations)),
      error: (error: unknown) => {
        const count = affectedReservations(error);
        if (count === null) {
          this.fail(error, 'No se pudo cambiar el estado del equipo.');
          return;
        }
        this.busy.set(false);
        openConfirmDialog(this.dialog, {
          title: 'Liberar reservas',
          message:
            `${unit.name} tiene ${reservationCount(count)} que aún no ${count === 1 ? 'termina' : 'terminan'}. ` +
            `Si lo deja "${UNIT_STATUS_LABELS[status].toLowerCase()}", ` +
            `${count === 1 ? 'se liberará' : 'se liberarán'} y cada fisioterapeuta verá el motivo ` +
            '"Equipo fuera de uso".',
          confirmLabel: `Liberar ${reservationCount(count)}`,
          tone: 'danger',
        })
          .pipe(
            filter(Boolean),
            switchMap(() => {
              this.start();
              return this.api.changeStatus(unit.id, status, true);
            }),
          )
          .subscribe({
            next: (change) => this.done(statusMessage(unit, status, change.releasedReservations)),
            error: (retry: unknown) => this.fail(retry, 'No se pudo cambiar el estado del equipo.'),
          });
      },
    });
  }

  protected cancelMaintenance(unit: EquipmentUnit, block: MaintenanceBlock): void {
    openConfirmDialog(this.dialog, {
      title: 'Cancelar mantenimiento',
      message:
        `Se cancelará el mantenimiento de ${unit.name} del ${longDate(block.date)}, de ${block.start} a ` +
        `${block.end}. Las reservas que ya se liberaron no vuelven.`,
      confirmLabel: 'Cancelar mantenimiento',
      cancelLabel: 'Volver',
    })
      .pipe(
        filter(Boolean),
        switchMap(() => {
          this.start();
          return this.api.cancelMaintenance(block.id);
        }),
      )
      .subscribe({
        next: () => this.done(`Se canceló el mantenimiento de ${unit.name}.`),
        error: (error: unknown) => this.fail(error, 'No se pudo cancelar el mantenimiento.'),
      });
  }

  private start(): void {
    this.busy.set(true);
    this.message.set(null);
    this.errorMessage.set(null);
  }

  private done(text: string): void {
    this.busy.set(false);
    this.errorMessage.set(null);
    this.message.set(text);
    this.units.reload();
  }

  private fail(error: unknown, fallback: string): void {
    this.busy.set(false);
    this.errorMessage.set(problemDetailMessage(error, fallback));
  }
}

function released(count: number): string {
  if (count === 0) {
    return '';
  }
  return count === 1 ? ' y se liberó 1 reserva' : ` y se liberaron ${count} reservas`;
}

function statusMessage(unit: EquipmentUnit, status: EquipmentUnitStatus, count: number): string {
  return `${unit.name} quedó "${UNIT_STATUS_LABELS[status].toLowerCase()}"${released(count)}.`;
}
