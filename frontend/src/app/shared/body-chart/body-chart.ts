import { booleanAttribute, Component, computed, input, output, signal } from '@angular/core';
import { MatButtonModule } from '@angular/material/button';
import { MatIconModule } from '@angular/material/icon';
import { MatTooltipModule } from '@angular/material/tooltip';
import {
  BODY_ZONE_BY_CODE,
  BODY_ZONES,
  BodyView,
  BodyZoneShape,
  centroidOf,
  svgPoints,
  VIEW_LABELS,
  zoneLabelWithView,
} from './body-zones';
import { PAIN_LEVELS, painFill, painInk } from './pain-scale';

/** A zone painted on the chart: its intensity and, optionally, where it radiates. */
export interface ChartZone {
  zone: string;
  intensity: number;
  radiatesTo?: string | null;
}

/** Where each view is drawn inside the SVG: the front on the left, the back on the right. */
const OFFSET: Record<BodyView, number> = { FRONT: 0, BACK: 220 };
const TOP = 24;

let nextId = 0;

/**
 * The body chart of pain (MEJ-09): our own silhouette, front and back, with every zone of the catalog. A painted zone
 * takes the colour of its EVA (green to red) and shows the number, so the colour is never the only cue; a zone that
 * radiates draws an arrow to the other zone (dashed between the two views). With `interactive`, each zone is a button
 * reachable with the keyboard and named for screen readers ("Rodilla izquierda (frente), EVA 6"). The SVG grows with
 * its container; the zoom buttons enlarge it inside a scrolling box, for a phone.
 */
@Component({
  selector: 'app-body-chart',
  imports: [MatButtonModule, MatIconModule, MatTooltipModule],
  template: `
    <div class="toolbar">
      <span class="caption">{{ caption() }}</span>
      <span class="zoom" role="group" aria-label="Zoom del mapa corporal">
        <button
          mat-icon-button
          type="button"
          (click)="zoomBy(-0.5)"
          [disabled]="zoom() <= 1"
          aria-label="Alejar"
          matTooltip="Alejar"
        >
          <mat-icon>zoom_out</mat-icon>
        </button>
        <button
          mat-icon-button
          type="button"
          (click)="zoomBy(0.5)"
          [disabled]="zoom() >= 2.5"
          aria-label="Acercar"
          matTooltip="Acercar"
        >
          <mat-icon>zoom_in</mat-icon>
        </button>
      </span>
    </div>
    <div class="viewport">
      <svg
        class="chart"
        [style.width.%]="zoom() * 100"
        viewBox="0 0 420 496"
        [attr.role]="interactive() ? 'group' : 'img'"
        [attr.aria-label]="ariaLabel()"
      >
        <defs>
          <marker
            [attr.id]="markerId"
            viewBox="0 0 10 10"
            refX="8"
            refY="5"
            markerWidth="7"
            markerHeight="7"
            orient="auto-start-reverse"
          >
            <path d="M0,0 L10,5 L0,10 z" class="arrow-head" />
          </marker>
        </defs>
        @for (view of views; track view) {
          <g [attr.transform]="'translate(' + offset[view] + ',' + top + ')'">
            <text class="view-title" x="100" y="-8" text-anchor="middle">{{ viewLabels[view] }}</text>
            @for (shape of shapesOf(view); track shape.code) {
              <polygon
                class="zone"
                [class.painted]="painted().has(shape.code)"
                [class.selected]="shape.code === selected()"
                [class.target]="targets().has(shape.code)"
                [attr.points]="pointsOf(shape)"
                [style.--zone-fill]="fillOf(shape.code)"
                [attr.data-zone]="shape.code"
                [attr.tabindex]="interactive() ? 0 : null"
                [attr.role]="interactive() ? 'button' : null"
                [attr.aria-pressed]="interactive() ? shape.code === selected() : null"
                [attr.aria-label]="interactive() ? zoneLabel(shape) : null"
                (click)="pick(shape.code)"
                (keydown.enter)="pick(shape.code)"
                (keydown.space)="$event.preventDefault(); pick(shape.code)"
              >
                <title>{{ zoneLabel(shape) }}</title>
              </polygon>
            }
          </g>
        }
        @for (arrow of arrows(); track arrow.key) {
          <line
            class="arrow"
            [class.across]="arrow.across"
            [attr.x1]="arrow.x1"
            [attr.y1]="arrow.y1"
            [attr.x2]="arrow.x2"
            [attr.y2]="arrow.y2"
            [attr.marker-end]="'url(#' + markerId + ')'"
          />
        }
        @for (mark of marks(); track mark.zone) {
          <g class="mark" aria-hidden="true">
            <circle [attr.cx]="mark.x" [attr.cy]="mark.y" r="8" [attr.fill]="mark.fill" />
            <text [attr.x]="mark.x" [attr.y]="mark.y + 3.5" text-anchor="middle" [attr.fill]="mark.ink">
              {{ mark.intensity }}
            </text>
          </g>
        }
      </svg>
    </div>
    @if (legend()) {
      <ol class="legend" aria-label="Escala de color de la EVA, de 0 a 10">
        @for (level of levels; track level) {
          <li [style.background]="fill(level)" [style.color]="ink(level)">{{ level }}</li>
        }
      </ol>
    }
    @if (radiations().length > 0) {
      <ul class="radiations">
        @for (radiation of radiations(); track radiation) {
          <li>{{ radiation }}</li>
        }
      </ul>
    }
    @if (!interactive()) {
      <ul class="re-visually-hidden">
        @for (line of summary(); track line) {
          <li>{{ line }}</li>
        }
      </ul>
    }
  `,
  styles: `
    :host {
      display: block;
      min-width: 0;
    }
    .toolbar {
      display: flex;
      align-items: center;
      justify-content: space-between;
      gap: var(--re-space-2);
    }
    .caption {
      color: var(--re-text-muted);
      font-size: 12px;
    }
    .zoom {
      display: inline-flex;
      flex: none;
    }
    .viewport {
      max-width: 100%;
      overflow: auto;
      border: 1px solid var(--re-gray-200);
      border-radius: var(--re-radius-md);
      background: var(--re-gray-50);
      touch-action: pan-x pan-y pinch-zoom;
    }
    .chart {
      display: block;
      min-width: 100%;
      height: auto;
    }
    .view-title {
      fill: var(--re-gray-600);
      font-size: 13px;
      font-weight: 700;
    }
    .zone {
      fill: var(--re-card);
      stroke: var(--re-gray-400);
      stroke-width: 1;
      stroke-linejoin: round;
      outline: none;
    }
    .zone.painted {
      fill: var(--zone-fill);
      stroke: var(--re-gray-600);
    }
    .zone.target:not(.painted) {
      stroke: var(--re-gray-600);
      stroke-dasharray: 3 2;
    }
    .zone[role='button'] {
      cursor: pointer;
    }
    .zone[role='button']:hover {
      stroke: var(--re-text-teal);
      stroke-width: 1.6;
    }
    .zone[role='button']:focus-visible,
    .zone.selected {
      stroke: var(--re-text-teal);
      stroke-width: 3;
    }
    .arrow {
      stroke: var(--re-navy);
      stroke-width: 1.8;
      pointer-events: none;
    }
    .arrow.across {
      stroke-dasharray: 5 4;
    }
    .arrow-head {
      fill: var(--re-navy);
    }
    .mark {
      pointer-events: none;
    }
    .mark circle {
      stroke: var(--re-navy);
      stroke-width: 0.8;
    }
    .mark text {
      font-size: 10px;
      font-weight: 700;
    }
    .legend {
      display: grid;
      grid-template-columns: repeat(11, minmax(0, 1fr));
      gap: 2px;
      margin: var(--re-space-2) 0 0;
      padding: 0;
      list-style: none;
    }
    .legend li {
      padding: 2px 0;
      border-radius: 4px;
      font-size: 11px;
      font-weight: 700;
      text-align: center;
    }
    .radiations {
      margin: var(--re-space-2) 0 0;
      padding-left: var(--re-space-4);
      color: var(--re-gray-700);
      font-size: 12px;
    }
  `,
})
export class BodyChart {
  /** The painted zones. */
  readonly zones = input<readonly ChartZone[]>([]);
  readonly selected = input<string | null>(null);
  readonly interactive = input(false, { transform: booleanAttribute });
  readonly legend = input(true, { transform: booleanAttribute });
  /** What the chart shows, for the caption and screen readers (e.g. "Sesión 3 · 05/11/2026"). */
  readonly caption = input('Mapa corporal del dolor');
  readonly zoneClick = output<string>();

  protected readonly views: BodyView[] = ['FRONT', 'BACK'];
  protected readonly viewLabels = VIEW_LABELS;
  protected readonly offset = OFFSET;
  protected readonly top = TOP;
  protected readonly levels = PAIN_LEVELS;
  protected readonly markerId = `re-body-arrow-${nextId++}`;
  protected readonly zoom = signal(1);

  private readonly byCode = computed(() => new Map(this.zones().map((zone) => [zone.zone, zone])));
  protected readonly painted = computed(() => new Set(this.zones().map((zone) => zone.zone)));
  protected readonly targets = computed(
    () => new Set(this.zones().flatMap((zone) => (zone.radiatesTo ? [zone.radiatesTo] : []))),
  );

  /** The number of each painted zone, at its centre. */
  protected readonly marks = computed(() =>
    this.zones().flatMap((zone) => {
      const shape = BODY_ZONE_BY_CODE.get(zone.zone);
      if (!shape) {
        return [];
      }
      const [x, y] = this.position(shape);
      return [
        {
          zone: zone.zone,
          x,
          y,
          intensity: zone.intensity,
          fill: painFill(zone.intensity),
          ink: painInk(zone.intensity),
        },
      ];
    }),
  );

  protected readonly arrows = computed(() =>
    this.zones().flatMap((zone) => {
      const from = BODY_ZONE_BY_CODE.get(zone.zone);
      const to = zone.radiatesTo ? BODY_ZONE_BY_CODE.get(zone.radiatesTo) : undefined;
      if (!from || !to) {
        return [];
      }
      const [x1, y1] = this.position(from);
      const [x2, y2] = this.position(to);
      // Stop short of the centre of the target, where its number is
      const length = Math.hypot(x2 - x1, y2 - y1) || 1;
      const shorten = Math.min(10, length / 3);
      return [
        {
          key: `${zone.zone}>${to.code}`,
          across: from.view !== to.view,
          x1,
          y1,
          x2: x2 - ((x2 - x1) / length) * shorten,
          y2: y2 - ((y2 - y1) / length) * shorten,
        },
      ];
    }),
  );

  /** The radiations in words, so the arrows are never the only cue. */
  protected readonly radiations = computed(() =>
    this.zones()
      .filter((zone) => zone.radiatesTo)
      .map(
        (zone) =>
          `${zoneLabelWithView(zone.zone)} irradia a ${zoneLabelWithView(zone.radiatesTo!).toLowerCase()}`,
      ),
  );

  protected readonly summary = computed(() => {
    const zones = this.zones();
    if (zones.length === 0) {
      return ['Sin zonas con dolor.'];
    }
    return zones.map((zone) => `${zoneLabelWithView(zone.zone)}: EVA ${zone.intensity}`);
  });

  protected readonly ariaLabel = computed(() => {
    const count = this.zones().length;
    const zones = count === 0 ? 'sin zonas con dolor' : count === 1 ? '1 zona con dolor' : `${count} zonas con dolor`;
    return `${this.caption()}: ${zones}`;
  });

  protected shapesOf(view: BodyView): readonly BodyZoneShape[] {
    return BODY_ZONES.filter((shape) => shape.view === view);
  }

  protected pointsOf(shape: BodyZoneShape): string {
    return svgPoints(shape);
  }

  protected fillOf(code: string): string | null {
    const zone = this.byCode().get(code);
    return zone ? painFill(zone.intensity) : null;
  }

  protected zoneLabel(shape: BodyZoneShape): string {
    const zone = this.byCode().get(shape.code);
    const name = zoneLabelWithView(shape.code);
    return zone ? `${name}, EVA ${zone.intensity}` : `${name}, sin dolor registrado`;
  }

  protected fill(level: number): string {
    return painFill(level);
  }

  protected ink(level: number): string {
    return painInk(level);
  }

  protected pick(code: string): void {
    if (this.interactive()) {
      this.zoneClick.emit(code);
    }
  }

  protected zoomBy(step: number): void {
    this.zoom.update((zoom) => Math.max(1, Math.min(2.5, zoom + step)));
  }

  /** The centre of a zone in the coordinates of the whole SVG. */
  private position(shape: BodyZoneShape): [number, number] {
    const [x, y] = centroidOf(shape);
    return [x + OFFSET[shape.view], y + TOP];
  }
}
