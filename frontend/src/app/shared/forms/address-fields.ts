import { Component, computed, DestroyRef, inject, input, OnInit, signal } from '@angular/core';
import { takeUntilDestroyed } from '@angular/core/rxjs-interop';
import {
  AbstractControl,
  FormControl,
  FormGroup,
  ReactiveFormsModule,
  ValidationErrors,
  ValidatorFn,
  Validators,
} from '@angular/forms';
import { MatButtonModule } from '@angular/material/button';
import { MatFormFieldModule } from '@angular/material/form-field';
import { MatIconModule } from '@angular/material/icon';
import { MatInputModule } from '@angular/material/input';
import { MatSelectModule } from '@angular/material/select';
import { startWith } from 'rxjs';
import { AddressValue, LocationCatalog, LocationCatalogApi } from './location-catalog';

/** Controls of a structured address (MEJ-03). The number is the only optional part. */
export type AddressForm = FormGroup<{
  provinceCode: FormControl<string>;
  cantonCode: FormControl<string>;
  parishCode: FormControl<string>;
  mainStreet: FormControl<string>;
  streetNumber: FormControl<string>;
  crossStreet: FormControl<string>;
  reference: FormControl<string>;
}>;

/** Limits of the address parts (MEJ-14), the same as the backend's PostalAddress. */
export const ADDRESS_LIMITS = {
  street: { min: 3, max: 100 },
  number: { max: 15 },
  reference: { min: 2, max: 100 },
} as const;

/** Spanish messages of the address rules, the same as the API's. */
export const ADDRESS_MESSAGES = {
  street: 'Escriba entre 3 y 100 caracteres.',
  number: 'Use letras, dígitos, guion o barra (por ejemplo N12-34 o S/N).',
  numberLength: 'Escriba hasta 15 caracteres.',
  reference: 'Escriba entre 2 y 100 caracteres.',
} as const;

const STREET_NUMBER = /^[\p{Script=Latin}0-9/ -]+$/u;

/** `{ length: true }` when the trimmed text is outside [min, max]; empty values are left to `required`. */
export function trimmedLengthValidator(min: number, max: number): ValidatorFn {
  return (control: AbstractControl): ValidationErrors | null => {
    const text = ((control.value as string | null) ?? '').trim();
    return text && (text.length < min || text.length > max) ? { length: true } : null;
  };
}

/** The number of the house (optional): up to 15 letters, digits, hyphens, slashes or spaces ("N12-34", "S/N"). */
export const streetNumberValidator: ValidatorFn = (
  control: AbstractControl,
): ValidationErrors | null => {
  const text = ((control.value as string | null) ?? '').trim();
  if (!text) {
    return null;
  }
  if (text.length > ADDRESS_LIMITS.number.max) {
    return { numberLength: true };
  }
  return STREET_NUMBER.test(text) ? null : { streetNumber: true };
};

export function createAddressForm(value?: Partial<AddressValue> | null): AddressForm {
  const text = (initial: string | null | undefined, validators: ValidatorFn[]) =>
    new FormControl(initial ?? '', { nonNullable: true, validators });
  const street = trimmedLengthValidator(ADDRESS_LIMITS.street.min, ADDRESS_LIMITS.street.max);
  return new FormGroup({
    provinceCode: text(value?.provinceCode, [Validators.required]),
    cantonCode: text(value?.cantonCode, [Validators.required]),
    parishCode: text(value?.parishCode, [Validators.required]),
    mainStreet: text(value?.mainStreet, [Validators.required, street]),
    streetNumber: text(value?.streetNumber, [streetNumberValidator]),
    crossStreet: text(value?.crossStreet, [Validators.required, street]),
    reference: text(value?.reference, [
      Validators.required,
      trimmedLengthValidator(ADDRESS_LIMITS.reference.min, ADDRESS_LIMITS.reference.max),
    ]),
  });
}

/** The address as the API takes it: trimmed text and a blank number as null. */
export function addressValueOf(form: AddressForm): AddressValue {
  const value = form.getRawValue();
  return {
    provinceCode: value.provinceCode,
    cantonCode: value.cantonCode,
    parishCode: value.parishCode,
    mainStreet: value.mainStreet.trim(),
    streetNumber: value.streetNumber.trim() || null,
    crossStreet: value.crossStreet.trim(),
    reference: value.reference.trim(),
  };
}

/**
 * Structured address (MEJ-03): province, canton and parish in dependent lists from INEC's catalog
 * (GET /api/catalogs/locations, cached), then the main street, the number (optional), the cross street and a
 * reference. Choosing another province clears the canton and the parish; another canton clears the parish.
 */
@Component({
  selector: 'app-address-fields',
  imports: [
    ReactiveFormsModule,
    MatFormFieldModule,
    MatInputModule,
    MatSelectModule,
    MatButtonModule,
    MatIconModule,
  ],
  templateUrl: './address-fields.html',
  styleUrl: './address-fields.scss',
})
export class AddressFields implements OnInit {
  private readonly api = inject(LocationCatalogApi);
  private readonly destroyRef = inject(DestroyRef);

  readonly group = input.required<AddressForm>();
  protected readonly limits = ADDRESS_LIMITS;
  protected readonly messages = ADDRESS_MESSAGES;

  protected readonly catalog = signal<LocationCatalog | null>(null);
  protected readonly loadError = signal(false);
  private readonly provinceCode = signal('');
  private readonly cantonCode = signal('');

  protected readonly provinces = computed(() => this.catalog()?.provinces ?? []);
  protected readonly cantons = computed(
    () => this.provinces().find((p) => p.code === this.provinceCode())?.cantons ?? [],
  );
  protected readonly parishes = computed(
    () => this.cantons().find((c) => c.code === this.cantonCode())?.parishes ?? [],
  );

  ngOnInit(): void {
    const { provinceCode, cantonCode, parishCode } = this.group().controls;
    provinceCode.valueChanges
      .pipe(startWith(provinceCode.value), takeUntilDestroyed(this.destroyRef))
      .subscribe((code) => {
        if (code !== this.provinceCode() && this.provinceCode() !== '') {
          cantonCode.setValue('');
          parishCode.setValue('');
        }
        this.provinceCode.set(code);
      });
    cantonCode.valueChanges
      .pipe(startWith(cantonCode.value), takeUntilDestroyed(this.destroyRef))
      .subscribe((code) => {
        if (code !== this.cantonCode() && this.cantonCode() !== '' && code !== '') {
          parishCode.setValue('');
        }
        this.cantonCode.set(code);
      });
    this.load();
  }

  protected load(): void {
    this.loadError.set(false);
    this.api
      .catalog()
      .pipe(takeUntilDestroyed(this.destroyRef))
      .subscribe({
        next: (catalog) => this.catalog.set(catalog),
        error: () => this.loadError.set(true),
      });
  }
}
