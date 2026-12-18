import { Component, computed, effect, inject, input, output, signal } from '@angular/core';
import { FormControl, FormRecord, ReactiveFormsModule } from '@angular/forms';
import { MatButtonModule } from '@angular/material/button';
import { MatButtonToggleModule } from '@angular/material/button-toggle';
import { MatIconModule } from '@angular/material/icon';
import { MatSnackBar } from '@angular/material/snack-bar';
import { finalize } from 'rxjs';
import { problemDetailMessage } from '../../../core/http/problem-detail';
import { AssessmentApi, ClinicalCatalog, FlagAnswer } from './assessment-api';

/**
 * Tab "Banderas" of the assessment (MEJ-08): each red and yellow flag answered Sí or No (a flag without an answer is
 * not evaluated). A red flag answered Sí suggests a medical referral in the header; the yellow ones are only for the
 * physiotherapist.
 */
@Component({
  selector: 'app-flags-tab',
  imports: [ReactiveFormsModule, MatButtonModule, MatButtonToggleModule, MatIconModule],
  template: `
    <form class="tab-form columns" [formGroup]="form" (ngSubmit)="save()" novalidate>
      @for (group of groups(); track group.code) {
        <section class="block" [attr.aria-labelledby]="'flags-' + group.code">
          <h3 class="block-title" [id]="'flags-' + group.code">{{ group.label }}</h3>
          <p class="block-note">{{ group.note }}</p>
          <ul class="rows">
            @for (flag of group.flags; track flag.code) {
              <li class="row" [class.positive]="form.controls[flag.code].value === true && group.code === 'RED'">
                <span class="row-title" [id]="'flag-' + flag.code">{{ flag.label }}</span>
                <mat-button-toggle-group
                  [formControlName]="flag.code"
                  [attr.aria-labelledby]="'flag-' + flag.code"
                  hideSingleSelectionIndicator
                >
                  <mat-button-toggle [value]="true">Sí</mat-button-toggle>
                  <mat-button-toggle [value]="false">No</mat-button-toggle>
                </mat-button-toggle-group>
              </li>
            }
          </ul>
        </section>
      }
      @if (error(); as message) {
        <p class="error" role="alert"><mat-icon aria-hidden="true">error</mat-icon>{{ message }}</p>
      }
      @if (editable()) {
        <div class="actions">
          <button mat-flat-button type="submit" [disabled]="saving()">
            <mat-icon aria-hidden="true">save</mat-icon>
            {{ saving() ? 'Guardando…' : 'Guardar banderas' }}
          </button>
        </div>
      }
    </form>
  `,
  styleUrl: './assessment-tab.scss',
  styles: `
    .row.positive {
      background: var(--re-danger-bg);
      outline: 1px solid var(--re-danger-border);
    }
    mat-button-toggle-group {
      --mat-standard-button-toggle-height: 32px;
    }
  `,
})
export class FlagsTab {
  private readonly api = inject(AssessmentApi);
  private readonly snackBar = inject(MatSnackBar);

  readonly treatmentId = input.required<number>();
  readonly catalog = input.required<ClinicalCatalog>();
  readonly value = input.required<FlagAnswer[]>();
  readonly editable = input(true);
  readonly saved = output<FlagAnswer[]>();

  protected readonly form = new FormRecord<FormControl<boolean | null>>({});
  protected readonly saving = signal(false);
  protected readonly error = signal<string | null>(null);

  protected readonly groups = computed(() => {
    const flags = this.catalog().flags;
    return [
      {
        code: 'RED',
        label: 'Banderas rojas',
        note: 'Una bandera roja en Sí sugiere la derivación médica.',
        flags: flags.filter((flag) => flag.group === 'RED'),
      },
      {
        code: 'YELLOW',
        label: 'Banderas amarillas',
        note: 'Factores psicosociales. Solo los ve el fisioterapeuta: nunca el portal ni la recepción.',
        flags: flags.filter((flag) => flag.group === 'YELLOW'),
      },
    ];
  });

  constructor() {
    effect(() => this.load(this.value()));
    effect(() => (this.editable() ? this.form.enable() : this.form.disable()));
  }

  private load(value: FlagAnswer[]): void {
    {
      const answers = new Map(value.map((answer) => [answer.flag, answer.positive]));
      for (const flag of this.catalog().flags) {
        const value = answers.get(flag.code) ?? null;
        if (this.form.contains(flag.code)) {
          this.form.controls[flag.code].setValue(value);
        } else {
          this.form.addControl(flag.code, new FormControl<boolean | null>(value));
        }
      }
      this.form.markAsPristine();
    }
  }

  dirty(): boolean {
    return this.form.dirty;
  }

  /** Drops the changes not saved. */
  discard(): void {
    this.load(this.value());
  }

  protected save(): void {
    const flags: FlagAnswer[] = Object.entries(this.form.getRawValue())
      .filter(([, positive]) => positive !== null)
      .map(([flag, positive]) => ({ flag, positive: positive as boolean }));
    this.saving.set(true);
    this.error.set(null);
    this.api
      .saveFlags(this.treatmentId(), flags)
      .pipe(finalize(() => this.saving.set(false)))
      .subscribe({
        next: (saved) => {
          this.snackBar.open('Banderas guardadas.', 'Cerrar', { duration: 4000 });
          this.saved.emit(saved);
        },
        error: (error: unknown) =>
          this.error.set(problemDetailMessage(error, 'No se pudieron guardar las banderas.')),
      });
  }
}
