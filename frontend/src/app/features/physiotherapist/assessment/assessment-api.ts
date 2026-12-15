import { HttpClient } from '@angular/common/http';
import { inject, Injectable } from '@angular/core';
import type { TreatmentStatus } from '../../../shared/clinical/treatment-labels';
import type { Severity } from '../clinical-records/clinical-record-api';
import { Observable, shareReplay } from 'rxjs';
import { PainZone } from '../../../shared/body-chart/body-zones';
import { BadgeTone } from '../../../shared/ui/status-badge';

/** An option of a clinical catalog (MEJ-08): the code the API keeps and its Spanish label. */
export interface Option {
  code: string;
  label: string;
}

export interface GroupedOption extends Option {
  group: string;
}

export interface PainFactorOption extends GroupedOption {
  /** "Otro": takes a short text. */
  other: boolean;
}

export interface MovementOption extends Option {
  region: string;
  normalDegrees: number;
  sided: boolean;
}

export interface SidedOption extends Option {
  region: string;
  sided: boolean;
}

export interface BandOption {
  min: number;
  max: number;
  label: string;
  tone: BadgeTone;
}

export interface ScaleOption extends Option {
  unit: string;
  min: number;
  max: number;
  higherIsWorse: boolean;
  bands: BandOption[];
  /** QuickDASH and LEFS (no bands): the minimal important change, to be validated by the clinic. */
  minimalImportantChange: number | null;
}

export interface IcfOption {
  code: string;
  title: string;
  component: string;
}

export interface InterventionOption extends Option {
  equipmentType: string | null;
  invasive: boolean;
  /** MEJ-18: the code of its group (`interventionGroups`). */
  group: string;
}

export interface TemplateOption extends Option {
  metric: string;
}

/** GET /api/clinical-catalogs: every catalog of the assessment, with its labels. */
export interface ClinicalCatalog {
  physicalActivityLevels: Option[];
  smokingStatuses: Option[];
  sleepQualities: Option[];
  workDemands: Option[];
  conditionKinds: Option[];
  medicalConditions: Option[];
  contraindications: Option[];
  onsetUnits: Option[];
  mechanisms: Option[];
  courses: Option[];
  irritabilities: Option[];
  factorGroups: Option[];
  painFactors: PainFactorOption[];
  flags: GroupedOption[];
  bodySides: Option[];
  bodyRegions: Option[];
  findings: GroupedOption[];
  movements: MovementOption[];
  romThresholds: { normalFrom: number; mildFrom: number; moderateFrom: number };
  muscleGroups: SidedOption[];
  specialTests: SidedOption[];
  testResults: Option[];
  scales: ScaleOption[];
  icfComponents: Option[];
  icfItems: IcfOption[];
  interventions: InterventionOption[];
  goalTerms: Option[];
  goalMetrics: Option[];
  goalTemplates: TemplateOption[];
  goalStatuses: Option[];
  /** MEJ-09: the zones of the body chart and the qualities of pain. */
  bodyZones: BodyZoneOption[];
  bodyViews: Option[];
  bodyZoneRegions: Option[];
  painTypes: Option[];
  painPatterns: Option[];
  painDepths: Option[];
  /** MEJ-10: the templates of the home exercises, grouped by body region. */
  homeExercises: GroupedOption[];
  /** MEJ-18: the groups of the interventions, in their order. */
  interventionGroups: Option[];
  /** MEJ-18: the material used in an intervention of a session; not reservable. */
  materials: Option[];
}

export interface BodyZoneOption extends Option {
  view: string;
  region: string;
  side: string;
}

export type Side = 'LEFT' | 'RIGHT' | 'NONE';

export interface Labeled {
  code: string;
  label: string;
}

export interface AssessmentAlerts {
  hasAllergies: boolean | null;
  allergyDetails: string | null;
  redFlags: Labeled[];
  contraindications: Labeled[];
  medicalReferralSuggested: boolean;
}

export interface AssessmentHeader {
  patientId: number;
  firstName: string;
  lastName: string;
  /** Null for a patient identified by a passport (MEJ-15). */
  nationalId: string | null;
  /** "Cédula 1710034065" or "Pasaporte (Colombia) AB123456" (MEJ-15). */
  identification: string;
  age: number;
  treatmentId: number;
  clinicalRecordId: number;
  status: TreatmentStatus;
  active: boolean;
  startDate: string;
  /** MEJ-13: null until "Diagnóstico y plan" is saved. */
  diagnosisCode: string | null;
  diagnosisDescription: string | null;
  severity: string | null;
  chiefComplaint: string;
  /** MEJ-13: the highest intensity of the initial pain map; null until it is recorded. */
  initialPainScore: number | null;
  /** The EVA of the last completed session, or the initial one; null without either. */
  currentPainScore: number | null;
  plannedSessions: number | null;
  responsibleName: string | null;
  alerts: AssessmentAlerts;
  /** MEJ-13: what a treatment in assessment still needs to start (DIAGNOSIS, SEVERITY, PLAN, PAIN_MAP). */
  missingToStart: MissingToStart[];
}

/** MEJ-13: a part of the assessment a treatment needs before it becomes active. */
export type MissingToStart = 'DIAGNOSIS' | 'SEVERITY' | 'PLAN' | 'PAIN_MAP';

export const MISSING_TO_START_LABELS: Record<MissingToStart, string> = {
  DIAGNOSIS: 'el diagnóstico CIE-10',
  SEVERITY: 'la severidad',
  PLAN: 'el plan con las sesiones estimadas',
  PAIN_MAP: 'el mapa del dolor inicial (da la EVA inicial)',
};

export interface Condition {
  kind: string;
  condition: string;
  otherText: string | null;
}

export interface Background {
  physicalActivity: string | null;
  smoking: string | null;
  sleepQuality: string | null;
  workDemand: string | null;
  hasAllergies: boolean | null;
  allergyDetails: string | null;
  pacemaker: boolean | null;
  pregnancy: boolean | null;
  metalImplants: boolean | null;
  activeCancer: boolean | null;
  impairedSensation: boolean | null;
  /** MEJ-18: null when not asked (histories recorded before). */
  anticoagulation: boolean | null;
  deepVeinThrombosis: boolean | null;
  epilepsy: boolean | null;
  note: string | null;
  conditions: Condition[];
  surgeries: { description: string; year: number | null }[];
  medications: { name: string; dosage: string | null }[];
}

export interface Factor {
  factor: string;
  otherText: string | null;
}

export interface Anamnesis {
  chiefComplaint: string;
  onsetValue: number | null;
  onsetUnit: string | null;
  mechanism: string | null;
  mechanismOther: string | null;
  course: string | null;
  irritability: string | null;
  factors: (Factor & { group?: string })[];
  expectations: string | null;
}

export interface FlagAnswer {
  flag: string;
  group?: string;
  positive: boolean;
}

export interface RomEvaluation {
  percent: number | null;
  grade: string;
  gradeLabel: string;
  tone: BadgeTone;
  label: string;
}

export interface RomMeasurement {
  movement: string;
  side: Side;
  activeDegrees: number | null;
  passiveDegrees: number | null;
  normalDegrees?: number;
  active?: RomEvaluation | null;
  passive?: RomEvaluation | null;
}

export interface StrengthGrade {
  muscleGroup: string;
  side: Side;
  grade: number;
}

export interface SpecialTestResult {
  test: string;
  side: Side;
  result: string;
}

export interface ScaleScore {
  scale: string;
  scoredOn: string;
  score: number;
  band?: { label: string; tone: BadgeTone } | null;
  change?: number | null;
  minimalImportantChange?: number | null;
}

export interface Examination {
  assessedOn: string;
  findings: string[];
  postureNote: string | null;
  palpationNote: string | null;
  rom: RomMeasurement[];
  strength: StrengthGrade[];
  specialTests: SpecialTestResult[];
  scales: ScaleScore[];
}

/**
 * "Diagnóstico y plan". Since MEJ-13 it also carries the ICD-10 diagnosis and the severity of the treatment; the answer
 * tells the status of the treatment after saving (ACTIVE once the assessment is complete).
 */
export interface Plan {
  diagnosisCode: string | null;
  /** Only in the answer. */
  diagnosisDescription?: string | null;
  severity: Severity | null;
  plannedSessions: number | null;
  frequencyPerWeek: number | null;
  icfItems: string[];
  icfNote: string | null;
  interventions: string[];
  /** MEJ-10: reassess every N completed sessions; null uses the clinic's default. */
  reassessmentEvery?: number | null;
  /** MEJ-13: only in the answer, the status of the treatment after saving. */
  treatmentStatus?: TreatmentStatus;
}

export interface Goal {
  id: number;
  term: string;
  template: string | null;
  description: string | null;
  metric: string;
  metricReference: string | null;
  targetValue: number | null;
  targetWeeks: number;
  status: string;
  achievedOn: string | null;
}

export type GoalRequest = Omit<Goal, 'id' | 'achievedOn' | 'status'> & { status?: string };

export interface ProcedureConsent {
  id: number;
  intervention: string;
  consentedOn: string;
  recordedByName: string | null;
}

export interface LegacyNote {
  label: string;
  value: string;
}

/** GET /api/treatments/{id}/assessment: the whole assessment page. */
export interface Assessment {
  header: AssessmentHeader;
  /** Why the page is read-only, or null. */
  editBlocked: string | null;
  background: Background | null;
  anamnesis: Anamnesis;
  flags: FlagAnswer[];
  initialAssessment: Examination | null;
  /** MEJ-09: the zones of the pain map of the initial assessment, empty when nothing hurts, null when not recorded. */
  initialPainMap: PainZone[] | null;
  plan: Plan;
  goals: Goal[];
  procedureConsents: ProcedureConsent[];
  legacyNotes: LegacyNote[];
  /** MEJ-10: when the next reassessment is due. */
  reassessment: ReassessmentInfo;
}

/** MEJ-10 (D65): a reassessment every N completed sessions since the last assessment. */
export interface ReassessmentInfo {
  /** The plan's interval, or the clinic's default. */
  every: number;
  completedSessions: number;
  sinceLastAssessment: number;
  lastAssessedOn: string | null;
  /** Pending (only in an active treatment). */
  due: boolean;
}

/** One assessment of the comparison: the initial one or a reassessment. */
export interface AssessmentPoint {
  id: number;
  kind: 'INITIAL' | 'REASSESSMENT';
  assessedOn: string;
  /** Completed sessions when it was made; null before MEJ-10. */
  completedSessionsAt: number | null;
  examination: Examination;
}

/** A goal with its current value and whether it reaches its target (the suggestion of "Logrado"). */
export interface GoalProgress {
  goal: Goal;
  currentValue: number | null;
  reached: boolean;
}

/** GET /api/treatments/{id}/assessments/comparison and the answer of a reassessment. */
export interface AssessmentComparison {
  treatmentId: number;
  active: boolean;
  currentPainScore: number;
  reassessment: ReassessmentInfo;
  /** Chronological, the initial one first. */
  assessments: AssessmentPoint[];
  goals: GoalProgress[];
}

/** POST /api/treatments/{id}/reassessments. */
export interface ReassessmentRequest {
  assessedOn: string;
  rom: RomMeasurement[];
  strength: StrengthGrade[];
  scales: ScaleScore[];
  /** The goals in progress the physiotherapist confirms as achieved. */
  achievedGoalIds: number[];
}

/**
 * The structured physiotherapy assessment (MEJ-08): the page in one read and the save of each tab. Only the
 * physiotherapist; the server audits the read and every change.
 */
@Injectable({ providedIn: 'root' })
export class AssessmentApi {
  private readonly http = inject(HttpClient);

  page(treatmentId: number): Observable<Assessment> {
    return this.http.get<Assessment>(`/api/treatments/${treatmentId}/assessment`);
  }

  saveBackground(patientId: number, background: Background): Observable<Background> {
    return this.http.put<Background>(
      `/api/patients/${patientId}/clinical-record/background`,
      background,
    );
  }

  saveAnamnesis(treatmentId: number, anamnesis: Anamnesis): Observable<Anamnesis> {
    return this.http.put<Anamnesis>(`/api/treatments/${treatmentId}/anamnesis`, anamnesis);
  }

  saveFlags(treatmentId: number, flags: FlagAnswer[]): Observable<FlagAnswer[]> {
    return this.http.put<FlagAnswer[]>(`/api/treatments/${treatmentId}/flags`, { flags });
  }

  saveExamination(treatmentId: number, examination: Examination): Observable<Examination> {
    return this.http.put<Examination>(
      `/api/treatments/${treatmentId}/initial-assessment`,
      examination,
    );
  }

  /** MEJ-09: replaces the pain map of the initial assessment (an empty list: nothing hurts). */
  savePainMap(treatmentId: number, zones: PainZone[]): Observable<PainZone[]> {
    return this.http.put<PainZone[]>(`/api/treatments/${treatmentId}/initial-assessment/pain-map`, {
      zones,
    });
  }

  savePlan(treatmentId: number, plan: Plan): Observable<Plan> {
    return this.http.put<Plan>(`/api/treatments/${treatmentId}/plan`, plan);
  }

  addGoal(treatmentId: number, goal: GoalRequest): Observable<Goal> {
    return this.http.post<Goal>(`/api/treatments/${treatmentId}/goals`, goal);
  }

  updateGoal(treatmentId: number, goalId: number, goal: GoalRequest): Observable<Goal> {
    return this.http.put<Goal>(`/api/treatments/${treatmentId}/goals/${goalId}`, goal);
  }

  /** MEJ-10: the initial assessment and the reassessments, to compare them. */
  comparison(treatmentId: number): Observable<AssessmentComparison> {
    return this.http.get<AssessmentComparison>(
      `/api/treatments/${treatmentId}/assessments/comparison`,
    );
  }

  /** MEJ-10: records a reassessment and answers the comparison with it. */
  reassess(treatmentId: number, request: ReassessmentRequest): Observable<AssessmentComparison> {
    return this.http.post<AssessmentComparison>(
      `/api/treatments/${treatmentId}/reassessments`,
      request,
    );
  }

  recordProcedureConsent(
    treatmentId: number,
    intervention: string,
    consentedOn: string,
  ): Observable<ProcedureConsent> {
    return this.http.post<ProcedureConsent>(`/api/treatments/${treatmentId}/procedure-consents`, {
      intervention,
      consentedOn,
    });
  }
}

/** The clinical catalogs, asked once per session (an error is not cached). */
@Injectable({ providedIn: 'root' })
export class ClinicalCatalogApi {
  private readonly http = inject(HttpClient);
  private cached: Observable<ClinicalCatalog> | null = null;

  catalog(): Observable<ClinicalCatalog> {
    if (!this.cached) {
      const request = this.http
        .get<ClinicalCatalog>('/api/clinical-catalogs')
        .pipe(shareReplay({ bufferSize: 1, refCount: false }));
      this.cached = request;
      request.subscribe({ error: () => (this.cached = null) });
    }
    return this.cached;
  }
}
