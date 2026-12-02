import { DatePipe } from '@angular/common';
import { Component, input } from '@angular/core';
import { MatIconModule } from '@angular/material/icon';
import {
  painScoreTone,
  TREATMENT_STATUS_LABELS,
  TreatmentStatus,
} from '../../../shared/clinical/treatment-labels';
import { StatusBadge } from '../../../shared/ui/status-badge';
import { AssessmentAlerts, AssessmentHeader as Header } from './assessment-api';

/**
 * The fixed header of the assessment (MEJ-08): the patient with its calculated age, the treatment, the current EVA
 * and the alerts: allergies, red flags answered Sí ("Derivación médica sugerida") and contraindications answered Sí.
 * It stays at the top of the page while the tabs scroll.
 */
@Component({
  selector: 'app-assessment-header',
  imports: [DatePipe, MatIconModule, StatusBadge],
  template: `
    <div class="identity">
      <div class="who">
        <h2 class="name">{{ header().firstName }} {{ header().lastName }}</h2>
        <span class="meta">{{ header().age }} años · Cédula {{ header().nationalId }}</span>
      </div>
      <div class="treatment">
        @if (header().diagnosisCode) {
          <span class="diagnosis"
            ><strong>{{ header().diagnosisCode }}</strong> {{ header().diagnosisDescription }}</span
          >
        } @else {
          <span class="diagnosis pending">Diagnóstico por definir</span>
        }
        <span class="meta">
          {{ statusLabel() }} · desde el {{ header().startDate | date: 'dd/MM/yyyy' }}
          @if (header().responsibleName) {
            · {{ header().responsibleName }}
          }
        </span>
      </div>
      @let pain = header().currentPainScore;
      <div class="pain">
        <span class="pain-label">EVA actual</span>
        @if (pain !== null) {
          <app-status-badge
            [label]="pain + '/10'"
            [tone]="painTone(pain)"
            [attr.aria-label]="'EVA actual ' + pain + ' de 10'"
          />
        } @else {
          <app-status-badge label="Por definir" tone="neutral" />
        }
      </div>
    </div>
    @if (hasAlerts()) {
      <ul class="alerts" aria-label="Alertas">
        @if (alerts().medicalReferralSuggested) {
          <li class="alert danger">
            <mat-icon aria-hidden="true">emergency</mat-icon>
            <span
              ><strong>Derivación médica sugerida:</strong>
              @for (flag of alerts().redFlags; track flag.code; let last = $last) {
                {{ flag.label }}{{ last ? '' : ', ' }}
              }
            </span>
          </li>
        }
        @if (alerts().hasAllergies) {
          <li class="alert warning">
            <mat-icon aria-hidden="true">allergy</mat-icon>
            <span
              ><strong>Alergias:</strong> {{ alerts().allergyDetails || 'sí (sin detalle)' }}</span
            >
          </li>
        }
        @for (item of alerts().contraindications; track item.code) {
          <li class="alert danger">
            <mat-icon aria-hidden="true">block</mat-icon>
            <span><strong>Contraindicación:</strong> {{ item.label }}</span>
          </li>
        }
      </ul>
    }
  `,
  styles: `
    :host {
      display: block;
      padding: var(--re-space-3) var(--re-space-4);
      background: var(--re-card);
      border: 1px solid var(--re-gray-200);
      border-radius: var(--re-radius-lg);
      box-shadow: var(--re-shadow-sm);
    }
    .identity {
      display: flex;
      flex-wrap: wrap;
      gap: var(--re-space-2) var(--re-space-6);
      align-items: center;
    }
    .who,
    .treatment {
      display: flex;
      flex-direction: column;
      min-width: 0;
    }
    .treatment {
      flex: 1 1 240px;
    }
    .name {
      margin: 0;
      color: var(--re-text);
      font-size: 17px;
      font-weight: 700;
    }
    .diagnosis {
      color: var(--re-text);
      font-size: 14px;
      overflow-wrap: anywhere;
    }
    .pending {
      color: var(--re-text-muted);
      font-style: italic;
    }
    .meta {
      color: var(--re-text-muted);
      font-size: 12px;
    }
    .pain {
      display: flex;
      gap: var(--re-space-2);
      align-items: center;
    }
    .pain-label {
      color: var(--re-gray-700);
      font-size: 12px;
      font-weight: 600;
    }
    .alerts {
      display: flex;
      flex-wrap: wrap;
      gap: var(--re-space-2);
      margin: var(--re-space-3) 0 0;
      padding: 0;
      list-style: none;
    }
    .alert {
      display: flex;
      gap: var(--re-space-1);
      align-items: center;
      max-width: 100%;
      padding: 4px 10px;
      border: 1px solid;
      border-radius: var(--re-radius-pill);
      font-size: 12px;
      overflow-wrap: anywhere;

      mat-icon {
        flex-shrink: 0;
        width: 16px;
        height: 16px;
        font-size: 16px;
      }
    }
    .danger {
      color: var(--re-danger);
      background: var(--re-danger-bg);
      border-color: var(--re-danger-border);
    }
    .warning {
      color: var(--re-warning);
      background: var(--re-warning-bg);
      border-color: var(--re-warning-border);
    }
  `,
})
export class AssessmentHeader {
  readonly header = input.required<Header>();
  readonly alerts = input.required<AssessmentAlerts>();

  protected readonly painTone = painScoreTone;

  protected statusLabel(): string {
    return TREATMENT_STATUS_LABELS[this.header().status as TreatmentStatus] ?? this.header().status;
  }

  protected hasAlerts(): boolean {
    const alerts = this.alerts();
    return (
      alerts.medicalReferralSuggested ||
      alerts.hasAllergies === true ||
      alerts.contraindications.length > 0
    );
  }
}
