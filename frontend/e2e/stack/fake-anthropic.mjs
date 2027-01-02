// PRU-01: stands in for POST /v1/messages of Anthropic inside the network of the system tests. Nothing leaves the
// machine. It answers the sections that the request asks for in its JSON schema, with synthetic text.
//
// A request about a treatment with OUTAGE_DIAGNOSIS is answered as an overloaded service (529). The outage belongs to
// the data of one test, so the tests that generate summaries at the same time are not affected.
import { createServer } from 'node:http';

const OUTAGE_DIAGNOSIS = 'M79.7';
const DELAY_MS = 700;

function reply(response, status, body) {
    response.writeHead(status, { 'Content-Type': 'application/json' });
    response.end(JSON.stringify(body));
}

const server = createServer((request, response) => {
    let raw = '';
    request.on('data', (chunk) => (raw += chunk));
    request.on('end', () => {
        if (request.method !== 'POST' || !request.url.startsWith('/v1/messages')) {
            reply(response, 404, {
                type: 'error',
                error: { type: 'not_found_error', message: 'not found' },
            });
            return;
        }
        const body = JSON.parse(raw);
        const input = JSON.stringify(body.messages);
        if (input.includes(OUTAGE_DIAGNOSIS)) {
            console.log('overloaded');
            reply(response, 529, {
                type: 'error',
                error: { type: 'overloaded_error', message: 'Overloaded' },
            });
            return;
        }
        const sections = Object.fromEntries(
            body.output_config.format.schema.required.map((key) => [
                key,
                `Texto sintético de la sección ${key} (sesión 1).`,
            ]),
        );
        console.log('summary');
        setTimeout(
            () =>
                reply(response, 200, {
                    id: 'msg_local',
                    type: 'message',
                    role: 'assistant',
                    model: body.model,
                    content: [{ type: 'text', text: JSON.stringify(sections) }],
                    stop_reason: 'end_turn',
                    stop_sequence: null,
                    usage: { input_tokens: 1, output_tokens: 1 },
                }),
            DELAY_MS,
        );
    });
});
// Node closes an idle connection after 5 seconds; the backend could send the next request on it and get a 503
server.keepAliveTimeout = 0;
server.listen(9099, () => console.log('ready'));
