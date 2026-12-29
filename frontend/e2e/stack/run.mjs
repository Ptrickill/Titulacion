// PRU-01 (RHE-60): one command starts the disposable application, runs the system tests and removes everything, on a
// developer's machine and in the CI.
//
//   npm run e2e                          every browser and the layout check
//   npm run e2e -- --project=chromium    only what Playwright is asked for
//   npm run e2e:up / npm run e2e:down    keeps it running to write tests (npx playwright test, npx playwright test --ui)
//
// The passwords and keys are generated for each run and live only in the environment of the processes; with e2e:up they
// also go to a file under node_modules/.cache, which Git ignores and e2e:down deletes.
import { spawn, spawnSync } from 'node:child_process';
import { randomBytes } from 'node:crypto';
import { existsSync, mkdirSync, rmSync, writeFileSync } from 'node:fs';
import { createServer } from 'node:net';
import { freemem } from 'node:os';
import { dirname, join } from 'node:path';
import { fileURLToPath } from 'node:url';

const stackDir = dirname(fileURLToPath(import.meta.url));
const frontendDir = join(stackDir, '..', '..');
const composeFile = join(stackDir, 'compose.yml');
const stateFile = join(frontendDir, 'node_modules', '.cache', 'rehab-elite-e2e.json');
const PARALLEL_BUILD_MEMORY = 6 * 1024 ** 3;

/** Runs a command showing its output; resolves with its exit code. */
function run(command, args, env = {}) {
    return new Promise((resolve, reject) => {
        const child = spawn(command, args, {
            cwd: frontendDir,
            env: { ...process.env, ...env },
            stdio: 'inherit',
        });
        child.on('error', reject);
        child.on('exit', (code) => resolve(code ?? 1));
    });
}

async function must(command, args, env) {
    const code = await run(command, args, env);
    if (code !== 0) {
        throw new Error(`${command} ${args.slice(0, 4).join(' ')} ended with code ${code}`);
    }
}

const node = (script, args, env) =>
    run(process.execPath, [join(frontendDir, script), ...args], env);
const compose = (args) => ['compose', '--file', composeFile, ...args];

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

async function newEnvironment() {
    const webPort = await freePort();
    const mailPort = await freePort();
    const secret = (bytes) => randomBytes(bytes).toString('base64url');
    return {
        E2E_WEB_PORT: String(webPort),
        E2E_MAIL_PORT: String(mailPort),
        E2E_BASE_URL: `http://127.0.0.1:${webPort}`,
        E2E_MAIL_URL: `http://127.0.0.1:${mailPort}`,
        E2E_DB_PASSWORD: secret(24),
        E2E_JWT_SECRET: secret(48),
        E2E_CLINICAL_DATA_KEY: randomBytes(32).toString('base64'),
        // At least one letter and one number, whatever the random part has
        E2E_SEED_PASSWORD: `${secret(18)}a1`,
    };
}

/** compose needs a value for every variable, also to stop. */
const placeholders = {
    E2E_WEB_PORT: '1',
    E2E_MAIL_PORT: '2',
    E2E_BASE_URL: 'unused',
    E2E_DB_PASSWORD: 'unused',
    E2E_JWT_SECRET: 'unused',
    E2E_CLINICAL_DATA_KEY: 'unused',
    E2E_SEED_PASSWORD: 'unused',
};

async function down() {
    await run(
        'docker',
        compose(['down', '--volumes', '--remove-orphans', '--timeout', '5']),
        placeholders,
    );
    rmSync(stateFile, { force: true });
}

async function up() {
    // What an interrupted run may have left
    await down();
    const environment = await newEnvironment();
    const buildImage = () => must('docker', compose(['build', 'backend']), environment);
    const buildFrontend = async () => {
        const code = await node('node_modules/@angular/cli/bin/ng.js', [
            'build',
            '--output-path=dist/e2e',
            '--progress=false',
        ]);
        if (code !== 0) {
            throw new Error('The production build of the frontend failed');
        }
    };
    // Both builds at once need several GB: one after the other on a machine that does not have them free
    if (freemem() > PARALLEL_BUILD_MEMORY) {
        await Promise.all([buildImage(), buildFrontend()]);
    } else {
        await buildImage();
        await buildFrontend();
    }
    await must(
        'docker',
        compose(['up', '--detach', '--wait', '--wait-timeout', '360']),
        environment,
    );
    console.log(
        `Application ready at ${environment.E2E_BASE_URL}, mailbox at ${environment.E2E_MAIL_URL}`,
    );
    return environment;
}

/** The log of the backend carries ids only (LogPrivacyIntegrationTests): it goes with the report of a failure. */
function saveBackendLog() {
    const { stdout } = spawnSync('docker', compose(['logs', '--no-color', 'backend']), {
        env: { ...process.env, ...placeholders },
        maxBuffer: 256 * 1024 * 1024,
    });
    const folder = join(frontendDir, 'test-results');
    mkdirSync(folder, { recursive: true });
    writeFileSync(join(folder, 'backend.log'), stdout ?? '');
}

const command = process.argv[2];

if (command === 'down') {
    await down();
} else if (command === 'up') {
    const environment = await up();
    mkdirSync(dirname(stateFile), { recursive: true });
    writeFileSync(stateFile, JSON.stringify(environment), { mode: 0o600 });
} else {
    if (existsSync(stateFile)) {
        console.log('Removing the application left by e2e:up');
    }
    // Ctrl + C reaches Playwright too; this process stays to remove the containers
    process.on('SIGINT', () => undefined);
    let code = 1;
    try {
        const environment = await up();
        code = await node(
            'node_modules/@playwright/test/cli.js',
            ['test', ...process.argv.slice(2)],
            environment,
        );
        if (code !== 0) {
            saveBackendLog();
        }
    } catch (error) {
        console.error(error instanceof Error ? error.message : error);
        saveBackendLog();
    } finally {
        await down();
    }
    process.exitCode = code;
}
