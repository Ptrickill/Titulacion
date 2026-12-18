import { Component, computed, input, signal } from '@angular/core';
import {
  AbstractControl,
  FormControl,
  ReactiveFormsModule,
  ValidationErrors,
  ValidatorFn,
} from '@angular/forms';
import { MatAutocompleteModule } from '@angular/material/autocomplete';
import { MatFormFieldModule } from '@angular/material/form-field';
import { MatInputModule } from '@angular/material/input';
import {
  filterOccupations,
  Occupation,
  OCCUPATION_MESSAGES,
  OCCUPATION_OTHER_MAX_LENGTH,
  OCCUPATION_OTHER_MIN_LENGTH,
  occupationLabel,
  OCCUPATIONS,
} from './occupations';

const CODES = new Set<string>(OCCUPATIONS.map((option) => option.code));

/** `{ occupation: true }` unless the value is a code of the list; empty values are left to `required`. */
export const occupationValidator: ValidatorFn = (
  control: AbstractControl,
): ValidationErrors | null => {
  const value = control.value as string | null;
  return value && !CODES.has(value) ? { occupation: true } : null;
};

/**
 * The text of "Otra": required from 2 to 60 characters when the occupation is OTHER (`{ other: true }`), ignored
 * otherwise. The occupation control is read when validating, so the form re-validates this one when it changes.
 */
export function occupationOtherValidator(occupation: () => string | null): ValidatorFn {
  return (control: AbstractControl): ValidationErrors | null => {
    if (occupation() !== 'OTHER') {
      return null;
    }
    const text = ((control.value as string | null) ?? '').trim().replace(/\s+/g, ' ');
    return text.length < OCCUPATION_OTHER_MIN_LENGTH || text.length > OCCUPATION_OTHER_MAX_LENGTH
      ? { other: true }
      : null;
  };
}

/**
 * Occupation of a patient (MEJ-14): an autocomplete over the closed list, grouped by ISCO-08 and searched without
 * accents, that only keeps a value chosen from the list (`requireSelection`). Choosing "Otra" asks "¿Cuál?" with a
 * short text. The occupation control holds the code (`occupationValidator`); the other one, the text
 * (`occupationOtherValidator`).
 */
@Component({
  selector: 'app-occupation-field',
  imports: [ReactiveFormsModule, MatFormFieldModule, MatInputModule, MatAutocompleteModule],
  template: `
    <mat-form-field appearance="fill" subscriptSizing="dynamic">
      <mat-label>Ocupación</mat-label>
      <input
        matInput
        id="occupation-field"
        [formControl]="code()"
        [matAutocomplete]="auto"
        autocomplete="off"
        placeholder="Escriba para buscar"
        (input)="search($event)"
        (focus)="query.set('')"
      />
      <mat-autocomplete
        #auto="matAutocomplete"
        requireSelection
        [displayWith]="display"
        (optionSelected)="query.set('')"
      >
        @for (entry of groups(); track entry.group.code) {
          <mat-optgroup [label]="entry.group.label">
            @for (option of entry.options; track option.code) {
              <mat-option [value]="option.code">{{ option.label }}</mat-option>
            }
          </mat-optgroup>
        } @empty {
          <mat-option value="OTHER">Otra (escríbala a continuación)</mat-option>
        }
      </mat-autocomplete>
      <mat-error>{{ messages.required }}</mat-error>
    </mat-form-field>
    @if (code().value === 'OTHER') {
      <mat-form-field appearance="fill" subscriptSizing="dynamic">
        <mat-label>¿Cuál?</mat-label>
        <input
          matInput
          id="occupation-other-field"
          [formControl]="other()"
          autocomplete="off"
          [attr.maxlength]="maxLength"
        />
        <mat-hint align="end">{{ other().value.length }}/{{ maxLength }}</mat-hint>
        <mat-error>{{ messages.other }}</mat-error>
      </mat-form-field>
    }
  `,
  styles: `
    :host {
      display: grid;
      gap: var(--re-space-3, 12px);
    }
    mat-form-field {
      width: 100%;
    }
  `,
})
export class OccupationField {
  readonly code = input.required<FormControl<Occupation | null>>();
  readonly other = input.required<FormControl<string>>();

  protected readonly messages = OCCUPATION_MESSAGES;
  protected readonly maxLength = OCCUPATION_OTHER_MAX_LENGTH;
  protected readonly query = signal('');
  protected readonly groups = computed(() => filterOccupations(this.query()));

  protected readonly display = (value: string | null): string =>
    value ? occupationLabel(value as Occupation) : '';

  protected search(event: Event): void {
    this.query.set((event.target as HTMLInputElement).value);
  }
}
