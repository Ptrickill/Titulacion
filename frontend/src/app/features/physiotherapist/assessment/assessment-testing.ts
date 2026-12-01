import { BODY_ZONES, PainZone, REGION_LABELS } from '../../../shared/body-chart/body-zones';
import { Assessment, ClinicalCatalog } from './assessment-api';

/** A piece of the clinical catalogs (MEJ-08) with the real codes, for the tests. */
export function fakeCatalog(): ClinicalCatalog {
  return {
    physicalActivityLevels: [
      { code: 'SEDENTARY', label: 'Sedentario' },
      { code: 'REGULAR', label: 'Regular (3 o más veces por semana)' },
    ],
    smokingStatuses: [
      { code: 'NEVER', label: 'No fuma' },
      { code: 'CURRENT', label: 'Fuma' },
    ],
    sleepQualities: [
      { code: 'GOOD', label: 'Bueno' },
      { code: 'POOR', label: 'Malo' },
    ],
    workDemands: [
      { code: 'LIGHT', label: 'Ligera' },
      { code: 'HEAVY', label: 'Pesada' },
    ],
    conditionKinds: [
      { code: 'PERSONAL', label: 'Personal' },
      { code: 'FAMILY', label: 'Familiar' },
    ],
    medicalConditions: [
      { code: 'HYPERTENSION', label: 'Hipertensión arterial' },
      { code: 'DIABETES', label: 'Diabetes mellitus' },
      { code: 'OTHER', label: 'Otra' },
    ],
    contraindications: [
      { code: 'PACEMAKER', label: 'Marcapasos' },
      { code: 'PREGNANCY', label: 'Embarazo' },
      { code: 'METAL_IMPLANTS', label: 'Implantes metálicos' },
      { code: 'ACTIVE_CANCER', label: 'Cáncer activo' },
      { code: 'IMPAIRED_SENSATION', label: 'Alteración de la sensibilidad' },
    ],
    onsetUnits: [
      { code: 'DAYS', label: 'Días' },
      { code: 'WEEKS', label: 'Semanas' },
    ],
    mechanisms: [
      { code: 'TRAUMATIC', label: 'Traumático' },
      { code: 'OVERUSE', label: 'Sobreuso' },
      { code: 'OTHER', label: 'Otro' },
    ],
    courses: [
      { code: 'IMPROVING', label: 'Mejora' },
      { code: 'SAME', label: 'Igual' },
      { code: 'WORSENING', label: 'Empeora' },
    ],
    irritabilities: [
      { code: 'LOW', label: 'Baja' },
      { code: 'MEDIUM', label: 'Media' },
      { code: 'HIGH', label: 'Alta' },
    ],
    factorGroups: [
      { code: 'AGGRAVATING', label: 'Lo agrava' },
      { code: 'RELIEVING', label: 'Lo alivia' },
      { code: 'DAILY_PATTERN', label: 'Patrón de 24 horas' },
    ],
    painFactors: [
      { code: 'SITTING', label: 'Estar sentado', group: 'AGGRAVATING', other: false },
      { code: 'OTHER_AGGRAVATING', label: 'Otro', group: 'AGGRAVATING', other: true },
      { code: 'REST', label: 'Reposo', group: 'RELIEVING', other: false },
      { code: 'OTHER_RELIEVING', label: 'Otro', group: 'RELIEVING', other: true },
      { code: 'WAKES_AT_NIGHT', label: 'Despierta por la noche', group: 'DAILY_PATTERN', other: false },
    ],
    flags: [
      { code: 'FEVER', label: 'Fiebre', group: 'RED' },
      { code: 'SADDLE_ANESTHESIA', label: 'Anestesia en silla de montar', group: 'RED' },
      { code: 'FEAR_AVOIDANCE', label: 'Miedo y evitación', group: 'YELLOW' },
    ],
    bodySides: [
      { code: 'LEFT', label: 'Izquierdo' },
      { code: 'RIGHT', label: 'Derecho' },
      { code: 'NONE', label: 'Sin lado' },
    ],
    bodyRegions: [
      { code: 'SHOULDER', label: 'Hombro' },
      { code: 'KNEE', label: 'Rodilla' },
      { code: 'THORACOLUMBAR', label: 'Columna dorsolumbar' },
    ],
    findings: [
      { code: 'FORWARD_HEAD', label: 'Cabeza adelantada', group: 'POSTURE' },
      { code: 'TENDERNESS', label: 'Dolor a la palpación', group: 'PALPATION' },
    ],
    movements: [
      { code: 'SHOULDER_FLEXION', label: 'Flexión', region: 'SHOULDER', normalDegrees: 180, sided: true },
      { code: 'KNEE_EXTENSION', label: 'Extensión', region: 'KNEE', normalDegrees: 0, sided: true },
      { code: 'TRUNK_FLEXION', label: 'Flexión', region: 'THORACOLUMBAR', normalDegrees: 80, sided: false },
    ],
    romThresholds: { normalFrom: 90, mildFrom: 70, moderateFrom: 50 },
    muscleGroups: [
      { code: 'KNEE_EXTENSORS', label: 'Extensores de rodilla', region: 'KNEE', sided: true },
      { code: 'TRUNK_FLEXORS', label: 'Flexores de tronco', region: 'THORACOLUMBAR', sided: false },
    ],
    specialTests: [
      { code: 'NEER', label: 'Neer', region: 'SHOULDER', sided: true },
      { code: 'LASEGUE', label: 'Lasègue (elevación de la pierna recta)', region: 'THORACOLUMBAR', sided: true },
    ],
    testResults: [
      { code: 'POSITIVE', label: '+' },
      { code: 'NEGATIVE', label: '−' },
      { code: 'NOT_PERFORMED', label: 'No realizada' },
    ],
    scales: [
      {
        code: 'OSWESTRY',
        label: 'Índice de discapacidad de Oswestry (ODI)',
        unit: '%',
        min: 0,
        max: 100,
        higherIsWorse: true,
        bands: [
          { min: 0, max: 20, label: 'Discapacidad mínima', tone: 'success' },
          { min: 20.1, max: 40, label: 'Discapacidad moderada', tone: 'info' },
          { min: 40.1, max: 100, label: 'Discapacidad severa o mayor', tone: 'danger' },
        ],
        minimalImportantChange: null,
      },
      {
        code: 'QUICK_DASH',
        label: 'QuickDASH (miembro superior)',
        unit: 'puntos',
        min: 0,
        max: 100,
        higherIsWorse: true,
        bands: [],
        minimalImportantChange: 8,
      },
    ],
    icfComponents: [
      { code: 'IMPAIRMENT', label: 'Deficiencias' },
      { code: 'ACTIVITY_LIMITATION', label: 'Limitaciones de la actividad' },
      { code: 'PARTICIPATION_RESTRICTION', label: 'Restricciones de la participación' },
    ],
    icfItems: [
      { code: 'b280', title: 'Sensación de dolor', component: 'IMPAIRMENT' },
      { code: 'd450', title: 'Andar', component: 'ACTIVITY_LIMITATION' },
      { code: 'd850', title: 'Trabajo remunerado', component: 'PARTICIPATION_RESTRICTION' },
    ],
    interventions: [
      { code: 'MANUAL_THERAPY', label: 'Terapia manual', equipmentType: null, invasive: false },
      { code: 'TENS', label: 'TENS / electroterapia', equipmentType: 'ELECTROTHERAPY', invasive: false },
      { code: 'DRY_NEEDLING', label: 'Punción seca', equipmentType: null, invasive: true },
    ],
    goalTerms: [
      { code: 'SHORT', label: 'Corto plazo' },
      { code: 'LONG', label: 'Largo plazo' },
    ],
    goalMetrics: [
      { code: 'PAIN_SCORE', label: 'EVA' },
      { code: 'ROM_DEGREES', label: 'Grados de movimiento' },
      { code: 'SCALE_SCORE', label: 'Puntaje de escala' },
      { code: 'OTHER', label: 'Otra' },
    ],
    goalTemplates: [
      { code: 'REDUCE_PAIN', label: 'Reducir el dolor', metric: 'PAIN_SCORE' },
      { code: 'RETURN_TO_WORK', label: 'Reintegrarse al trabajo', metric: 'OTHER' },
    ],
    goalStatuses: [
      { code: 'IN_PROGRESS', label: 'En curso' },
      { code: 'ACHIEVED', label: 'Logrado' },
    ],
    bodyZones: BODY_ZONES.map((zone) => ({
      code: zone.code,
      label: zone.label,
      view: zone.view,
      region: zone.region,
      side: zone.side,
    })),
    bodyViews: [
      { code: 'FRONT', label: 'Frente' },
      { code: 'BACK', label: 'Espalda' },
    ],
    bodyZoneRegions: Object.entries(REGION_LABELS).map(([code, label]) => ({ code, label })),
    painTypes: [
      { code: 'DULL', label: 'Sordo' },
      { code: 'SHARP', label: 'Punzante' },
      { code: 'BURNING', label: 'Quemante' },
      { code: 'TINGLING', label: 'Hormigueo' },
      { code: 'NUMBNESS', label: 'Entumecimiento' },
      { code: 'STIFFNESS', label: 'Rigidez' },
    ],
    painPatterns: [
      { code: 'CONSTANT', label: 'Constante' },
      { code: 'INTERMITTENT', label: 'Intermitente' },
    ],
    painDepths: [
      { code: 'SUPERFICIAL', label: 'Superficial' },
      { code: 'DEEP', label: 'Profundo' },
    ],
  };
}

/** A painful zone with EVA 5 and nothing else recorded, unless given. */
export function fakePainZone(overrides: Partial<PainZone> = {}): PainZone {
  return {
    zone: 'LUMBAR_SPINE',
    intensity: 5,
    types: [],
    pattern: null,
    depth: null,
    radiatesTo: null,
    ...overrides,
  };
}

/** The assessment of an active treatment (id 30) of the patient 15, still empty. */
export function fakeAssessment(overrides: Partial<Assessment> = {}): Assessment {
  return {
    header: {
      patientId: 15,
      firstName: 'Juan Carlos',
      lastName: 'Pérez Gómez',
      nationalId: '1710034065',
      age: 41,
      treatmentId: 30,
      clinicalRecordId: 40,
      status: 'ACTIVE',
      active: true,
      startDate: '2026-11-02',
      diagnosisCode: 'M54.5',
      diagnosisDescription: 'Lumbago no especificado',
      severity: 'MODERATE',
      chiefComplaint: 'Dolor lumbar al levantar peso',
      initialPainScore: 7,
      currentPainScore: 5,
      plannedSessions: 12,
      responsibleName: 'Lcda. Valeria Andrade',
      alerts: {
        hasAllergies: null,
        allergyDetails: null,
        redFlags: [],
        contraindications: [],
        medicalReferralSuggested: false,
      },
    },
    editBlocked: null,
    background: null,
    anamnesis: {
      chiefComplaint: 'Dolor lumbar al levantar peso',
      onsetValue: null,
      onsetUnit: null,
      mechanism: null,
      mechanismOther: null,
      course: null,
      irritability: null,
      factors: [],
      expectations: null,
    },
    flags: [],
    initialAssessment: null,
    initialPainMap: null,
    plan: {
      plannedSessions: 12,
      frequencyPerWeek: null,
      icfItems: [],
      icfNote: null,
      interventions: [],
    },
    goals: [],
    procedureConsents: [],
    legacyNotes: [],
    ...overrides,
  };
}
