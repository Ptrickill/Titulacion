// Writes the results of the last run (test-results/results.json) as Markdown, in Spanish: the evidence of PRU-01 and the
// summary of the CI job.   node e2e/stack/report.mjs [results.json]
import { readFileSync } from 'node:fs';

const report = JSON.parse(readFileSync(process.argv[2] ?? 'test-results/results.json', 'utf8'));
const BROWSERS = { chromium: 'Chromium', firefox: 'Firefox', msedge: 'Edge', webkit: 'WebKit' };

function resultOf(test) {
    const last = test.results.at(-1);
    if (test.status === 'flaky') {
        return `⚠️ Inestable: pasó en el intento ${test.results.length}`;
    }
    if (test.status === 'skipped') {
        return 'Omitida';
    }
    if (test.status === 'unexpected') {
        return last?.status === 'passed' ? '❌ Pasó, pero se esperaba su defecto' : '❌ Falló';
    }
    return last?.status === 'failed' ? '🐞 Defecto conocido: falla esperada' : '✅ Pasó';
}

const rows = [];
function collect(suite, titles) {
    for (const spec of suite.specs ?? []) {
        for (const test of spec.tests) {
            const noted = (type) =>
                test.annotations
                    .filter((note) => note.type === type)
                    .map((note) => note.description);
            rows.push({
                project: test.projectName,
                file: spec.file,
                line: spec.line,
                cells: [
                    noted('caso').join(', ') || '—',
                    [...titles, spec.title].join(' › '),
                    noted('rol').join(', ') || 'Todos',
                    BROWSERS[test.projectName] ?? 'Chromium (anchos)',
                    resultOf(test),
                    `${(test.results.reduce((total, run) => total + run.duration, 0) / 1000).toFixed(1).replace('.', ',')} s`,
                ],
                flaky: test.status === 'flaky',
            });
        }
    }
    for (const child of suite.suites ?? []) {
        collect(child, child.title === child.file ? titles : [...titles, child.title]);
    }
}
for (const file of report.suites) {
    collect(file, []);
}
rows.sort(
    (a, b) => a.file.localeCompare(b.file) || a.line - b.line || a.project.localeCompare(b.project),
);

const { expected, unexpected, flaky, skipped, duration, startTime } = report.stats;
const started = new Intl.DateTimeFormat('es-EC', {
    timeZone: 'America/Guayaquil',
    dateStyle: 'short',
    timeStyle: 'short',
}).format(new Date(startTime));
console.log(
    `Corrida del ${started} (hora de Quito), ${Math.round(duration / 1000)} s: ${expected} con el resultado esperado, ` +
        `${unexpected} con fallos, ${flaky} inestables y ${skipped} omitidas.\n`,
);
console.log('| Caso | Flujo | Rol | Navegador | Resultado | Duración |');
console.log('|---|---|---|---|---|---|');
for (const { cells } of rows) {
    console.log(`| ${cells.map((cell) => cell.replaceAll('|', '\\|')).join(' | ')} |`);
}
if (process.env.GITHUB_ACTIONS && flaky > 0) {
    const names = rows.filter((row) => row.flaky).map((row) => `${row.cells[1]} (${row.cells[3]})`);
    console.error(`::warning title=Pruebas inestables::${names.join('; ')}`);
}
