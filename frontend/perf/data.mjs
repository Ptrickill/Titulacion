// PRU-03 (RHE-63): the synthetic data of the performance test, as SQL for an empty database that already has every
// migration. Nothing here is part of the product.
//
// It is loaded with COPY and not through the API because a session cannot be earlier than the start of its treatment:
// every one of them would be of today. The clinical text is encrypted here with the key of the run, in the format of
// ClinicalDataCipher (enc:v1:<key id>:<Base64(IV || ciphertext || tag)>, AES-256-GCM), and never written plain.
import { createCipheriv, createHash, randomBytes, randomInt } from 'node:crypto';
import { nationalId } from '../e2e/support/people.ts';

export const PHYSIOTHERAPISTS = 10;
export const PATIENTS = 200;
export const SESSIONS_PER_PATIENT = 10;

/** Days from the start of the treatment to each session: two a week, the last one eight days ago. */
const SESSION_DAYS = [2, 6, 9, 13, 16, 20, 23, 27, 30, 34];
const TREATMENT_AGE_DAYS = 42;
const PLANNED_SESSIONS = 20;

const FIRST_NAMES = [
  'Andrea', 'Carlos', 'Daniela', 'Esteban', 'Fernanda', 'Gabriel', 'Inés', 'Javier', 'Karina', 'Luis',
  'María José', 'Nicolás', 'Patricia', 'Ramiro', 'Sofía', 'Tomás', 'Verónica', 'Wilson', 'Ximena', 'Zoila',
]; // prettier-ignore
const LAST_NAMES = [
  'Andrade', 'Benítez', 'Cevallos', 'Delgado', 'Espinoza', 'Farinango', 'Guamán', 'Herrera', 'Intriago', 'Jaramillo',
  'Loor', 'Mendoza', 'Narváez', 'Ochoa', 'Paredes', 'Quishpe', 'Rosero', 'Salazar', 'Tipán', 'Villacís',
]; // prettier-ignore

/** Two clinical pictures, with codes of the catalogs of the application that belong together. */
const PICTURES = [
  {
    diagnosis: 'M54.5',
    complaint: 'Dolor lumbar al levantar peso y al permanecer sentado más de una hora (dato sintético).',
    zones: ['LUMBAR_SPINE', 'BUTTOCK_RIGHT'],
    scale: ['OSWESTRY', 42],
    findings: ['LUMBAR_FLATTENING', 'TENDERNESS', 'MUSCLE_SPASM'],
    rom: [['TRUNK_FLEXION', 'NONE', 45], ['TRUNK_EXTENSION', 'NONE', 12]],
    strength: [['TRUNK_FLEXORS', 'NONE', 3], ['TRUNK_EXTENSORS', 'NONE', 3]],
    tests: [['LASEGUE', 'RIGHT', 'NEGATIVE'], ['SLUMP', 'RIGHT', 'NEGATIVE']],
    factors: ['SITTING', 'LIFTING', 'LOCAL_HEAT', 'MORNING_STIFFNESS'],
    icf: ['b280', 'b710', 'b730', 'd430', 'd850'],
    interventions: ['MANUAL_THERAPY', 'THERAPEUTIC_EXERCISE', 'STRETCHING'],
    exercises: ['PELVIC_TILT', 'GLUTE_BRIDGE'],
  },
  {
    diagnosis: 'M17.9',
    complaint: 'Dolor de rodilla al subir gradas y al caminar más de veinte minutos (dato sintético).',
    zones: ['KNEE_FRONT_RIGHT', 'KNEE_FRONT_LEFT'],
    scale: ['LYSHOLM', 58],
    findings: ['GENU_VARUM', 'TENDERNESS', 'CREPITUS'],
    rom: [['KNEE_FLEXION', 'RIGHT', 95], ['KNEE_EXTENSION', 'RIGHT', -5]],
    strength: [['KNEE_EXTENSORS', 'RIGHT', 3], ['KNEE_FLEXORS', 'RIGHT', 4]],
    tests: [['MCMURRAY', 'RIGHT', 'NEGATIVE'], ['VARUS_STRESS', 'RIGHT', 'NEGATIVE']],
    factors: ['STAIRS', 'WALKING', 'REST', 'MORNING_STIFFNESS'],
    icf: ['b280', 'b710', 'b730', 'd450', 'd910'],
    interventions: ['MANUAL_THERAPY', 'THERAPEUTIC_EXERCISE', 'STRENGTHENING'],
    exercises: ['QUADRICEPS_SET', 'STRAIGHT_LEG_RAISE'],
  },
]; // prettier-ignore
const FLAGS = [
  'UNEXPLAINED_WEIGHT_LOSS', 'FEVER', 'CANCER_HISTORY', 'NON_MECHANICAL_NIGHT_PAIN', 'SPHINCTER_DYSFUNCTION',
  'SADDLE_ANESTHESIA', 'PROGRESSIVE_NEUROLOGICAL_DEFICIT', 'MAJOR_TRAUMA', 'FEAR_AVOIDANCE', 'CATASTROPHIZING',
  'LOW_RECOVERY_EXPECTATION', 'WORK_CONFLICT',
]; // prettier-ignore
const ADDRESS = [
    '17',
    '1701',
    '170156',
    'Calle Ficticia',
    'N10-20',
    'Avenida de Prueba',
    'Edificio de prueba',
];
const ADDRESS_COLUMNS =
    'province_code canton_code parish_code main_street street_number cross_street address_reference';

/** The encrypted columns the generator fills: run.mjs checks in the database that none of them is plain. */
export const ENCRYPTED_COLUMNS = {
    treatments: ['chief_complaint'],
    clinical_backgrounds: ['allergy_details', 'note'],
    clinical_background_medications: ['name', 'dosage'],
    treatment_anamneses: ['expectations'],
    assessments: ['posture_note', 'palpation_note'],
    treatment_plans: ['icf_note'],
    therapy_sessions: ['activities_performed', 'clinical_observations', 'patient_instructions'],
};

/** yyyy-MM-dd in Quito, some days from now. */
function quitoDate(daysFromNow) {
    const moment = new Date(Date.now() + daysFromNow * 24 * 60 * 60 * 1000);
    return new Intl.DateTimeFormat('en-CA', { timeZone: 'America/Guayaquil' }).format(moment);
}

/** The same encryption as ClinicalDataCipher.encrypt. */
function cipherOf(base64Key) {
    const key = Buffer.from(base64Key, 'base64');
    const keyId = createHash('sha256').update(key).digest('hex').slice(0, 8);
    return (text) => {
        const iv = randomBytes(12);
        const cipher = createCipheriv('aes-256-gcm', key, iv);
        const encrypted = Buffer.concat([cipher.update(text, 'utf8'), cipher.final()]);
        const payload = Buffer.concat([iv, encrypted, cipher.getAuthTag()]);
        return `enc:v1:${keyId}:${payload.toString('base64')}`;
    };
}

/** The rows of a table, with their ids, as COPY ... FROM stdin. */
class Table {
    rows = [];

    constructor(name, columns) {
        this.name = name;
        this.columns = ['id', ...columns.trim().split(/\s+/)];
    }

    add(...values) {
        if (values.length !== this.columns.length - 1) {
            throw new Error(
                `${this.name} expects ${this.columns.length - 1} values, not ${values.length}`,
            );
        }
        const id = this.rows.length + 1;
        this.rows.push([id, ...values]);
        return id;
    }

    toSql() {
        const field = (value) =>
            value === null
                ? '\\N'
                : String(value).replace(
                      /[\\\t\n\r]/g,
                      (c) => ({ '\\': '\\\\', '\t': '\\t', '\n': '\\n', '\r': '\\r' })[c],
                  );
        const lines = this.rows.map((row) => row.map(field).join('\t'));
        return [
            `COPY ${this.name} (${this.columns.join(', ')}) FROM stdin;`,
            ...lines,
            '\\.',
            `SELECT setval(pg_get_serial_sequence('${this.name}', 'id'), ${this.rows.length});`,
            '',
        ].join('\n');
    }
}

function uniqueNationalIds(count) {
    const ids = new Set();
    while (ids.size < count) {
        ids.add(nationalId());
    }
    return [...ids];
}

/**
 * @param accounts          email and BCrypt hash of each physiotherapist; the password never reaches the generator
 * @param clinicalDataKey   CLINICAL_DATA_KEY of the run
 * @param texts             versions of the legal texts in force
 * @returns the SQL, what the scenario needs to know of each patient and the expected rows of every table
 */
export function generate({ accounts, clinicalDataKey, texts }) {
    const enc = cipherOf(clinicalDataKey);
    const ids = uniqueNationalIds(PHYSIOTHERAPISTS + PATIENTS);
    const at = (date, time) => `${date} ${time}:00-05`;
    const start = quitoDate(-TREATMENT_AGE_DAYS);
    const registered = at(start, '08:00');

    const tables = {
    users: new Table('users', 'email password_hash full_name role email_verified_at created_at'),
    staff: new Table('staff_records', `user_id national_id first_name last_name birth_date sex phone email ${ADDRESS_COLUMNS}`),
    terms: new Table('staff_terms_acceptances', 'user_id version accepted_at'),
    patients: new Table('patients', `national_id medical_record_number first_name last_name birth_date sex phone ${ADDRESS_COLUMNS}
      occupation_code education_level has_health_insurance admission_date created_at`),
    consents: new Table('patient_consents', 'patient_id consent_type text_version channel exception_reason granted_at'),
    records: new Table('clinical_records', 'patient_id created_by created_at'),
    backgrounds: new Table('clinical_backgrounds', `clinical_record_id physical_activity smoking sleep_quality work_demand
      has_allergies allergy_details pacemaker pregnancy metal_implants active_cancer impaired_sensation anticoagulation
      deep_vein_thrombosis epilepsy note created_by created_at`),
    conditions: new Table('clinical_background_conditions', 'background_id kind condition_code'),
    medications: new Table('clinical_background_medications', 'background_id name dosage'),
    treatments: new Table('treatments', `clinical_record_id diagnosis_code chief_complaint severity initial_pain_score
      planned_sessions status start_date created_by created_at`),
    responsibles: new Table('responsible_assignments', 'treatment_id physiotherapist_id valid_from'),
    anamneses: new Table('treatment_anamneses', `treatment_id onset_value onset_unit mechanism course irritability
      expectations created_by created_at`),
    factors: new Table('treatment_anamnesis_factors', 'anamnesis_id factor_code'),
    flags: new Table('treatment_anamnesis_flags', 'anamnesis_id flag_code positive'),
    assessments: new Table('assessments', `treatment_id kind assessed_on posture_note palpation_note pain_map_recorded
      completed_sessions_at created_by created_at`),
    findings: new Table('assessment_findings', 'assessment_id finding_code'),
    rom: new Table('assessment_rom_measurements', 'assessment_id movement_code side active_degrees'),
    strength: new Table('assessment_strength_grades', 'assessment_id muscle_group_code side grade'),
    tests: new Table('assessment_special_tests', 'assessment_id test_code side result'),
    scales: new Table('assessment_scale_scores', 'assessment_id scale_code scored_on score'),
    initialZones: new Table('assessment_pain_zones', 'assessment_id zone_code intensity pain_types pattern depth'),
    plans: new Table('treatment_plans', 'treatment_id frequency_per_week icf_note created_by created_at'),
    icf: new Table('treatment_plan_icf_items', 'plan_id icf_code'),
    planned: new Table('treatment_plan_interventions', 'plan_id intervention_code'),
    goals: new Table('treatment_goals', `treatment_id term template_code metric metric_reference target_value target_weeks
      created_by created_at`),
    sessions: new Table('therapy_sessions', `treatment_id responsible_id sequence_number session_date session_time
      session_type activities_performed clinical_observations patient_instructions pain_score progress_status status
      pain_map_recorded compared_to_previous tolerance created_by created_at`),
    sessionZones: new Table('therapy_session_pain_zones', 'therapy_session_id zone_code intensity pain_types pattern depth'),
    measurements: new Table('therapy_session_measurements', 'therapy_session_id kind code side measured_value'),
    applied: new Table('therapy_session_interventions', 'therapy_session_id intervention_code duration_minutes'),
    exercises: new Table('therapy_session_home_exercises', `therapy_session_id exercise_code sets repetitions
      times_per_day`),
  }; // prettier-ignore

    for (const [index, { email, hash }] of accounts.entries()) {
        const firstName = FIRST_NAMES[index];
        const lastName = `${LAST_NAMES[index]} ${LAST_NAMES[19 - index]}`;
        const userId = tables.users.add(
      email, hash, `${firstName} ${lastName}`, 'PHYSIOTHERAPIST', registered, registered,
    ); // prettier-ignore
        tables.staff.add(
      userId, ids[index], firstName, lastName, '1988-05-14', 'FEMALE', `0990001${String(index).padStart(3, '0')}`,
      email, ...ADDRESS,
    ); // prettier-ignore
        tables.terms.add(userId, texts.staffTerms, registered);
    }

    const patients = [];
    for (let index = 0; index < PATIENTS; index++) {
        const physiotherapist = (index % PHYSIOTHERAPISTS) + 1;
        const picture = PICTURES[index % PICTURES.length];
        const identification = ids[PHYSIOTHERAPISTS + index];
        // Every pair of surnames is different, so a search by surname always finds its patient on the first page
        const lastName = `${LAST_NAMES[index % 20]} ${LAST_NAMES[(index + 1 + Math.floor(index / 20)) % 20]}`;
        const patientId = tables.patients.add(
      identification, identification, FIRST_NAMES[(index * 7) % 20], lastName,
      `${1950 + (index % 50)}-0${1 + (index % 9)}-15`, index % 2 ? 'MALE' : 'FEMALE',
      `0990002${String(index).padStart(3, '0')}`, ...ADDRESS, 'TEACHER', 'Superior', false, start, registered,
    ); // prettier-ignore
        tables.consents.add(
      patientId, 'DATA_PROCESSING', texts.dataProcessing, 'PHYSICAL_SIGNATURE',
      'Paciente sintético sin correo electrónico.', registered,
    ); // prettier-ignore

        const recordId = tables.records.add(patientId, physiotherapist, registered);
        const backgroundId = tables.backgrounds.add(
      recordId, 'OCCASIONAL', 'NEVER', 'FAIR', 'LIGHT', true, enc('Penicilina (dato sintético)'), false, false, false,
      false, false, false, false, false, enc('Sin cirugías previas. Nota sintética de la prueba de rendimiento.'),
      physiotherapist, registered,
    ); // prettier-ignore
        tables.conditions.add(backgroundId, 'PERSONAL', 'HYPERTENSION');
        tables.conditions.add(backgroundId, 'FAMILY', 'DIABETES');
        tables.medications.add(backgroundId, enc('Losartán (dato sintético)'), enc('50 mg al día'));

        const initialPain = 6 + (index % 4);
        const complaint = `${picture.complaint} Caso ${index + 1}.`;
        const treatmentId = tables.treatments.add(
      recordId, picture.diagnosis, enc(complaint), 'MODERATE', initialPain, PLANNED_SESSIONS, 'ACTIVE', start,
      physiotherapist, registered,
    ); // prettier-ignore
        tables.responsibles.add(treatmentId, physiotherapist, registered);

        const anamnesisId = tables.anamneses.add(
      treatmentId, 3, 'MONTHS', 'INSIDIOUS', 'SAME', 'MEDIUM', enc('Volver a trabajar sin dolor (dato sintético).'),
      physiotherapist, registered,
    ); // prettier-ignore
        picture.factors.forEach((factor) => tables.factors.add(anamnesisId, factor));
        FLAGS.forEach((flag) => tables.flags.add(anamnesisId, flag, false));

        const assessmentId = tables.assessments.add(
      treatmentId, 'INITIAL', start, enc('Postura en descarga del lado doloroso (dato sintético).'),
      enc('Dolor a la presión y aumento del tono (dato sintético).'), true, 0, physiotherapist, registered,
    ); // prettier-ignore
        picture.findings.forEach((finding) => tables.findings.add(assessmentId, finding));
        picture.rom.forEach((row) => tables.rom.add(assessmentId, ...row));
        picture.strength.forEach((row) => tables.strength.add(assessmentId, ...row));
        picture.tests.forEach((row) => tables.tests.add(assessmentId, ...row));
        tables.scales.add(assessmentId, picture.scale[0], start, picture.scale[1]);
        picture.zones.forEach((zone, position) =>
            tables.initialZones.add(
                assessmentId,
                zone,
                initialPain - position,
                'DULL,STIFFNESS',
                'INTERMITTENT',
                'DEEP',
            ),
        );

        const planId = tables.plans.add(
      treatmentId, 2, enc('Limitación para cargar peso y para el trabajo (dato sintético).'), physiotherapist, registered,
    ); // prettier-ignore
        picture.icf.forEach((code) => tables.icf.add(planId, code));
        picture.interventions.forEach((code) => tables.planned.add(planId, code));
        tables.goals.add(
      treatmentId, 'SHORT', 'REDUCE_PAIN', 'PAIN_SCORE', null, 3, 6, physiotherapist, registered,
    ); // prettier-ignore
        tables.goals.add(
      treatmentId, 'LONG', 'IMPROVE_RANGE_OF_MOTION', 'ROM_DEGREES', picture.rom[0][0], picture.rom[0][2] + 20, 10,
      physiotherapist, registered,
    ); // prettier-ignore

        let observations;
        for (const [position, day] of SESSION_DAYS.entries()) {
            const date = quitoDate(day - TREATMENT_AGE_DAYS);
            const time = `${String(8 + (index % 9)).padStart(2, '0')}:00`;
            const pain = Math.max(2, initialPain - Math.floor((position + 1) / 2));
            observations =
                `Sesión ${position + 1} del caso ${index + 1}. Tolera la carga indicada sin aumento del dolor y conserva la ` +
                'alineación durante el ejercicio. Se mantiene la progresión prevista (dato sintético).';
            const sessionId = tables.sessions.add(
        treatmentId, physiotherapist, position + 1, date, time, 'Terapia manual y ejercicio',
        enc('Movilización suave, ejercicio guiado y estiramiento final con control del dolor (dato sintético).'),
        enc(observations), enc('Calor local quince minutos y caminar veinte minutos al día (dato sintético).'), pain,
        'IMPROVING', 'COMPLETED', true, 'BETTER', 'GOOD', physiotherapist, at(date, time),
      ); // prettier-ignore
            tables.sessionZones.add(
                sessionId,
                picture.zones[0],
                pain,
                'DULL',
                'INTERMITTENT',
                'DEEP',
            );
            const [movement, movementSide, degrees] = picture.rom[0];
            tables.measurements.add(
                sessionId,
                'ROM',
                movement,
                movementSide,
                degrees + 2 * position,
            );
            const [group, groupSide, grade] = picture.strength[0];
            tables.measurements.add(
                sessionId,
                'STRENGTH',
                group,
                groupSide,
                position < 5 ? grade : grade + 1,
            );
            picture.interventions.forEach((code) => tables.applied.add(sessionId, code, 15));
            picture.exercises.forEach((code) => tables.exercises.add(sessionId, code, 3, 10, 2));
        }
        patients.push({
      id: patientId, treatmentId, physiotherapist, nationalId: identification, lastName, zone: picture.zones[0],
      movement: picture.rom[0], interventions: picture.interventions, exercises: picture.exercises,
      // What the check before measuring compares with the answers of the API, to know that the text decrypts
      chiefComplaint: complaint, lastObservations: observations,
    }); // prettier-ignore
    }

    const all = Object.values(tables);
    return {
        sql: [
            'BEGIN;',
            ...all.map((table) => table.toSql()),
            'COMMIT;',
            'VACUUM ANALYZE;',
            '',
        ].join('\n'),
        patients,
        counts: Object.fromEntries(all.map((table) => [table.name, table.rows.length])),
    };
}

/** One password per physiotherapist, different in every run: at least a letter and a number. */
export function newAccounts() {
    return Array.from({ length: PHYSIOTHERAPISTS }, (_, index) => ({
        email: `fisio.${index + 1}@example.com`,
        password: `${randomBytes(18).toString('base64url')}${randomInt(10)}a`,
    }));
}
