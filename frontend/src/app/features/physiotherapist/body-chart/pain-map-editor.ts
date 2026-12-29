import { Component, computed, input, model, signal } from '@angular/core';
import { MatButtonModule } from '@angular/material/button';
import { MatButtonToggleModule } from '@angular/material/button-toggle';
import { MatChipsModule } from '@angular/material/chips';
import { MatFormFieldModule } from '@angular/material/form-field';
import { MatIconModule } from '@angular/material/icon';
import { MatInputModule } from '@angular/material/input';
import { MatSelectModule } from '@angular/material/select';
import { MatSliderModule } from '@angular/material/slider';
import { BodyChart } from '../../../shared/body-chart/body-chart';
import {
  BODY_ZONE_BY_CODE,
  BODY_ZONES,
  BodyZoneShape,
  normalizeSearch,
  PainZone,
  VIEW_LABELS,
  zoneLabelWithView,
} from '../../../shared/body-chart/body-zones';
import { painFill, painInk, painWords } from '../../../shared/body-chart/pain-scale';
import { ClinicalCatalog } from '../assessment/assessment-api';

/** The icon of each kind of pain. */
export const PAIN_TYPE_ICONS: Record<string, string> = {
  DULL: 'compress',
  SHARP: 'bolt',
  BURNING: 'local_fire_department',
  TINGLING: 'grain',
  NUMBNESS: 'ac_unit',
  STIFFNESS: 'lock',
};

/** The intensity a zone takes when it is first touched. */
const DEFAULT_INTENSITY = 5;

/**
 * Editor of a pain map (MEJ-09), for the initial assessment and for a session: the silhouette, where a touch on a zone
 * adds it with EVA 5 and selects it; the list of zones, with search and keyboard; and the panel of the selected zone:
 * EVA from 0 to 10 (the colour of the zone), kinds of pain with icons, constant or intermittent, superficial or deep,
 * and the zone it radiates to (an arrow on the silhouette). Read-only, it only shows the details of a zone.
 */
@Component({
  selector: 'app-pain-map-editor',
  imports: [
    BodyChart,
    MatButtonModule,
    MatButtonToggleModule,
    MatChipsModule,
    MatFormFieldModule,
    MatIconModule,
    MatInputModule,
    MatSelectModule,
    MatSliderModule,
  ],
  template: `
    <div class="editor">
      <app-body-chart
        class="chart"
        interactive
        [zones]="zones()"
        [selected]="selected()"
        [caption]="editable() ? 'Toque una zona para registrar el dolor' : 'Toque una zona para ver su detalle'"
        (zoneClick)="select($event)"
      />

      <div class="side">
        @if (selectedShape(); as shape) {
          <section class="panel" aria-live="polite" [attr.aria-label]="'Zona: ' + labelOf(shape.code)">
            <header class="panel-head">
              <h4>{{ labelOf(shape.code) }}</h4>
              @if (editable() && selectedZone()) {
                <button mat-button type="button" class="remove" (click)="remove(shape.code)">
                  <mat-icon aria-hidden="true">delete</mat-icon>
                  Quitar zona
                </button>
              }
            </header>
            @if (selectedZone(); as zone) {
              <div class="field">
                <span class="field-label" id="pain-intensity-label">Intensidad (EVA)</span>
                <div class="intensity">
                  <mat-slider min="0" max="10" step="1" discrete showTickMarks [disabled]="!editable()">
                    <input
                      matSliderThumb
                      [value]="zone.intensity"
                      (valueChange)="change({ intensity: $event })"
                      aria-labelledby="pain-intensity-label"
                    />
                  </mat-slider>
                  <span
                    class="level"
                    [style.background]="fill(zone.intensity)"
                    [style.color]="ink(zone.intensity)"
                  >
                    {{ zone.intensity }}
                  </span>
                  <span class="words">{{ words(zone.intensity) }}</span>
                </div>
              </div>

              <div class="field">
                <span class="field-label" id="pain-types-label">Tipo de dolor</span>
                <mat-chip-listbox
                  multiple
                  aria-labelledby="pain-types-label"
                  [value]="zone.types"
                  [disabled]="!editable()"
                  (change)="change({ types: $event.value })"
                >
                  @for (type of catalog().painTypes; track type.code) {
                    <mat-chip-option [value]="type.code">
                      <mat-icon matChipAvatar aria-hidden="true">{{ icons[type.code] }}</mat-icon>
                      {{ type.label }}
                    </mat-chip-option>
                  }
                </mat-chip-listbox>
              </div>

              <div class="toggles">
                <div class="field">
                  <span class="field-label" id="pain-pattern-label">Patrón</span>
                  <mat-button-toggle-group
                    aria-labelledby="pain-pattern-label"
                    hideSingleSelectionIndicator
                    [value]="zone.pattern"
                    [disabled]="!editable()"
                    (change)="change({ pattern: $event.value })"
                  >
                    @for (option of catalog().painPatterns; track option.code) {
                      <mat-button-toggle [value]="option.code">{{ option.label }}</mat-button-toggle>
                    }
                  </mat-button-toggle-group>
                </div>
                <div class="field">
                  <span class="field-label" id="pain-depth-label">Profundidad</span>
                  <mat-button-toggle-group
                    aria-labelledby="pain-depth-label"
                    hideSingleSelectionIndicator
                    [value]="zone.depth"
                    [disabled]="!editable()"
                    (change)="change({ depth: $event.value })"
                  >
                    @for (option of catalog().painDepths; track option.code) {
                      <mat-button-toggle [value]="option.code">{{ option.label }}</mat-button-toggle>
                    }
                  </mat-button-toggle-group>
                </div>
              </div>

              <mat-form-field appearance="fill" subscriptSizing="dynamic" class="radiates">
                <mat-label>Irradia a</mat-label>
                <mat-select
                  [value]="zone.radiatesTo"
                  [disabled]="!editable()"
                  (selectionChange)="change({ radiatesTo: $event.value })"
                >
                  <mat-option [value]="null">No irradia</mat-option>
                  @for (group of radiationGroups(); track group.label) {
                    <mat-optgroup [label]="group.label">
                      @for (option of group.zones; track option.code) {
                        <mat-option [value]="option.code">{{ option.label }}</mat-option>
                      }
                    </mat-optgroup>
                  }
                </mat-select>
              </mat-form-field>
            } @else {
              <p class="empty">Sin dolor registrado en esta zona.</p>
            }
          </section>
        } @else {
          <p class="hint">
            <mat-icon aria-hidden="true">touch_app</mat-icon>
            {{
              editable()
                ? 'Toque una zona de la silueta, o búsquela en la lista, para registrar su dolor.'
                : 'Toque una zona para ver su detalle.'
            }}
          </p>
        }

        <section class="zone-list" aria-label="Lista de zonas">
          <mat-form-field appearance="fill" subscriptSizing="dynamic" class="search">
            <mat-label>Buscar zona</mat-label>
            <mat-icon matPrefix aria-hidden="true">search</mat-icon>
            <input
              matInput
              autocomplete="off"
              [value]="query()"
              (input)="query.set($any($event.target).value)"
              aria-describedby="zone-count"
            />
          </mat-form-field>
          <p class="count" id="zone-count">
            {{ zones().length === 0 ? 'Sin zonas con dolor' : zones().length + (zones().length === 1 ? ' zona con dolor' : ' zonas con dolor') }}
          </p>
          <ul class="options">
            @for (option of listed(); track option.code) {
              <li>
                <button
                  type="button"
                  class="option"
                  [class.active]="option.code === selected()"
                  [attr.aria-pressed]="option.code === selected()"
                  (click)="select(option.code)"
                >
                  <span class="option-label">{{ labelOf(option.code) }}</span>
                  @if (intensityOf(option.code); as level) {
                    <span class="level small" [style.background]="fill(level.value)" [style.color]="ink(level.value)">
                      {{ level.value }}
                    </span>
                  }
                </button>
              </li>
            } @empty {
              <li class="none">Ninguna zona coincide con la búsqueda.</li>
            }
          </ul>
        </section>
      </div>
    </div>
  `,
  styles: `
    :host {
      display: block;
    }
    .editor {
      display: grid;
      grid-template-columns: minmax(0, 1.15fr) minmax(0, 1fr);
      gap: var(--re-space-4);
      align-items: start;
    }
    @media (max-width: 899px) {
      .editor {
        grid-template-columns: minmax(0, 1fr);
      }
    }
    .side {
      display: flex;
      flex-direction: column;
      gap: var(--re-space-3);
      min-width: 0;
    }
    .panel {
      padding: var(--re-space-3);
      background: var(--re-teal-50);
      border: 1px solid var(--re-teal-100);
      border-radius: var(--re-radius-md);
    }
    .panel-head {
      display: flex;
      flex-wrap: wrap;
      gap: var(--re-space-2);
      align-items: center;
      justify-content: space-between;
      margin-bottom: var(--re-space-2);
    }
    .panel-head h4 {
      margin: 0;
      color: var(--re-text);
      font-size: 14px;
      font-weight: 700;
    }
    .remove {
      --mat-text-button-label-text-color: var(--re-danger);
    }
    .field {
      display: flex;
      flex-direction: column;
      gap: var(--re-space-1);
      margin-bottom: var(--re-space-3);
      min-width: 0;
    }
    .field-label {
      color: var(--re-gray-700);
      font-size: 12px;
      font-weight: 600;
    }
    .intensity {
      display: flex;
      flex-wrap: wrap;
      gap: var(--re-space-2);
      align-items: center;
    }
    .intensity mat-slider {
      flex: 1 1 180px;
      min-width: 0;
      max-width: 280px;
    }
    .level {
      display: inline-grid;
      place-items: center;
      min-width: 32px;
      height: 28px;
      padding: 0 6px;
      border: 1px solid var(--re-gray-300);
      border-radius: var(--re-radius-sm);
      font-weight: 700;
    }
    .level.small {
      min-width: 24px;
      height: 22px;
      font-size: 12px;
    }
    .words {
      color: var(--re-text-muted);
      font-size: 12px;
    }
    .toggles {
      display: flex;
      flex-wrap: wrap;
      gap: 0 var(--re-space-4);
    }
    .toggles mat-button-toggle-group {
      --mat-standard-button-toggle-height: 32px;
    }
    .radiates {
      width: 100%;
    }
    .empty,
    .hint {
      display: flex;
      gap: var(--re-space-2);
      align-items: center;
      margin: 0;
      color: var(--re-text-muted);
      font-size: 13px;
    }
    .search {
      width: 100%;
    }
    .count {
      margin: var(--re-space-1) 0;
      color: var(--re-text-muted);
      font-size: 12px;
    }
    .options {
      max-height: 260px;
      margin: 0;
      padding: 0;
      overflow-y: auto;
      list-style: none;
      border: 1px solid var(--re-gray-200);
      border-radius: var(--re-radius-sm);
    }
    .option {
      display: flex;
      gap: var(--re-space-2);
      align-items: center;
      justify-content: space-between;
      width: 100%;
      padding: 6px var(--re-space-3);
      color: var(--re-text);
      font: inherit;
      font-size: 13px;
      text-align: left;
      background: var(--re-card);
      border: 0;
      border-bottom: 1px solid var(--re-gray-100);
      cursor: pointer;
    }
    .option:hover,
    .option:focus-visible {
      background: var(--re-gray-50);
      outline: 2px solid var(--re-text-teal);
      outline-offset: -2px;
    }
    .option.active {
      background: var(--re-teal-50);
      font-weight: 700;
    }
    .option-label {
      min-width: 0;
      overflow-wrap: anywhere;
    }
    .none {
      padding: var(--re-space-3);
      color: var(--re-text-muted);
      font-size: 13px;
    }
  `,
})
export class PainMapEditor {
  readonly catalog = input.required<ClinicalCatalog>();
  readonly editable = input(true);
  /** The painful zones, in any order; every change replaces the list. */
  readonly zones = model<PainZone[]>([]);

  protected readonly icons = PAIN_TYPE_ICONS;
  protected readonly selected = signal<string | null>(null);
  protected readonly query = signal('');

  protected readonly selectedShape = computed(() => {
    const code = this.selected();
    return code ? (BODY_ZONE_BY_CODE.get(code) ?? null) : null;
  });
  protected readonly selectedZone = computed(
    () => this.zones().find((zone) => zone.zone === this.selected()) ?? null,
  );

  /** The painted zones first, then the rest, in the order of the catalog; filtered by the search. */
  protected readonly listed = computed(() => {
    const query = normalizeSearch(this.query());
    const painted = new Set(this.zones().map((zone) => zone.zone));
    const matching = BODY_ZONES.filter(
      (zone) => query === '' || normalizeSearch(zoneLabelWithView(zone.code)).includes(query),
    );
    return [
      ...matching.filter((zone) => painted.has(zone.code)),
      ...matching.filter((zone) => !painted.has(zone.code)),
    ];
  });

  /** Every other zone, grouped by view, for "Irradia a". */
  protected readonly radiationGroups = computed(() => {
    const own = this.selected();
    return (['FRONT', 'BACK'] as const).map((view) => ({
      label: VIEW_LABELS[view],
      zones: BODY_ZONES.filter((zone) => zone.view === view && zone.code !== own).map((zone) => ({
        code: zone.code,
        label: zone.label,
      })),
    }));
  });

  /** Selects a zone; on an editable map, a zone without pain is added with EVA 5. */
  select(code: string): void {
    this.selected.set(code);
    if (this.editable() && !this.zones().some((zone) => zone.zone === code)) {
      this.zones.update((zones) => [
        ...zones,
        { zone: code, intensity: DEFAULT_INTENSITY, types: [], pattern: null, depth: null, radiatesTo: null },
      ]);
    }
  }

  protected change(change: Partial<PainZone>): void {
    const code = this.selected();
    this.zones.update((zones) => zones.map((zone) => (zone.zone === code ? { ...zone, ...change } : zone)));
  }

  /** Removes the zone and every arrow that pointed to it. */
  protected remove(code: string): void {
    this.zones.update((zones) =>
      zones
        .filter((zone) => zone.zone !== code)
        .map((zone) => (zone.radiatesTo === code ? { ...zone, radiatesTo: null } : zone)),
    );
  }

  protected labelOf(code: string): string {
    return zoneLabelWithView(code);
  }

  protected intensityOf(code: string): { value: number } | null {
    const zone = this.zones().find((candidate) => candidate.zone === code);
    // Wrapped, so EVA 0 still shows its badge
    return zone ? { value: zone.intensity } : null;
  }

  protected fill(intensity: number): string {
    return painFill(intensity);
  }

  protected ink(intensity: number): string {
    return painInk(intensity);
  }

  protected words(intensity: number): string {
    return painWords(intensity);
  }
}

/** Catalog codes in code-unit order: plain ASCII codes, never text shown to the user, so no locale is involved. */
const byCode = (a: string, b: string): number => (a < b ? -1 : a > b ? 1 : 0);

/** The zones of a map as the API takes them: in the order of the catalog, each kind of pain once. */
export function normalizePainMap(zones: readonly PainZone[]): PainZone[] {
  const order = new Map(BODY_ZONES.map((zone, index) => [zone.code, index]));
  return [...zones]
    .sort((a, b) => (order.get(a.zone) ?? 0) - (order.get(b.zone) ?? 0))
    .map((zone) => ({
      zone: zone.zone,
      intensity: zone.intensity,
      types: [...new Set(zone.types)].sort(byCode),
      pattern: zone.pattern ?? null,
      depth: zone.depth ?? null,
      radiatesTo: zone.radiatesTo ?? null,
    }));
}

/** Whether two maps hold the same zones with the same details. */
export function samePainMap(a: readonly PainZone[] | null, b: readonly PainZone[] | null): boolean {
  if (a === null || b === null) {
    return a === b;
  }
  return JSON.stringify(normalizePainMap(a)) === JSON.stringify(normalizePainMap(b));
}

export type { BodyZoneShape };
