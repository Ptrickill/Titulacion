// PRU-03 (RHE-63, CP-13): a physiotherapist looks for a patient, reads the record and the timeline, registers a SOAP
// session and looks again. Runs inside the k6 container of perf/compose.yml; perf/run.mjs starts it.
//
// Each operation sends what its page sends, in the same order: http.batch for what the page asks for at once, and one
// after another what depends on an earlier answer. Its time goes from the first request to the last answer.
import { check, fail, sleep } from 'k6';
import exec from 'k6/execution';
import http from 'k6/http';
import { Counter, Rate, Trend } from 'k6/metrics';

const BASE = 'http://web';
const USERS = 20;
const RAMP_SECONDS = Number(__ENV.PERF_RAMP_SECONDS);
const MEASURED_SECONDS = Number(__ENV.PERF_MEASURED_SECONDS);
const { patients, patientsPerPhysiotherapist } = JSON.parse(open('./data/patients.json'));
const accounts = JSON.parse(__ENV.PERF_ACCOUNTS);

const operationTime = new Trend('operation_time', true);
const requestErrors = new Rate('request_errors');
const sessionsCreated = new Counter('sessions_created');

const OPERATIONS = ['search', 'record', 'timeline', 'form', 'register', 'review'];
const REQUESTS = [
    'GET /api/physio/patients (asignados)',
    'GET /api/physio/patients (todos)',
    'GET /api/patients/{id}/clinical-record',
    'GET /api/treatments/{id}/assessment',
    'GET /api/patients/{id}',
    'GET /api/treatments/{id}/timeline',
    'GET /api/treatments/{id}',
    'GET /api/treatments/{id}/therapy-sessions',
    'GET /api/physio/equipment-units',
    'GET /api/treatments/{id}/body-chart',
    'POST /api/treatments/{id}/therapy-sessions',
];

const MEASURED = 'phase:measured';
const TWO_SECONDS = ['p(95)<=2000'];
const thresholds = {
    // The goal of CP-13: every request together, and every operation
    [`http_req_duration{${MEASURED}}`]: TWO_SECONDS,
    [`request_errors{${MEASURED}}`]: ['rate<0.01'],
    [`http_req_failed{${MEASURED}}`]: ['rate<0.01'],
    // Always met: k6 only reports the values of a tag that has a threshold
    [`http_reqs{${MEASURED}}`]: ['count>=0'],
    'http_req_duration{phase:ramp}': ['max>=0'],
    'request_errors{phase:ramp}': ['rate>=0'],
};
for (const operation of OPERATIONS) {
    thresholds[`operation_time{operation:${operation},${MEASURED}}`] = TWO_SECONDS;
    thresholds[`operation_time{operation:${operation},phase:ramp}`] = ['max>=0'];
}
// Minute by minute, to tell a slow start from a limit that is always there
const MINUTES = Math.ceil(MEASURED_SECONDS / 60);
for (let minute = 1; minute <= MINUTES; minute++) {
    thresholds[`http_req_duration{minute:${minute}}`] = ['max>=0'];
    for (const operation of OPERATIONS) {
        thresholds[`operation_time{operation:${operation},minute:${minute}}`] = ['max>=0'];
    }
}
for (const name of REQUESTS) {
    thresholds[`http_req_duration{name:${name},${MEASURED}}`] = ['max>=0'];
}

export const options = {
    scenarios: {
        care: {
            executor: 'ramping-vus',
            startVUs: 0,
            stages: [
                { duration: `${RAMP_SECONDS}s`, target: USERS },
                { duration: `${MEASURED_SECONDS}s`, target: USERS },
            ],
            // Nobody is cut in the middle: a session registered without reading its answer would break the final count
            gracefulStop: '120s',
            gracefulRampDown: '120s',
        },
    },
    thresholds,
    setupTimeout: '180s',
    summaryTrendStats: ['count', 'avg', 'med', 'p(95)', 'max'],
};

/** Signs every account in, once, and checks that a record reads and decrypts. Nothing is measured here. */
export function setup() {
    const tokens = accounts.map(({ email, password }) => {
        const response = http.post(`${BASE}/api/auth/login`, JSON.stringify({ email, password }), {
            headers: { 'Content-Type': 'application/json' },
        });
        if (response.status !== 200) {
            fail(`A login answered ${response.status}`);
        }
        return response.json('token');
    });
    const patient = patients[0];
    const read = (path) => {
        const response = http.get(`${BASE}${path}`, bearer(tokens[patient.physiotherapist - 1]));
        if (response.status !== 200) {
            fail(`${path} answered ${response.status} before the test`);
        }
        return response.json();
    };
    const record = read(`/api/patients/${patient.id}/clinical-record`);
    const sessions = read(`/api/treatments/${patient.treatmentId}/timeline`).sessions;
    const complaint = read(`/api/treatments/${patient.treatmentId}`).chiefComplaint;
    if (
        record.activeTreatment.id !== patient.treatmentId ||
        complaint !== patient.chiefComplaint ||
        sessions.length !== patient.sessions ||
        sessions[sessions.length - 1].clinicalObservations !== patient.lastObservations
    ) {
        fail('The record of the first patient is not the one that was loaded');
    }
    // perf/run.mjs reads this line to know which samples of CPU and memory belong to the measured minutes
    console.log('READY');
    return { tokens };
}

export default function ({ tokens }) {
    const account = (exec.vu.idInTest - 1) % accounts.length;
    const auth = bearer(tokens[account]);
    // Half of the searches among the own patients ("Asignados a mí") and half among all of them ("Todos")
    const everyPatient = (exec.vu.idInTest + exec.vu.iterationInScenario) % 2 === 0;
    const patient = choosePatient(account + 1, everyPatient);
    const base = `/api/treatments/${patient.treatmentId}`;
    const get = (name, path, valid) => ({ name: `GET ${name}`, path, valid });
    const personalData = () =>
        get('/api/patients/{id}', `/api/patients/${patient.id}`, (body) => body.id === patient.id);
    const treatment = () =>
        get('/api/treatments/{id}', base, (body) => body.id === patient.treatmentId);
    const timeline = (valid) => get('/api/treatments/{id}/timeline', `${base}/timeline`, valid);
    const sessionPage = (size, valid) =>
        get(
            '/api/treatments/{id}/therapy-sessions',
            `${base}/therapy-sessions?page=0&size=${size}`,
            valid,
        );

    // "Mis Pacientes" opens with "Asignados a mí"; then "Todos", if it is asked for; then what is typed
    operation('search', () => {
        const list = (all, query, valid) =>
            one(
                auth,
                get(
                    `/api/physio/patients (${all ? 'todos' : 'asignados'})`,
                    `/api/physio/patients?q=${encodeURIComponent(query)}&page=0&size=10${all ? '' : '&assignedToMe=true'}`,
                    valid,
                ),
            );
        list(false, '', (page) => page.totalElements === patientsPerPhysiotherapist);
        if (everyPatient) {
            list(true, '', (page) => page.totalElements === patients.length);
        }
        const query = Math.random() < 0.7 ? patient.lastName : patient.nationalId.slice(0, 8);
        list(everyPatient, query, (page) => page.content.some((row) => row.id === patient.id));
    });
    pause(2, 4);

    // The record first; its "Resumen" tab reads the assessment when the record has arrived
    operation('record', () => {
        one(
            auth,
            get(
                '/api/patients/{id}/clinical-record',
                `/api/patients/${patient.id}/clinical-record`,
                (body) => body.activeTreatment.id === patient.treatmentId,
            ),
        );
        const summary = [
            get(
                '/api/treatments/{id}/assessment',
                `${base}/assessment`,
                (body) => body.editBlocked === null,
            ),
        ];
        if (exec.vu.iterationInScenario === 0) {
            // Once per session of the browser
            summary.push(
                get(
                    '/api/clinical-catalogs',
                    '/api/clinical-catalogs',
                    (body) => body.interventions.length > 0,
                ),
            );
        }
        together(auth, summary);
    });
    pause(4, 8);

    operation('timeline', () =>
        together(auth, [
            personalData(),
            timeline((body) => body.sessions.length >= patient.sessions),
        ]),
    );
    pause(3, 6);

    operation('form', () => {
        together(auth, [
            personalData(),
            treatment(),
            sessionPage(1, (page) => page.totalElements >= patient.sessions),
            get('/api/physio/equipment-units', '/api/physio/equipment-units', (units) =>
                Array.isArray(units),
            ),
        ]);
        // Turning the pain map on copies the last one
        one(
            auth,
            get(
                '/api/treatments/{id}/body-chart',
                `${base}/body-chart`,
                (body) => body.points.length >= patient.sessions,
            ),
        );
    });
    pause(8, 14);

    let created = null;
    operation('register', () => {
        const response = http.post(
            `${BASE}${base}/therapy-sessions`,
            JSON.stringify(newSession(patient)),
            {
                headers: { ...auth.headers, 'Content-Type': 'application/json' },
                tags: { name: 'POST /api/treatments/{id}/therapy-sessions' },
            },
        );
        if (response.status === 201) {
            sessionsCreated.add(1);
            created = response.json();
        }
        record(
            'POST /api/treatments/{id}/therapy-sessions',
            response,
            201,
            (body) => body.sequenceNumber > patient.sessions,
        );
    });
    pause(1, 2);

    // After saving, the page goes to the list of sessions; then the physiotherapist opens the timeline again
    operation('review', () => {
        together(auth, [
            treatment(),
            sessionPage(
                10,
                (page) => created !== null && page.totalElements >= created.sequenceNumber,
            ),
        ]);
        together(auth, [
            personalData(),
            timeline(
                (body) =>
                    created !== null && body.sessions.some((session) => session.id === created.id),
            ),
        ]);
    });
    pause(3, 5);
}

/** The phase is the moment the operation starts: the climb, the minutes that count or the end of the last rounds. */
function operation(name, run) {
    const elapsed = (Date.now() - exec.scenario.startTime) / 1000;
    const phase =
        elapsed < RAMP_SECONDS
            ? 'ramp'
            : elapsed < RAMP_SECONDS + MEASURED_SECONDS
              ? 'measured'
              : 'closing';
    exec.vu.metrics.tags.phase = phase;
    exec.vu.metrics.tags.minute =
        phase === 'measured' ? String(Math.floor((elapsed - RAMP_SECONDS) / 60) + 1) : 'none';
    const start = Date.now();
    run();
    operationTime.add(Date.now() - start, { operation: name });
}

function one(auth, { name, path, valid }) {
    record(name, http.get(`${BASE}${path}`, { ...auth, tags: { name } }), 200, valid);
}

function together(auth, requests) {
    const responses = http.batch(
        requests.map(({ name, path }) => [
            'GET',
            `${BASE}${path}`,
            null,
            { ...auth, tags: { name } },
        ]),
    );
    requests.forEach(({ name, valid }, index) => record(name, responses[index], 200, valid));
}

/** An error is an unexpected status and also a right status with a wrong content. Never prints the answer. */
function record(name, response, status, valid) {
    let good = false;
    try {
        good = response.status === status && valid(response.json());
    } catch {
        good = false;
    }
    check(good, { 'the answer is the expected one': (value) => value }, { name });
    requestErrors.add(!good, { name });
    if (!good) {
        console.error(
            `${name} answered ${response.status} (${response.error_code}) in ${Math.round(response.timings.duration)} ms`,
        );
    }
}

function choosePatient(physiotherapist, everyPatient) {
    const list = everyPatient
        ? patients
        : patients.filter((patient) => patient.physiotherapist === physiotherapist);
    return list[Math.floor(Math.random() * list.length)];
}

/** A SOAP session of today, as the form sends it. */
function newSession({ zone, movement: [code, side, value], interventions, exercises }) {
    // Quito is UTC-5 the whole year
    const now = new Date(Date.now() - 5 * 60 * 60 * 1000).toISOString();
    const painScore = 2 + Math.floor(Math.random() * 3);
    return {
        sessionDate: now.slice(0, 10),
        sessionTime: now.slice(11, 16),
        sessionType: 'Terapia manual y ejercicio',
        activitiesPerformed:
            'Movilización suave y ejercicio guiado con control del dolor (dato sintético).',
        clinicalObservations:
            'Tolera la carga indicada sin aumento del dolor y conserva la alineación durante el ejercicio. Se mantiene la ' +
            'progresión prevista (dato sintético).',
        patientInstructions:
            'Calor local quince minutos y caminar veinte minutos al día (dato sintético).',
        painScore,
        progressStatus: 'IMPROVING',
        status: 'COMPLETED',
        painMap: [
            {
                zone,
                intensity: painScore,
                types: ['DULL'],
                pattern: 'INTERMITTENT',
                depth: 'DEEP',
                radiatesTo: null,
            },
        ],
        appointmentId: null,
        comparedToPrevious: 'BETTER',
        tolerance: 'GOOD',
        measurements: [{ kind: 'ROM', code, side, value: value + 20 }],
        interventions: interventions.map((intervention) => ({ intervention, durationMinutes: 15 })),
        homeExercises: exercises.map((exercise) => ({
            exercise,
            sets: 3,
            repetitions: 10,
            timesPerDay: 2,
        })),
    };
}

function bearer(token) {
    return { headers: { Authorization: `Bearer ${token}` } };
}

/** Reading and typing time, in seconds. */
function pause(min, max) {
    sleep(min + Math.random() * (max - min));
}

/** Only the metrics: the data of setup() carries the tokens of the accounts. */
export function handleSummary({ metrics, state }) {
    return { stdout: JSON.stringify({ metrics, durationMs: state.testRunDurationMs }) };
}
