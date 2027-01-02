// PRU-04 (RHE-64): writes zap-results/ as Markdown, in Spanish: the evidence of CP-16 and the summary of the CI job.
//   npm run -s zap:report
// The summary of a job is public. Unless the command ended well, it only has counts: never a path, a parameter nor an
// attack of something that is not corrected.
import { existsSync, readFileSync } from 'node:fs';
import { join } from 'node:path';
import { OMITTED } from './plan.mjs';
import { resultsDir } from './stack.mjs';
import { RISK_LABELS } from './verdicts.mjs';

const NAMES = {
    CHECKS: 'Accesos y textos guardados',
    PUBLIC: 'Sin sesión',
    ADMINISTRATOR: 'Recepción',
    PHYSIOTHERAPIST: 'Fisioterapeuta',
    PATIENT: 'Paciente',
    OPERATIONS_DIRECTOR: 'Dirección operativa',
};
const RISKS = ['informational', 'low', 'medium', 'high'];
const VERDICTS = {
    accepted: 'Aceptada',
    'false-positive': 'Falso positivo',
};

const read = (name) => {
    const path = join(resultsDir, name);
    return existsSync(path) ? JSON.parse(readFileSync(path, 'utf8')) : null;
};
const number = (value) => value.toLocaleString('es-EC');
const row = (...cells) => console.log(`| ${cells.join(' | ')} |`);
const table = (...titles) => {
    console.log();
    row(...titles);
    row(...titles.map(() => '---'));
};
const code = (text) => `\`${text}\``;

const results = Object.keys(NAMES)
    .map((session) => read(`${session}.json`))
    .filter(Boolean);
if (results.length === 0) {
    console.log('No hay resultados: ningún análisis empezó.');
    process.exit(0);
}
if (results.some(({ smoke }) => smoke)) {
    console.log(
        '> Corrida corta (`--smoke`), con cuatro reglas: comprueba que la herramienta funciona. **No es un resultado de CP-16.**',
    );
}

const green = read('green') === true;
table('Análisis', 'Resultado', 'Condiciones sin cumplir', 'Minutos');
for (const { session, problems, minutes } of results) {
    row(
        NAMES[session],
        problems.length === 0 ? '✅' : '❌',
        problems.length === 0
            ? '—'
            : problems.map((problem) => problem.replace(/: see .*/, '')).join('; '),
        minutes,
    );
}
if (!green) {
    console.log(
        '\nEl comando no terminó en verde: el detalle queda solo en el equipo que lo ejecutó (`frontend/zap-results/`).',
    );
    process.exit(0);
}

const analyses = results.filter(({ session }) => session !== 'CHECKS');
if (analyses.length > 0) {
    console.log(`\n### Cobertura por sesión (ZAP ${analyses[0].zap})`);
    table(
        'Sesión',
        'Operaciones atacadas',
        'Respondieron 2xx',
        'Peticiones a la API',
        '2xx',
        '4xx',
        '5xx',
    );
    const attacked = new Set();
    for (const { session, coverage } of analyses) {
        const all = Object.entries(coverage);
        all.filter(([, own]) => own['2xx'] > 0).forEach(([key]) => attacked.add(key));
        const sum = (field) => number(all.reduce((total, [, own]) => total + own[field], 0));
        row(
            NAMES[session],
            all.length,
            all.filter(([, own]) => own['2xx'] > 0).length,
            sum('requests'),
            sum('2xx'),
            sum('4xx'),
            sum('5xx'),
        );
    }
    console.log(
        `\nOperaciones distintas atacadas con una sesión que llega al código: ${attacked.size}.`,
    );

    console.log('\n### Alertas');
    table('Riesgo', 'Regla', 'Alerta', 'Lugares', 'Sesiones', 'Veredicto', 'Motivo', 'Prueba');
    const alerts = new Map();
    for (const { session, alerts: own } of analyses) {
        for (const alert of own) {
            const key = `${alert.reference} ${alert.verdict?.verdict ?? ''} ${alert.verdict?.reason ?? ''}`;
            const group = alerts.get(key) ?? { ...alert, places: new Set(), sessions: new Set() };
            group.places.add(alert.place);
            group.sessions.add(NAMES[session]);
            alerts.set(key, group);
        }
    }
    const byRisk = [...alerts.values()].sort(
        (a, b) => RISKS.indexOf(b.risk) - RISKS.indexOf(a.risk) || a.rule - b.rule,
    );
    for (const { risk, reference, name, places, sessions, verdict } of byRisk) {
        row(
            RISK_LABELS[RISKS.indexOf(risk)],
            reference,
            name,
            places.size,
            [...sessions].join(', '),
            verdict ? VERDICTS[verdict.verdict] : '—',
            verdict?.reason ?? '—',
            verdict?.proof ? code(verdict.proof.replace(/^.*\//, '').replace('.java#', '.')) : '—',
        );
    }

    const decided = analyses.flatMap(({ session, alerts: own }) =>
        own
            .filter(({ risk, verdict }) => risk === 'high' && verdict)
            .map((alert) => ({ ...alert, session })),
    );
    if (decided.length > 0) {
        console.log('\n### Alertas altas con veredicto, una por una');
        table('Regla', 'Operación', 'Campo', 'Sesión', 'Prueba');
        for (const { reference, place, field, session, verdict } of decided) {
            row(
                reference,
                code(place),
                field === '{id}' ? 'identificador de la ruta' : code(field),
                NAMES[session],
                code(verdict.proof.replace(/^.*#/, '')),
            );
        }
    }
    const leftover = analyses.flatMap(({ leftover: own }) => own ?? []);
    console.log(`\nVeredictos sobrantes (no coinciden con ninguna alerta): ${leftover.length}.`);
    leftover.forEach((key) => console.log(`- ${code(key)}`));

    console.log('\n### Reglas activas');
    const rules = new Map();
    for (const { rules: own } of analyses) {
        for (const { id, name, status, requests, seconds } of own) {
            const rule = rules.get(id) ?? { name, statuses: new Set(), requests: 0, seconds: 0 };
            rule.statuses.add(status);
            rule.requests += requests;
            rule.seconds += seconds;
            rules.set(id, rule);
        }
    }
    table('Regla', 'Nombre', 'Peticiones', 'Estado');
    for (const [id, { name, statuses, requests }] of [...rules].sort(([a], [b]) => a - b)) {
        row(id, name, number(requests), [...statuses].join('; '));
    }
    console.log('\nReglas que no se ejecutan:\n');
    for (const [id, reason] of Object.entries(OMITTED)) {
        console.log(`- ${id}: ${reason}.`);
    }
}

const checks = results.find(({ session }) => session === 'CHECKS');
if (checks) {
    console.log('\n### Matriz de accesos');
    const sessions = [...new Set(checks.access.map(({ session }) => session))];
    table('Sesión o token', '2xx', '401', '403', 'Inesperadas');
    for (const session of sessions) {
        const own = checks.access.filter((result) => result.session === session);
        const expected = (value) =>
            own.filter((result) => result.expected === value && result.ok).length;
        row(
            NAMES[session] ?? code(session),
            expected('2xx'),
            expected('401'),
            expected('403'),
            own.filter(({ ok }) => !ok).length,
        );
    }
    const { marks, interpreted, emails } = checks.stored;
    const shown = marks.filter(({ shownOn }) => shownOn.length > 0).length;
    const refused = marks.filter(({ status }) => status === 400).length;
    console.log('\n### Textos guardados con marcado');
    console.log(
        `\n${marks.length} campos de texto libre: ${marks.length - refused} lo guardan y ${refused} lo rechazan (400). ` +
            `${shown} se ven como texto en alguna página. Páginas que lo interpretaron: ${interpreted.length}. ` +
            `Correos con el dato escapado: ${Object.values(emails).filter((state) => state === 'escaped').length} de ${Object.keys(emails).length}.`,
    );
}
