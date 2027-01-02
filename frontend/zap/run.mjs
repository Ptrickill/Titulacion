// PRU-04 (RHE-64, CP-16, RNF-02): the active security analysis, with OWASP ZAP against an application in Docker that is
// created for each analysis and removed at the end. It has no option to choose a target: see zap/stack.mjs.
//
//   npm run zap                    the matrix of access and the five analyses, one after the other
//   npm run zap -- --role=patient  one of them: checks, public, reception, physiotherapist, patient or direction
//   npm run zap -- --smoke         the same steps with four rules, to know that the tool works
//
// This output is public in GitHub: it has only counts. The detail of what was found stays in zap-results/, which Git
// ignores.
import { spawnSync } from 'node:child_process';
import { mkdirSync, readFileSync, readdirSync, rmSync, writeFileSync } from 'node:fs';
import { createServer } from 'node:http';
import { dirname, join } from 'node:path';
import { fileURLToPath } from 'node:url';
import { keepAwake } from '../perf/resources.mjs';
import { OMITTED, planOf } from './plan.mjs';
import {
    build,
    down,
    execute,
    frontendDir,
    removeImage,
    resultsDir,
    Stack,
    TARGET,
} from './stack.mjs';
import { PATH_FIELD, verdicts } from './verdicts.mjs';

const zapDir = dirname(fileURLToPath(import.meta.url));
const SESSIONS = {
    checks: 'CHECKS',
    public: 'PUBLIC',
    reception: 'ADMINISTRATOR',
    physiotherapist: 'PHYSIOTHERAPIST',
    patient: 'PATIENT',
    direction: 'OPERATIONS_DIRECTOR',
};
const CHECK_AGENT = 'rehab-elite-check';
const SENTINEL_SECONDS = 20;

const options = process.argv.slice(2);
const smoke = options.includes('--smoke');
const role = options.find((option) => option.startsWith('--role='))?.slice('--role='.length);
const unknown = options.filter((option) => option !== '--smoke' && !option.startsWith('--role='));
if (unknown.length > 0 || (role !== undefined && !(role in SESSIONS))) {
    console.error(
        `The only options are --smoke and --role=${Object.keys(SESSIONS).join('|')}. ` +
            'The target cannot be chosen: an active analysis only attacks its own application in Docker.',
    );
    process.exit(2);
}

let interrupted = false;
process.on('SIGINT', () => (interrupted = true));
const say = (text) =>
    console.log(`[${new Date().toLocaleTimeString('es-EC', { hour12: false })}] ${text}`);
const sleep = (seconds) => new Promise((resolve) => setTimeout(resolve, seconds * 1000));
const save = (name, content) =>
    writeFileSync(
        join(resultsDir, name),
        typeof content === 'string' ? content : JSON.stringify(content, null, 2),
    );

/** What Playwright needs and what it finds, by memory: neither the sessions nor the links touch a file. */
function startHandoff(given) {
    const received = { ...given };
    const server = createServer((request, response) => {
        const name = request.url.slice(1);
        if (request.method === 'GET') {
            response.writeHead(name in received ? 200 : 404, {
                'Content-Type': 'application/json',
            });
            response.end(JSON.stringify(received[name] ?? null));
            return;
        }
        const chunks = [];
        request.on('data', (chunk) => chunks.push(chunk));
        request.on('end', () => {
            received[name] = JSON.parse(Buffer.concat(chunks).toString('utf8'));
            response.end();
        });
    });
    return new Promise((resolve) =>
        server.listen(0, '127.0.0.1', () =>
            resolve({
                received,
                url: `http://127.0.0.1:${server.address().port}`,
                close: () => server.close(),
            }),
        ),
    );
}

async function playwright(project, session, stack, handoff) {
    const { code, output, errors } = await execute(
        process.execPath,
        [
            join(frontendDir, 'node_modules/@playwright/test/cli.js'),
            'test',
            '--config',
            join(zapDir, 'playwright.config.ts'),
            `--project=${project}`,
        ],
        {
            env: {
                ZAP_WEB_URL: stack.webUrl,
                ZAP_PROXY_URL: stack.proxyUrl,
                ZAP_TARGET: TARGET,
                ZAP_DIRECTOR_PASSWORD: stack.directorPassword,
                ZAP_JWT_SECRET: stack.jwtSecret,
                ZAP_SESSION: session,
                ZAP_HANDOFF_URL: handoff.url,
                E2E_MAIL_URL: stack.mailUrl,
            },
        },
    );
    if (code !== 0) {
        save(`${session}-${project}.log`, output + errors);
        throw new Error(`The step "${project}" failed: see zap-results/${session}-${project}.log`);
    }
}

/** ZAP answers its API only at its own address, so it is called inside its container; the key goes by the input. */
async function zapApi(stack, path, parameters = {}) {
    const answer = await stack.inside(
        'zap',
        'curl -sS -K -',
        `url = "http://127.0.0.1:8090/JSON/${path}/?${new URLSearchParams(parameters)}"\n` +
            `header = "X-ZAP-API-Key: ${stack.apiKey}"\n`,
    );
    const body = JSON.parse(answer);
    if (body.code) {
        throw new Error(`ZAP refused ${path}: ${body.code}`);
    }
    return body;
}

/** The session must live until the end: with a dead one, ZAP would attack nothing but 401. */
class Sentinel {
    misses = 0;
    died = false;
    #stop = false;

    constructor(stack, session, token) {
        const path =
            session === 'PUBLIC'
                ? '/api/legal/consents'
                : session === 'PATIENT'
                  ? '/api/portal/personal-data'
                  : '/api/staff/me/personal-data';
        this.check = async () => {
            const response = await fetch(`${stack.webUrl}${path}`, {
                headers: {
                    'User-Agent': CHECK_AGENT,
                    ...(token ? { Authorization: `Bearer ${token}` } : {}),
                },
                signal: AbortSignal.timeout(60_000),
            }).catch(() => null);
            this.misses = response?.ok ? 0 : this.misses + 1;
            this.died ||= [401, 403].includes(response?.status) || this.misses >= 3;
            if (this.misses > 0) {
                this.last = `${new Date().toISOString()} ${response?.status ?? 'no answer'}`;
            }
        };
        this.running = (async () => {
            while (!this.#stop && !this.died) {
                await this.check();
                await sleep(SENTINEL_SECONDS);
            }
        })();
    }

    async stop() {
        this.#stop = true;
        await this.running;
        await this.check();
        this.died ||= this.misses > 0;
    }
}

/** Runs the plan and waits for it. Resolves with the errors of the plan and the rules of each scan. */
async function attack(stack, plan, definition, sentinel) {
    await stack.inside('zap', 'cat > /tmp/openapi.json', JSON.stringify(definition));
    await stack.inside('zap', 'cat > /tmp/plan.yaml', JSON.stringify(plan));
    const { planId } = await zapApi(stack, 'automation/action/runPlan', {
        filePath: '/tmp/plan.yaml',
    });
    let progress;
    let told = 0;
    do {
        await sleep(5);
        if (interrupted) {
            throw new Error('Interrupted');
        }
        progress = await zapApi(stack, 'automation/view/planProgress', { planId });
        const { scans } = await zapApi(stack, 'ascan/view/scans');
        if (Date.now() - told > 120_000) {
            told = Date.now();
            say(
                `  ${scans.map(({ id, progress: done, reqCount }) => `scan ${id}: ${done} %, ${reqCount} requests`).join('; ') || 'importing the definition'}`,
            );
        }
        if (sentinel.died) {
            throw new Error(`The session ended before the analysis: ${sentinel.last}`);
        }
    } while (!progress.finished);
    const { scans } = await zapApi(stack, 'ascan/view/scans');
    const rules = [];
    for (const { id } of scans) {
        const { scanProgress } = await zapApi(stack, 'ascan/view/scanProgress', { scanId: id });
        for (const { Plugin } of scanProgress.flatMap((part) => part.HostProcess ?? [])) {
            const [name, ruleId, , status, millis, requests] = Plugin;
            rules.push({
                scan: scans.length > 1 && id === scans[0].id ? 'api' : 'site',
                id: Number(ruleId),
                name,
                status,
                seconds: Math.round(Number(millis) / 1000),
                requests: Number(requests),
            });
        }
    }
    return { errors: [...progress.error, ...progress.warn], info: progress.info, rules, scans };
}

const templateRegex = (template) =>
    new RegExp(`^${template.replace(/[.]/g, '\\.').replace(/\{\w+\}/g, '[^/]+')}$`);

/** Finds the operation of a path: with a literal segment first, /staff/me before /staff/{id}. */
function operationFinder(docs) {
    const operations = Object.entries(docs.paths)
        .flatMap(([template, methods]) =>
            Object.keys(methods).map((method) => ({
                key: `${method.toUpperCase()} ${template}`,
                method: method.toUpperCase(),
                regex: templateRegex(template),
                variables: template.split('{').length,
            })),
        )
        .sort((a, b) => a.variables - b.variables);
    return (method, path) =>
        operations.find((operation) => operation.method === method && operation.regex.test(path))
            ?.key;
}

/** Requests of ZAP by operation, from the log of the web server. */
function coverageOf(requests, operations, find, from) {
    const coverage = Object.fromEntries(
        operations.map((key) => [
            key,
            { requests: 0, '2xx': 0, '3xx': 0, '4xx': 0, '5xx': 0, statuses: {} },
        ]),
    );
    for (const { at, status, method, path, agent } of requests) {
        // 499: the browser left the page before the answer
        if (agent === CHECK_AGENT || status === 499 || Number(at) * 1000 < from) {
            continue;
        }
        const own = coverage[find(method, path)];
        if (own) {
            own.requests++;
            own[`${Math.floor(status / 100)}xx`]++;
            own.statuses[status] = (own.statuses[status] ?? 0) + 1;
        }
    }
    return coverage;
}

/** Each 5xx of the web server with what the backend wrote at that moment. */
function serverErrors(requests, log, find) {
    const errors = log
        .split('\n')
        .map((line) =>
            /^(\S+Z)\s+(?:ERROR|WARN).*?:\s+(.*(?:errorId|External service).*)$/.exec(line),
        )
        .filter(Boolean)
        .map(([, at, message]) => ({ at: Date.parse(at), message }));
    const groups = new Map();
    for (const { at, status, method, path } of requests.filter(
        (request) => request.status >= 500,
    )) {
        const moment = Number(at) * 1000;
        const near = errors.filter((error) => Math.abs(error.at - moment) < 1500);
        const causes = [
            ...new Set(near.map(({ message }) => message.replace(/errorId=\S+/, '').trim())),
        ];
        const key = `${status} ${find(method, path) ?? `${method} (ruta fuera de la definición)`}`;
        const group = groups.get(key) ?? {
            what: key,
            times: 0,
            first: new Date(moment),
            causes: [],
        };
        group.times++;
        group.causes = [...new Set([...group.causes, ...causes])];
        groups.set(key, group);
    }
    return [...groups.values()];
}

const RISKS = ['informational', 'low', 'medium', 'high'];

/** The alerts of the report, one per rule, operation and field, with the decision of zap/verdicts.json. */
function alertsOf(report, find, session) {
    const groups = new Map();
    for (const { alerts } of report.site) {
        for (const { pluginid, alertRef, name, riskcode, confidence, instances } of alerts) {
            for (const instance of instances) {
                const { pathname } = new URL(instance.uri);
                const place = find(instance.method, pathname) ?? `${instance.method} ${pathname}`;
                const inPath = place.includes('{') && pathname.split('/').includes(instance.param);
                const field = inPath ? PATH_FIELD : instance.param;
                const key = `${alertRef} ${place} ${field}`;
                const group = groups.get(key) ?? {
                    rule: Number(pluginid),
                    reference: alertRef,
                    name,
                    risk: RISKS[Number(riskcode)],
                    confidence: Number(confidence),
                    place,
                    field,
                    times: 0,
                    examples: [],
                };
                group.times++;
                if (group.examples.length < 5) {
                    group.examples.push(instance);
                }
                groups.set(key, group);
            }
        }
    }
    return [...groups.values()].map((alert) => ({
        ...alert,
        verdict: verdicts.of({
            rule: alert.reference,
            operation: alert.place,
            field: alert.field,
            session,
            risk: alert.risk,
        }),
    }));
}

/** Fails if a secret or any session is in a file of results, and removes those files. */
function searchSecrets(session, secrets) {
    const jwt = /eyJ[\w-]{10,}\.[\w-]{10,}\.[\w-]{10,}/;
    const found = readdirSync(resultsDir, { withFileTypes: true })
        .filter((entry) => entry.isFile() && entry.name.startsWith(session))
        .map(({ name }) => name)
        .filter((name) => {
            const content = readFileSync(join(resultsDir, name), 'utf8');
            return (
                jwt.test(content) || secrets.some((secret) => secret && content.includes(secret))
            );
        });
    found.forEach((name) => rmSync(join(resultsDir, name)));
    return found.length;
}

const count = (number, what) => (number > 0 ? [`${number} ${what}`] : []);

async function checks(stack, handoff, result) {
    await playwright('access', 'CHECKS', stack, handoff);
    await playwright('stored', 'CHECKS', stack, handoff);
    const { access, stored } = handoff.received;
    result.access = access.results;
    result.stored = { marks: stored.marks, interpreted: stored.interpreted, emails: stored.emails };
    const unescaped = Object.values(stored.emails).filter((state) => state !== 'escaped').length;
    return {
        secrets: [...access.secrets, ...stored.secrets],
        problems: [
            ...count(access.results.filter(({ ok }) => !ok).length, 'unexpected answers of access'),
            ...count(stored.interpreted.length, 'pages that interpreted stored markup'),
            ...count(unescaped, 'emails with markup that was not escaped'),
        ],
    };
}

async function analysis(session, stack, handoff, result) {
    const find = operationFinder(handoff.received.docs);
    await playwright('prepare', session, stack, handoff);
    const { token, operations, definition, secrets } = handoff.received.prepared;
    say(`  ${operations.length} operations of the session; starting ZAP`);
    await stack.startZap(token);
    result.zap = (await zapApi(stack, 'core/view/version')).version;
    await zapApi(stack, 'pscan/action/setMaxAlertsPerRule', { maxAlerts: 0 });
    const problems = [];
    const sentinel = new Sentinel(stack, session, token);
    const from = Date.now();
    try {
        await playwright('walk', session, stack, handoff);
        await zapApi(stack, 'core/action/setMode', { mode: 'protect' });
        say('  The pages are known; attacking');
        const plan = planOf({
            templates: [...new Set(operations.map((key) => key.split(' ')[1]))],
            smoke,
        });
        const { errors, rules, scans, info } = await attack(stack, plan, definition, sentinel);
        await sentinel.stop();
        Object.assign(result, { rules, scans, plan: { info, errors } });
        const expected = Object.keys(OMITTED).map(Number);
        const unfinished = rules.filter(
            ({ id, status }) => status !== 'Complete' && !expected.includes(id),
        );
        result.unfinished = unfinished;
        problems.push(
            ...count(errors.length, 'errors or warnings of the plan'),
            ...count(unfinished.length, 'rules that did not finish'),
            ...(scans.length === 2 && scans.every(({ state }) => state === 'FINISHED')
                ? []
                : ['an active scan did not finish']),
            ...(sentinel.died ? ['the session ended before the analysis'] : []),
        );
        for (const type of ['json', 'html']) {
            save(`${session}-zap.${type}`, await stack.inside('zap', `cat /tmp/report.${type}`));
        }
        result.alerts = alertsOf(
            JSON.parse(readFileSync(join(resultsDir, `${session}-zap.json`), 'utf8')),
            find,
            session,
        );
        // Only informed: the heuristics of ZAP depend on the answers, and an alert may be missing in one analysis
        result.leftover = smoke
            ? []
            : verdicts.leftover(
                  session,
                  result.alerts.map(({ reference, place, field }) => ({
                      rule: reference,
                      operation: place,
                      field,
                  })),
              );
        const pending = (risk) =>
            result.alerts.filter((alert) => alert.risk === risk && !alert.verdict).length;
        problems.push(
            ...count(pending('high'), 'high alerts without verdict'),
            ...count(pending('medium'), 'medium alerts without verdict'),
        );
    } finally {
        await sentinel.stop();
        result.coverage = coverageOf(await stack.requests(), operations, find, from);
        const coverage = Object.values(result.coverage);
        problems.push(
            ...count(
                coverage.filter((own) => own['2xx'] === 0).length,
                'operations that never answered 2xx',
            ),
        );
    }
    return { secrets: [...secrets, token], problems };
}

async function run(name) {
    const session = SESSIONS[name];
    const startedAt = Date.now();
    const result = { session, smoke, startedAt: new Date(startedAt), problems: [] };
    let stack;
    let handoff;
    let secrets = [];
    say(`${name}: starting an empty application`);
    try {
        stack = await Stack.start();
        handoff = await startHandoff({ docs: await stack.apiDocs() });
        const done = await (session === 'CHECKS' ? checks : analysis)(
            ...(session === 'CHECKS'
                ? [stack, handoff, result]
                : [session, stack, handoff, result]),
        );
        result.problems.push(...done.problems);
        secrets = done.secrets;
    } catch (error) {
        // Without the answer of the application: it could say what was found
        save(`${session}-error.log`, error instanceof Error ? error.stack : String(error));
        result.problems.push(`the analysis is incomplete: see zap-results/${session}-error.log`);
    }
    if (stack) {
        const requests = await stack.requests();
        const log = await stack.backendLog();
        const find = operationFinder(handoff?.received.docs ?? { paths: {} });
        result.requests = requests.filter(({ agent }) => agent !== CHECK_AGENT).length;
        result.serverErrors = serverErrors(requests, log, find);
        const times = result.serverErrors.reduce((sum, error) => sum + error.times, 0);
        result.problems.push(
            ...count(times, 'answers 5xx'),
            ...count(await stack.restarts(), 'restart of the backend'),
        );
        save(`${session}-requests.log`, requests.map((line) => JSON.stringify(line)).join('\n'));
        if (times > 0) {
            save(`${session}-backend.log`, log);
        }
        secrets.push(
            ...stack.secrets,
            ...(handoff?.received.prepared?.secrets ?? []),
            handoff?.received.prepared?.token,
        );
    }
    handoff?.close();
    result.minutes = Math.round((Date.now() - startedAt) / 6000) / 10;
    save(`${session}.json`, result);
    const leaked = searchSecrets(session, secrets);
    if (leaked > 0) {
        result.problems.push(`${leaked} files of results had a secret and were removed`);
        save(`${session}.json`, {
            session,
            smoke,
            minutes: result.minutes,
            problems: result.problems,
        });
    }
    await down();
    say(
        `${name}: ${result.minutes} minutes, ${result.requests ?? 0} requests. ` +
            (result.problems.length === 0
                ? 'Every condition is met'
                : `Not met:\n  - ${result.problems.join('\n  - ')}`),
    );
    if (result.leftover?.length > 0) {
        say(`${name}: ${result.leftover.length} verdicts matched no alert`);
    }
    return result.problems.length === 0;
}

const letSleep = keepAwake();
let green = true;
try {
    // What an interrupted run may have left
    await down();
    mkdirSync(resultsDir, { recursive: true });
    // The results of zap:pruebas are of another analysis
    readdirSync(resultsDir)
        .filter((name) => !name.startsWith('pruebas'))
        .forEach((name) => rmSync(join(resultsDir, name), { recursive: true, force: true }));
    const git = spawnSync('git', ['rev-parse', '--short', 'HEAD'], { encoding: 'utf8' });
    save('run.json', { commit: git.stdout.trim(), smoke, startedAt: new Date() });
    say('Building the image of the backend and the frontend, once for every analysis');
    await build();
    for (const name of role ? [role] : Object.keys(SESSIONS)) {
        if (!interrupted) {
            green = (await run(name)) && green;
        }
    }
} catch (error) {
    console.error(error instanceof Error ? error.message : error);
    green = false;
} finally {
    say('Removing the containers, the data and the image');
    await down();
    await removeImage();
    letSleep();
}
green &&= !interrupted;
// What may be published, decided by this command and not by who reads its output: see .github/workflows/zap.yml
save('green', String(green));
process.exitCode = green ? 0 : 1;
