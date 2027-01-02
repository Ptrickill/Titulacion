// PRU-04 (RHE-64): what ZAP attacks and how hard. Nothing is left out in silence: the rules that do not run are here
// with their reason, and zap/report.mjs lists them.
import { TARGET } from './stack.mjs';

const INJECTION = {
    40018: 'SQL Injection',
    40022: 'SQL Injection - PostgreSQL (Time Based)',
    40012: 'Cross Site Scripting (Reflected)',
    40014: 'Cross Site Scripting (Persistent)',
    40016: 'Cross Site Scripting (Persistent) - Prime',
    40017: 'Cross Site Scripting (Persistent) - Spider',
    40026: 'Cross Site Scripting (DOM Based)',
};
const DOM_XSS = 40026;

/** Rules for products that the application does not have. */
export const OMITTED = {
    40019: 'MySQL: la base es PostgreSQL',
    40020: 'Hypersonic SQL: la base es PostgreSQL',
    40021: 'Oracle: la base es PostgreSQL',
    40027: 'SQL Server: la base es PostgreSQL',
    20017: 'PHP en modo CGI: no hay PHP',
    20018: 'PHP en modo CGI: no hay PHP',
    40028: 'ELMAH, de ASP.NET: no hay .NET',
    40029: 'Trace.axd, de ASP.NET: no hay .NET',
    40048: 'React: la interfaz es Angular',
    90026: 'SOAP: no hay servicios SOAP',
    90029: 'SOAP: no hay servicios SOAP',
    20015: 'Heartbleed: la aplicación desechable no usa TLS; en Render, el TLS es del proveedor',
    10047: 'Contenido HTTPS por HTTP: la aplicación desechable no usa TLS; lo comprueba zap:pruebas',
    10106: 'Sitio solo HTTP: la aplicación desechable no usa TLS; lo comprueba zap:pruebas',
    50000: 'Reglas propias en scripts: no hay ninguna',
    40043: 'Log4Shell: necesita un servidor externo y la red no tiene salida; la aplicación usa Logback, no Log4j',
    90019: 'Inyección de código PHP y ASP: no hay ninguno de los dos',
    30001: 'Desbordamiento de búfer, de programas en C: el backend es Java',
    30002: 'Cadenas de formato, de programas en C: el backend es Java',
    40032: '.htaccess, de Apache: el servidor es Nginx o el de Render',
};

const TECHNOLOGIES = [
    'PostgreSQL',
    'Java',
    'Spring',
    'JavaScript',
    'XML',
    'Linux',
    'Nginx',
    'Tomcat',
];

const escape = (text) => text.replace(/[.*+?^${}()|[\]\\]/g, '\\$&');
const regexOf = (template) =>
    `${escape(TARGET)}${template
        .split('/')
        .map((part) => (part.startsWith('{') ? '[^/?]+' : escape(part)))
        .join('/')}(\\?.*)?`;

const off = (ids) => ids.map((id) => ({ id: Number(id), threshold: 'Off' }));

/** The quick check of the tool: the same steps with one rule of each kind. */
const SMOKE = [40018, 40012, DOM_XSS, 6];

function policy(name, { without = [], smoke }) {
    const strong = Object.keys(INJECTION).map(Number);
    return {
        type: 'activeScan-policy',
        parameters: { name },
        policyDefinition: {
            defaultStrength: 'Medium',
            defaultThreshold: smoke ? 'Off' : 'Medium',
            rules: [
                ...strong
                    .filter((id) => !without.includes(id) && (!smoke || SMOKE.includes(id)))
                    .map((id) => ({ id, strength: 'High', threshold: 'Medium' })),
                ...(smoke ? [{ id: 6, strength: 'Medium', threshold: 'Medium' }] : []),
                ...off([...Object.keys(OMITTED), ...without]),
            ],
        },
    };
}

/**
 * The plan of the Automation Framework, which is YAML: JSON is YAML too.
 * @param templates the paths that the session attacks: only its own operations
 */
export function planOf({ templates, smoke }) {
    const technology = { include: TECHNOLOGIES };
    const active = (context) => ({
        type: 'activeScan',
        name: `attack-${context}`,
        // Each thread of the site has its own browser for DOM XSS: with the 2 per core of ZAP they use up the memory
        parameters: { context, policy: context, threadPerHost: context === 'site' ? 3 : 8 },
    });
    return {
        env: {
            contexts: [
                {
                    name: 'api',
                    urls: [`${TARGET}/api/`],
                    includePaths: templates.map(regexOf),
                    technology,
                },
                {
                    name: 'site',
                    urls: [`${TARGET}/`],
                    includePaths: [`${escape(TARGET)}/.*`, escape(TARGET)],
                    // The compiled files have no input of their own: the passive rules read them all the same
                    excludePaths: [
                        `${escape(TARGET)}/api/.*`,
                        `${escape(TARGET)}/disposable-run`,
                        `${escape(TARGET)}/.+\\.(js|css|ico|png|svg|woff2?)`,
                    ],
                    technology,
                },
            ],
            parameters: { failOnError: true, failOnWarning: false, progressToStdout: false },
        },
        jobs: [
            {
                type: 'openapi',
                parameters: { apiFile: '/tmp/openapi.json', targetUrl: TARGET, context: 'api' },
            },
            { type: 'passiveScan-wait', parameters: {} },
            {
                type: 'activeScan-config',
                parameters: { maxAlertsPerRule: 0 },
                inputVectors: {
                    urlQueryStringAndDataDrivenNodes: { enabled: true, odata: false },
                    postData: {
                        enabled: true,
                        multiPartFormData: true,
                        xml: true,
                        json: { enabled: true, scanNullValues: true },
                    },
                    // The identifiers of the paths
                    urlPath: true,
                    cookieData: { enabled: false },
                },
            },
            policy('api', { without: [DOM_XSS], smoke }),
            policy('site', { smoke }),
            active('api'),
            active('site'),
            { type: 'passiveScan-wait', parameters: {} },
            ...['traditional-json', 'traditional-html'].map((template) => ({
                type: 'report',
                name: template,
                parameters: {
                    template,
                    reportDir: '/tmp',
                    reportFile: template === 'traditional-json' ? 'report.json' : 'report.html',
                    reportTitle: 'Rehab Elite - RHE-64',
                },
            })),
        ],
    };
}
