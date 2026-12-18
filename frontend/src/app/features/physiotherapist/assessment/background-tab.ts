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
import { MatChipsModule } from '@angular/material/chips';
import { MatFormFieldModule } from '@angular/material/form-field';
import { MatIconModule } from '@angular/material/icon';
import { MatInputModule } from '@angular/material/input';
import { MatSelectModule } from '@angular/material/select';
import { MatSnackBar } from '@angular/material/snack-bar';
import { finalize } from 'rxjs';
import { problemDetailMessage } from '../../../core/http/problem-detail';
import { YesNoToggle } from '../../../shared/forms/yes-no-toggle';
import { AssessmentApi, Background, ClinicalCatalog, Condition } from './assessment-api';

type SurgeryForm = FormGroup<{
  description: FormControl<string>;
  year: FormControl<number | null>;
}>;
type MedicationForm = FormGroup<{ name: FormControl<string>; dosage: FormControl<string> }>;

/** The contraindications recorded as Yes/No (MEJ-08), as the API names them in the history. */
const CONTRAINDICATION_FIELDS = [
  { field: 'pacemaker', code: 'PACEMAKER' },
  { field: 'pregnancy', code: 'PREGNANCY' },
  { field: 'metalImplants', code: 'METAL_IMPLANTS' },
  { field: 'activeCancer', code: 'ACTIVE_CANCER' },
  { field: 'impairedSensation', code: 'IMPAIRED_SENSATION' },
  // MEJ-18 (D48)
  { field: 'anticoagulation', code: 'ANTICOAGULATION' },
  { field: 'deepVeinThrombosis', code: 'DEEP_VEIN_THROMBOSIS' },
  { field: 'epilepsy', code: 'EPILEPSY' },
] as const;

/**
 * Tab "Antecedentes" of the assessment (MEJ-08): the patient's history, shared by every treatment. Habits and work
 * demand with selectors, allergies and contraindications as Sí/No, the personal and family conditions as chips ("Otra"
 * opens a short text), the surgeries with their year and the medication as short lists, and an optional note.
 */
@Component({
  selector: 'app-background-tab',
  imports: [
    ReactiveFormsModule,
    MatButtonModule,
    MatChipsModule,
    MatFormFieldModule,
    MatIconModule,
    MatInputModule,
    MatSelectModule,
    YesNoToggle,
  ],
  templateUrl: './background-tab.html',
  styleUrl: './assessment-tab.scss',
})
export class BackgroundTab {
  private readonly api = inject(AssessmentApi);
  private readonly snackBar = inject(MatSnackBar);
  private readonly fb = inject(NonNullableFormBuilder);

  readonly patientId = input.required<number>();
  readonly catalog = input.required<ClinicalCatalog>();
  readonly value = input.required<Background | null>();
  readonly editable = input(true);
  readonly saved = output<Background>();

  protected readonly contraindicationFields = CONTRAINDICATION_FIELDS;

  protected readonly form = this.fb.group({
    physicalActivity: [null as string | null],
    smoking: [null as string | null],
    sleepQuality: [null as string | null],
    workDemand: [null as string | null],
    hasAllergies: new FormControl<boolean | null>(null),
    allergyDetails: ['', Validators.maxLength(300)],
    pacemaker: new FormControl<boolean | null>(null),
    pregnancy: new FormControl<boolean | null>(null),
    metalImplants: new FormControl<boolean | null>(null),
    activeCancer: new FormControl<boolean | null>(null),
    impairedSensation: new FormControl<boolean | null>(null),
    anticoagulation: new FormControl<boolean | null>(null),
    deepVeinThrombosis: new FormControl<boolean | null>(null),
    epilepsy: new FormControl<boolean | null>(null),
    personal: [[] as string[]],
    personalOther: ['', Validators.maxLength(150)],
    family: [[] as string[]],
    familyOther: ['', Validators.maxLength(150)],
    surgeries: this.fb.array<SurgeryForm>([]),
    medications: this.fb.array<MedicationForm>([]),
    note: ['', Validators.maxLength(500)],
  });

  protected readonly saving = signal(false);
  protected readonly error = signal<string | null>(null);
  protected readonly contraindicationLabels = computed(
    () => new Map(this.catalog().contraindications.map((c) => [c.code, c.label])),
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

  protected get surgeries(): FormArray<SurgeryForm> {
    return this.form.controls.surgeries;
  }

  protected get medications(): FormArray<MedicationForm> {
    return this.form.controls.medications;
  }

  protected control(field: string): FormControl<boolean | null> {
    return this.form.get(field) as FormControl<boolean | null>;
  }

  protected otherSelected(group: 'personal' | 'family'): boolean {
    return this.form.controls[group].value.includes('OTHER');
  }

  protected addSurgery(): void {
    this.surgeries.push(this.surgery('', null));
    this.form.markAsDirty();
  }

  protected addMedication(): void {
    this.medications.push(this.medication('', ''));
    this.form.markAsDirty();
  }

  protected remove(array: FormArray, index: number): void {
    array.removeAt(index);
    this.form.markAsDirty();
  }

  protected save(): void {
    this.form.markAllAsTouched();
    if (this.form.invalid) {
      this.error.set('Revise los campos marcados.');
      return;
    }
    const value = this.form.getRawValue();
    const conditions = (kind: string, codes: string[], other: string): Condition[] =>
      codes.map((code) => ({
        kind,
        condition: code,
        otherText: code === 'OTHER' ? other.trim() || null : null,
      }));
    const background: Background = {
      physicalActivity: value.physicalActivity,
      smoking: value.smoking,
      sleepQuality: value.sleepQuality,
      workDemand: value.workDemand,
      hasAllergies: value.hasAllergies,
      allergyDetails: value.hasAllergies ? value.allergyDetails.trim() || null : null,
      pacemaker: value.pacemaker,
      pregnancy: value.pregnancy,
      metalImplants: value.metalImplants,
      activeCancer: value.activeCancer,
      impairedSensation: value.impairedSensation,
      anticoagulation: value.anticoagulation,
      deepVeinThrombosis: value.deepVeinThrombosis,
      epilepsy: value.epilepsy,
      note: value.note.trim() || null,
      conditions: [
        ...conditions('PERSONAL', value.personal, value.personalOther),
        ...conditions('FAMILY', value.family, value.familyOther),
      ],
      surgeries: value.surgeries.map((s) => ({ description: s.description.trim(), year: s.year })),
      medications: value.medications.map((m) => ({
        name: m.name.trim(),
        dosage: m.dosage.trim() || null,
      })),
    };
    this.saving.set(true);
    this.error.set(null);
    this.api
      .saveBackground(this.patientId(), background)
      .pipe(finalize(() => this.saving.set(false)))
      .subscribe({
        next: (saved) => {
          this.snackBar.open('Antecedentes guardados.', 'Cerrar', { duration: 4000 });
          this.saved.emit(saved);
        },
        error: (error: unknown) =>
          this.error.set(problemDetailMessage(error, 'No se pudieron guardar los antecedentes.')),
      });
  }

  private surgery(description: string, year: number | null): SurgeryForm {
    return this.fb.group({
      description: [description, [Validators.required, Validators.maxLength(150)]],
      year: new FormControl<number | null>(year, [Validators.min(1900), Validators.max(2100)]),
    });
  }

  private medication(name: string, dosage: string): MedicationForm {
    return this.fb.group({
      name: [name, [Validators.required, Validators.maxLength(150)]],
      dosage: [dosage, Validators.maxLength(100)],
    });
  }

  private reset(background: Background | null): void {
    const conditions = background?.conditions ?? [];
    const codes = (kind: string) =>
      conditions.filter((c) => c.kind === kind).map((c) => c.condition);
    const other = (kind: string) =>
      conditions.find((c) => c.kind === kind && c.condition === 'OTHER')?.otherText ?? '';
    this.surgeries.clear();
    (background?.surgeries ?? []).forEach((s) =>
      this.surgeries.push(this.surgery(s.description, s.year)),
    );
    this.medications.clear();
    (background?.medications ?? []).forEach((m) =>
      this.medications.push(this.medication(m.name, m.dosage ?? '')),
    );
    this.form.patchValue({
      physicalActivity: background?.physicalActivity ?? null,
      smoking: background?.smoking ?? null,
      sleepQuality: background?.sleepQuality ?? null,
      workDemand: background?.workDemand ?? null,
      hasAllergies: background?.hasAllergies ?? null,
      allergyDetails: background?.allergyDetails ?? '',
      pacemaker: background?.pacemaker ?? null,
      pregnancy: background?.pregnancy ?? null,
      metalImplants: background?.metalImplants ?? null,
      activeCancer: background?.activeCancer ?? null,
      impairedSensation: background?.impairedSensation ?? null,
      anticoagulation: background?.anticoagulation ?? null,
      deepVeinThrombosis: background?.deepVeinThrombosis ?? null,
      epilepsy: background?.epilepsy ?? null,
      personal: codes('PERSONAL'),
      personalOther: other('PERSONAL'),
      family: codes('FAMILY'),
      familyOther: other('FAMILY'),
      note: background?.note ?? '',
    });
    this.form.markAsPristine();
    this.form.markAsUntouched();
    this.error.set(null);
  }
}
