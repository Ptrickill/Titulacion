import { DatePipe } from '@angular/common';
import { Component, inject, signal } from '@angular/core';
import { MatButtonModule } from '@angular/material/button';
import { MAT_DIALOG_DATA, MatDialog, MatDialogModule } from '@angular/material/dialog';
import { MatProgressBarModule } from '@angular/material/progress-bar';
import { Observable } from 'rxjs';
import { problemDetailMessage } from '../../../core/http/problem-detail';
import { PainZone, zoneLabelWithView } from '../../../shared/body-chart/body-zones';
import { StatusBadge } from '../../../shared/ui/status-badge';
import {
  COMPARISON_LABELS,
  hasSoap,
  interventionText,
  measurementText,
  PROGRESS_STATUS_LABELS,
  SESSION_STATUS_LABELS,
  TOLERANCE_LABELS,
} from './session-labels';
import { SoapDetails, TherapySessionApi, TherapySessionVersion } from './therapy-session-api';

export interface SessionVersionsDialogData {
  sessionId: number;
  sequenceNumber: number;
}

/**
 * "Ver versiones" (HU-10): every version of a session kept by Hibernate Envers, most recent first, with who made each
 * one and when. Any physiotherapist can open it; the server audits the read.
 */
@Component({
  selector: 'app-session-versions-dialog',
  imports: [DatePipe, MatDialogModule, MatButtonModule, MatProgressBarModule, StatusBadge],
  templateUrl: './session-versions-dialog.html',
  styleUrl: './session-versions-dialog.scss',
})
export class SessionVersionsDialog {
  protected readonly data = inject<SessionVersionsDialogData>(MAT_DIALOG_DATA);
  protected readonly statusLabels = SESSION_STATUS_LABELS;
  protected readonly progressLabels = PROGRESS_STATUS_LABELS;
  protected readonly typeLabels: Record<TherapySessionVersion['type'], string> = {
    CREATE: 'Registro',
    UPDATE: 'Corrección',
    DELETE: 'Eliminación',
  };

  protected readonly versions = signal<TherapySessionVersion[] | null>(null);
  protected readonly errorMessage = signal<string | null>(null);

  /** MEJ-09: the pain map of the version in one line, e.g. "Columna lumbar (espalda): EVA 6". */
  protected painMapText(zones: PainZone[]): string {
    return zones.length === 0
      ? 'Sin dolor'
      : zones.map((zone) => `${zoneLabelWithView(zone.zone)}: EVA ${zone.intensity}`).join('; ');
  }

  /** MEJ-10: the SOAP details of the version that were recorded, as label and text. */
  protected soapLines(soap: SoapDetails | null | undefined): [string, string][] {
    if (!hasSoap(soap)) {
      return [];
    }
    const lines: [string, string][] = [];
    if (soap.comparedToPrevious) {
      lines.push(['Comparado con la anterior', COMPARISON_LABELS[soap.comparedToPrevious]]);
    }
    if (soap.measurements.length > 0) {
      lines.push(['Mediciones', soap.measurements.map(measurementText).join('; ')]);
    }
    if (soap.tolerance) {
      lines.push(['Tolerancia', TOLERANCE_LABELS[soap.tolerance]]);
    }
    if (soap.interventions.length > 0) {
      lines.push(['Intervenciones', soap.interventions.map(interventionText).join('; ')]);
    }
    if (soap.homeExercises.length > 0) {
      lines.push([
        'Ejercicios para casa',
        soap.homeExercises.map((exercise) => `${exercise.label}: ${exercise.dosage}`).join('; '),
      ]);
    }
    return lines;
  }

  constructor() {
    inject(TherapySessionApi)
      .versions(this.data.sessionId)
      .subscribe({
        next: (versions) => this.versions.set(versions),
        error: (error: unknown) =>
          this.errorMessage.set(
            problemDetailMessage(error, 'No se pudieron cargar las versiones. Intente nuevamente.'),
          ),
      });
  }
}

export function openSessionVersionsDialog(
  dialog: MatDialog,
  data: SessionVersionsDialogData,
): Observable<void> {
  return dialog
    .open<SessionVersionsDialog, SessionVersionsDialogData, void>(SessionVersionsDialog, {
      data,
      width: '640px',
      maxWidth: 'calc(100vw - 32px)',
      autoFocus: 'dialog',
    })
    .afterClosed();
}
