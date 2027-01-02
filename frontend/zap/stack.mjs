// PRU-04 (RHE-64): starts and removes the disposable application of the analysis, a new one each time.
import { spawn } from 'node:child_process';
import { randomBytes } from 'node:crypto';
import { mkdirSync, rmSync, writeFileSync } from 'node:fs';
import { createServer } from 'node:net';
import { dirname, join } from 'node:path';
import { fileURLToPath } from 'node:url';
import { webServer } from './site.mjs';

const zapDir = dirname(fileURLToPath(import.meta.url));
export const frontendDir = join(zapDir, '..');
export const resultsDir = join(frontendDir, 'zap-results');
const workDir = join(resultsDir, 'work');

/** The only target there is: the web server of zap/compose.yml, which exists only inside its network. */
export const TARGET = 'http://web';
/** What a mistake could reach; the analysis does not start if ZAP can find any of them. */
const FORBIDDEN = ['rehabeliteec.com', 'pruebas.rehabeliteec.com', 'onrender.com', 'example.com'];
const IMAGE = 'rehab-elite-zap-backend';

const composeArgs = (args) => ['compose', '--file', join(zapDir, 'compose.yml'), ...args];

/** Runs a command and resolves with its output. The error never carries the input nor the environment. */
export function execute(command, args, { env = {}, input = '', cwd = frontendDir } = {}) {
    return new Promise((resolve, reject) => {
        const child = spawn(command, args, { cwd, env: { ...process.env, ...env } });
        const output = [];
        let errors = '';
        child.stdout.on('data', (chunk) => output.push(chunk));
        child.stderr.on('data', (chunk) => (errors += chunk));
        child.stdin.on('error', () => undefined);
        child.stdin.end(input);
        child.on('error', reject);
        child.on('close', (code) =>
            resolve({ code: code ?? 1, output: Buffer.concat(output).toString('utf8'), errors }),
        );
    });
}

async function must(what, command, args, options) {
    const { code, output, errors } = await execute(command, args, options);
    if (code !== 0) {
        throw new Error(`${what} failed with code ${code}:\n${errors.slice(-1500)}`);
    }
    return output;
}

function freePort() {
    return new Promise((resolve, reject) => {
        const server = createServer();
        server.on('error', reject);
        server.listen(0, '127.0.0.1', () => {
            const { port } = server.address();
            server.close(() => resolve(port));
        });
    });
}

/** The image of the backend and the production build of the frontend, once for every analysis. */
export async function build() {
    await must('The build of the image', 'docker', composeArgs(['build', 'backend']));
    await must('The build of the frontend', process.execPath, [
        join(frontendDir, 'node_modules/@angular/cli/bin/ng.js'),
        'build',
        '--output-path=dist/zap',
        '--progress=false',
    ]);
}

export async function removeImage() {
    await execute('docker', ['image', 'rm', '--force', IMAGE]);
    rmSync(join(frontendDir, 'dist', 'zap'), { recursive: true, force: true });
}

export async function down() {
    await execute(
        'docker',
        composeArgs([
            '--profile',
            'scan',
            'down',
            '--volumes',
            '--remove-orphans',
            '--timeout',
            '5',
        ]),
    );
    rmSync(workDir, { recursive: true, force: true });
}

export class Stack {
    #env;

    static async start() {
        const stack = new Stack();
        const secret = (bytes) => randomBytes(bytes).toString('base64url');
        const [web, mail, proxy] = [await freePort(), await freePort(), await freePort()];
        stack.runId = secret(24);
        stack.webUrl = `http://127.0.0.1:${web}`;
        stack.mailUrl = `http://127.0.0.1:${mail}`;
        stack.proxyUrl = `http://127.0.0.1:${proxy}`;
        stack.directorPassword = `${secret(18)}a1`;
        stack.apiKey = secret(24);
        stack.jwtSecret = secret(48);
        stack.#env = {
            ZAP_DB_PASSWORD: secret(24),
            ZAP_JWT_SECRET: stack.jwtSecret,
            ZAP_CLINICAL_DATA_KEY: randomBytes(32).toString('base64'),
            ZAP_DIRECTOR_PASSWORD: stack.directorPassword,
            ZAP_API_KEY: stack.apiKey,
            ZAP_WEB_PORT: String(web),
            ZAP_MAIL_PORT: String(mail),
            ZAP_PROXY_PORT: String(proxy),
        };
        mkdirSync(workDir, { recursive: true });
        writeFileSync(join(workDir, 'web.conf'), webServer(stack.runId));
        await stack.compose('The start of the application', [
            'up',
            '--detach',
            '--no-build',
            '--wait',
            '--wait-timeout',
            '360',
        ]);
        return stack;
    }

    /** Every secret of this application: none may appear in a file of results. */
    get secrets() {
        const { ZAP_DB_PASSWORD, ZAP_CLINICAL_DATA_KEY } = this.#env;
        return [
            this.directorPassword,
            this.apiKey,
            this.jwtSecret,
            ZAP_DB_PASSWORD,
            ZAP_CLINICAL_DATA_KEY,
        ];
    }

    compose(what, args, options = {}) {
        return must(what, 'docker', composeArgs(args), {
            ...options,
            env: { ...this.#env, ...options.env },
        });
    }

    inside(service, script, input) {
        return this.compose(
            `A command in ${service}`,
            ['exec', '-T', service, 'sh', '-c', script],
            { input },
        );
    }

    /** /v3/api-docs is read from the backend itself: the site does not publish it. */
    async apiDocs() {
        return JSON.parse(
            await this.inside('backend', 'curl -fsS http://localhost:8080/v3/api-docs'),
        );
    }

    /** ZAP with the session of a role, or without one. */
    async startZap(token) {
        await this.compose(
            'The start of ZAP',
            ['--profile', 'scan', 'up', '--detach', '--wait', '--wait-timeout', '300', 'zap'],
            { env: token ? { ZAP_AUTH_HEADER_VALUE: `Bearer ${token}` } : {} },
        );
        await this.#checkTarget();
    }

    /** The active analysis starts only if what ZAP sees is this application and nothing else. */
    async #checkTarget() {
        const answer = await this.inside('zap', `curl -fsS ${TARGET}/disposable-run`);
        if (answer !== this.runId) {
            throw new Error('The target is not the disposable application: nothing was attacked');
        }
        const reached = await this.inside(
            'zap',
            `for host in ${FORBIDDEN.join(' ')}; do getent hosts "$host" > /dev/null && echo "$host"; done; ` +
                `curl -sS -m 5 -o /dev/null http://1.1.1.1 2> /dev/null && echo internet; true`,
        );
        if (reached.trim() !== '') {
            throw new Error(
                'ZAP can leave its network: nothing was attacked. It reached ' +
                    reached.trim().split('\n').join(', '),
            );
        }
    }

    async restarts() {
        const id = (await this.compose('docker compose ps', ['ps', '-aq', 'backend'])).trim();
        const count = await must('docker inspect', 'docker', [
            'inspect',
            '--format',
            '{{.RestartCount}} {{.State.Running}}',
            id,
        ]);
        return count.trim() === '0 true' ? 0 : 1;
    }

    /** One line of the web server per request. */
    async requests() {
        const log = await this.compose('The log of the web server', [
            'logs',
            '--no-log-prefix',
            '--no-color',
            'web',
        ]);
        return log
            .split('\n')
            .filter((line) => line.startsWith('{"at"'))
            .map((line) => JSON.parse(line));
    }

    async backendLog() {
        return this.compose('The log of the backend', [
            'logs',
            '--no-log-prefix',
            '--no-color',
            'backend',
        ]);
    }
}
