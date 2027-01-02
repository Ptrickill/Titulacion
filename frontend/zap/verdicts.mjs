// PRU-04 (RHE-64): the decision about each high or medium alert, in verdicts.json. Nothing hides an alert in ZAP: an
// alert with its decision still appears in the report with it.
//
// A decision covers exactly the alerts that it lists: same rule, operation, field and session. The same attack in
// another field is another alert, without a decision. A decision about a high alert names the automatic test that backs
// it. Only an accepted medium risk of every page, such as a policy of the site, may say "everyPage" instead of a list.
import { existsSync, readFileSync } from 'node:fs';
import { dirname, join } from 'node:path';
import { fileURLToPath } from 'node:url';

export const RISK_LABELS = ['Informativa', 'Baja', 'Media', 'Alta'];
/** The field of an alert about an identifier of the path, which ZAP names with its value. */
export const PATH_FIELD = '{id}';

const here = dirname(fileURLToPath(import.meta.url));
const testsDir = join(here, '../../backend/src/test/java/ec/rehabelite');
const keyOf = ({ rule, operation, field, session }) =>
    [rule, operation, field, session].join(' | ');

/** Reads the decisions and refuses the ones without a reason, without a real test, repeated or too wide. */
export function loadVerdicts({ verdicts }, { readTest }) {
    const byAlert = new Map();
    const everyPage = new Map();
    for (const verdict of verdicts) {
        const { verdict: decision, reason, proof, risk, alerts = [] } = verdict;
        if (!['false-positive', 'accepted'].includes(decision) || !reason?.trim()) {
            throw new Error('A verdict needs its decision and its reason');
        }
        if (verdict.everyPage) {
            if (risk !== 'medium' || decision !== 'accepted' || alerts.length > 0) {
                throw new Error('Only an accepted medium risk may cover every page');
            }
            everyPage.set(verdict.everyPage, verdict);
            continue;
        }
        const [file, test] = proof?.split('#') ?? [];
        if (!test || !readTest(file)?.includes(` ${test}(`)) {
            throw new Error(`The proof of a verdict is not a test: ${proof}`);
        }
        for (const alert of alerts) {
            const key = keyOf(alert);
            if (Object.values({ ...alert }).length !== 4 || key.includes('undefined')) {
                throw new Error(
                    `An alert of a verdict needs rule, operation, field and session: ${key}`,
                );
            }
            if (byAlert.has(key)) {
                throw new Error(`Two verdicts for the same alert: ${key}`);
            }
            byAlert.set(key, { ...verdict, key });
        }
    }
    return {
        of({ rule, operation, field, session, risk }) {
            return (
                byAlert.get(keyOf({ rule, operation, field, session })) ??
                (risk === 'medium' && !operation.includes('/api/') ? everyPage.get(rule) : null) ??
                null
            );
        },
        /** The alerts of the session with a decision that the analysis did not find. */
        leftover(session, found) {
            const keys = new Set(found.map((alert) => keyOf({ ...alert, session })));
            return [...byAlert.keys()].filter(
                (key) => key.endsWith(` | ${session}`) && !keys.has(key),
            );
        },
    };
}

export const verdicts = loadVerdicts(
    JSON.parse(readFileSync(join(here, 'verdicts.json'), 'utf8')),
    {
        readTest: (file) => {
            const path = join(testsDir, file);
            return existsSync(path) ? readFileSync(path, 'utf8') : null;
        },
    },
);
