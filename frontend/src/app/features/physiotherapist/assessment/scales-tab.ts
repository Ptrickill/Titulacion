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
import { MatFormFieldModule } from '@angular/material/form-field';
import { MatIconModule } from '@angular/material/icon';
import { MatInputModule } from '@angular/material/input';
import { MatSelectModule } from '@angular/material/select';
import { MatSnackBar } from '@angular/material/snack-bar';
import { finalize } from 'rxjs';
import { problemDetailMessage } from '../../../core/http/problem-detail';
import { DateField } from '../../../shared/forms/date-field';
import { StatusBadge } from '../../../shared/ui/status-badge';
import { AssessmentApi, ClinicalCatalog, Examination, ScaleOption } from './assessment-api';
import { ScaleScoreReading, scaleReading, todayIso } from './assessment-rules';

type ScaleRow = FormGroup<{
  scale: FormControl<string>;
  scoredOn: FormControl<string>;
  score: FormControl<number | null>;
}>;

/**
 * Tab "Escalas funcionales" of the assessment (MEJ-08): the scale, the day and the score, with its reading calculated
 * by the system (the band of Oswestry, NDI and Lysholm; the minimal important change of QuickDASH and LEFS). Only the
 * name, the range and the bands: the questionnaires are copyrighted and are applied on paper. Saved with the
 * physical examination of the initial assessment.
 */
@Component({
  selector: 'app-scales-tab',
  imports: [
    ReactiveFormsModule,
    MatButtonModule,
    MatFormFieldModule,
    MatIconModule,
    MatInputModule,
    MatSelectModule,
    DateField,
    StatusBadge,
  ],
  template: `
    <form class="tab-form" [formGroup]="form" (ngSubmit)="save()" novalidate>
      <section class="block">
        <h3 class="block-title">Escalas funcionales</h3>
        <p class="block-note">
          Registre solo el puntaje: el cuestionario se aplica con su texto oficial. La interpretación la
          calcula el sistema; los valores de referencia están por validar por la clínica.
        </p>
        <ul class="rows" formArrayName="scales">
          @for (row of scales.controls; track row; let i = $index) {
            @let sc = scale(row.controls.scale.value);
            <li class="row" [formGroupName]="i">
              <span class="row-title">
                {{ sc.label }}
                <span class="range">{{ sc.min }} a {{ sc.max }} {{ sc.unit }}</span>
              </span>
              <app-date-field class="date" [control]="row.controls.scoredOn" label="Fecha" />
              <mat-form-field appearance="fill" subscriptSizing="dynamic">
                <mat-label>Puntaje</mat-label>
                <input
                  matInput
                  type="number"
                  formControlName="score"
                  [min]="sc.min"
                  [max]="sc.max"
                  step="0.1"
                />
              </mat-form-field>
              @if (reading(row); as r) {
                <app-status-badge [label]="r.label" [tone]="r.tone" />
              }
              @if (editable()) {
                <button
                  mat-icon-button
                  type="button"
                  [attr.aria-label]="'Quitar ' + sc.label"
                  (click)="remove(i)"
                >
                  <mat-icon>delete</mat-icon>
                </button>
              }
            </li>
          } @empty {
            <li class="muted">Sin escalas registradas.</li>
          }
        </ul>
        @if (editable() && available().length > 0) {
          <div class="add-row">
            <mat-form-field appearance="outline" subscriptSizing="dynamic">
              <mat-label>Agregar escala</mat-label>
              <mat-select (selectionChange)="add($event.value); $event.source.writeValue(null)">
                @for (option of available(); track option.code) {
                  <mat-option [value]="option.code">{{ option.label }}</mat-option>
                }
              </mat-select>
            </mat-form-field>
          </div>
        }
      </section>
      @if (error(); as message) {
        <p class="error" role="alert"><mat-icon aria-hidden="true">error</mat-icon>{{ message }}</p>
      }
      @if (editable()) {
        <div class="actions">
          <button mat-flat-button type="submit" [disabled]="saving()">
            <mat-icon aria-hidden="true">save</mat-icon>
            {{ saving() ? 'Guardando…' : 'Guardar escalas' }}
          </button>
        </div>
      }
    </form>
  `,
  styleUrl: './assessment-tab.scss',
  styles: `
    .range {
      display: block;
      color: var(--re-text-muted);
      font-size: 12px;
      font-weight: 400;
    }
    .date {
      width: 170px;
    }
  `,
})
export class ScalesTab {
  private readonly api = inject(AssessmentApi);
  private readonly snackBar = inject(MatSnackBar);
  private readonly fb = inject(NonNullableFormBuilder);

  readonly treatmentId = input.required<number>();
  readonly catalog = input.required<ClinicalCatalog>();
  readonly value = input.required<Examination | null>();
  readonly editable = input(true);
  readonly saved = output<Examination>();

  protected readonly form = this.fb.group({ scales: this.fb.array<ScaleRow>([]) });
  protected readonly saving = signal(false);
  protected readonly error = signal<string | null>(null);
  private readonly chosen = signal<string[]>([]);
  /** Each scale once per assessment. */
  protected readonly available = computed(() =>
    this.catalog().scales.filter((scale) => !this.chosen().includes(scale.code)),
  );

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

  protected get scales(): FormArray<ScaleRow> {
    return this.form.controls.scales;
  }

  protected scale(code: string): ScaleOption {
    return this.catalog().scales.find((scale) => scale.code === code)!;
  }

  protected reading(row: ScaleRow): ScaleScoreReading | null {
    return scaleReading(this.scale(row.controls.scale.value), row.controls.score.value);
  }

  protected add(code: string): void {
    this.scales.push(this.row(code, todayIso(), null));
    this.syncChosen();
    this.form.markAsDirty();
  }

  protected remove(index: number): void {
    this.scales.removeAt(index);
    this.syncChosen();
    this.form.markAsDirty();
  }

  protected save(): void {
    this.form.markAllAsTouched();
    if (this.form.invalid) {
      this.error.set('Cada escala necesita su fecha y un puntaje dentro de su rango.');
      return;
    }
    const current = this.value();
    const examination: Examination = {
      assessedOn: current?.assessedOn ?? todayIso(),
      findings: current?.findings ?? [],
      postureNote: current?.postureNote ?? null,
      palpationNote: current?.palpationNote ?? null,
      rom: (current?.rom ?? []).map(({ movement, side, activeDegrees, passiveDegrees }) => ({
        movement,
        side,
        activeDegrees,
        passiveDegrees,
      })),
      strength: current?.strength ?? [],
      specialTests: current?.specialTests ?? [],
      scales: this.scales.getRawValue().map((s) => ({ ...s, score: s.score! })),
    };
    this.saving.set(true);
    this.error.set(null);
    this.api
      .saveExamination(this.treatmentId(), examination)
      .pipe(finalize(() => this.saving.set(false)))
      .subscribe({
        next: (saved) => {
          this.snackBar.open('Escalas guardadas.', 'Cerrar', { duration: 4000 });
          this.saved.emit(saved);
        },
        error: (error: unknown) =>
          this.error.set(problemDetailMessage(error, 'No se pudieron guardar las escalas.')),
      });
  }

  private row(scale: string, scoredOn: string, score: number | null): ScaleRow {
    const option = this.scale(scale);
    return this.fb.group({
      scale: [scale],
      scoredOn: [scoredOn, Validators.required],
      score: new FormControl<number | null>(score, [
        Validators.required,
        Validators.min(option.min),
        Validators.max(option.max),
      ]),
    });
  }

  private syncChosen(): void {
    this.chosen.set(this.scales.controls.map((row) => row.controls.scale.value));
  }

  private reset(examination: Examination | null): void {
    this.scales.clear();
    (examination?.scales ?? []).forEach((s) =>
      this.scales.push(this.row(s.scale, s.scoredOn, s.score)),
    );
    this.syncChosen();
    this.form.markAsPristine();
    this.form.markAsUntouched();
    this.error.set(null);
  }
}
