import { DatePipe } from '@angular/common';
import { Component, computed, inject, signal } from '@angular/core';
import { MatButtonModule } from '@angular/material/button';
import { MatCheckboxModule } from '@angular/material/checkbox';
import { MatFormFieldModule } from '@angular/material/form-field';
import { MatIconModule } from '@angular/material/icon';
import { MatInputModule } from '@angular/material/input';
import { MatProgressBarModule } from '@angular/material/progress-bar';
import { MatSelectModule } from '@angular/material/select';
import { MatSnackBar } from '@angular/material/snack-bar';
import { ActivatedRoute } from '@angular/router';
import { forkJoin } from 'rxjs';
import { problemDetailMessage } from '../../../core/http/problem-detail';
import { EmptyState } from '../../../shared/ui/empty-state';
import { StatusBadge } from '../../../shared/ui/status-badge';
import {
  AssessmentApi,
  AssessmentComparison,
  ClinicalCatalog,
  ClinicalCatalogApi,
  Examination,
  Goal,
  Side,
} from './assessment-api';
import { ComparisonCharts } from './comparison-charts';
import { goalProgress } from './goal-progress';

const SIDES: Record<Side, string> = { LEFT: ' (izquierdo)', RIGHT: ' (derecho)', NONE: '' };
const EMPTY = 'Registre al menos una medición o una escala en la reevaluación.';

interface RomRow {
  movement: string;
  side: Side;
  label: string;
  previous: string;
  active: number | null;
  passive: number | null;
}

interface StrengthRow {
  muscleGroup: string;
  side: Side;
  label: string;
  previous: string;
  grade: number | null;
}

interface ScaleRow {
  scale: string;
  label: string;
  unit: string;
  min: number;
  max: number;
  previous: string;
  score: number | null;
}

/** Today in the browser's time zone (the clinic's), as `yyyy-MM-dd`. */
function localDate(date = new Date()): string {
  const pad = (value: number) => String(value).padStart(2, '0');
  return `${date.getFullYear()}-${pad(date.getMonth() + 1)}-${pad(date.getDate())}`;
}

function numberOf(value: string): number | null {
  return value.trim() === '' || Number.isNaN(Number(value)) ? null : Number(value);
}

/**
 * `/physio/patients/:patientId/treatments/:treatmentId/reassessment` (MEJ-10, D65), in the tab "Valoración" of the
 * patient record: the comparison of the initial assessment with the reassessments (charts and table) and the new
 * reassessment. It repeats the rows of goniometry, strength and scales recorded before, with the values empty, and
 * suggests marking as achieved each goal whose measure reaches its target; the physiotherapist confirms it. Read-only
 * when the treatment is not active.
 */
@Component({
  selector: 'app-reassessment-page',
  imports: [
    DatePipe,
    MatButtonModule,
    MatCheckboxModule,
    MatFormFieldModule,
    MatIconModule,
    MatInputModule,
    MatProgressBarModule,
    MatSelectModule,
    ComparisonCharts,
    EmptyState,
    StatusBadge,
  ],
  templateUrl: './reassessment-page.html',
  styleUrl: './reassessment-page.scss',
})
export class ReassessmentPage {
  private readonly api = inject(AssessmentApi);
  private readonly snackBar = inject(MatSnackBar);
  private readonly treatmentId = Number(inject(ActivatedRoute).snapshot.paramMap.get('treatmentId'));

  protected readonly today = localDate();
  protected readonly grades = [0, 1, 2, 3, 4, 5];
  protected readonly number = numberOf;
  protected readonly comparison = signal<AssessmentComparison | null>(null);
  protected readonly catalog = signal<ClinicalCatalog | null>(null);
  protected readonly loadError = signal<string | null>(null);
  protected readonly saving = signal(false);
  protected readonly errorMessage = signal<string | null>(null);

  protected readonly assessedOn = signal(this.today);
  protected readonly rom = signal<RomRow[]>([]);
  protected readonly strength = signal<StrengthRow[]>([]);
  protected readonly scales = signal<ScaleRow[]>([]);
  /** The goals the physiotherapist confirms as achieved. */
  protected readonly confirmed = signal<ReadonlySet<number>>(new Set());

  protected readonly inProgress = computed(
    () => this.comparison()?.goals.filter((item) => item.goal.status === 'IN_PROGRESS') ?? [],
  );

  /** The reassessment being typed, as an examination, to suggest the goals reached with its values. */
  private readonly draft = computed<Examination>(() => ({
    assessedOn: this.assessedOn(),
    findings: [],
    postureNote: null,
    palpationNote: null,
    rom: this.rom()
      .filter((row) => row.active !== null || row.passive !== null)
      .map((row) => ({
        movement: row.movement,
        side: row.side,
        activeDegrees: row.active,
        passiveDegrees: row.passive,
      })),
    strength: this.strength()
      .filter((row) => row.grade !== null)
      .map((row) => ({ muscleGroup: row.muscleGroup, side: row.side, grade: row.grade! })),
    specialTests: [],
    scales: this.scales()
      .filter((row) => row.score !== null)
      .map((row) => ({ scale: row.scale, scoredOn: this.assessedOn(), score: row.score! })),
  }));

  /** Whether each goal in progress reaches its target with the values typed (the suggestion of "Logrado"). */
  protected readonly suggestions = computed(() => {
    const comparison = this.comparison();
    const catalog = this.catalog();
    const readings = new Map<number, { currentValue: number | null; reached: boolean }>();
    if (!comparison || !catalog) {
      return readings;
    }
    const examinations = [...comparison.assessments.map((point) => point.examination), this.draft()];
    for (const { goal } of this.inProgress()) {
      readings.set(goal.id, goalProgress(goal, examinations, comparison.currentPainScore, catalog.scales));
    }
    return readings;
  });

  protected readonly empty = computed(
    () => this.rom().length === 0 && this.strength().length === 0 && this.scales().length === 0,
  );

  constructor() {
    forkJoin({
      comparison: this.api.comparison(this.treatmentId),
      catalog: inject(ClinicalCatalogApi).catalog(),
    }).subscribe({
      next: ({ comparison, catalog }) => {
        this.catalog.set(catalog);
        this.show(comparison);
      },
      error: (error: unknown) =>
        this.loadError.set(problemDetailMessage(error, 'No se pudo cargar la reevaluación.')),
    });
  }

  protected goalLabel(goal: Goal): string {
    const catalog = this.catalog();
    const template = catalog?.goalTemplates.find((option) => option.code === goal.template)?.label;
    return `${template ?? goal.description ?? 'Objetivo'} · meta ${goal.targetValue ?? '—'}`;
  }

  protected toggleGoal(goalId: number, checked: boolean): void {
    const next = new Set(this.confirmed());
    if (checked) {
      next.add(goalId);
    } else {
      next.delete(goalId);
    }
    this.confirmed.set(next);
  }

  protected setRom(index: number, change: Partial<RomRow>): void {
    this.rom.update((rows) => rows.map((row, position) => (position === index ? { ...row, ...change } : row)));
  }

  protected setStrength(index: number, grade: number | null): void {
    this.strength.update((rows) =>
      rows.map((row, position) => (position === index ? { ...row, grade } : row)),
    );
  }

  protected setScale(index: number, score: number | null): void {
    this.scales.update((rows) =>
      rows.map((row, position) => (position === index ? { ...row, score } : row)),
    );
  }

  protected save(): void {
    const draft = this.draft();
    if (draft.rom.length === 0 && draft.strength.length === 0 && draft.scales.length === 0) {
      this.errorMessage.set(EMPTY);
      return;
    }
    this.saving.set(true);
    this.errorMessage.set(null);
    this.api
      .reassess(this.treatmentId, {
        assessedOn: draft.assessedOn,
        rom: draft.rom,
        strength: draft.strength,
        scales: draft.scales,
        achievedGoalIds: [...this.confirmed()],
      })
      .subscribe({
        next: (comparison) => {
          this.saving.set(false);
          this.snackBar.open('Reevaluación registrada.', 'Cerrar', { duration: 5000 });
          this.show(comparison);
        },
        error: (error: unknown) => {
          this.saving.set(false);
          this.errorMessage.set(problemDetailMessage(error, 'No se pudo guardar la reevaluación.'));
        },
      });
  }

  /** Shows the comparison and prepares the next reassessment with the rows recorded so far, empty. */
  private show(comparison: AssessmentComparison): void {
    const catalog = this.catalog()!;
    this.comparison.set(comparison);
    this.confirmed.set(new Set());
    this.assessedOn.set(this.today);
    const rom = new Map<string, RomRow>();
    const strength = new Map<string, StrengthRow>();
    const scales = new Map<string, ScaleRow>();
    // The most recent value of each row is the reference ("Anterior")
    for (const point of comparison.assessments) {
      for (const row of point.examination.rom) {
        const movement = catalog.movements.find((option) => option.code === row.movement);
        const region = catalog.bodyRegions.find((option) => option.code === movement?.region)?.label ?? '';
        rom.set(`${row.movement}:${row.side}`, {
          movement: row.movement,
          side: row.side,
          label: `${region} · ${movement?.label ?? row.movement}${SIDES[row.side]}`,
          previous: [row.activeDegrees, row.passiveDegrees]
            .map((value, index) => (value === null ? null : `${index === 0 ? 'A' : 'P'} ${value}°`))
            .filter((text) => text !== null)
            .join(' · '),
          active: null,
          passive: null,
        });
      }
      for (const row of point.examination.strength) {
        const group = catalog.muscleGroups.find((option) => option.code === row.muscleGroup);
        strength.set(`${row.muscleGroup}:${row.side}`, {
          muscleGroup: row.muscleGroup,
          side: row.side,
          label: `${group?.label ?? row.muscleGroup}${SIDES[row.side]}`,
          previous: `${row.grade}/5`,
          grade: null,
        });
      }
      for (const row of point.examination.scales) {
        const scale = catalog.scales.find((option) => option.code === row.scale);
        scales.set(row.scale, {
          scale: row.scale,
          label: scale?.label ?? row.scale,
          unit: scale?.unit ?? '',
          min: scale?.min ?? 0,
          max: scale?.max ?? 100,
          previous: `${row.score} ${scale?.unit ?? ''}`.trim(),
          score: null,
        });
      }
    }
    this.rom.set([...rom.values()]);
    this.strength.set([...strength.values()]);
    this.scales.set([...scales.values()]);
  }
}
