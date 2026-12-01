import { Component, computed, effect, inject, input, output, signal } from '@angular/core';
import { NonNullableFormBuilder, ReactiveFormsModule, Validators } from '@angular/forms';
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
import { Anamnesis, AssessmentApi, ClinicalCatalog, Factor } from './assessment-api';

const OTHER_AGGRAVATING = 'OTHER_AGGRAVATING';
const OTHER_RELIEVING = 'OTHER_RELIEVING';

/**
 * Tab "Anamnesis" of the assessment (MEJ-08): the chief complaint (short), the time since onset (number and unit), the
 * mechanism, the course, what aggravates and relieves the pain and its 24-hour pattern as chips ("Otro" opens a short
 * text), the irritability and the patient's expectations.
 */
@Component({
  selector: 'app-anamnesis-tab',
  imports: [
    ReactiveFormsModule,
    MatButtonModule,
    MatButtonToggleModule,
    MatChipsModule,
    MatFormFieldModule,
    MatIconModule,
    MatInputModule,
    MatSelectModule,
  ],
  templateUrl: './anamnesis-tab.html',
  styleUrl: './assessment-tab.scss',
})
export class AnamnesisTab {
  private readonly api = inject(AssessmentApi);
  private readonly snackBar = inject(MatSnackBar);
  private readonly fb = inject(NonNullableFormBuilder);

  readonly treatmentId = input.required<number>();
  readonly catalog = input.required<ClinicalCatalog>();
  readonly value = input.required<Anamnesis>();
  readonly editable = input(true);
  readonly saved = output<Anamnesis>();

  protected readonly form = this.fb.group({
    chiefComplaint: ['', [Validators.required, Validators.maxLength(200)]],
    onsetValue: [null as number | null, [Validators.min(1), Validators.max(999)]],
    onsetUnit: [null as string | null],
    mechanism: [null as string | null],
    mechanismOther: ['', Validators.maxLength(150)],
    course: [null as string | null],
    aggravating: [[] as string[]],
    aggravatingOther: ['', Validators.maxLength(150)],
    relieving: [[] as string[]],
    relievingOther: ['', Validators.maxLength(150)],
    pattern: [[] as string[]],
    irritability: [null as string | null],
    expectations: ['', Validators.maxLength(300)],
  });

  protected readonly saving = signal(false);
  protected readonly error = signal<string | null>(null);

  protected readonly aggravatingOptions = computed(() => this.factors('AGGRAVATING'));
  protected readonly relievingOptions = computed(() => this.factors('RELIEVING'));
  protected readonly patternOptions = computed(() => this.factors('DAILY_PATTERN'));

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

  protected otherSelected(group: 'aggravating' | 'relieving'): boolean {
    const code = group === 'aggravating' ? OTHER_AGGRAVATING : OTHER_RELIEVING;
    return this.form.controls[group].value.includes(code);
  }

  protected mechanismIsOther(): boolean {
    return this.form.controls.mechanism.value === 'OTHER';
  }

  protected save(): void {
    this.form.markAllAsTouched();
    const value = this.form.getRawValue();
    const onsetPartial = (value.onsetValue === null) !== (value.onsetUnit === null);
    if (this.form.invalid || onsetPartial) {
      this.error.set(
        onsetPartial
          ? 'Indique el tiempo de evolución con su número y su unidad.'
          : 'Revise los campos marcados.',
      );
      return;
    }
    const factors: Factor[] = [
      ...value.aggravating.map((code) => this.factor(code, value.aggravatingOther)),
      ...value.relieving.map((code) => this.factor(code, value.relievingOther)),
      ...value.pattern.map((code) => ({ factor: code, otherText: null })),
    ];
    const anamnesis: Anamnesis = {
      chiefComplaint: value.chiefComplaint.trim(),
      onsetValue: value.onsetValue,
      onsetUnit: value.onsetUnit,
      mechanism: value.mechanism,
      mechanismOther: value.mechanism === 'OTHER' ? value.mechanismOther.trim() || null : null,
      course: value.course,
      irritability: value.irritability,
      factors,
      expectations: value.expectations.trim() || null,
    };
    this.saving.set(true);
    this.error.set(null);
    this.api
      .saveAnamnesis(this.treatmentId(), anamnesis)
      .pipe(finalize(() => this.saving.set(false)))
      .subscribe({
        next: (saved) => {
          this.snackBar.open('Anamnesis guardada.', 'Cerrar', { duration: 4000 });
          this.saved.emit(saved);
        },
        error: (error: unknown) =>
          this.error.set(problemDetailMessage(error, 'No se pudo guardar la anamnesis.')),
      });
  }

  private factor(code: string, otherText: string): Factor {
    return {
      factor: code,
      otherText: code === OTHER_AGGRAVATING || code === OTHER_RELIEVING ? otherText.trim() : null,
    };
  }

  private factors(group: string) {
    return this.catalog().painFactors.filter((factor) => factor.group === group);
  }

  private reset(anamnesis: Anamnesis): void {
    const groupOf = (code: string) =>
      this.catalog().painFactors.find((factor) => factor.code === code)?.group;
    const codes = (group: string) =>
      anamnesis.factors.filter((f) => groupOf(f.factor) === group).map((f) => f.factor);
    const otherText = (code: string) =>
      anamnesis.factors.find((f) => f.factor === code)?.otherText ?? '';
    this.form.reset({
      chiefComplaint: anamnesis.chiefComplaint ?? '',
      onsetValue: anamnesis.onsetValue,
      onsetUnit: anamnesis.onsetUnit,
      mechanism: anamnesis.mechanism,
      mechanismOther: anamnesis.mechanismOther ?? '',
      course: anamnesis.course,
      aggravating: codes('AGGRAVATING'),
      aggravatingOther: otherText(OTHER_AGGRAVATING),
      relieving: codes('RELIEVING'),
      relievingOther: otherText(OTHER_RELIEVING),
      pattern: codes('DAILY_PATTERN'),
      irritability: anamnesis.irritability,
      expectations: anamnesis.expectations ?? '',
    });
    this.error.set(null);
  }
}
