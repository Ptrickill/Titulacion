import { Component, input } from '@angular/core';
import { StatusBadge } from '../../../shared/ui/status-badge';
import {
  COMPARISON_LABELS,
  COMPARISON_TONES,
  interventionText,
  measurementText,
  TOLERANCE_LABELS,
  TOLERANCE_TONES,
} from './session-labels';
import { SoapDetails } from './therapy-session-api';

/**
 * The SOAP blocks of a session for reading (MEJ-10): S (comparison), O (key measurements), A (tolerance, with the
 * internal note) and P (interventions, home exercises, other activities and the note for the patient). Only the parts
 * that were recorded; the timeline and the versions use it.
 */
@Component({
  selector: 'app-soap-summary',
  imports: [StatusBadge],
  template: `
    <dl class="soap">
      <div>
        <dt><span class="letter" aria-hidden="true">S</span> Subjetivo</dt>
        <dd>
          EVA {{ painScore() }}/10
          @if (soap().comparedToPrevious; as comparison) {
            <app-status-badge
              [label]="comparisonLabels[comparison] + ' que la sesión anterior'"
              [tone]="comparisonTones[comparison]"
            />
          }
        </dd>
      </div>
      @if (soap().measurements.length > 0) {
        <div>
          <dt><span class="letter" aria-hidden="true">O</span> Objetivo</dt>
          <dd>
            <ul>
              @for (measurement of soap().measurements; track $index) {
                <li>{{ measurementText(measurement) }}</li>
              }
            </ul>
          </dd>
        </div>
      }
      <div>
        <dt><span class="letter" aria-hidden="true">A</span> Análisis</dt>
        <dd>
          @if (soap().tolerance; as tolerance) {
            <app-status-badge
              [label]="'Tolerancia ' + toleranceLabels[tolerance].toLowerCase()"
              [tone]="toleranceTones[tolerance]"
            />
          }
          @if (observations()) {
            <span class="internal">“{{ observations() }}” (interno)</span>
          }
        </dd>
      </div>
      <div>
        <dt><span class="letter" aria-hidden="true">P</span> Plan</dt>
        <dd>
          <ul>
            @for (intervention of soap().interventions; track intervention.code) {
              <li>{{ interventionText(intervention) }}</li>
            }
            @for (exercise of soap().homeExercises; track exercise.code) {
              <li>Para casa: {{ exercise.label }}, {{ exercise.dosage }}</li>
            }
            @if (activities()) {
              <li>{{ activities() }}</li>
            }
            @if (instructions()) {
              <li>Indicación: {{ instructions() }}</li>
            }
          </ul>
        </dd>
      </div>
    </dl>
  `,
  styles: `
    .soap {
      display: grid;
      gap: 8px;
      margin: 0;
      font-size: 13px;
    }
    .soap > div {
      display: grid;
      grid-template-columns: 120px minmax(0, 1fr);
      gap: 8px;
    }
    dt {
      display: flex;
      align-items: center;
      gap: 6px;
      color: var(--re-text-muted);
      font-weight: 700;
    }
    dd {
      display: flex;
      flex-wrap: wrap;
      gap: 6px;
      align-items: center;
      margin: 0;
      min-width: 0;
      overflow-wrap: anywhere;
    }
    ul {
      margin: 0;
      padding-left: 18px;
    }
    .letter {
      display: inline-grid;
      place-items: center;
      width: 20px;
      height: 20px;
      border-radius: 50%;
      background: var(--re-teal);
      color: var(--re-navy);
      font-size: 11px;
      font-weight: 800;
    }
    .internal {
      color: var(--re-text-muted);
      font-style: italic;
    }
    @media (max-width: 599.98px) {
      .soap > div {
        grid-template-columns: minmax(0, 1fr);
        gap: 2px;
      }
    }
  `,
})
export class SoapSummary {
  readonly soap = input.required<SoapDetails>();
  readonly painScore = input.required<number>();
  readonly observations = input<string | null>(null);
  readonly activities = input<string | null>(null);
  readonly instructions = input<string | null>(null);

  protected readonly comparisonLabels = COMPARISON_LABELS;
  protected readonly comparisonTones = COMPARISON_TONES;
  protected readonly toleranceLabels = TOLERANCE_LABELS;
  protected readonly toleranceTones = TOLERANCE_TONES;
  protected readonly measurementText = measurementText;
  protected readonly interventionText = interventionText;
}
