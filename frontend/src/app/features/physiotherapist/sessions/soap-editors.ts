import { Component, computed, input, model } from '@angular/core';
import { MatButtonModule } from '@angular/material/button';
import { MatChipsModule } from '@angular/material/chips';
import { MatFormFieldModule } from '@angular/material/form-field';
import { MatIconModule } from '@angular/material/icon';
import { MatInputModule } from '@angular/material/input';
import { MatSelectModule } from '@angular/material/select';
import type { EquipmentUnitSummary } from '../../../shared/equipment/equipment-api';
import { ClinicalCatalog, Option } from '../assessment/assessment-api';
import { groupInterventions } from '../assessment/assessment-rules';
import { MEASUREMENT_KIND_LABELS, MEASUREMENT_SIDE_LABELS } from './session-labels';
import {
  AppliedIntervention,
  HomeExercise,
  MeasurementKind,
  MeasurementSide,
} from './therapy-session-api';

/** A row of the measurements while it is typed: the code and the value may still be empty. */
export interface MeasurementRow {
  kind: MeasurementKind;
  code: string;
  side: MeasurementSide;
  value: number | null;
}

/** A row of the home exercises while it is typed. */
export interface ExerciseRow {
  exercise: string;
  sets: number | null;
  repetitions: number | null;
  timesPerDay: number | null;
}

/** The problem of a measurement row, or null; the same rules as the backend. */
export function measurementProblem(row: MeasurementRow, catalog: ClinicalCatalog): string | null {
  if (!row.code || row.value === null) {
    return 'Complete la medición o quítela.';
  }
  const option = optionsOf(row.kind, catalog).find((candidate) => candidate.code === row.code);
  if (option?.sided && row.side === 'NONE') {
    return 'Elija el lado.';
  }
  if (row.kind === 'ROM') {
    return row.value < -90 || row.value > 200 ? 'Los grados van de -90 a 200.' : null;
  }
  return row.value < 0 || row.value > 5 ? 'La fuerza va de 0 a 5.' : null;
}

/** The problem of an exercise row, or null. */
export function exerciseProblem(row: ExerciseRow): string | null {
  if (!row.exercise || row.sets === null || row.repetitions === null || row.timesPerDay === null) {
    return 'Complete el ejercicio o quítelo.';
  }
  if (row.sets < 1 || row.sets > 10) {
    return 'Las series van de 1 a 10.';
  }
  if (row.repetitions < 1 || row.repetitions > 100) {
    return 'Las repeticiones van de 1 a 100.';
  }
  return row.timesPerDay < 1 || row.timesPerDay > 5 ? 'De 1 a 5 veces al día.' : null;
}

/** A movement or a muscle group of the catalog. */
interface MeasuredOption {
  code: string;
  label: string;
  region: string;
  sided: boolean;
}

function optionsOf(kind: MeasurementKind, catalog: ClinicalCatalog): MeasuredOption[] {
  return kind === 'ROM' ? catalog.movements : catalog.muscleGroups;
}

function numberOf(value: string): number | null {
  return value.trim() === '' || Number.isNaN(Number(value)) ? null : Number(value);
}

/** TEC-18: the folded list of measurements, "Flexión izquierdo 110°, Extensores de tronco 4/5". */
export function measurementsSummary(rows: MeasurementRow[], catalog: ClinicalCatalog): string {
  return rows
    .filter((row) => row.code)
    .map((row) => {
      const label =
        optionsOf(row.kind, catalog).find((option) => option.code === row.code)?.label ?? row.code;
      const side = row.side === 'NONE' ? '' : ` ${MEASUREMENT_SIDE_LABELS[row.side].toLowerCase()}`;
      const value = row.value === null ? '' : ` ${row.value}${row.kind === 'ROM' ? '°' : '/5'}`;
      return `${label}${side}${value}`;
    })
    .join(', ');
}

/** TEC-18: the folded list of home exercises, "Basculación pélvica acostado 3 × 10, 2 al día". */
export function exercisesSummary(rows: ExerciseRow[], catalog: ClinicalCatalog): string {
  return rows
    .filter((row) => row.exercise)
    .map((row) => {
      const label =
        catalog.homeExercises.find((exercise) => exercise.code === row.exercise)?.label ??
        row.exercise;
      return `${label} ${row.sets ?? '–'} × ${row.repetitions ?? '–'}, ${row.timesPerDay ?? '–'} al día`;
    })
    .join(', ');
}

/** Options grouped by the body region, in the order of the catalog of regions. */
function grouped<T extends { region?: string; group?: string }>(
  options: T[],
  regions: Option[],
): { label: string; options: T[] }[] {
  return regions
    .map((region) => ({
      label: region.label,
      options: options.filter((option) => (option.region ?? option.group) === region.code),
    }))
    .filter((group) => group.options.length > 0);
}

/**
 * O of a SOAP session (MEJ-10): the key measurements, optional. Each row is a movement of the goniometry in degrees
 * or a muscle group of the Daniels scale (0 to 5), on its side when it has one.
 */
@Component({
  selector: 'app-session-measurements',
  imports: [MatButtonModule, MatFormFieldModule, MatIconModule, MatInputModule, MatSelectModule],
  template: `
    @for (row of rows(); track $index; let index = $index) {
      <div class="row" role="group" [attr.aria-label]="'Medición ' + (index + 1)">
        <mat-form-field appearance="fill" subscriptSizing="dynamic" class="kind re-wrap-select">
          <mat-label>Tipo</mat-label>
          <mat-select
            [value]="row.kind"
            [disabled]="!editable()"
            (valueChange)="setKind(index, $event)"
          >
            @for (kind of kinds; track kind) {
              <mat-option [value]="kind">{{ kindLabels[kind] }}</mat-option>
            }
          </mat-select>
        </mat-form-field>
        <mat-form-field appearance="fill" subscriptSizing="dynamic" class="code re-wrap-select">
          <mat-label>{{ row.kind === 'ROM' ? 'Movimiento' : 'Grupo muscular' }}</mat-label>
          <mat-select
            [value]="row.code"
            [disabled]="!editable()"
            (valueChange)="setCode(index, $event)"
          >
            @for (group of groupsOf(row.kind); track group.label) {
              <mat-optgroup [label]="group.label">
                @for (option of group.options; track option.code) {
                  <mat-option [value]="option.code">{{ option.label }}</mat-option>
                }
              </mat-optgroup>
            }
          </mat-select>
        </mat-form-field>
        <mat-form-field appearance="fill" subscriptSizing="dynamic" class="side">
          <mat-label>Lado</mat-label>
          <mat-select
            [value]="row.side"
            [disabled]="!editable() || !sided(row)"
            (valueChange)="update(index, { side: $event })"
          >
            @for (side of sides; track side) {
              <mat-option [value]="side" [disabled]="sided(row) === (side === 'NONE')">{{
                sideLabels[side]
              }}</mat-option>
            }
          </mat-select>
        </mat-form-field>
        <mat-form-field appearance="fill" subscriptSizing="dynamic" class="value">
          <mat-label>{{ row.kind === 'ROM' ? 'Grados' : '0 a 5' }}</mat-label>
          <input
            matInput
            type="number"
            inputmode="numeric"
            [min]="row.kind === 'ROM' ? -90 : 0"
            [max]="row.kind === 'ROM' ? 200 : 5"
            [value]="row.value ?? ''"
            [disabled]="!editable()"
            (input)="update(index, { value: number($any($event.target).value) })"
          />
        </mat-form-field>
        @if (editable()) {
          <button
            mat-icon-button
            type="button"
            [attr.aria-label]="'Quitar medición ' + (index + 1)"
            (click)="remove(index)"
          >
            <mat-icon>delete</mat-icon>
          </button>
        }
        @if (problems()[index]; as problem) {
          <p class="problem" role="alert">{{ problem }}</p>
        }
      </div>
    }
    @if (editable()) {
      <button mat-stroked-button type="button" (click)="add()">
        <mat-icon aria-hidden="true">add</mat-icon>
        Agregar medición
      </button>
    }
  `,
  styleUrl: './soap-editors.scss',
})
export class SessionMeasurements {
  readonly catalog = input.required<ClinicalCatalog>();
  readonly editable = input(true);
  readonly rows = model<MeasurementRow[]>([]);

  protected readonly kinds: MeasurementKind[] = ['ROM', 'STRENGTH'];
  protected readonly kindLabels = MEASUREMENT_KIND_LABELS;
  protected readonly sides: MeasurementSide[] = ['LEFT', 'RIGHT', 'NONE'];
  protected readonly sideLabels = MEASUREMENT_SIDE_LABELS;
  protected readonly number = numberOf;

  protected readonly problems = computed(() =>
    this.rows().map((row) =>
      row.code && row.value !== null ? measurementProblem(row, this.catalog()) : null,
    ),
  );

  protected groupsOf(kind: MeasurementKind) {
    return grouped(optionsOf(kind, this.catalog()), this.catalog().bodyRegions);
  }

  protected sided(row: MeasurementRow): boolean {
    return (
      optionsOf(row.kind, this.catalog()).find((option) => option.code === row.code)?.sided ?? false
    );
  }

  protected add(): void {
    this.rows.update((rows) => [...rows, { kind: 'ROM', code: '', side: 'NONE', value: null }]);
  }

  protected remove(index: number): void {
    this.rows.update((rows) => rows.filter((_, position) => position !== index));
  }

  protected setKind(index: number, kind: MeasurementKind): void {
    this.update(index, { kind, code: '', side: 'NONE', value: null });
  }

  /** A movement or a muscle group with a side starts on the left one; without a side, none. */
  protected setCode(index: number, code: string): void {
    const row = this.rows()[index];
    const sided =
      optionsOf(row.kind, this.catalog()).find((option) => option.code === code)?.sided ?? false;
    this.update(index, { code, side: sided ? (row.side === 'NONE' ? 'LEFT' : row.side) : 'NONE' });
  }

  protected update(index: number, change: Partial<MeasurementRow>): void {
    this.rows.update((rows) =>
      rows.map((row, position) => (position === index ? { ...row, ...change } : row)),
    );
  }
}

/**
 * P of a SOAP session (MEJ-10): the interventions applied, chosen from the catalog of the plan, each with its
 * duration (1 to 120 minutes, 10 by default). An invasive one (dry needling) needs its consent of the procedure.
 */
@Component({
  selector: 'app-session-interventions',
  imports: [MatChipsModule, MatFormFieldModule, MatIconModule, MatInputModule, MatSelectModule],
  template: `
    <mat-chip-listbox
      multiple
      aria-label="Intervenciones aplicadas"
      [disabled]="!editable()"
      [value]="selectedCodes()"
      (change)="choose($event.value)"
    >
      @for (group of groups(); track group.code) {
        <div class="chip-group" role="group" [attr.aria-label]="group.label">
          <span class="chip-group-label" aria-hidden="true">{{ group.label }}</span>
          @for (option of group.options; track option.code) {
            <mat-chip-option [value]="option.code">
              {{ option.label }}
              @if (option.invasive) {
                <mat-icon matChipTrailingIcon aria-hidden="true">vaccines</mat-icon>
              }
            </mat-chip-option>
          }
        </div>
      }
    </mat-chip-listbox>
    @if (invasiveChosen()) {
      <p class="hint">
        La punción seca necesita el consentimiento del procedimiento registrado en el plan de la
        valoración.
      </p>
    }
    @if (interventions().length > 0) {
      <div class="durations">
        @for (item of interventions(); track item.intervention; let index = $index) {
          <div class="intervention">
            <mat-form-field appearance="fill" subscriptSizing="dynamic">
              <mat-label>{{ labelOf(item.intervention) }} (min)</mat-label>
              <input
                matInput
                type="number"
                inputmode="numeric"
                min="1"
                max="120"
                [value]="item.durationMinutes"
                [disabled]="!editable()"
                (input)="setDuration(index, $any($event.target).value)"
              />
            </mat-form-field>
            @if (unitsFor(item.intervention); as units) {
              @if (units.length > 0) {
                <mat-form-field appearance="fill" subscriptSizing="dynamic">
                  <mat-label>Equipo usado (opcional)</mat-label>
                  <mat-select
                    [value]="item.equipmentUnitId ?? null"
                    [disabled]="!editable()"
                    [aria-label]="'Equipo usado en ' + labelOf(item.intervention)"
                    (valueChange)="setUnit(index, $event)"
                  >
                    <mat-option [value]="null">Sin indicar</mat-option>
                    @for (unit of units; track unit.id) {
                      <mat-option [value]="unit.id">{{ unit.name }} · {{ unit.code }}</mat-option>
                    }
                  </mat-select>
                </mat-form-field>
              }
            }
            @if (catalog().materials.length > 0) {
              <mat-form-field appearance="fill" subscriptSizing="dynamic" class="re-wrap-select">
                <mat-label>Material usado (opcional)</mat-label>
                <mat-select
                  multiple
                  [value]="item.materials ?? []"
                  [disabled]="!editable()"
                  [aria-label]="'Material usado en ' + labelOf(item.intervention)"
                  (valueChange)="setMaterials(index, $event)"
                >
                  @for (material of catalog().materials; track material.code) {
                    <mat-option [value]="material.code">{{ material.label }}</mat-option>
                  }
                </mat-select>
              </mat-form-field>
            }
          </div>
        }
      </div>
    }
  `,
  styleUrl: './soap-editors.scss',
})
export class SessionInterventions {
  readonly catalog = input.required<ClinicalCatalog>();
  readonly editable = input(true);
  readonly interventions = model<AppliedIntervention[]>([]);
  /** MEJ-12: the units of equipment, to say which one an intervention used. */
  readonly units = input<EquipmentUnitSummary[]>([]);
  /** MEJ-12: by type, the unit reserved for the appointment: an intervention of that type starts with it. */
  readonly reservedUnits = input<Partial<Record<string, number>>>({});

  /** MEJ-18: the interventions of the catalog by group, in one listbox. */
  protected readonly groups = computed(() =>
    groupInterventions(this.catalog().interventionGroups, this.catalog().interventions),
  );
  protected readonly selectedCodes = computed(() =>
    this.interventions().map((item) => item.intervention),
  );
  protected readonly invasiveChosen = computed(() =>
    this.interventions().some(
      (item) =>
        this.catalog().interventions.find((option) => option.code === item.intervention)?.invasive,
    ),
  );

  protected labelOf(code: string): string {
    return this.catalog().interventions.find((option) => option.code === code)?.label ?? code;
  }

  /** MEJ-12: the units of the type of equipment of an intervention; none for one without equipment. */
  protected unitsFor(code: string): EquipmentUnitSummary[] {
    const type = this.catalog().interventions.find((option) => option.code === code)?.equipmentType;
    return type ? this.units().filter((unit) => unit.type === type) : [];
  }

  /**
   * The chosen ones in the order of the catalog, keeping the duration, the unit and the material (MEJ-18) of those
   * already chosen. A new one that uses equipment starts with the unit reserved for the appointment, if any.
   */
  protected choose(codes: string[]): void {
    const current = new Map(this.interventions().map((item) => [item.intervention, item]));
    this.interventions.set(
      this.catalog()
        .interventions.filter((option) => codes.includes(option.code))
        .map((option) => {
          const chosen = current.get(option.code);
          const reserved = option.equipmentType
            ? this.reservedUnits()[option.equipmentType]
            : undefined;
          return {
            intervention: option.code,
            durationMinutes: chosen?.durationMinutes ?? 10,
            equipmentUnitId: chosen ? (chosen.equipmentUnitId ?? null) : (reserved ?? null),
            // MEJ-18: keeps the material of one already chosen
            ...(chosen?.materials ? { materials: chosen.materials } : {}),
          };
        }),
    );
  }

  /**
   * MEJ-18: the material used (weights, bosu, Bobath ball, elastic band), in the order of its catalog. It is not
   * equipment of the agenda: nothing is reserved. Without material the intervention carries none.
   */
  protected setMaterials(index: number, codes: string[]): void {
    const ordered = this.catalog()
      .materials.map((material) => material.code)
      .filter((code) => codes.includes(code));
    this.interventions.update((items) =>
      items.map((item, position) =>
        position === index
          ? { ...item, materials: ordered.length > 0 ? ordered : undefined }
          : item,
      ),
    );
  }

  protected setUnit(index: number, unitId: number | null): void {
    this.interventions.update((items) =>
      items.map((item, position) =>
        position === index ? { ...item, equipmentUnitId: unitId } : item,
      ),
    );
  }

  protected setDuration(index: number, value: string): void {
    const minutes = numberOf(value);
    this.interventions.update((items) =>
      items.map((item, position) =>
        position === index ? { ...item, durationMinutes: minutes ?? 0 } : item,
      ),
    );
  }
}

/**
 * P of a SOAP session (MEJ-10): the home exercises, from generic templates, each with its dose (sets, repetitions
 * and times a day). The patient sees them in the portal.
 */
@Component({
  selector: 'app-session-exercises',
  imports: [MatButtonModule, MatFormFieldModule, MatIconModule, MatInputModule, MatSelectModule],
  template: `
    @for (row of rows(); track $index; let index = $index) {
      <div class="row" role="group" [attr.aria-label]="'Ejercicio ' + (index + 1)">
        <mat-form-field appearance="fill" subscriptSizing="dynamic" class="code re-wrap-select">
          <mat-label>Ejercicio</mat-label>
          <mat-select
            [value]="row.exercise"
            [disabled]="!editable()"
            (valueChange)="update(index, { exercise: $event })"
          >
            @for (group of groups(); track group.label) {
              <mat-optgroup [label]="group.label">
                @for (option of group.options; track option.code) {
                  <mat-option [value]="option.code">{{ option.label }}</mat-option>
                }
              </mat-optgroup>
            }
          </mat-select>
        </mat-form-field>
        <mat-form-field appearance="fill" subscriptSizing="dynamic" class="value">
          <mat-label>Series</mat-label>
          <input
            matInput
            type="number"
            min="1"
            max="10"
            [value]="row.sets ?? ''"
            [disabled]="!editable()"
            (input)="update(index, { sets: number($any($event.target).value) })"
          />
        </mat-form-field>
        <mat-form-field appearance="fill" subscriptSizing="dynamic" class="value">
          <mat-label>Repeticiones</mat-label>
          <input
            matInput
            type="number"
            min="1"
            max="100"
            [value]="row.repetitions ?? ''"
            [disabled]="!editable()"
            (input)="update(index, { repetitions: number($any($event.target).value) })"
          />
        </mat-form-field>
        <mat-form-field appearance="fill" subscriptSizing="dynamic" class="value">
          <mat-label>Veces al día</mat-label>
          <input
            matInput
            type="number"
            min="1"
            max="5"
            [value]="row.timesPerDay ?? ''"
            [disabled]="!editable()"
            (input)="update(index, { timesPerDay: number($any($event.target).value) })"
          />
        </mat-form-field>
        @if (editable()) {
          <button
            mat-icon-button
            type="button"
            [attr.aria-label]="'Quitar ejercicio ' + (index + 1)"
            (click)="remove(index)"
          >
            <mat-icon>delete</mat-icon>
          </button>
        }
        @if (problems()[index]; as problem) {
          <p class="problem" role="alert">{{ problem }}</p>
        }
      </div>
    }
    @if (editable()) {
      <button mat-stroked-button type="button" (click)="add()">
        <mat-icon aria-hidden="true">add</mat-icon>
        Agregar ejercicio
      </button>
    }
  `,
  styleUrl: './soap-editors.scss',
})
export class SessionExercises {
  readonly catalog = input.required<ClinicalCatalog>();
  readonly editable = input(true);
  readonly rows = model<ExerciseRow[]>([]);

  protected readonly number = numberOf;
  protected readonly groups = computed(() =>
    grouped(this.catalog().homeExercises, this.catalog().bodyRegions),
  );
  protected readonly problems = computed(() =>
    this.rows().map((row) => (row.exercise ? exerciseProblem(row) : null)),
  );

  /** A new exercise starts with a common dose: 3 series of 10 repetitions, twice a day. */
  protected add(): void {
    this.rows.update((rows) => [
      ...rows,
      { exercise: '', sets: 3, repetitions: 10, timesPerDay: 2 },
    ]);
  }

  protected remove(index: number): void {
    this.rows.update((rows) => rows.filter((_, position) => position !== index));
  }

  protected update(index: number, change: Partial<ExerciseRow>): void {
    this.rows.update((rows) =>
      rows.map((row, position) => (position === index ? { ...row, ...change } : row)),
    );
  }
}

/** The exercises ready for the request, or null while a row is incomplete or out of range. */
export function exercisesOf(rows: ExerciseRow[]): HomeExercise[] | null {
  if (rows.some((row) => exerciseProblem(row) !== null)) {
    return null;
  }
  return rows.map((row) => ({
    exercise: row.exercise,
    sets: row.sets!,
    repetitions: row.repetitions!,
    timesPerDay: row.timesPerDay!,
  }));
}
