import { Component, computed, effect, inject, input, output, signal } from '@angular/core';
import {
  FormArray,
  FormControl,
  FormGroup,
  NonNullableFormBuilder,
  ReactiveFormsModule,
  Validators,
} from '@angular/forms';
import { MatButtonModule } from '@angular/material/button';
import { MatButtonToggleModule } from '@angular/material/button-toggle';
import { MatChipsModule } from '@angular/material/chips';
import { MatFormFieldModule } from '@angular/material/form-field';
import { MatIconModule } from '@angular/material/icon';
import { MatInputModule } from '@angular/material/input';
import { MatSelectModule } from '@angular/material/select';
import { MatSnackBar } from '@angular/material/snack-bar';
import { finalize } from 'rxjs';
import { problemDetailMessage } from '../../../core/http/problem-detail';
import { DateField } from '../../../shared/forms/date-field';
import { StatusBadge } from '../../../shared/ui/status-badge';
import {
  AssessmentApi,
  ClinicalCatalog,
  Examination,
  MovementOption,
  Side,
  SidedOption,
} from './assessment-api';
import { labelOf, RangeReading, rangeReading, todayIso } from './assessment-rules';

type RomRow = FormGroup<{
  movement: FormControl<string>;
  side: FormControl<Side>;
  activeDegrees: FormControl<number | null>;
  passiveDegrees: FormControl<number | null>;
}>;
type StrengthRow = FormGroup<{
  muscleGroup: FormControl<string>;
  side: FormControl<Side>;
  grade: FormControl<number | null>;
}>;
type TestRow = FormGroup<{
  test: FormControl<string>;
  side: FormControl<Side>;
  result: FormControl<string | null>;
}>;

/** Options grouped by the region of the body, for the selectors that add a row. */
interface RegionGroup<T> {
  code: string;
  label: string;
  options: T[];
}

/**
 * Tab "Exploración" of the assessment (MEJ-08): the day, the findings of the posture and the palpation as chips with a
 * short note, the goniometry (each movement with its normal range preloaded, active and passive degrees by side and the
 * percentage with its color while typing), the Daniels scale (0 to 5) by muscle group and side, and the special
 * tests by region (+, − or not done) by side. The functional scales are saved with it, from their own tab.
 */
@Component({
  selector: 'app-examination-tab',
  imports: [
    ReactiveFormsModule,
    MatButtonModule,
    MatButtonToggleModule,
    MatChipsModule,
    MatFormFieldModule,
    MatIconModule,
    MatInputModule,
    MatSelectModule,
    DateField,
    StatusBadge,
  ],
  templateUrl: './examination-tab.html',
  styleUrl: './assessment-tab.scss',
  styles: `
    .measure {
      display: flex;
      flex-wrap: wrap;
      gap: var(--re-space-2);
      align-items: center;
    }
    .normal {
      color: var(--re-text-muted);
      font-size: 12px;
    }
    .grades {
      --mat-standard-button-toggle-height: 32px;
    }
    .side {
      --mat-standard-button-toggle-height: 32px;
    }
  `,
})
export class ExaminationTab {
  private readonly api = inject(AssessmentApi);
  private readonly snackBar = inject(MatSnackBar);
  private readonly fb = inject(NonNullableFormBuilder);

  readonly treatmentId = input.required<number>();
  readonly catalog = input.required<ClinicalCatalog>();
  readonly value = input.required<Examination | null>();
  readonly editable = input(true);
  readonly saved = output<Examination>();

  protected readonly grades = [0, 1, 2, 3, 4, 5];
  protected readonly form = this.fb.group({
    assessedOn: [todayIso(), Validators.required],
    posture: [[] as string[]],
    postureNote: ['', Validators.maxLength(300)],
    palpation: [[] as string[]],
    palpationNote: ['', Validators.maxLength(300)],
    rom: this.fb.array<RomRow>([]),
    strength: this.fb.array<StrengthRow>([]),
    specialTests: this.fb.array<TestRow>([]),
  });

  protected readonly saving = signal(false);
  protected readonly error = signal<string | null>(null);

  protected readonly postureFindings = computed(() =>
    this.catalog().findings.filter((finding) => finding.group === 'POSTURE'),
  );
  protected readonly palpationFindings = computed(() =>
    this.catalog().findings.filter((finding) => finding.group === 'PALPATION'),
  );
  protected readonly movementGroups = computed(() => this.byRegion(this.catalog().movements));
  protected readonly muscleGroups = computed(() => this.byRegion(this.catalog().muscleGroups));
  protected readonly testGroups = computed(() => this.byRegion(this.catalog().specialTests));

  constructor() {
    effect(() => this.reset(this.value()));
    effect(() => (this.editable() ? this.form.enable() : this.form.disable()));
  }

  dirty(): boolean {
    return this.form.dirty;
  }

  /** Drops the changes not saved. */
  discard(): void {
    this.reset(this.value());
  }

  protected get rom(): FormArray<RomRow> {
    return this.form.controls.rom;
  }

  protected get strength(): FormArray<StrengthRow> {
    return this.form.controls.strength;
  }

  protected get specialTests(): FormArray<TestRow> {
    return this.form.controls.specialTests;
  }

  protected movement(code: string): MovementOption {
    return this.catalog().movements.find((movement) => movement.code === code)!;
  }

  protected muscle(code: string): SidedOption {
    return this.catalog().muscleGroups.find((group) => group.code === code)!;
  }

  protected test(code: string): SidedOption {
    return this.catalog().specialTests.find((test) => test.code === code)!;
  }

  protected regionLabel(code: string): string {
    return labelOf(this.catalog().bodyRegions, code);
  }

  protected reading(row: RomRow, which: 'activeDegrees' | 'passiveDegrees'): RangeReading | null {
    return rangeReading(
      this.movement(row.controls.movement.value),
      row.controls[which].value,
      this.catalog().romThresholds,
    );
  }

  protected addMovement(code: string): void {
    const movement = this.movement(code);
    this.rom.push(this.romRow(code, movement.sided ? 'RIGHT' : 'NONE', null, null));
    this.form.markAsDirty();
  }

  protected addMuscle(code: string): void {
    this.strength.push(this.strengthRow(code, this.muscle(code).sided ? 'RIGHT' : 'NONE', null));
    this.form.markAsDirty();
  }

  protected addTest(code: string): void {
    this.specialTests.push(this.testRow(code, this.test(code).sided ? 'RIGHT' : 'NONE', null));
    this.form.markAsDirty();
  }

  protected remove(array: FormArray, index: number): void {
    array.removeAt(index);
    this.form.markAsDirty();
  }

  protected save(): void {
    this.form.markAllAsTouched();
    if (this.form.invalid) {
      this.error.set('Revise los campos marcados: cada fila necesita su valor.');
      return;
    }
    const value = this.form.getRawValue();
    const examination: Examination = {
      assessedOn: value.assessedOn,
      findings: [...value.posture, ...value.palpation],
      postureNote: value.postureNote.trim() || null,
      palpationNote: value.palpationNote.trim() || null,
      rom: value.rom.map((r) => ({ ...r })),
      strength: value.strength.map((s) => ({ ...s, grade: s.grade! })),
      specialTests: value.specialTests.map((t) => ({ ...t, result: t.result! })),
      scales: (this.value()?.scales ?? []).map(({ scale, scoredOn, score }) => ({
        scale,
        scoredOn,
        score,
      })),
    };
    this.saving.set(true);
    this.error.set(null);
    this.api
      .saveExamination(this.treatmentId(), examination)
      .pipe(finalize(() => this.saving.set(false)))
      .subscribe({
        next: (saved) => {
          this.snackBar.open('Exploración guardada.', 'Cerrar', { duration: 4000 });
          this.saved.emit(saved);
        },
        error: (error: unknown) =>
          this.error.set(problemDetailMessage(error, 'No se pudo guardar la exploración.')),
      });
  }

  private byRegion<T extends { region: string }>(options: T[]): RegionGroup<T>[] {
    return this.catalog()
      .bodyRegions.map((region) => ({
        code: region.code,
        label: region.label,
        options: options.filter((option) => option.region === region.code),
      }))
      .filter((group) => group.options.length > 0);
  }

  private romRow(
    movement: string,
    side: Side,
    active: number | null,
    passive: number | null,
  ): RomRow {
    const degrees = [Validators.min(-90), Validators.max(200)];
    const row: RomRow = this.fb.group({
      movement: [movement],
      side: [side],
      activeDegrees: new FormControl<number | null>(active, degrees),
      passiveDegrees: new FormControl<number | null>(passive, degrees),
    });
    row.addValidators((group) => {
      const value = (group as RomRow).getRawValue();
      return value.activeDegrees === null && value.passiveDegrees === null ? { empty: true } : null;
    });
    return row;
  }

  private strengthRow(muscleGroup: string, side: Side, grade: number | null): StrengthRow {
    return this.fb.group({
      muscleGroup: [muscleGroup],
      side: [side],
      grade: new FormControl<number | null>(grade, Validators.required),
    });
  }

  private testRow(test: string, side: Side, result: string | null): TestRow {
    return this.fb.group({
      test: [test],
      side: [side],
      result: new FormControl<string | null>(result, Validators.required),
    });
  }

  private reset(examination: Examination | null): void {
    const groupOf = (code: string) =>
      this.catalog().findings.find((finding) => finding.code === code)?.group;
    const findings = examination?.findings ?? [];
    this.rom.clear();
    (examination?.rom ?? []).forEach((r) =>
      this.rom.push(this.romRow(r.movement, r.side, r.activeDegrees, r.passiveDegrees)),
    );
    this.strength.clear();
    (examination?.strength ?? []).forEach((s) =>
      this.strength.push(this.strengthRow(s.muscleGroup, s.side, s.grade)),
    );
    this.specialTests.clear();
    (examination?.specialTests ?? []).forEach((t) =>
      this.specialTests.push(this.testRow(t.test, t.side, t.result)),
    );
    this.form.patchValue({
      assessedOn: examination?.assessedOn ?? todayIso(),
      posture: findings.filter((code) => groupOf(code) === 'POSTURE'),
      postureNote: examination?.postureNote ?? '',
      palpation: findings.filter((code) => groupOf(code) === 'PALPATION'),
      palpationNote: examination?.palpationNote ?? '',
    });
    this.form.markAsPristine();
    this.form.markAsUntouched();
    this.error.set(null);
  }
}
