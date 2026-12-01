import { DatePipe } from '@angular/common';
import { Component, computed, input, linkedSignal } from '@angular/core';
import { MatSliderModule } from '@angular/material/slider';
import { BodyChart } from '../../shared/body-chart/body-chart';
import { zoneLabelWithView } from '../../shared/body-chart/body-zones';
import { painFill, painInk } from '../../shared/body-chart/pain-scale';
import { PortalPainMap } from './portal-api';

/**
 * "Mapa del dolor" of the patient portal (MEJ-09): the simplified body chart, only with the colour of each painful
 * zone. A slider goes from the initial evaluation to the most recent session that recorded a map; the most recent one
 * is shown first. Read only.
 */
@Component({
  selector: 'app-portal-pain-map-card',
  imports: [DatePipe, MatSliderModule, BodyChart],
  template: `
    <section class="card" aria-labelledby="portal-pain-map-title">
      <h2 class="title" id="portal-pain-map-title">Mapa del dolor</h2>
      <p class="subtitle">
        Así ha cambiado tu dolor por zona. Los colores van del verde (sin dolor) al rojo (dolor intenso).
      </p>
      @if (maps().length > 1) {
        <div class="slider">
          <span class="slider-label" id="portal-pain-map-point">
            {{ current().label }} · {{ current().date | date: 'dd/MM/yyyy' }}
          </span>
          <mat-slider min="0" [max]="maps().length - 1" step="1" showTickMarks>
            <input
              matSliderThumb
              [value]="index()"
              (valueChange)="index.set($event)"
              aria-labelledby="portal-pain-map-point"
              [attr.aria-valuetext]="current().label"
            />
          </mat-slider>
          <span class="ends">
            <span>{{ maps()[0].label }}</span>
            <span>{{ maps()[maps().length - 1].label }}</span>
          </span>
        </div>
      } @else {
        <p class="slider-label">{{ current().label }} · {{ current().date | date: 'dd/MM/yyyy' }}</p>
      }
      <div class="body">
        <app-body-chart class="chart" [zones]="current().zones" [caption]="current().label" />
        <div class="zones">
          @for (zone of current().zones; track zone.zone) {
            <span class="zone-chip">
              <span class="level" [style.background]="fill(zone.intensity)" [style.color]="ink(zone.intensity)">
                {{ zone.intensity }}
              </span>
              {{ label(zone.zone) }}
            </span>
          } @empty {
            <p class="none">Sin zonas con dolor en este registro.</p>
          }
        </div>
      </div>
    </section>
  `,
  styles: `
    @use './portal-card' as portal;

    :host {
      display: block;
    }
    .card {
      @include portal.card;
    }
    .title {
      @include portal.title;
    }
    .subtitle {
      @include portal.subtitle;
    }
    .slider {
      display: flex;
      flex-direction: column;
      max-width: 520px;
      margin-top: 12px;
    }
    .slider mat-slider {
      width: 100%;
    }
    .slider-label {
      margin: 12px 0 0;
      color: var(--re-text);
      font-size: 14px;
      font-weight: 700;
    }
    .slider .slider-label {
      margin: 0;
    }
    .ends {
      display: flex;
      justify-content: space-between;
      color: var(--re-text-muted);
      font-size: 12px;
    }
    .body {
      display: grid;
      grid-template-columns: minmax(0, 420px) minmax(0, 1fr);
      gap: 20px;
      align-items: start;
      margin-top: 12px;
    }
    @media (max-width: 759px) {
      .body {
        grid-template-columns: minmax(0, 1fr);
      }
    }
    .zones {
      display: flex;
      flex-wrap: wrap;
      gap: 8px;
      align-content: flex-start;
    }
    .zone-chip {
      display: inline-flex;
      gap: 6px;
      align-items: center;
      padding: 4px 10px 4px 4px;
      color: var(--re-text);
      background: var(--re-gray-50);
      border: 1px solid var(--re-gray-200);
      border-radius: var(--re-radius-pill);
      font-size: 13px;
    }
    .level {
      display: inline-grid;
      place-items: center;
      min-width: 24px;
      height: 22px;
      border: 1px solid var(--re-gray-300);
      border-radius: var(--re-radius-pill);
      font-size: 12px;
      font-weight: 700;
    }
    .none {
      margin: 0;
      color: var(--re-text-muted);
      font-size: 13px;
    }
  `,
})
export class PortalPainMapCard {
  /** The maps, the initial evaluation first; at least one. */
  readonly maps = input.required<PortalPainMap[]>();

  /** The most recent map until the patient moves the slider. */
  protected readonly index = linkedSignal(() => Math.max(0, this.maps().length - 1));
  protected readonly current = computed(() => this.maps()[Math.min(this.index(), this.maps().length - 1)]);

  protected label(code: string): string {
    return zoneLabelWithView(code);
  }

  protected fill(intensity: number): string {
    return painFill(intensity);
  }

  protected ink(intensity: number): string {
    return painInk(intensity);
  }
}
