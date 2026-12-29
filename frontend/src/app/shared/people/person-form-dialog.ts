import { HttpErrorResponse } from '@angular/common/http';
import { Component, computed, DestroyRef, inject, signal, viewChild } from '@angular/core';
import { takeUntilDestroyed, toSignal } from '@angular/core/rxjs-interop';
import {
  AbstractControl,
  AsyncValidatorFn,
  FormGroup,
  NonNullableFormBuilder,
  ReactiveFormsModule,
  ValidationErrors,
  ValidatorFn,
  Validators,
} from '@angular/forms';
import { MatButtonModule } from '@angular/material/button';
import { MatButtonToggleModule } from '@angular/material/button-toggle';
import {
  MAT_DIALOG_DATA,
  MatDialog,
  MatDialogModule,
  MatDialogRef,
} from '@angular/material/dialog';
import { MatExpansionModule } from '@angular/material/expansion';
import { MatFormFieldModule } from '@angular/material/form-field';
import { MatIconModule } from '@angular/material/icon';
import { MatInputModule } from '@angular/material/input';
import { MatProgressSpinnerModule } from '@angular/material/progress-spinner';
import { MatSelectModule } from '@angular/material/select';
import { MatStepper, MatStepperModule } from '@angular/material/stepper';
import { STEPPER_GLOBAL_OPTIONS } from '@angular/cdk/stepper';
import { RouterLink } from '@angular/router';
import {
  catchError,
  filter,
  finalize,
  map,
  merge,
  Observable,
  of,
  startWith,
  switchMap,
  take,
  takeUntil,
  timer,
} from 'rxjs';
import { problemDetailMessage } from '../../core/http/problem-detail';
import { RELATIONSHIP_LABELS, RELATIONSHIPS } from '../legal/privacy-labels';
import { AddressFields, addressValueOf, createAddressForm } from '../forms/address-fields';
import { DateField } from '../forms/date-field';
import { formatIsoDate } from '../forms/ec-date-adapter';
import { formatAddress, LocationCatalogApi } from '../forms/location-catalog';
import { phoneValidator } from '../forms/phone';
import { PhoneField } from '../forms/phone-field';
import { YesNoToggle } from '../forms/yes-no-toggle';
import { AllowedCharsDirective } from '../forms/allowed-chars';
import { nameCase } from '../text/name-case';
import {
  ADMISSION_MESSAGES,
  ADMISSION_WINDOW_DAYS,
  admissionDateValidator,
  daysBefore,
} from '../validation/admission-date';
import {
  ageLimitsValidator,
  PATIENT_MIN_AGE,
  STAFF_MIN_AGE,
  STAFF_TOO_YOUNG_MESSAGE,
  TOO_OLD_MESSAGE,
} from '../validation/birth-date';
import { EMAIL_MESSAGES, EmailError, emailValidator, normalizeEmail } from '../validation/email';
import {
  PERSON_NAME_MESSAGES,
  PersonNameError,
  personNameValidator,
} from '../validation/person-name';
import {
  NATIONAL_ID_MESSAGES,
  NationalIdError,
  nationalIdValidator,
} from '../validation/national-id';
import {
  normalizePassportNumber,
  PASSPORT_MESSAGES,
  PASSPORT_NUMBER_MAX_LENGTH,
  passportCountryValidator,
  passportNumberValidator,
} from '../validation/identification';
import { countryName, PASSPORT_COUNTRIES } from './countries';
import { ageOn, formatAge, todayIsoDate } from './patient-age';
import {
  EXISTING_PATIENT_ID,
  IdentificationRequest,
  IdentificationType,
  LegalRepresentativeRequest,
  Patient,
  PatientAddress,
  PatientApi,
  RepresentativeRelationship,
  Sex,
  UpdatePatientRequest,
} from './patient-api';
import { EDUCATION_LEVELS, ETHNIC_IDENTIFICATIONS, SEX_LABELS, SEXES } from './patient-options';
import { HealthInsurerField, healthInsurerOtherValidator } from './health-insurer-field';
import {
  collapseInsurerText,
  HealthInsurer,
  healthInsurerLabel,
  HealthPlanType,
  needsPlanType,
} from './health-insurers';
import { OccupationField, occupationOtherValidator, occupationValidator } from './occupation-field';
import { Occupation, occupationLabel } from './occupations';
import {
  CONFLICT_FIELD,
  EXISTING_STAFF_ID,
  PeopleApi,
  PersonAccount,
  personLink,
  PersonMatch,
  PersonType,
  StaffRole,
} from './people-api';
import { PERSON_ROLE_LABELS } from './people-labels';
import { PersonKindStep } from './person-kind-step';
import { Staff, StaffApi, UpdateStaffRequest } from './staff-api';

/** The backend requires a birth date before today and, for a patient, not after the admission date. */
function validBirthDate(today: string): ValidatorFn {
  return (control: AbstractControl): ValidationErrors | null => {
    const value = control.value as string;
    if (!value) {
      return null;
    }
    if (value >= today) {
      return { notPast: true };
    }
    const admission = control.root.get('admission.admissionDate')?.value as string | undefined;
    return admission && value > admission ? { afterAdmission: true } : null;
  };
}

/** The role is required only for a staff member. */
const roleRequiredForStaff: ValidatorFn = (group: AbstractControl): ValidationErrors | null =>
  group.get('type')?.value === 'STAFF' && !group.get('role')?.value ? { roleRequired: true } : null;

/**
 * With a patient or a staff member the dialog edits its data; without one it registers a new person of the given
 * type (MEJ-05): a patient for the reception, a staff member (step 0 chooses its role) for the operations director.
 */
export type PersonFormDialogData = { patient: Patient } | { staff: Staff } | { type: PersonType };

/** What the dialog saved. */
export type PersonFormResult =
  { type: 'PATIENT'; patient: Patient } | { type: 'STAFF'; staff: Staff };

/** A registered person that already has the typed national ID or email. */
interface ExistingRecord {
  type: PersonType;
  id: number;
  name: string;
}

type StepKey = 'kind' | 'identification' | 'personal' | 'admission' | 'review';

/**
 * MEJ-16 (LOPDP, art. 21): from 15 years old a patient gives its own consent; younger, its legal representative
 * gives it, so the registration asks for the representative.
 */
export const CONSENT_AGE = 15;

/**
 * "Registrar paciente" of the reception and "Registrar personal" of the operations director (HU-05, MEJ-03, MEJ-02,
 * MEJ-05): a linear stepper, never clinical data.
 *
 * 0. Rol (only when registering staff): the role of the new account.
 * 1. Identificación: the national ID first, validated while typing. A national ID that a patient or a staff member
 *    already has shows the notice here (GET /api/people/matches), with the link to that record only when it belongs
 *    to the same side (the reception never opens a staff record, nor the director a patient's). Patients also see
 *    their medical record number live. MEJ-15: a patient may be identified by a passport instead (country of the ISO
 *    list and number), checked the same way; its record number (EXT and a sequence) is assigned when registering.
 * 2. Datos personales y contacto: names, birth date with the age, sex, phone, email and the structured address.
 *    The email is checked too: a staff member's email must be unique; a patient may share one with other patients
 *    (only a warning), never with the staff.
 * 3. Datos de admisión (patients only): admission date, occupation, education, insurance (with its private insurer,
 *    MEJ-17), the optional data and, under 15, the legal representative (MEJ-16; its identification is only checked
 *    in format).
 * 4. Revisión: every value with "Editar" per section, and "Registrar". A staff member is registered with its account,
 *    and its owner receives the activation link (MEJ-01). MEJ-16: the reception marks no consent; a patient with
 *    email receives the code to accept it, and one without email signs it on paper from its record.
 *
 * Editing uses the same steps without step 0, not linear. A national ID never changes once registered; a staff
 * record still to be completed receives it here, and a patient with a passport may renew it or register its national
 * ID once (MEJ-15). Changing the email of a person with an account explains what the
 * account will do. Errors show only after a field is touched or "Siguiente" is pressed.
 */
@Component({
  selector: 'app-person-form-dialog',
  imports: [
    ReactiveFormsModule,
    RouterLink,
    MatDialogModule,
    MatStepperModule,
    MatExpansionModule,
    MatFormFieldModule,
    MatInputModule,
    MatSelectModule,
    MatButtonModule,
    MatButtonToggleModule,
    MatIconModule,
    MatProgressSpinnerModule,
    AddressFields,
    DateField,
    PhoneField,
    YesNoToggle,
    PersonKindStep,
    OccupationField,
    HealthInsurerField,
    AllowedCharsDirective,
  ],
  providers: [{ provide: STEPPER_GLOBAL_OPTIONS, useValue: { showError: true } }],
  templateUrl: './person-form-dialog.html',
  styleUrls: ['./person-form-dialog.scss', './person-form-review.scss'],
})
export class PersonFormDialog {
  private readonly patientApi = inject(PatientApi);
  private readonly staffApi = inject(StaffApi);
  private readonly peopleApi = inject(PeopleApi);
  private readonly dialogRef =
    inject<MatDialogRef<PersonFormDialog, PersonFormResult>>(MatDialogRef);
  private readonly fb = inject(NonNullableFormBuilder);
  private readonly data = inject<PersonFormDialogData | null>(MAT_DIALOG_DATA, { optional: true });

  /** The patient or the staff member being edited; both undefined when registering. */
  protected readonly patient = this.data && 'patient' in this.data ? this.data.patient : undefined;
  protected readonly staff = this.data && 'staff' in this.data ? this.data.staff : undefined;
  protected readonly editing = this.patient !== undefined || this.staff !== undefined;
  /** The account of the person being edited, if any. */
  private readonly account: PersonAccount | null =
    this.patient?.portalAccount ?? this.staff?.account ?? null;
  private readonly originalEmail = normalizeEmail(this.patient?.email ?? this.staff?.email);

  protected readonly today = todayIsoDate();
  protected readonly ageMessages = {
    tooOld: TOO_OLD_MESSAGE,
    tooYoung: STAFF_TOO_YOUNG_MESSAGE,
  };
  protected readonly admissionMessages = ADMISSION_MESSAGES;
  /**
   * MEJ-14: the admission date of a new patient goes back at most 5 days; a changed one of a registered patient, at
   * most 5 days before the day it was registered (its unchanged date is always kept).
   */
  private readonly registeredOn = this.patient ? isoDateOf(this.patient.createdAt) : null;
  protected readonly admissionMin = daysBefore(this.registeredOn ?? this.today, ADMISSION_WINDOW_DAYS);
  protected readonly admissionMax = this.registeredOn ?? this.today;
  protected readonly sexes = SEXES;
  protected readonly sexLabels = SEX_LABELS;
  protected readonly educationLevels = EDUCATION_LEVELS;
  protected readonly ethnicIdentifications = ETHNIC_IDENTIFICATIONS;
  protected readonly roleLabels = PERSON_ROLE_LABELS;

  private readonly stepper = viewChild.required<MatStepper>('stepper');
  protected readonly catalog = toSignal(
    inject(LocationCatalogApi)
      .catalog()
      .pipe(catchError(() => of(null))),
    { initialValue: null },
  );

  protected readonly kind = this.fb.group(
    {
      type: this.fb.control<PersonType | null>(
        this.patient
          ? 'PATIENT'
          : this.staff
            ? 'STAFF'
            : this.data && 'type' in this.data
              ? this.data.type
              : null,
        Validators.required,
      ),
      role: this.fb.control<StaffRole | null>(this.staff?.role ?? null),
    },
    { validators: roleRequiredForStaff },
  );

  /** A national ID that is already registered, found while typing it in step 1. */
  protected readonly existingRecord = signal<ExistingRecord | null>(null);
  protected readonly checkingNationalId = signal(false);
  /** A staff member (or, for the staff, anyone) that already has the typed email. */
  protected readonly emailOwner = signal<ExistingRecord | null>(null);
  /** Other patients with the typed email: a patient may share one, so it is only a warning. */
  protected readonly sharedEmailPatients = signal<string[]>([]);

  /**
   * A registered national ID never changes; a staff record still to be completed receives one, and so does a patient
   * identified by a passport (MEJ-15), once.
   */
  private readonly nationalIdLocked =
    (this.patient !== undefined && this.patient.identificationType !== 'PASSPORT') ||
    (this.staff !== undefined && this.staff.nationalId !== null);
  /** MEJ-15: whether the identification of a patient can still change (the national ID of a patient never does). */
  protected readonly identificationEditable = !this.nationalIdLocked;
  protected readonly countries = PASSPORT_COUNTRIES;
  protected readonly passportMessages = PASSPORT_MESSAGES;
  protected readonly passportMaxLength = PASSPORT_NUMBER_MAX_LENGTH;

  protected readonly identification = this.fb.group({
    /** MEJ-15: only a patient chooses; the staff always has a national ID. */
    identificationType: this.fb.control<IdentificationType>('NATIONAL_ID'),
    nationalId: this.fb.control('', {
      validators: [Validators.required, nationalIdValidator],
      asyncValidators: this.nationalIdLocked ? [] : [this.notRegistered()],
    }),
    passportCountry: this.fb.control<string | null>(null, [
      Validators.required,
      passportCountryValidator,
    ]),
    passportNumber: this.fb.control('', {
      validators: [Validators.required, passportNumberValidator],
      asyncValidators: [this.passportAvailable()],
    }),
  });
  protected readonly checkingPassport = signal(false);

  protected readonly personal = this.fb.group({
    firstName: ['', [Validators.required, personNameValidator]],
    lastName: ['', [Validators.required, personNameValidator]],
    birthDate: [
      '',
      [
        Validators.required,
        validBirthDate(this.today),
        ageLimitsValidator(this.today, () => (this.isStaff() ? STAFF_MIN_AGE : PATIENT_MIN_AGE)),
      ],
    ],
    sex: [null as Sex | null, Validators.required],
    phone: ['', [Validators.required, phoneValidator]],
    email: this.fb.control('', {
      validators: [this.emailRequirement(), emailValidator],
      asyncValidators: [this.emailAvailable()],
    }),
    address: createAddressForm(addressOf(this.patient?.address ?? this.staff?.address)),
  });

  /** MEJ-14: a code of the list; "¿Cuál?" (occupationOther) reads it to know whether it is required. */
  private readonly occupation = this.fb.control<Occupation | null>(null, [
    Validators.required,
    occupationValidator,
  ]);

  protected readonly admission = this.fb.group({
    admissionDate: [
      this.today,
      [
        Validators.required,
        admissionDateValidator(
          this.today,
          this.patient && this.registeredOn
            ? { registeredOn: this.registeredOn, original: this.patient.admissionDate }
            : undefined,
        ),
      ],
    ],
    occupation: this.occupation,
    occupationOther: ['', [occupationOtherValidator(() => this.occupation.value)]],
    educationLevel: ['', Validators.required],
    hasHealthInsurance: this.fb.control<boolean | null>(null, Validators.required),
    /** MEJ-17: enabled only with health insurance; "¿Cuál?" only with OTHER and the plan only with BMI. */
    healthInsurer: this.fb.control<HealthInsurer | null>(null, Validators.required),
    healthInsurerOther: ['', [Validators.required, healthInsurerOtherValidator]],
    healthPlanType: this.fb.control<HealthPlanType | null>(null, Validators.required),
    ethnicSelfIdentification: [''],
    religion: ['', Validators.maxLength(50)],
    /** MEJ-16: enabled only for a patient under 15. */
    representative: this.fb.group({
      firstName: ['', [Validators.required, personNameValidator]],
      lastName: ['', [Validators.required, personNameValidator]],
      identificationType: this.fb.control<IdentificationType>('NATIONAL_ID'),
      nationalId: ['', [Validators.required, nationalIdValidator]],
      passportCountry: this.fb.control<string | null>(null, [
        Validators.required,
        passportCountryValidator,
      ]),
      passportNumber: ['', [Validators.required, passportNumberValidator]],
      relationship: this.fb.control<RepresentativeRelationship | null>(null, Validators.required),
    }),
  });
  protected readonly representative = this.admission.controls.representative;
  protected readonly relationships = RELATIONSHIPS;
  protected readonly relationshipLabels = RELATIONSHIP_LABELS;

  /** Root of every step, so the birth date can compare itself with the admission date. */
  protected readonly form = this.fb.group({
    kind: this.kind,
    identification: this.identification,
    personal: this.personal,
    admission: this.admission,
  });

  protected readonly submitting = signal(false);
  /** RHE-61: "Siguiente" was pressed while the step was being checked. */
  protected readonly advancing = signal(false);
  private readonly destroyRef = inject(DestroyRef);
  protected readonly errorMessage = signal<string | null>(null);
  protected readonly selectedIndex = signal(0);

  private readonly value = toSignal(this.form.valueChanges.pipe(startWith(null)), {
    initialValue: null,
  });

  protected readonly type = computed<PersonType | null>(() => {
    this.value();
    return this.kind.controls.type.value;
  });
  protected readonly isStaff = computed(() => this.type() === 'STAFF');

  /** Steps in order: the role only when registering staff, and the admission only for patients. */
  protected readonly steps = computed<StepKey[]>(() => [
    ...(this.editing || !this.isStaff() ? [] : (['kind'] as StepKey[])),
    'identification',
    'personal',
    ...(this.isStaff() ? [] : (['admission'] as StepKey[])),
    'review',
  ]);

  protected readonly subtitle = computed(() => {
    const type = this.type();
    if (type === 'PATIENT') {
      return 'Paciente';
    }
    if (type === 'STAFF') {
      this.value();
      const role = this.kind.controls.role.value;
      return role ? `Personal · ${this.roleLabels[role]}` : 'Personal';
    }
    return '';
  });

  protected readonly title = computed(() => {
    const what = this.isStaff() ? 'personal' : 'paciente';
    return this.editing ? `Editar ${what}` : `Registrar ${what}`;
  });

  /** MEJ-15: the patient is identified by a passport. */
  protected readonly isPassport = computed(() => {
    this.value();
    return !this.isStaff() && this.identification.controls.identificationType.value === 'PASSPORT';
  });

  /**
   * The medical record number is the national ID, or EXT and a sequence for a passport (MEJ-15); the server assigns
   * it (patients only) and it never changes.
   */
  protected readonly medicalRecordNumber = computed(() => {
    this.value();
    if (this.patient) {
      return this.patient.medicalRecordNumber;
    }
    return this.isPassport() ? '' : this.identification.getRawValue().nationalId.trim();
  });

  /** MEJ-15: a patient with a passport that registers its national ID can never go back to the passport. */
  protected readonly switchesToNationalId = computed(() => {
    this.value();
    return (
      this.patient?.identificationType === 'PASSPORT' &&
      this.identification.controls.identificationType.value === 'NATIONAL_ID'
    );
  });

  protected readonly age = computed(() => {
    this.value();
    return formatAge(ageOn(this.personal.controls.birthDate.value, this.today));
  });

  /** MEJ-16: a patient under 15 needs its legal representative. */
  protected readonly needsRepresentative = computed(() => {
    this.value();
    return this.underConsentAge();
  });

  /** What the account of the person will do with a new email, or null when nothing changes. */
  protected readonly emailChangeNotice = computed(() => {
    this.value();
    const email = normalizeEmail(this.personal.controls.email.value);
    if (!this.account || !email || email === this.originalEmail) {
      return null;
    }
    switch (this.account.status) {
      case 'PENDING_ACTIVATION':
        return 'La cuenta aún no se activó: el enlace de activación se enviará al nuevo correo y el anterior dejará de servir.';
      case 'INACTIVE':
        return 'La cuenta está desactivada: actívela desde la columna Cuenta o desde la ficha antes de cambiar el correo.';
      default:
        return 'Se enviará un enlace de confirmación al nuevo correo y un aviso al correo anterior. Hasta que se confirme, la cuenta seguirá ingresando con el correo actual y la misma contraseña.';
    }
  });

  /** Every value as it will be saved, for the review step. */
  protected readonly review = computed(() => {
    this.value();
    const personal = this.personal.getRawValue();
    const admission = this.admission.getRawValue();
    const role = this.kind.controls.role.value;
    const identification = this.identification.getRawValue();
    return {
      nationalId: identification.nationalId.trim(),
      passport: `${countryName(identification.passportCountry)} ${normalizePassportNumber(identification.passportNumber)}`,
      medicalRecordNumber:
        this.medicalRecordNumber() || 'EXT y un número correlativo, al registrar',
      role: role ? this.roleLabels[role] : '',
      firstName: nameCase(personal.firstName),
      lastName: nameCase(personal.lastName),
      birthDate: formatIsoDate(personal.birthDate),
      age: formatAge(ageOn(personal.birthDate, this.today)),
      sex: personal.sex ? this.sexLabels[personal.sex] : '',
      phone: personal.phone.trim(),
      email: normalizeEmail(personal.email),
      address: formatAddress(this.catalog(), addressValueOf(this.personal.controls.address)),
      admissionDate: formatIsoDate(admission.admissionDate),
      occupation:
        admission.occupation === 'OTHER'
          ? collapse(admission.occupationOther)
          : admission.occupation
            ? occupationLabel(admission.occupation)
            : '',
      educationLevel: admission.educationLevel,
      hasHealthInsurance:
        admission.hasHealthInsurance === null ? '' : admission.hasHealthInsurance ? 'Sí' : 'No',
      healthInsurer: this.insurerName(),
      ethnicSelfIdentification: admission.ethnicSelfIdentification || 'No indicada',
      religion: admission.religion.trim() || 'No indicada',
      representative: this.representativeSummary(),
    };
  });

  constructor() {
    this.admission.controls.admissionDate.valueChanges.subscribe(() =>
      this.personal.controls.birthDate.updateValueAndValidity({ emitEvent: false }),
    );
    // Another type of person: the email rules change (a patient may share one or have none), so check it again, and
    // so does the minimum age (18 for the staff)
    this.kind.controls.type.valueChanges.subscribe(() => {
      this.personal.controls.email.updateValueAndValidity();
      this.personal.controls.birthDate.updateValueAndValidity({ emitEvent: false });
      this.applyIdentificationType();
      this.applyRepresentative();
    });
    // MEJ-16: the representative is asked only under 15
    this.personal.controls.birthDate.valueChanges.subscribe(() => this.applyRepresentative());
    this.representative.controls.identificationType.valueChanges.subscribe(() =>
      this.applyRepresentative(),
    );
    // MEJ-15: the fields of the other identification are disabled, so they neither validate nor block the step
    this.identification.controls.identificationType.valueChanges.subscribe(() =>
      this.applyIdentificationType(),
    );
    // Another country is another passport: check the number again
    this.identification.controls.passportCountry.valueChanges.subscribe(() => {
      if (this.identification.controls.passportNumber.value) {
        this.identification.controls.passportNumber.updateValueAndValidity();
      }
    });
    // "¿Cuál?" only goes with "Otra": another occupation clears it
    this.admission.controls.occupation.valueChanges.subscribe((occupation) => {
      if (occupation !== 'OTHER' && this.admission.controls.occupationOther.value) {
        this.admission.controls.occupationOther.setValue('', { emitEvent: false });
      }
      this.admission.controls.occupationOther.updateValueAndValidity({ emitEvent: false });
    });
    // MEJ-17: the insurer only with health insurance, "¿Cuál?" only with "Otra" and the plan only with BMI
    this.admission.controls.hasHealthInsurance.valueChanges.subscribe(() => this.applyInsurer());
    this.admission.controls.healthInsurer.valueChanges.subscribe(() => this.applyInsurer());

    const person = this.patient ?? this.staff;
    if (person) {
      this.identification.patchValue(
        {
          identificationType: this.patient?.identificationType ?? 'NATIONAL_ID',
          nationalId: person.nationalId ?? '',
          passportCountry: this.patient?.passportCountry ?? null,
          passportNumber: this.patient?.passportNumber ?? '',
        },
        { emitEvent: false },
      );
      if (this.nationalIdLocked) {
        this.identification.controls.identificationType.disable({ emitEvent: false });
      }
      this.personal.patchValue({
        firstName: person.firstName,
        lastName: person.lastName,
        birthDate: person.birthDate ?? '',
        sex: person.sex,
        phone: person.phone ?? '',
        email: person.email ?? '',
      });
    }
    if (this.patient) {
      const patient = this.patient;
      this.admission.patchValue({
        admissionDate: patient.admissionDate,
        // A free-text occupation registered before MEJ-14 has no code: it must be chosen from the list again
        occupation: patient.occupationCode,
        occupationOther: patient.occupationOther ?? '',
        educationLevel: patient.educationLevel ?? '',
        hasHealthInsurance: patient.hasHealthInsurance,
        // MEJ-17: a patient with insurance registered before has no insurer: it must be chosen
        healthInsurer: patient.healthInsurer,
        healthInsurerOther: patient.healthInsurerOther ?? '',
        healthPlanType: patient.healthPlanType,
        ethnicSelfIdentification: patient.ethnicSelfIdentification ?? '',
        religion: patient.religion ?? '',
      });
      const representative = patient.legalRepresentative;
      if (representative) {
        this.representative.patchValue(
          {
            firstName: representative.firstName,
            lastName: representative.lastName,
            identificationType: representative.identificationType ?? 'NATIONAL_ID',
            nationalId: representative.nationalId ?? '',
            passportCountry: representative.passportCountry,
            passportNumber: representative.passportNumber ?? '',
            relationship: representative.relationship,
          },
          { emitEvent: false },
        );
      }
    }
    this.applyIdentificationType();
    this.applyRepresentative();
    this.applyInsurer();
  }

  /**
   * MEJ-17: enables the insurer only with health insurance, "¿Cuál?" only with "Otra (especifique)" and the type of
   * plan only with BMI Igualas Médicas; disabled, they neither validate nor block the step.
   */
  private applyInsurer(): void {
    const controls = this.admission.controls;
    const insured = controls.hasHealthInsurance.value === true;
    const insurer = insured ? controls.healthInsurer.value : null;
    const toggle = (control: AbstractControl, enabled: boolean) => {
      if (enabled && control.disabled) {
        control.enable({ emitEvent: false });
      } else if (!enabled && control.enabled) {
        control.disable({ emitEvent: false });
      }
    };
    toggle(controls.healthInsurer, insured);
    toggle(controls.healthInsurerOther, insurer === 'OTHER');
    toggle(controls.healthPlanType, needsPlanType(insurer));
    this.admission.updateValueAndValidity({ emitEvent: false });
  }

  /** MEJ-17: the insurer as the API expects it: all null without insurance, and only the parts that apply. */
  private insurerRequest(): Pick<
    UpdatePatientRequest,
    'healthInsurer' | 'healthInsurerOther' | 'healthPlanType'
  > {
    const admission = this.admission.getRawValue();
    const insurer = admission.hasHealthInsurance === true ? admission.healthInsurer : null;
    return {
      healthInsurer: insurer,
      healthInsurerOther: insurer === 'OTHER' ? collapseInsurerText(admission.healthInsurerOther) : null,
      healthPlanType: needsPlanType(insurer) ? admission.healthPlanType : null,
    };
  }

  /** The insurer as it will be saved, for the review step ('' without insurance). */
  private insurerName(): string {
    const request = this.insurerRequest();
    return healthInsurerLabel(request.healthInsurer, request.healthInsurerOther, request.healthPlanType);
  }

  private underConsentAge(): boolean {
    if (this.kind.controls.type.value !== 'PATIENT') {
      return false;
    }
    const age = ageOn(this.personal.controls.birthDate.value, this.today);
    return age !== null && age < CONSENT_AGE;
  }

  /**
   * MEJ-16: the representative is enabled only for a patient under 15, with only the fields of its identification
   * type; disabled, it neither validates nor blocks the step.
   */
  private applyRepresentative(): void {
    const group = this.representative;
    if (!this.underConsentAge()) {
      if (group.enabled) {
        group.disable({ emitEvent: false });
        this.admission.updateValueAndValidity({ emitEvent: false });
      }
      return;
    }
    const controls = group.controls;
    [controls.firstName, controls.lastName, controls.identificationType, controls.relationship].forEach(
      (control) => control.enable({ emitEvent: false }),
    );
    const passport = controls.identificationType.value === 'PASSPORT';
    [controls.passportCountry, controls.passportNumber].forEach((control) =>
      passport ? control.enable({ emitEvent: false }) : control.disable({ emitEvent: false }),
    );
    if (passport) {
      controls.nationalId.disable({ emitEvent: false });
    } else {
      controls.nationalId.enable({ emitEvent: false });
    }
    group.updateValueAndValidity({ emitEvent: false });
    this.admission.updateValueAndValidity({ emitEvent: false });
  }

  /** The representative as the API expects it, or null when the patient does not need one. */
  private representativeRequest(): LegalRepresentativeRequest | null {
    if (!this.underConsentAge()) {
      return null;
    }
    const value = this.representative.getRawValue();
    const passport = value.identificationType === 'PASSPORT';
    return {
      firstName: nameCase(value.firstName),
      lastName: nameCase(value.lastName),
      identificationType: value.identificationType,
      nationalId: passport ? null : value.nationalId.trim(),
      passportCountry: passport ? value.passportCountry : null,
      passportNumber: passport ? normalizePassportNumber(value.passportNumber) : null,
      relationship: value.relationship as RepresentativeRelationship,
    };
  }

  private representativeSummary(): { name: string; identification: string; relationship: string } | null {
    const request = this.representativeRequest();
    if (!request) {
      return null;
    }
    return {
      name: `${request.firstName} ${request.lastName}`.trim(),
      identification:
        request.identificationType === 'PASSPORT'
          ? `Pasaporte (${countryName(request.passportCountry)}) ${request.passportNumber ?? ''}`
          : `Cédula ${request.nationalId ?? ''}`,
      relationship: this.relationshipLabels[request.relationship] ?? '',
    };
  }

  /**
   * MEJ-16: the email is required for the staff (its account) and for a patient with portal access (D32); any other
   * patient may have none, and then signs its consent on paper.
   */
  private emailRequirement(): ValidatorFn {
    return (control: AbstractControl): ValidationErrors | null =>
      this.kind.controls.type.value === 'STAFF' || this.patient?.portalAccount
        ? Validators.required(control)
        : null;
  }

  /**
   * Enables the fields of the chosen identification and disables the others (MEJ-15). The staff, and a patient whose
   * national ID is registered, only have the national ID, which a registered one never changes.
   */
  private applyIdentificationType(): void {
    const controls = this.identification.controls;
    const passport = !this.isStaff() && controls.identificationType.value === 'PASSPORT';
    if (passport) {
      controls.nationalId.disable({ emitEvent: false });
      controls.passportCountry.enable({ emitEvent: false });
      controls.passportNumber.enable({ emitEvent: false });
    } else {
      controls.passportCountry.disable({ emitEvent: false });
      controls.passportNumber.disable({ emitEvent: false });
      if (this.nationalIdLocked) {
        controls.nationalId.disable({ emitEvent: false });
      } else {
        controls.nationalId.enable({ emitEvent: false });
      }
    }
    this.existingRecord.set(null);
    this.identification.updateValueAndValidity();
  }

  /** Index of a step in the current order, or -1 if it is not shown. */
  protected indexOf(step: StepKey): number {
    return this.steps().indexOf(step);
  }

  /** Message of the name rule the value of a name control breaks, if any (MEJ-14). */
  protected nameMessage(control: AbstractControl): string | null {
    const rule = control.getError('personName') as PersonNameError | undefined;
    return rule ? PERSON_NAME_MESSAGES[rule] : null;
  }

  /** Message of the email rule the value breaks, if any (MEJ-14). */
  protected emailMessage(): string | null {
    const rule = this.personal.controls.email.getError('emailAddress') as EmailError | undefined;
    return rule ? EMAIL_MESSAGES[rule] : null;
  }

  /** MEJ-15: message of the passport number rule the value breaks, if any. */
  protected passportNumberMessage(): string | null {
    const control = this.identification.controls.passportNumber;
    if (control.hasError('required')) {
      return PASSPORT_MESSAGES.required;
    }
    if (control.hasError('passportNumber')) {
      return PASSPORT_MESSAGES.number;
    }
    return control.hasError('duplicate') ? 'El pasaporte ya está registrado.' : null;
  }

  /** Message for the national ID rule the value breaks, if any. */
  protected nationalIdMessage(): string | null {
    const rule = this.identification.controls.nationalId.getError('nationalId') as
      NationalIdError | undefined;
    return rule ? NATIONAL_ID_MESSAGES[rule] : null;
  }

  /** MEJ-16: message of the national ID rule the representative's value breaks, if any. */
  protected representativeNationalIdMessage(): string | null {
    const rule = this.representative.controls.nationalId.getError('nationalId') as
      NationalIdError | undefined;
    return rule ? NATIONAL_ID_MESSAGES[rule] : null;
  }

  protected link(record: ExistingRecord): (string | number)[] {
    return personLink(record.type, record.id);
  }

  /**
   * MEJ-05: only a record of the same side opens from here; a staff member found by the reception, or a patient
   * found by the operations director, belongs to the other side.
   */
  protected canOpen(record: ExistingRecord): boolean {
    return record.type === this.type();
  }

  /** Who manages a record of the other side. */
  protected managedBy(record: ExistingRecord): string {
    return record.type === 'STAFF'
      ? 'Su registro lo administra la dirección operativa.'
      : 'Su ficha la administra la recepción.';
  }

  protected isLastStep(): boolean {
    return this.steps()[this.selectedIndex()] === 'review';
  }

  protected previous(): void {
    this.stepper().previous();
  }

  /**
   * Shows the errors of the current step; the linear stepper moves on only when the step is valid. While the national
   * ID, the passport or the email is still being checked, it waits and moves on by itself if the step ends up valid
   * (RHE-61); changing a field or the step meanwhile cancels it.
   */
  protected next(): void {
    if (this.advancing()) {
      return;
    }
    const group = this.groupOf(this.steps()[this.selectedIndex()]);
    group?.markAllAsTouched();
    if (!group?.pending) {
      this.stepper().next();
      return;
    }
    this.advancing.set(true);
    group.statusChanges
      .pipe(
        filter((status) => status !== 'PENDING'),
        take(1),
        takeUntil(merge(group.valueChanges, this.stepper().selectionChange)),
        takeUntilDestroyed(this.destroyRef),
        finalize(() => this.advancing.set(false)),
      )
      .subscribe((status) => {
        if (status === 'VALID') {
          this.stepper().next();
        }
      });
  }

  protected goTo(step: StepKey): void {
    const index = this.indexOf(step);
    if (index >= 0) {
      this.stepper().selectedIndex = index;
    }
  }

  protected submit(): void {
    if (this.submitting()) {
      return;
    }
    // Enter in a field before the review step means "Siguiente", never "Registrar"
    if (!this.isLastStep()) {
      this.next();
      return;
    }
    const groups = this.steps().filter((step) => step !== 'review');
    const firstInvalid = groups.find((step) => {
      const group = this.groupOf(step);
      return group !== null && (group.invalid || group.pending);
    });
    if (firstInvalid !== undefined) {
      groups.forEach((step) => this.groupOf(step)?.markAllAsTouched());
      this.goTo(firstInvalid);
      return;
    }
    this.submitting.set(true);
    this.errorMessage.set(null);

    const request: Observable<PersonFormResult> = this.isStaff()
      ? this.saveStaff().pipe(map((staff) => ({ type: 'STAFF' as const, staff })))
      : this.savePatient().pipe(map((patient) => ({ type: 'PATIENT' as const, patient })));
    request.subscribe({
      next: (result) => this.dialogRef.close(result),
      error: (error: unknown) => {
        this.submitting.set(false);
        this.showServerError(error);
      },
    });
  }

  private savePatient(): Observable<Patient> {
    const personal = this.personal.getRawValue();
    const admission = this.admission.getRawValue();
    const data: UpdatePatientRequest = {
      admissionDate: admission.admissionDate,
      firstName: nameCase(personal.firstName),
      lastName: nameCase(personal.lastName),
      birthDate: personal.birthDate,
      sex: personal.sex as Sex,
      phone: personal.phone.trim(),
      email: normalizeEmail(personal.email) || null,
      address: addressValueOf(this.personal.controls.address),
      legalRepresentative: this.representativeRequest(),
      occupation: admission.occupation as Occupation,
      occupationOther: admission.occupation === 'OTHER' ? collapse(admission.occupationOther) : null,
      educationLevel: admission.educationLevel,
      hasHealthInsurance: admission.hasHealthInsurance === true,
      ...this.insurerRequest(),
      ethnicSelfIdentification: admission.ethnicSelfIdentification || null,
      religion: admission.religion.trim() || null,
    };
    return this.patient
      ? this.patientApi.update(this.patient.id, { ...this.identificationRequest(), ...data })
      : this.patientApi.register({ ...this.identificationRequest(), ...data });
  }

  /** MEJ-15: the chosen identification, with the fields of the other type null, as the API expects it. */
  private identificationRequest(): IdentificationRequest {
    const value = this.identification.getRawValue();
    return value.identificationType === 'PASSPORT'
      ? {
          identificationType: 'PASSPORT',
          nationalId: null,
          passportCountry: value.passportCountry,
          passportNumber: normalizePassportNumber(value.passportNumber),
        }
      : {
          identificationType: 'NATIONAL_ID',
          nationalId: value.nationalId.trim(),
          passportCountry: null,
          passportNumber: null,
        };
  }

  /** MEJ-16: the registration of a patient announces how it will accept its consent. */
  protected announcesConsent(): boolean {
    return !this.editing && !this.isStaff();
  }

  private saveStaff(): Observable<Staff> {
    const personal = this.personal.getRawValue();
    const data: UpdateStaffRequest = {
      nationalId: this.identification.getRawValue().nationalId.trim(),
      firstName: nameCase(personal.firstName),
      lastName: nameCase(personal.lastName),
      birthDate: personal.birthDate,
      sex: personal.sex as Sex,
      phone: personal.phone.trim(),
      email: normalizeEmail(personal.email),
      address: addressValueOf(this.personal.controls.address),
    };
    return this.staff
      ? this.staffApi.update(this.staff.id, data)
      : this.staffApi.register({ ...data, role: this.kind.controls.role.value as StaffRole });
  }

  private groupOf(step: StepKey | undefined): FormGroup | null {
    switch (step) {
      case 'kind':
        return this.kind;
      case 'identification':
        return this.identification;
      case 'personal':
        return this.personal;
      case 'admission':
        return this.admission;
      default:
        return null;
    }
  }

  /** The person being edited, so it never matches itself. */
  private isSelf(match: PersonMatch): boolean {
    return (
      (match.type === 'PATIENT' && match.id === this.patient?.id) ||
      (match.type === 'STAFF' && match.id === this.staff?.id)
    );
  }

  /**
   * Async check of step 1: a patient or a staff member already has the national ID. Waits 300 ms after typing; the
   * step stays pending (and "Siguiente" blocked) while it checks.
   */
  private notRegistered(): AsyncValidatorFn {
    return (control: AbstractControl): Observable<ValidationErrors | null> => {
      const nationalId = (control.value as string).trim();
      this.existingRecord.set(null);
      if (nationalIdValidator(control) !== null || !nationalId) {
        return of(null);
      }
      return timer(300).pipe(
        switchMap(() => {
          this.checkingNationalId.set(true);
          return this.peopleApi.matches({ nationalId });
        }),
        map((matches) => {
          this.checkingNationalId.set(false);
          const match = matches.find(
            (candidate) => candidate.field === 'nationalId' && !this.isSelf(candidate),
          );
          if (!match) {
            return null;
          }
          this.existingRecord.set({ type: match.type, id: match.id, name: match.fullName });
          return { duplicate: true };
        }),
        // Without the check the server still rejects a duplicate (409) when registering
        catchError(() => {
          this.checkingNationalId.set(false);
          return of(null);
        }),
      );
    };
  }

  /**
   * MEJ-15: async check of step 1 for a passport: another patient already has it (same country and number). Waits
   * 300 ms after typing, like the national ID; the patient being edited never matches itself.
   */
  private passportAvailable(): AsyncValidatorFn {
    return (control: AbstractControl): Observable<ValidationErrors | null> => {
      const passportNumber = normalizePassportNumber(control.value as string);
      const passportCountry = this.identification?.controls.passportCountry.value ?? null;
      this.existingRecord.set(null);
      if (!passportCountry || passportNumberValidator(control) !== null || !passportNumber) {
        return of(null);
      }
      // The unchanged passport of the patient being edited is not checked
      if (
        this.patient?.passportCountry === passportCountry &&
        this.patient.passportNumber === passportNumber
      ) {
        return of(null);
      }
      return timer(300).pipe(
        switchMap(() => {
          this.checkingPassport.set(true);
          return this.peopleApi.matches({ passportCountry, passportNumber });
        }),
        map((matches) => {
          this.checkingPassport.set(false);
          const match = matches.find(
            (candidate) => candidate.field === 'passportNumber' && !this.isSelf(candidate),
          );
          if (!match) {
            return null;
          }
          this.existingRecord.set({ type: match.type, id: match.id, name: match.fullName });
          return { duplicate: true };
        }),
        // Without the check the server still rejects a duplicate (409) when registering
        catchError(() => {
          this.checkingPassport.set(false);
          return of(null);
        }),
      );
    };
  }

  /**
   * Async check of the email (MEJ-02): the email of a staff member is unique against patients, staff and accounts;
   * a patient's email must not be a staff member's, and other patients with it only get a warning. An unchanged
   * email of the person being edited is not checked.
   */
  private emailAvailable(): AsyncValidatorFn {
    return (control: AbstractControl): Observable<ValidationErrors | null> => {
      const email = normalizeEmail(control.value as string);
      this.emailOwner.set(null);
      this.sharedEmailPatients.set([]);
      if (
        !email ||
        emailValidator(control) !== null ||
        (this.editing && email === this.originalEmail)
      ) {
        return of(null);
      }
      return timer(300).pipe(
        switchMap(() => this.peopleApi.matches({ email })),
        map((matches) => {
          const others = matches.filter((match) => match.field === 'email' && !this.isSelf(match));
          const blocking = this.isStaff()
            ? others[0]
            : others.find((match) => match.type === 'STAFF');
          if (blocking) {
            this.emailOwner.set({ type: blocking.type, id: blocking.id, name: blocking.fullName });
            return { emailTaken: true };
          }
          this.sharedEmailPatients.set(others.map((match) => match.fullName));
          return null;
        }),
        // Without the check the server still rejects a duplicate (409) when saving
        catchError(() => of(null)),
      );
    };
  }

  private showServerError(error: unknown): void {
    const problem =
      error instanceof HttpErrorResponse && error.status === 409
        ? (error.error as Record<string, unknown> | null)
        : null;
    const patientId = problem?.[EXISTING_PATIENT_ID];
    const staffId = problem?.[EXISTING_STAFF_ID];
    const existing: ExistingRecord | null =
      typeof patientId === 'number'
        ? { type: 'PATIENT', id: patientId, name: '' }
        : typeof staffId === 'number'
          ? { type: 'STAFF', id: staffId, name: '' }
          : null;
    if (problem && problem[CONFLICT_FIELD] === 'email') {
      this.emailOwner.set(existing);
      this.personal.controls.email.setErrors({ emailTaken: true });
      this.personal.controls.email.markAsTouched();
      this.errorMessage.set(problemDetailMessage(error, 'El correo ya está registrado.'));
      this.goTo('personal');
      return;
    }
    if (existing) {
      this.existingRecord.set(existing);
      const control =
        problem?.[CONFLICT_FIELD] === 'passportNumber'
          ? this.identification.controls.passportNumber
          : this.identification.controls.nationalId;
      control.setErrors({ duplicate: true });
      control.markAsTouched();
      this.goTo('identification');
      return;
    }
    this.errorMessage.set(
      problemDetailMessage(
        error,
        this.editing
          ? 'No se pudieron guardar los cambios. Intente nuevamente.'
          : 'No se pudo registrar a la persona. Intente nuevamente.',
      ),
    );
  }
}

/** Single spaces without spaces at the ends. */
function collapse(text: string): string {
  return text.trim().replace(/\s+/g, ' ');
}

/** The day of an instant in the clinic's time zone (America/Guayaquil), as yyyy-MM-dd. */
function isoDateOf(instant: string): string {
  return new Intl.DateTimeFormat('en-CA', { timeZone: 'America/Guayaquil' }).format(new Date(instant));
}

/** The address of a person as the form takes it; an incomplete one keeps only its reference. */
function addressOf(address: PatientAddress | undefined) {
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

/**
 * Opens the form: registers a new patient or staff member (MEJ-05: each side its own), or edits the given one.
 * Emits what was saved, or undefined if the dialog was cancelled.
 */
export function openPersonFormDialog(
  dialog: MatDialog,
  data: PersonFormDialogData,
): Observable<PersonFormResult | undefined> {
  return dialog
    .open<PersonFormDialog, PersonFormDialogData, PersonFormResult>(PersonFormDialog, {
      data,
      width: '820px',
      maxWidth: 'calc(100vw - 32px)',
      autoFocus: 'dialog',
      disableClose: true,
    })
    .afterClosed();
}
