import { HttpErrorResponse } from '@angular/common/http';
import { Component, computed, DestroyRef, inject, signal } from '@angular/core';
import { takeUntilDestroyed } from '@angular/core/rxjs-interop';
import {
  AbstractControl,
  FormControl,
  FormGroup,
  NonNullableFormBuilder,
  ReactiveFormsModule,
  ValidationErrors,
  Validators,
} from '@angular/forms';
import { DatePipe } from '@angular/common';
import { MatButtonModule } from '@angular/material/button';
import { MatFormFieldModule } from '@angular/material/form-field';
import { MatIconModule } from '@angular/material/icon';
import { MatInputModule } from '@angular/material/input';
import { MatProgressSpinnerModule } from '@angular/material/progress-spinner';
import { MatSelectModule } from '@angular/material/select';
import { MatSnackBar } from '@angular/material/snack-bar';
import { AuthService } from '../../core/auth/auth-service';
import { Role } from '../../core/auth/role';
import { APP_LOCALE } from '../../core/locale';
import { problemDetailMessage } from '../../core/http/problem-detail';
import {
  AddressFields,
  AddressForm,
  addressValueOf,
  createAddressForm,
} from '../forms/address-fields';
import { phoneValidator } from '../forms/phone';
import { PhoneField } from '../forms/phone-field';
import { FormSection } from '../ui/form-section';
import { PageHeader } from '../ui/page-header';
import { StatusBadge } from '../ui/status-badge';
import { EMAIL_MESSAGES, EmailError, emailValidator, normalizeEmail } from '../validation/email';
import { OccupationField, occupationOtherValidator, occupationValidator } from './occupation-field';
import { Occupation } from './occupations';
import { PatientAddress } from './patient-api';
import { EDUCATION_LEVELS, ETHNIC_IDENTIFICATIONS, SEX_LABELS } from './patient-options';
import { ACCOUNT_STATUS_BADGES, PERSON_ROLE_LABELS } from './people-labels';
import { OwnPersonalData, OwnPersonalDataRequest, PersonalDataApi } from './personal-data-api';

type OwnDataForm = FormGroup<{
  phone: FormControl<string>;
  email: FormControl<string>;
  currentPassword: FormControl<string>;
  address: AddressForm;
  occupation: FormControl<Occupation | null>;
  occupationOther: FormControl<string>;
  educationLevel: FormControl<string>;
  ethnicSelfIdentification: FormControl<string>;
  religion: FormControl<string>;
}>;

/**
 * MEJ-20, "Mis datos": the authenticated person (patient or staff member) reviews and completes its own personal data
 * with the rules of the reception (MEJ-14). The phone, the email and the address, and for a patient the occupation, the
 * education level and the optional data, are editable; the identification, the names, the birth date, the sex, the
 * insurer, the role and the account are read only. A new email asks for the current password and must be confirmed
 * from the link sent to it (MEJ-02). Saving records the review even without changes. A blocked patient edits nothing.
 */
@Component({
  selector: 'app-my-personal-data-page',
  imports: [
    DatePipe,
    ReactiveFormsModule,
    MatButtonModule,
    MatFormFieldModule,
    MatIconModule,
    MatInputModule,
    MatProgressSpinnerModule,
    MatSelectModule,
    AddressFields,
    PhoneField,
    OccupationField,
    FormSection,
    PageHeader,
    StatusBadge,
  ],
  templateUrl: './my-personal-data-page.html',
  styleUrl: './my-personal-data-page.scss',
})
export class MyPersonalDataPage {
  private readonly api = inject(PersonalDataApi);
  private readonly fb = inject(NonNullableFormBuilder);
  private readonly snackBar = inject(MatSnackBar);
  private readonly destroyRef = inject(DestroyRef);
  private readonly role: Role | null = inject(AuthService).role();

  protected readonly locale = APP_LOCALE;
  protected readonly sexLabels = SEX_LABELS;
  protected readonly roleLabels = PERSON_ROLE_LABELS;
  protected readonly accountBadges = ACCOUNT_STATUS_BADGES;
  protected readonly educationLevels = EDUCATION_LEVELS;
  protected readonly ethnicIdentifications = ETHNIC_IDENTIFICATIONS;
  protected readonly emailMessages = EMAIL_MESSAGES;

  protected readonly data = signal<OwnPersonalData | null>(null);
  protected readonly loading = signal(true);
  protected readonly loadError = signal<string | null>(null);
  protected readonly saving = signal(false);
  protected readonly saveError = signal<string | null>(null);
  protected readonly form = signal<OwnDataForm | null>(null);
  /** The email typed differs from the stored one: the current password is asked for. */
  protected readonly emailChanged = signal(false);

  protected readonly isPatient = computed(() => this.data()?.kind === 'PATIENT');
  protected readonly blocked = computed(() => {
    const data = this.data();
    return data?.kind === 'PATIENT' ? data.editBlocked : null;
  });
  /** Who corrects a read-only field. */
  protected readonly correctionNote = computed(() =>
    this.isPatient()
      ? 'Si alguno de estos datos tiene un error, pida a la recepción de la clínica que lo corrija.'
      : 'Si alguno de estos datos tiene un error, pida a la dirección operativa que lo corrija.',
  );

  constructor() {
    this.load();
  }

  protected load(): void {
    if (!this.role) {
      return;
    }
    this.loading.set(true);
    this.loadError.set(null);
    this.api
      .get(this.role)
      .pipe(takeUntilDestroyed(this.destroyRef))
      .subscribe({
        next: (data) => {
          this.show(data);
          this.loading.set(false);
        },
        error: (error: HttpErrorResponse) => {
          this.loadError.set(problemDetailMessage(error, 'No se pudieron cargar sus datos.'));
          this.loading.set(false);
        },
      });
  }

  protected emailError(control: AbstractControl): string | null {
    if (control.hasError('required')) {
      return 'Ingrese su correo.';
    }
    const rule = control.getError('emailAddress') as EmailError | null;
    return rule ? this.emailMessages[rule] : null;
  }

  protected save(): void {
    const form = this.form();
    if (!form || !this.role || this.saving()) {
      return;
    }
    form.markAllAsTouched();
    if (form.invalid) {
      return;
    }
    const value = form.getRawValue();
    const request: OwnPersonalDataRequest = {
      phone: value.phone.trim(),
      email: normalizeEmail(value.email),
      address: addressValueOf(form.controls.address),
    };
    if (this.emailChanged()) {
      request.currentPassword = value.currentPassword;
    }
    if (this.isPatient()) {
      request.occupation = value.occupation;
      request.occupationOther = value.occupation === 'OTHER' ? value.occupationOther.trim() : null;
      request.educationLevel = value.educationLevel;
      request.ethnicSelfIdentification = value.ethnicSelfIdentification || null;
      request.religion = value.religion.trim() || null;
    }
    const emailChanged = this.emailChanged();
    this.saving.set(true);
    this.saveError.set(null);
    this.api
      .update(this.role, request)
      .pipe(takeUntilDestroyed(this.destroyRef))
      .subscribe({
        next: (data) => {
          this.saving.set(false);
          this.show(data);
          this.snackBar.open(
            emailChanged
              ? 'Datos guardados. Le enviamos un enlace al correo nuevo para confirmarlo.'
              : 'Sus datos quedaron revisados.',
            'Cerrar',
            { duration: 6000 },
          );
        },
        error: (error: HttpErrorResponse) => {
          this.saving.set(false);
          this.saveError.set(problemDetailMessage(error, 'No se pudieron guardar sus datos.'));
        },
      });
  }

  private show(data: OwnPersonalData): void {
    this.data.set(data);
    const form = this.buildForm(data);
    if (data.kind === 'PATIENT' && data.editBlocked) {
      form.disable();
    }
    this.emailChanged.set(false);
    this.form.set(form);
  }

  private buildForm(data: OwnPersonalData): OwnDataForm {
    const storedEmail = normalizeEmail(data.email);
    const patient = data.kind === 'PATIENT' ? data : null;
    const occupation = this.fb.control<Occupation | null>(patient?.occupation ?? null);
    const form: OwnDataForm = this.fb.group({
      phone: [data.phone ?? '', [Validators.required, phoneValidator]],
      email: [data.email ?? '', [Validators.required, emailValidator]],
      currentPassword: [
        '',
        [
          (control: AbstractControl): ValidationErrors | null =>
            this.emailChanged() && !control.value ? { required: true } : null,
        ],
      ],
      address: createAddressForm(addressOf(data.address)),
      occupation,
      occupationOther: [
        patient?.occupationOther ?? '',
        [occupationOtherValidator(() => occupation.value)],
      ],
      educationLevel: [patient?.educationLevel ?? ''],
      ethnicSelfIdentification: [patient?.ethnicSelfIdentification ?? ''],
      religion: [patient?.religion ?? '', Validators.maxLength(50)],
    });
    if (patient) {
      occupation.setValidators([Validators.required, occupationValidator]);
      form.controls.educationLevel.setValidators(Validators.required);
    }
    occupation.valueChanges
      .pipe(takeUntilDestroyed(this.destroyRef))
      .subscribe(() => form.controls.occupationOther.updateValueAndValidity());
    form.controls.email.valueChanges
      .pipe(takeUntilDestroyed(this.destroyRef))
      .subscribe((email) => {
        this.emailChanged.set(normalizeEmail(email) !== storedEmail);
        form.controls.currentPassword.updateValueAndValidity();
      });
    form.updateValueAndValidity();
    return form;
  }
}

function addressOf(address: PatientAddress | null) {
  if (!address) {
    return null;
  }
  return {
    provinceCode: address.provinceCode ?? '',
    cantonCode: address.cantonCode ?? '',
    parishCode: address.parishCode ?? '',
    mainStreet: address.mainStreet ?? '',
    streetNumber: address.streetNumber ?? '',
    crossStreet: address.crossStreet ?? '',
    reference: address.reference ?? '',
  };
}
