import { Component, computed, input } from '@angular/core';
import { MatIconModule } from '@angular/material/icon';
import { SystemFacts } from './ai-summary-api';

/**
 * "Calculado por el sistema" (MEJ-24): what the system knew for sure when an AI summary was generated, apart from the
 * text of the model, so the physiotherapist can check it.
 */
@Component({
  selector: 'app-system-facts-panel',
  imports: [MatIconModule],
  template: `
    <section class="facts" aria-label="Calculado por el sistema">
      <h4>
        <mat-icon aria-hidden="true">calculate</mat-icon>
        Calculado por el sistema
      </h4>
      <dl>
        @for (line of lines(); track line.label) {
          <div [class.alert]="line.alert">
            <dt>{{ line.label }}</dt>
            <dd>{{ line.text }}</dd>
          </div>
        }
      </dl>
    </section>
  `,
  styles: `
    .facts {
      padding: var(--re-space-3);
      border: 1px solid var(--re-gray-200);
      border-radius: var(--re-radius-sm);
    }

    h4 {
      display: flex;
      gap: var(--re-space-1);
      align-items: center;
      margin: 0 0 var(--re-space-2);
      color: var(--re-text);
      font-size: 13px;
      font-weight: 700;

      mat-icon {
        width: 18px;
        height: 18px;
        font-size: 18px;
      }
    }

    dl {
      display: grid;
      grid-template-columns: repeat(auto-fit, minmax(min(100%, 170px), 1fr));
      gap: var(--re-space-2) var(--re-space-3);
      margin: 0;
    }

    dt {
      color: var(--re-text-muted);
      font-size: 12px;
    }

    dd {
      margin: 0;
      color: var(--re-text);
      font-size: 14px;
      font-weight: 600;
      overflow-wrap: anywhere;
    }

    .alert dd {
      color: var(--re-danger);
    }
  `,
})
export class SystemFactsPanel {
  readonly facts = input.required<SystemFacts>();

  protected readonly lines = computed(() => {
    const f = this.facts();
    const absences = [
      f.rescheduledSessions ? counted(f.rescheduledSessions, 'reprogramada') : '',
      f.missedSessions ? counted(f.missedSessions, 'no asistida') : '',
    ].filter(Boolean);
    const attendance =
      f.plannedSessions === null
        ? counted(f.completedSessions, 'realizada')
        : `${f.completedSessions} de ${f.plannedSessions} realizadas`;
    return [
      {
        label: 'EVA inicial y actual',
        text: `${score(f.initialPainScore)} → ${score(f.currentPainScore)}`,
      },
      { label: 'Asistencia', text: [attendance, ...absences].join(' · ') },
      {
        label: 'Objetivos logrados',
        text: f.goalsTotal === 0 ? 'Sin objetivos' : `${f.goalsAchieved} de ${f.goalsTotal}`,
      },
      {
        label: 'Reevaluación',
        text: f.reassessmentDue
          ? `Pendiente: ${counted(f.sessionsSinceAssessment, 'sesión', 'sesiones')} desde la última (cada ${f.reassessmentEvery})`
          : 'Sin reevaluación pendiente',
      },
      {
        label: 'Alertas',
        text: f.alerts.length ? f.alerts.join('; ') : 'Sin alertas registradas',
        alert: f.alerts.length > 0,
      },
    ];
  });
}

function counted(count: number, one: string, many = `${one}s`): string {
  return `${count} ${count === 1 ? one : many}`;
}

function score(value: number | null): string {
  return value === null ? 'Sin dato' : `${value}/10`;
}
