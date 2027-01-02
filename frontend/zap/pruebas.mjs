// PRU-04 (RHE-64, CP-16): the passive analysis of the deployed environment `pruebas` and its HTTPS headers. Only Daniel
// runs it, by hand: npm run zap:pruebas. It sends nothing but GET, without a session.
import { mkdirSync, writeFileSync } from 'node:fs';
import { join } from 'node:path';
import { createInterface } from 'node:readline/promises';
import { keepAwake } from '../perf/resources.mjs';
import { baseline, checkHeaders, wakeUp } from './passive.mjs';
import { resultsDir } from './stack.mjs';
import { RISK_LABELS, verdicts } from './verdicts.mjs';

const ORIGIN = 'https://pruebas.rehabeliteec.com';
const { host } = new URL(ORIGIN);

if (process.argv.length > 2) {
    console.error(`Este comando no tiene opciones: solo analiza ${ORIGIN}.`);
    process.exit(2);
}
const terminal = createInterface({ input: process.stdin, output: process.stdout });
const typed = await terminal.question(
    `Análisis pasivo de ${ORIGIN}: solo peticiones GET, una por segundo.\n` +
        `Para confirmar, escriba el dominio (${host}): `,
);
terminal.close();
if (typed.trim() !== host) {
    console.error('El dominio no coincide: no se analizó nada.');
    process.exit(2);
}

const letSleep = keepAwake();
try {
    console.log('\nDespertando el ambiente (puede tardar unos 4 minutos)…');
    await wakeUp(ORIGIN, { tell: () => console.log('  aún no responde') });

    console.log('\nTransporte y encabezados');
    const headers = await checkHeaders(ORIGIN);
    for (const { place, what, ok, seen } of headers) {
        console.log(`  ${ok ? 'OK   ' : 'FALLA'} ${place} · ${what}: ${seen}`);
    }

    console.log('\nZAP recorre las páginas públicas (unos 6 minutos)…');
    const { report } = await baseline(ORIGIN);
    const alerts = report.site
        .filter((site) => site['@host'] === host)
        .flatMap((site) => site.alerts)
        .map((alert) => ({
            reference: alert.alertRef,
            name: alert.name,
            risk: Number(alert.riskcode),
            places: alert.instances.map(({ method, uri }) => `${method} ${new URL(uri).pathname}`),
            pending: alert.instances.filter(
                ({ method, uri, param }) =>
                    !verdicts.of({
                        rule: alert.alertRef,
                        operation: `${method} ${new URL(uri).pathname}`,
                        field: param,
                        session: 'PUBLIC',
                        risk: ['informational', 'low', 'medium', 'high'][Number(alert.riskcode)],
                    }),
            ).length,
        }))
        .sort((a, b) => b.risk - a.risk);
    for (const { risk, reference, name, places, pending } of alerts) {
        console.log(
            `  ${RISK_LABELS[risk]} · ${reference} ${name} (${places.length})` +
                (risk >= 2 && pending > 0 ? ' · SIN VEREDICTO' : ''),
        );
    }
    mkdirSync(resultsDir, { recursive: true });
    writeFileSync(
        join(resultsDir, 'pruebas.json'),
        JSON.stringify({ at: new Date(), headers, alerts }, null, 2),
    );
    const failed = headers.filter(({ ok }) => !ok).length;
    const undecidedOf = (level) =>
        alerts.filter(({ risk, pending }) => risk === level && pending > 0).length;
    const high = undecidedOf(3);
    const undecided = undecidedOf(2);
    console.log(
        `\n${failed} comprobaciones de encabezados fallidas, ${high} alertas altas y ` +
            `${undecided} medias sin veredicto.\nDetalle: frontend/zap-results/pruebas.json y ` +
            'frontend/zap-results/pruebas/report.html',
    );
    process.exitCode = failed + high + undecided > 0 ? 1 : 0;
} catch (error) {
    console.error(`\nEl análisis no terminó: ${error.message}`);
    process.exitCode = 1;
} finally {
    letSleep();
}
