import { DatePipe } from '@angular/common';
import { Component, computed, inject, linkedSignal, signal } from '@angular/core';
import { rxResource } from '@angular/core/rxjs-interop';
import { MatButtonModule } from '@angular/material/button';
import { MatIconModule } from '@angular/material/icon';
import { MatProgressBarModule } from '@angular/material/progress-bar';
import { MatSlideToggleModule } from '@angular/material/slide-toggle';
import { MatSliderModule } from '@angular/material/slider';
import { ActivatedRoute, RouterLink } from '@angular/router';
import { forkJoin } from 'rxjs';
import { BodyChart } from '../../../shared/body-chart/body-chart';
import { PATIENT_RECORD } from '../record/patient-record-context';
import { PainZone, zoneLabelWithView } from '../../../shared/body-chart/body-zones';
import { painFill, painInk } from '../../../shared/body-chart/pain-scale';
import { EmptyState } from '../../../shared/ui/empty-state';
import { PageHeader } from '../../../shared/ui/page-header';
import { ClinicalCatalog, ClinicalCatalogApi } from '../assessment/assessment-api';
import { BodyChartApi, PainMapPoint } from './body-chart-api';
import { PAIN_TYPE_ICONS } from './pain-map-editor';

/** The change of one zone between the initial map and the one compared. */
export interface ZoneChange {
  zone: string;
  initial: number | null;
  current: number | null;
  /** current − initial; null when the zone is only in one of both maps. */
  difference: number | null;
  reading: 'better' | 'worse' | 'same' | 'new' | 'resolved';
}

/** Compares two maps zone by zone, in the order of the first map and then the new zones. */
export function compareMaps(initial: readonly PainZone[], current: readonly PainZone[]): ZoneChange[] {
  const before = new Map(initial.map((zone) => [zone.zone, zone.intensity]));
  const after = new Map(current.map((zone) => [zone.zone, zone.intensity]));
  const codes = [...before.keys(), ...[...after.keys()].filter((code) => !before.has(code))];
  return codes.map((zone) => {
    const was = before.get(zone) ?? null;
    const is = after.get(zone) ?? null;
    if (was === null) {
      return { zone, initial: null, current: is, difference: null, reading: 'new' };
    }
    if (is === null) {
      return { zone, initial: was, current: null, difference: null, reading: 'resolved' };
    }
    const difference = is - was;
    return {
      zone,
      initial: was,
      current: is,
      difference,
      reading: difference < 0 ? 'better' : difference > 0 ? 'worse' : 'same',
    };
  });
}

const READINGS: Record<ZoneChange['reading'], string> = {
  better: 'Mejora',
  worse: 'Empeora',
  same: 'Sin cambio',
  new: 'Zona nueva',
  resolved: 'Sin dolor ahora',
};

/**
 * The body chart of a treatment and its evolution (MEJ-09), at
 * `/physio/patients/:patientId/treatments/:treatmentId/body-chart`: a slider goes through the map of the initial
 * assessment and the one of each session that recorded it, with the details of every zone; "Comparar con la evaluación
 * inicial" shows both side by side and the change of each zone.
 */
@Component({
  selector: 'app-body-chart-page',
  imports: [
    DatePipe,
    RouterLink,
    MatButtonModule,
    MatIconModule,
    MatProgressBarModule,
    MatSlideToggleModule,
    MatSliderModule,
    BodyChart,
    EmptyState,
    PageHeader,
  ],
  template: `
    @if (!inRecord) {
      <app-page-header
        title="Mapa corporal del dolor"
        subtitle="Evolución del dolor por zona: la evaluación inicial y cada sesión que registró su mapa"
        [backLink]="assessmentLink"
      >
        <a actions mat-stroked-button [routerLink]="assessmentLink">
          <mat-icon aria-hidden="true">assignment</mat-icon>
          Valoración
        </a>
        <a actions mat-stroked-button [routerLink]="timelineLink">
          <mat-icon aria-hidden="true">timeline</mat-icon>
          Línea de tiempo
        </a>
      </app-page-header>
    }

    @if (resource.isLoading() && !resource.hasValue()) {
      <mat-progress-bar mode="indeterminate" aria-label="Cargando el mapa del dolor" />
    }

    @if (resource.error() && !resource.isLoading()) {
      <app-empty-state
        icon="cloud_off"
        title="No se pudo cargar el mapa del dolor"
        message="El tratamiento no existe o no se pudo conectar. Intente nuevamente."
      >
        <button mat-stroked-button type="button" (click)="resource.reload()">Reintentar</button>
      </app-empty-state>
    } @else if (resource.hasValue()) {
      @if (wrongPatient()) {
        <app-empty-state
          icon="person_off"
          title="El tratamiento es de otro paciente"
          message="Abra el mapa desde la valoración del paciente."
        >
          <a mat-stroked-button routerLink="/physio/patients">Volver a pacientes</a>
        </app-empty-state>
      } @else if (points().length === 0) {
        <app-empty-state
          icon="accessibility_new"
          title="Aún no hay mapas del dolor"
          message="Regístrelo en la pestaña &quot;Mapa del dolor&quot; de la valoración o al registrar una sesión realizada."
        >
          <a mat-stroked-button [routerLink]="assessmentLink">Abrir la valoración</a>
        </app-empty-state>
      } @else {
        <section class="card controls">
          @if (points().length > 1) {
            <div class="slider">
              <span class="slider-label" id="point-label">
                {{ current().label }} · {{ current().date | date: 'dd/MM/yyyy' }}
              </span>
              <mat-slider min="0" [max]="points().length - 1" step="1" showTickMarks>
                <input
                  matSliderThumb
                  [value]="index()"
                  (valueChange)="index.set($event)"
                  aria-labelledby="point-label"
                  [attr.aria-valuetext]="current().label"
                />
              </mat-slider>
              <span class="ends">
                <span>{{ points()[0].label }}</span>
                <span>{{ points()[points().length - 1].label }}</span>
              </span>
            </div>
            <mat-slide-toggle [checked]="comparing()" (change)="comparing.set($event.checked)">
              Comparar con la evaluación inicial
            </mat-slide-toggle>
          } @else {
            <p class="single">{{ current().label }} · {{ current().date | date: 'dd/MM/yyyy' }}</p>
          }
        </section>

        <div class="charts" [class.two]="comparing()">
          @if (comparing()) {
            <section class="card">
              <h3>{{ points()[0].label }} · {{ points()[0].date | date: 'dd/MM/yyyy' }}</h3>
              <app-body-chart
                [zones]="points()[0].zones"
                [legend]="false"
                [caption]="points()[0].label"
              />
            </section>
          }
          <section class="card">
            <h3>{{ current().label }} · {{ current().date | date: 'dd/MM/yyyy' }}</h3>
            <app-body-chart [zones]="current().zones" [caption]="current().label" />
          </section>
        </div>

        @if (comparing()) {
          <section class="card">
            <h3>Cambio por zona</h3>
            <div class="table-scroll">
              <table class="table">
                <thead>
                  <tr>
                    <th scope="col">Zona</th>
                    <th scope="col">{{ points()[0].label }}</th>
                    <th scope="col">{{ current().label }}</th>
                    <th scope="col">Cambio</th>
                  </tr>
                </thead>
                <tbody>
                  @for (change of changes(); track change.zone) {
                    <tr>
                      <th scope="row">{{ label(change.zone) }}</th>
                      <td>{{ change.initial ?? '—' }}</td>
                      <td>{{ change.current ?? '—' }}</td>
                      <td [class]="'reading ' + change.reading">
                        {{ readings[change.reading] }}
                        @if (change.difference !== null && change.difference !== 0) {
                          ({{ change.difference > 0 ? '+' : '' }}{{ change.difference }})
                        }
                      </td>
                    </tr>
                  } @empty {
                    <tr>
                      <td colspan="4">Sin zonas con dolor en ninguno de los dos mapas.</td>
                    </tr>
                  }
                </tbody>
              </table>
            </div>
          </section>
        } @else {
          <section class="card">
            <h3>Zonas con dolor ({{ current().zones.length }})</h3>
            @if (current().zones.length === 0) {
              <p class="none">Sin dolor registrado en este mapa.</p>
            } @else {
              <div class="table-scroll">
                <table class="table">
                  <thead>
                    <tr>
                      <th scope="col">Zona</th>
                      <th scope="col">EVA</th>
                      <th scope="col">Tipo</th>
                      <th scope="col">Patrón y profundidad</th>
                      <th scope="col">Irradia a</th>
                    </tr>
                  </thead>
                  <tbody>
                    @for (zone of current().zones; track zone.zone) {
                      <tr>
                        <th scope="row">{{ label(zone.zone) }}</th>
                        <td>
                          <span class="level" [style.background]="fill(zone.intensity)" [style.color]="ink(zone.intensity)">
                            {{ zone.intensity }}
                          </span>
                        </td>
                        <td>
                          @for (type of zone.types; track type) {
                            <span class="type">
                              <mat-icon aria-hidden="true">{{ icons[type] }}</mat-icon> {{ typeLabel(type) }}
                            </span>
                          } @empty {
                            —
                          }
                        </td>
                        <td>{{ qualities(zone) }}</td>
                        <td>{{ zone.radiatesTo ? label(zone.radiatesTo) : '—' }}</td>
                      </tr>
                    }
                  </tbody>
                </table>
              </div>
            }
          </section>
        }
      }
    }
  `,
  styles: `
    :host {
      display: flex;
      flex-direction: column;
      gap: var(--re-space-4);
    }
    .card {
      min-width: 0;
      padding: var(--re-space-4);
      background: var(--re-card);
      border: 1px solid var(--re-gray-200);
      border-radius: var(--re-radius-lg);
    }
    .card h3 {
      margin: 0 0 var(--re-space-3);
      color: var(--re-text);
      font-size: 15px;
      font-weight: 700;
    }
    .controls {
      display: flex;
      flex-wrap: wrap;
      gap: var(--re-space-3) var(--re-space-6);
      align-items: center;
    }
    .slider {
      display: flex;
      flex: 1 1 280px;
      flex-direction: column;
      min-width: 0;
    }
    .slider mat-slider {
      width: 100%;
    }
    .slider-label,
    .single {
      margin: 0;
      color: var(--re-text);
      font-size: 14px;
      font-weight: 700;
    }
    .ends {
      display: flex;
      justify-content: space-between;
      color: var(--re-text-muted);
      font-size: 12px;
    }
    .charts {
      display: grid;
      gap: var(--re-space-4);
    }
    .charts.two {
      grid-template-columns: minmax(0, 1fr) minmax(0, 1fr);
    }
    @media (max-width: 899px) {
      .charts.two {
        grid-template-columns: minmax(0, 1fr);
      }
    }
    .charts:not(.two) app-body-chart {
      max-width: 560px;
    }
    .table-scroll {
      max-width: 100%;
      overflow-x: auto;
    }
    .table {
      width: 100%;
      border-collapse: collapse;
      font-size: 13px;
    }
    .table th,
    .table td {
      padding: 6px var(--re-space-2);
      text-align: left;
      vertical-align: top;
      border-bottom: 1px solid var(--re-gray-100);
    }
    .table thead th {
      color: var(--re-gray-600);
      font-size: 12px;
      font-weight: 600;
      white-space: nowrap;
    }
    .table tbody th {
      font-weight: 600;
      min-width: 140px;
    }
    .level {
      display: inline-grid;
      place-items: center;
      min-width: 26px;
      height: 22px;
      border: 1px solid var(--re-gray-300);
      border-radius: var(--re-radius-sm);
      font-weight: 700;
    }
    .type {
      display: inline-flex;
      gap: 2px;
      align-items: center;
      margin-right: var(--re-space-2);
      white-space: nowrap;
    }
    .type mat-icon {
      width: 16px;
      height: 16px;
      font-size: 16px;
    }
    .reading.better,
    .reading.resolved {
      color: var(--re-success);
      font-weight: 600;
    }
    .reading.worse,
    .reading.new {
      color: var(--re-danger);
      font-weight: 600;
    }
    .none {
      margin: 0;
      color: var(--re-text-muted);
      font-size: 13px;
    }
  `,
})
export class BodyChartPage {
  private readonly api = inject(BodyChartApi);
  private readonly catalogApi = inject(ClinicalCatalogApi);
  private readonly route = inject(ActivatedRoute).snapshot;

  protected readonly patientId = Number(this.route.paramMap.get('patientId'));
  protected readonly treatmentId = Number(this.route.paramMap.get('treatmentId'));
  /** MEJ-10: inside a tab of the patient record, the record already shows the patient and the tabs. */
  protected readonly inRecord = inject(PATIENT_RECORD, { optional: true }) !== null;
  protected readonly assessmentLink = `/physio/patients/${this.patientId}/treatments/${this.treatmentId}/assessment`;
  protected readonly timelineLink = `/physio/patients/${this.patientId}/treatments/${this.treatmentId}/timeline`;

  protected readonly resource = rxResource({
    stream: () =>
      forkJoin({ chart: this.api.evolution(this.treatmentId), catalog: this.catalogApi.catalog() }),
  });

  protected readonly points = computed<PainMapPoint[]>(() =>
    this.resource.hasValue() ? this.resource.value().chart.points : [],
  );
  private readonly catalog = computed<ClinicalCatalog | null>(() =>
    this.resource.hasValue() ? this.resource.value().catalog : null,
  );
  protected readonly wrongPatient = computed(
    () => this.resource.hasValue() && this.resource.value().chart.patientId !== this.patientId,
  );

  /** The point shown: the last one (the most recent map) until the user moves the slider. */
  protected readonly index = linkedSignal(() => Math.max(0, this.points().length - 1));
  protected readonly current = computed(() => this.points()[Math.min(this.index(), this.points().length - 1)]);
  protected readonly comparing = signal(false);
  protected readonly changes = computed(() =>
    this.points().length > 0 ? compareMaps(this.points()[0].zones, this.current().zones) : [],
  );

  protected readonly icons = PAIN_TYPE_ICONS;
  protected readonly readings = READINGS;

  protected label(code: string): string {
    return zoneLabelWithView(code);
  }

  protected typeLabel(code: string): string {
    return this.catalog()?.painTypes.find((type) => type.code === code)?.label ?? code;
  }

  protected qualities(zone: PainZone): string {
    const catalog = this.catalog();
    const parts = [
      catalog?.painPatterns.find((option) => option.code === zone.pattern)?.label,
      catalog?.painDepths.find((option) => option.code === zone.depth)?.label,
    ].filter((part): part is string => !!part);
    return parts.length === 0 ? '—' : parts.join(' · ');
  }

  protected fill(intensity: number): string {
    return painFill(intensity);
  }

  protected ink(intensity: number): string {
    return painInk(intensity);
  }
}
