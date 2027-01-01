// PRU-03 (RHE-63, CP-13): one command builds the backend image once and, for each run, starts an empty application
// with the limits of Render, loads the synthetic data, measures and removes everything.
//
//   npm run perf                 the three complete runs of CP-13 (about half an hour)
//   npm run perf -- --runs=1     fewer runs
//   npm run perf -- --smoke      one run of a minute, to know that the test works: never a result
//
// The passwords and keys are generated for each run and live only in the environment of the processes. The results stay
// in perf-results/, which Git ignores; npm run -s perf:report writes them as Markdown.
import { spawn, spawnSync } from 'node:child_process';
import { randomBytes } from 'node:crypto';
import { mkdirSync, readFileSync, rmSync, writeFileSync } from 'node:fs';
import { cpus, totalmem } from 'node:os';
import { dirname, join } from 'node:path';
import { fileURLToPath } from 'node:url';
import {
    ENCRYPTED_COLUMNS,
    generate,
    newAccounts,
    PATIENTS,
    PHYSIOTHERAPISTS,
    SESSIONS_PER_PATIENT,
} from './data.mjs';
import { keepAwake, Monitor, powerSource, readCgroup } from './resources.mjs';

const perfDir = dirname(fileURLToPath(import.meta.url));
const resultsDir = join(perfDir, '..', 'perf-results');
const dataDir = join(resultsDir, 'data');
const legalDir = join(perfDir, '..', '..', 'backend', 'src', 'main', 'resources', 'legal');
const IMAGE = 'rehab-elite-perf-backend';

const smoke = process.argv.includes('--smoke');
const runsOption = process.argv.find((option) => option.startsWith('--runs='));
const runs = smoke ? 1 : Number(runsOption?.slice('--runs='.length) ?? 3);
const rampSeconds = smoke ? 10 : 30;
const measuredSeconds = smoke ? 50 : 300;
const MAX_STOP_SECONDS = 5;

let interrupted = false;
// Ctrl + C reaches Docker and k6 too; this process stays to remove the containers
process.on('SIGINT', () => (interrupted = true));

const compose = (...args) => ['compose', '--file', join(perfDir, 'compose.yml'), ...args];

/** Runs docker and resolves with its output; the error never carries the input, which may have a password. */
function docker(args, { env = {}, input = '', onError } = {}) {
    return new Promise((resolve, reject) => {
        const child = spawn('docker', args, { env: { ...process.env, ...env } });
        let output = '';
        let errors = '';
        child.stdout.on('data', (chunk) => (output += chunk));
        child.stderr.on('data', (chunk) => {
            errors += chunk;
            onError?.(String(chunk));
        });
        child.stdin.on('error', () => undefined);
        child.stdin.end(input);
        child.on('error', reject);
        child.on('exit', (code) => resolve({ code: code ?? 1, output, errors }));
    });
}

async function must(what, args, options) {
    const { code, output, errors } = await docker(args, options);
    if (interrupted) {
        throw new Error('Interrupted');
    }
    if (code !== 0) {
        throw new Error(`${what} failed with code ${code}:\n${errors.slice(-2000)}`);
    }
    return output;
}

const psql = (env, sql, database = 'rehab_elite') =>
    must(
        'psql',
        compose(
            'exec',
            '-T',
            'db',
            'psql',
            '-U',
            'rehab_perf',
            '-d',
            database,
            '-v',
            'ON_ERROR_STOP=1',
            '-qAt',
            '-f',
            '-',
        ),
        { env, input: sql },
    );

const say = (text) =>
    console.log(`[${new Date().toLocaleTimeString('es-EC', { hour12: false })}] ${text}`);

async function remove() {
    await docker(
        compose('--profile', 'load', 'down', '--volumes', '--remove-orphans', '--timeout', '5'),
    );
    rmSync(dataDir, { recursive: true, force: true });
}

const legalVersion = (file) =>
    /^version: (\S+)/m.exec(readFileSync(join(legalDir, file), 'utf8'))[1];

/** BCrypt with pgcrypto, in another database of the same server: the application's has no extension of the test. */
async function hash(env, accounts) {
    const output = await psql(
        env,
        [
            // An error would write its statement, with the password, in the log of the server
            'SET log_min_error_statement = panic;',
            'CREATE EXTENSION pgcrypto;',
            ...accounts.map(({ password }) => `SELECT crypt('${password}', gen_salt('bf', 10));`),
            'DROP EXTENSION pgcrypto;',
        ].join('\n'),
        'postgres',
    );
    const hashes = output.trim().split(/\s+/);
    return accounts.map(({ email }, index) => ({ email, hash: hashes[index] }));
}

/** Loads the data and checks the rows of every table and that no clinical text is plain. */
async function load(env, accounts) {
    const data = generate({
        accounts: await hash(env, accounts),
        clinicalDataKey: env.PERF_CLINICAL_DATA_KEY,
        texts: {
            dataProcessing: legalVersion('consent-data-processing.md'),
            staffTerms: legalVersion('staff-terms.md'),
        },
    });
    await psql(env, data.sql);
    const counted = await psql(
        env,
        Object.keys(data.counts)
            .map((table) => `SELECT '${table}', count(*) FROM ${table};`)
            .join('\n'),
    );
    for (const line of counted.trim().split('\n')) {
        const [table, rows] = line.split('|');
        if (Number(rows) !== data.counts[table]) {
            throw new Error(`${table} has ${rows} rows instead of ${data.counts[table]}`);
        }
    }
    const plain = await psql(
        env,
        Object.entries(ENCRYPTED_COLUMNS)
            .flatMap(([table, columns]) =>
                columns.map(
                    (column) =>
                        `SELECT count(*) FROM ${table} WHERE ${column} NOT LIKE 'enc:v1:%';`,
                ),
            )
            .join('\n'),
    );
    if (
        plain
            .trim()
            .split('\n')
            .some((rows) => rows !== '0')
    ) {
        throw new Error('There is clinical text without encryption');
    }
    mkdirSync(dataDir, { recursive: true });
    writeFileSync(
        join(dataDir, 'patients.json'),
        JSON.stringify({
            patients: data.patients.map((patient) => ({
                ...patient,
                sessions: SESSIONS_PER_PATIENT,
            })),
            patientsPerPhysiotherapist: PATIENTS / PHYSIOTHERAPISTS,
        }),
    );
    return data.counts;
}

/** What the database says of the sessions once the load has ended. */
async function integrity(env) {
    const output = await psql(
        env,
        `SELECT json_build_object(
       'newSessions', (SELECT count(*) - ${PATIENTS * SESSIONS_PER_PATIENT} FROM therapy_sessions),
       'repeatedNumbers', (SELECT count(*) FROM (SELECT 1 FROM therapy_sessions
                           GROUP BY treatment_id, sequence_number HAVING count(*) > 1) repeated),
       'treatmentsWithGaps', (SELECT count(*) FROM (SELECT 1 FROM therapy_sessions
                              GROUP BY treatment_id HAVING max(sequence_number) <> count(*)) gaps),
       'auditEntries', (SELECT count(*) FROM audit_logs WHERE action = 'CREATE' AND entity_type = 'TherapySession'),
       'versions', (SELECT count(*) FROM therapy_sessions_aud WHERE revtype = 0),
       'databaseBytes', pg_database_size(current_database()),
       'settings', (SELECT json_object_agg(name, current_setting(name)) FROM pg_settings
                    WHERE name IN ('server_version', 'shared_buffers', 'work_mem', 'max_connections')));`,
    );
    return JSON.parse(output);
}

async function stateOf(env, service) {
    const id = (
        await must('docker compose ps', compose('ps', '--all', '--quiet', service), { env })
    ).trim();
    const [restarts, outOfMemory] = (
        await must('docker inspect', [
            'inspect',
            '--format',
            '{{.RestartCount}} {{.State.OOMKilled}}',
            id,
        ])
    )
        .trim()
        .split(' ');
    return { restarts: Number(restarts), outOfMemory: outOfMemory === 'true' };
}

const cgroups = async (env) =>
    Object.fromEntries(
        await Promise.all(
            ['backend', 'db'].map(async (service) => [
                service,
                await readCgroup((script) =>
                    must(
                        'The reading of the limits',
                        compose('exec', '-T', service, 'sh', '-c', script),
                        {
                            env,
                        },
                    ),
                ),
            ]),
        ),
    );

async function measure(number) {
    const secret = (bytes) => randomBytes(bytes).toString('base64url');
    const env = {
        PERF_DB_PASSWORD: secret(24),
        PERF_JWT_SECRET: secret(48),
        PERF_CLINICAL_DATA_KEY: randomBytes(32).toString('base64'),
        PERF_RAMP_SECONDS: String(rampSeconds),
        PERF_MEASURED_SECONDS: String(measuredSeconds),
    };
    say(`Run ${number} of ${runs}: starting an empty application`);
    await must(
        'The start of the application',
        compose('up', '--detach', '--no-build', '--wait', '--wait-timeout', '900'),
        { env },
    );
    const log = await must('docker compose logs', compose('logs', '--no-color', 'backend'), {
        env,
    });
    const startupSeconds = Number(/Started BackendApplication in ([\d.]+) seconds/.exec(log)?.[1]);
    say(`Backend started in ${startupSeconds} s; loading the data`);
    const accounts = newAccounts();
    const counts = await load(env, accounts);

    const before = await cgroups(env);
    const powerBefore = powerSource();
    const monitor = new Monitor({ project: 'rehab-elite-perf' });
    const startedAt = new Date();
    say(`Measuring: ${rampSeconds} s of climb and ${measuredSeconds} s that count`);
    let readyAt = null;
    const messages = [];
    const load20 = await docker(
        compose(
            '--profile',
            'load',
            'run',
            '--rm',
            '-T',
            '--no-deps',
            'k6',
            'run',
            '--quiet',
            '--no-usage-report',
            '/perf/scenario.js',
        ),
        {
            env: { ...env, PERF_ACCOUNTS: JSON.stringify(accounts) },
            onError: (text) => {
                if (readyAt === null && text.includes('READY')) {
                    readyAt = Date.now();
                }
                messages.push(
                    ...text.split('\n').filter((line) => /level=(error|warning)/.test(line)),
                );
            },
        },
    );
    const samples = monitor.stop();
    if (interrupted) {
        throw new Error('Interrupted');
    }
    // 99: a threshold was not met, which is a result and not a failure of the test
    if (![0, 99].includes(load20.code) || readyAt === null) {
        throw new Error(`k6 ended with code ${load20.code}:\n${load20.errors.slice(-2000)}`);
    }
    const after = await cgroups(env);
    const from = readyAt + rampSeconds * 1000;
    const result = {
        run: number,
        smoke,
        startedAt,
        rampSeconds,
        measuredSeconds,
        startupSeconds,
        counts,
        k6: JSON.parse(load20.output),
        messages: messages.slice(0, 50),
        power: [powerBefore, powerSource()],
        longestStopSeconds: samples.longestStopSeconds,
        resources: samples.between(from, from + measuredSeconds * 1000),
        limits: { before, after },
        state: { backend: await stateOf(env, 'backend'), db: await stateOf(env, 'db') },
        integrity: await integrity(env),
    };
    writeFileSync(join(resultsDir, `run-${number}.json`), JSON.stringify(result, null, 2));
    return result;
}

function problemsOf({ k6: { metrics }, integrity: data, state, longestStopSeconds }) {
    const problems = [];
    if (longestStopSeconds > MAX_STOP_SECONDS) {
        problems.push(
            `the machine stopped for ${Math.round(longestStopSeconds)} s: the run is not valid, whatever it says`,
        );
    }
    const created = metrics.sessions_created?.values.count ?? 0;
    for (const [name, value] of Object.entries({
        'new sessions': data.newSessions,
        'audit entries of the new sessions': data.auditEntries,
        'versions of the new sessions': data.versions,
    })) {
        if (value !== created) {
            problems.push(`${name}: ${value}, and the API answered 201 ${created} times`);
        }
    }
    if (created === 0) {
        problems.push('no session was registered');
    }
    if (data.repeatedNumbers + data.treatmentsWithGaps > 0) {
        problems.push('there are repeated or missing session numbers');
    }
    if (state.backend.restarts + state.db.restarts > 0) {
        problems.push('a container started again during the run');
    }
    for (const [metric, { thresholds }] of Object.entries(metrics)) {
        for (const [rule, { ok }] of Object.entries(thresholds ?? {})) {
            // A run of a minute proves that the test works, not how fast the application is
            if (!ok && !(smoke && rule.startsWith('p('))) {
                problems.push(`${metric} does not meet ${rule}`);
            }
        }
    }
    return problems;
}

function saveEnvironment() {
    const info = (format) =>
        spawnSync('docker', ['info', '--format', format], { encoding: 'utf8' }).stdout.trim();
    const git = spawnSync('git', ['rev-parse', '--short', 'HEAD'], {
        cwd: perfDir,
        encoding: 'utf8',
    });
    writeFileSync(
        join(resultsDir, 'environment.json'),
        JSON.stringify(
            {
                commit: git.stdout.trim(),
                cpu: cpus()[0].model.trim(),
                cores: cpus().length,
                memoryBytes: totalmem(),
                platform: process.platform,
                docker: JSON.parse(
                    info(
                        '{"version":{{json .ServerVersion}},"system":{{json .OperatingSystem}},"cores":{{.NCPU}},"memoryBytes":{{.MemTotal}},"cgroup":{{json .CgroupVersion}}}',
                    ),
                ),
            },
            null,
            2,
        ),
    );
}

let failed = false;
const letSleep = keepAwake();
try {
    // What an interrupted run may have left
    await remove();
    rmSync(resultsDir, { recursive: true, force: true });
    mkdirSync(resultsDir, { recursive: true });
    saveEnvironment();
    say('Building the backend image, once for every run');
    await must('The build of the image', compose('build', 'backend'));
    for (let number = 1; number <= runs; number++) {
        const problems = problemsOf(await measure(number));
        say(
            problems.length === 0
                ? `Run ${number}: every condition is met`
                : `Run ${number}:\n  - ${problems.join('\n  - ')}`,
        );
        failed ||= problems.length > 0;
        await remove();
    }
} catch (error) {
    console.error(error instanceof Error ? error.message : error);
    failed = true;
} finally {
    say('Removing the containers, the data and the image');
    await remove();
    await docker(['image', 'rm', '--force', IMAGE]);
    letSleep();
}
process.exitCode = failed ? 1 : 0;
