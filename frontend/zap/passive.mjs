// PRU-04 (RHE-64, CP-16): the passive analysis of a deployed site. It only reads public pages: no form is sent, no
// session is opened and no attack is made. zap/pruebas.mjs decides which site.
import { request as http } from 'node:http';
import { request as https } from 'node:https';
import { mkdirSync, readFileSync, rmSync } from 'node:fs';
import { dirname, join } from 'node:path';
import { fileURLToPath } from 'node:url';
import { execute, resultsDir } from './stack.mjs';
import { siteHeaders } from './site.mjs';

const zapDir = dirname(fileURLToPath(import.meta.url));
const IMAGE =
    'ghcr.io/zaproxy/zaproxy:2.17.1@sha256:fe2488fefce791fb4cb8588a19b0a3b055f50c66fb6fb729e0f91e3a2c9d88d8';
const MINUTES_OF_SPIDER = 5;

/** A GET that follows nothing and keeps the details of the connection. */
export function get(url, timeoutSeconds = 30) {
    return new Promise((resolve, reject) => {
        const send = url.startsWith('https:') ? https : http;
        const call = send(
            url,
            { method: 'GET', headers: { 'User-Agent': 'rehab-elite-check' }, agent: false },
            (response) => {
                const { socket } = response;
                const certificate = socket.getPeerCertificate?.();
                const answer = {
                    status: response.statusCode,
                    headers: response.headers,
                    protocol: socket.getProtocol?.() ?? null,
                    certificate: certificate?.valid_to
                        ? { issuer: certificate.issuer.O, validTo: new Date(certificate.valid_to) }
                        : null,
                };
                response.resume();
                response.on('end', () => resolve(answer));
            },
        );
        call.setTimeout(timeoutSeconds * 1000, () => call.destroy(new Error('no answer in time')));
        call.on('error', reject);
        call.end();
    });
}

/** The free plan of Render sleeps: its first answer takes some minutes. */
export async function wakeUp(origin, { minutes = 10, tell = () => undefined } = {}) {
    const until = Date.now() + minutes * 60_000;
    for (;;) {
        const answer = await get(`${origin}/api/legal/privacy-notice`, 60).catch(() => null);
        if (answer?.status === 200) {
            return;
        }
        if (Date.now() > until) {
            throw new Error(`The backend did not answer in ${minutes} minutes`);
        }
        tell();
        await new Promise((resolve) => setTimeout(resolve, 15_000));
    }
}

const ONE_YEAR = 31_536_000;
const secondsOf = (value) => Number(/max-age=(\d+)/.exec(value ?? '')?.[1] ?? 0);

/** The transport and the headers of CP-16, one line per check: what, whether it is met and what was seen. */
export async function checkHeaders(origin) {
    const results = [];
    const add = (place, what, ok, seen) => results.push({ place, what, ok: Boolean(ok), seen });
    const { host } = new URL(origin);
    const expected = Object.fromEntries(
        siteHeaders().map(([name, value]) => [name.toLowerCase(), value]),
    );

    const plain = await get(`http://${host}/login`);
    add(
        'http://',
        'Redirige a HTTPS',
        [301, 302, 307, 308].includes(plain.status) &&
            plain.headers.location?.startsWith(`https://${host}/`),
        `${plain.status} → ${plain.headers.location ?? 'sin destino'}`,
    );

    const places = [
        { path: '/', status: 200, api: false },
        { path: '/login', status: 200, api: false },
        { path: '/api/legal/privacy-notice', status: 200, api: true },
        { path: '/api/patients', status: 401, api: true },
    ];
    for (const { path, status, api } of places) {
        const { headers, certificate, protocol, ...answer } = await get(`${origin}${path}`);
        add(path, `Responde ${status}`, answer.status === status, String(answer.status));
        if (path === '/') {
            // Node refuses a certificate that is expired, of another name or not trusted
            add(
                path,
                'Certificado válido',
                certificate && certificate.validTo > new Date(),
                certificate
                    ? `${certificate.issuer}, hasta ${certificate.validTo.toISOString().slice(0, 10)}`
                    : 'sin certificado',
            );
            add(path, 'TLS 1.2 o superior', /^TLSv1\.[23]$/.test(protocol ?? ''), String(protocol));
        }
        const hsts = headers['strict-transport-security'];
        add(path, 'Strict-Transport-Security', secondsOf(hsts) >= ONE_YEAR, hsts ?? 'falta');
        const csp = headers['content-security-policy'];
        add(
            path,
            'Content-Security-Policy',
            api
                ? csp?.includes("default-src 'none'") && csp.includes("frame-ancestors 'none'")
                : csp === expected['content-security-policy'],
            csp ?? 'falta',
        );
        for (const name of [
            'X-Content-Type-Options',
            'X-Frame-Options',
            'Referrer-Policy',
            'Permissions-Policy',
        ]) {
            const value = headers[name.toLowerCase()];
            add(path, name, value === expected[name.toLowerCase()], value ?? 'falta');
        }
    }
    return results;
}

/**
 * zap-baseline.py: the spider of ZAP, which only follows links, and its passive rules. baseline_hook.py sets one request
 * per second and no forms. --autooff: a hook needs it.
 */
export async function baseline(target, { network } = {}) {
    const directory = join(resultsDir, 'pruebas');
    rmSync(directory, { recursive: true, force: true });
    mkdirSync(directory, { recursive: true });
    const { code, output, errors } = await execute('docker', [
        'run',
        '--rm',
        ...(network ? ['--network', network] : []),
        // The script writes here as its own user, also on Linux
        '--user',
        process.platform === 'linux' ? `${process.getuid()}:${process.getgid()}` : 'zap',
        '--volume',
        `${directory}:/zap/wrk:rw`,
        '--volume',
        `${join(zapDir, 'baseline_hook.py')}:/zap/rehab/baseline_hook.py:ro`,
        IMAGE,
        'zap-baseline.py',
        '--autooff',
        '-t',
        target,
        '-m',
        String(MINUTES_OF_SPIDER),
        '-J',
        'report.json',
        '-r',
        'report.html',
        '-z',
        '-silent',
        '--hook=/zap/rehab/baseline_hook.py',
    ]);
    // 0: nothing found; 1 and 2: alerts, which are a result; 3: it could not finish
    if (![0, 1, 2].includes(code)) {
        throw new Error(
            `zap-baseline.py ended with code ${code}:\n${(output + errors).slice(-2000)}`,
        );
    }
    return { output, report: JSON.parse(readFileSync(join(directory, 'report.json'), 'utf8')) };
}
