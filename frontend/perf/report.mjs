// PRU-03 (RHE-63): writes the runs of perf-results/ as Markdown, in Spanish: the evidence of CP-13 and the summary of the
// CI job.   npm run -s perf:report
import { existsSync, readdirSync, readFileSync } from 'node:fs';
import { dirname, join } from 'node:path';
import { fileURLToPath } from 'node:url';

const resultsDir = join(dirname(fileURLToPath(import.meta.url)), '..', 'perf-results');
const read = (file) => JSON.parse(readFileSync(join(resultsDir, file), 'utf8'));
const files = existsSync(resultsDir)
    ? readdirSync(resultsDir)
          .filter((file) => /^run-\d+\.json$/.test(file))
          .sort()
    : [];
if (files.length === 0) {
    console.log('No hay resultados: la prueba no terminó ninguna corrida.');
    process.exit(0);
}
const runs = files.map(read);
const environment = read('environment.json');

const OPERATIONS = {
    search: 'Buscar al paciente',
    record: 'Abrir el expediente',
    timeline: 'Abrir la línea de tiempo',
    form: 'Abrir el formulario',
    register: 'Registrar la sesión',
    review: 'Volver a consultar',
};
const MB = 1024 ** 2;
const number = (value, digits = 0) =>
    value.toLocaleString('es-EC', { minimumFractionDigits: digits, maximumFractionDigits: digits });
const ms = (value) => `${number(value)} ms`;
const row = (...cells) => console.log(`| ${cells.join(' | ')} |`);
const table = (...titles) => {
    console.log();
    row(...titles);
    row(...titles.map(() => '---'));
};
const met = (ok) => (ok ? '✅' : '❌');
const ofRule = (metric) => Object.values(metric.thresholds).every(({ ok }) => ok);

if (runs[0].smoke) {
    console.log(
        '> Corrida corta (`--smoke`): comprueba que la prueba funciona. **No es un resultado de CP-13.**\n',
    );
}
const { docker } = environment;
console.log(
    `Equipo: ${environment.cpu}, ${environment.cores} hilos y ${number(environment.memoryBytes / 1024 ** 3, 1)} GB. ` +
        `Docker ${docker.version} (${docker.system}, cgroup v${docker.cgroup}) con ${docker.cores} CPU y ` +
        `${number(docker.memoryBytes / 1024 ** 3, 1)} GB. Commit \`${environment.commit}\`.`,
);

for (const {
    run,
    startedAt,
    startupSeconds,
    measuredSeconds,
    k6,
    resources,
    limits,
    state,
    integrity,
    power,
    longestStopSeconds,
} of runs) {
    const { metrics } = k6;
    const measured = (name, tags = '') => metrics[`${name}{${tags}phase:measured}`];
    const moment = new Intl.DateTimeFormat('es-EC', {
        timeZone: 'America/Guayaquil',
        day: '2-digit',
        month: '2-digit',
        year: 'numeric',
        hour: '2-digit',
        minute: '2-digit',
        hourCycle: 'h23',
    }).format(new Date(startedAt));
    console.log(
        `\n### Corrida ${run}\n\n${moment} (hora de Quito). El backend arrancó en ${number(startupSeconds)} s.` +
            `${power[0] ? ` Equipo ${power.map((source) => (source === 'AC' ? 'enchufado' : 'con batería')).join(' al empezar y ')} al terminar.` : ''}`,
    );

    table('Medida', 'Muestras', 'p50', 'p95', 'Máximo', 'p95 ≤ 2 s');
    const timesOf = (label, metric, judged) => {
        const values = metric.values;
        row(
            label,
            number(values.count),
            ms(values.med),
            ms(values['p(95)']),
            ms(values.max),
            judged ? met(ofRule(metric)) : '—',
        );
    };
    timesOf('**Todas las peticiones**', measured('http_req_duration'), true);
    for (const [operation, label] of Object.entries(OPERATIONS)) {
        timesOf(label, measured('operation_time', `operation:${operation},`), true);
    }

    table('Petición', 'Muestras', 'p50', 'p95', 'Máximo');
    const requestTimes = Object.entries(metrics)
        .map(([name, { values }]) => [
            /^http_req_duration\{name:(.+),phase:measured\}$/.exec(name)?.[1],
            values,
        ])
        .filter(([name]) => name)
        .sort(([, a], [, b]) => b['p(95)'] - a['p(95)']);
    for (const [name, values] of requestTimes) {
        row(
            `\`${name}\``,
            number(values.count),
            ms(values.med),
            ms(values['p(95)']),
            ms(values.max),
        );
    }

    const minutes = resources.minutes.map((_, index) => index + 1);
    table('p95 por minuto', ...minutes.map((minute) => `Minuto ${minute}`));
    const perMinute = (label, name, tags = '') =>
        row(
            label,
            ...minutes.map((minute) =>
                ms(metrics[`${name}{${tags}minute:${minute}}`].values['p(95)']),
            ),
        );
    perMinute('Todas las peticiones', 'http_req_duration');
    for (const [operation, label] of Object.entries(OPERATIONS)) {
        perMinute(label, 'operation_time', `operation:${operation},`);
    }
    for (const [label, key, service] of [
        ['CPU del backend (del límite)', 'backendCpuCores', 'backend'],
        ['CPU de la base (del límite)', 'dbCpuCores', 'db'],
    ]) {
        row(
            label,
            ...resources.minutes.map(
                (minute) => `${number((minute[key] / limits.after[service].cpuLimit) * 100)} %`,
            ),
        );
    }

    const requests = measured('http_reqs').values.count;
    const errors = measured('request_errors');
    const created = metrics.sessions_created?.values.count ?? 0;
    table('Comprobación', 'Valor', 'Resultado');
    row(
        'Errores en los minutos medidos (menos de 1 %)',
        `${number(errors.values.rate * 100, 2)} %`,
        met(ofRule(errors)),
    );
    row('Errores en toda la corrida', number(metrics.request_errors.values.passes), '—');
    row('Peticiones por segundo', number(requests / measuredSeconds, 1), '—');
    row(
        'Sesiones con respuesta 201 y sesiones nuevas en la base',
        `${created} y ${integrity.newSessions}`,
        met(created === integrity.newSessions),
    );
    row(
        'Entradas de auditoría y versiones de esas sesiones',
        `${integrity.auditEntries} y ${integrity.versions}`,
        met(created === integrity.auditEntries && created === integrity.versions),
    );
    row(
        'Correlativos repetidos o saltados',
        number(integrity.repeatedNumbers + integrity.treatmentsWithGaps),
        met(integrity.repeatedNumbers + integrity.treatmentsWithGaps === 0),
    );
    row(
        'Reinicios y cierres por memoria',
        `${state.backend.restarts + state.db.restarts} y ${[state.backend, state.db].filter(({ outOfMemory }) => outOfMemory).length}`,
        met(
            state.backend.restarts + state.db.restarts === 0 &&
                !state.backend.outOfMemory &&
                !state.db.outOfMemory,
        ),
    );

    row(
        'Pausa más larga del equipo (suspensión; más de 5 s anula la corrida)',
        `${number(longestStopSeconds, 1)} s`,
        met(longestStopSeconds <= 5),
    );

    table('Recurso', 'Backend', 'Base');
    const both = (label, text) => row(label, text('backend'), text('db'));
    const used = (service) => resources.services[service];
    const difference = (service, key) => limits.after[service][key] - limits.before[service][key];
    both(
        'Límite',
        (service) =>
            `${number(limits.after[service].cpuLimit, 1)} CPU y ${number(limits.after[service].memoryLimitBytes / MB)} MB${limits.after[service].withoutSwap ? ', sin swap' : ''}`,
    );
    both('CPU promedio / p95 (del límite)', (service) =>
        [used(service).cpuCores.average, used(service).cpuCores.p95]
            .map((cores) => `${number((cores / limits.after[service].cpuLimit) * 100)} %`)
            .join(' / '),
    );
    both(
        'Periodos frenados por el límite de CPU (toda la carga)',
        (service) =>
            `${number((difference(service, 'throttledPeriods') / difference(service, 'periods')) * 100)} %`,
    );
    both(
        'Memoria promedio / máxima',
        (service) =>
            `${number(used(service).memoryBytes.average / MB)} / ${number(used(service).memoryBytes.max / MB)} MB`,
    );

    both(
        'Memoria máxima del proceso principal',
        (service) => `${number(limits.after[service].processPeakBytes / MB)} MB`,
    );

    const { others, machineCpu } = resources;
    const share = (others.cpuCores / others.cores) * 100;
    const names = Object.entries(others.containers)
        .sort(([, a], [, b]) => b.cpuCores - a.cpuCores)
        .map(([name, { cpuCores }]) => `${name} ${number((cpuCores / others.cores) * 100, 2)} %`);
    console.log(
        `\nOtros contenedores: ${number(share, 2)} % del CPU total${share > 10 ? ' **(más del 10 %)**' : ''}` +
            `${names.length > 0 ? ` (${names.join(', ')})` : ''}. El equipo entero usó ${number(machineCpu.average * 100)} % en promedio.`,
    );
    const ramp = metrics['http_req_duration{phase:ramp}'].values;
    console.log(
        `\nSubida (no cuenta para la meta): ${number(ramp.count)} peticiones, p95 ${ms(ramp['p(95)'])}, máximo ${ms(ramp.max)}. Por operación, p95: ` +
            `${Object.entries(OPERATIONS)
                .map(([operation, label]) => [
                    label,
                    metrics[`operation_time{operation:${operation},phase:ramp}`].values,
                ])
                .filter(([, values]) => values.count > 0)
                .map(([label, values]) => `${label.toLowerCase()} ${ms(values['p(95)'])}`)
                .join('; ')}.`,
    );
}
