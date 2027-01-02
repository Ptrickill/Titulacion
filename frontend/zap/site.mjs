// PRU-04 (RHE-64): the web server of the disposable application, with the headers that Render sends. They are read from
// render.demo.yaml, so the analysis sees what is deployed (RenderBlueprintTests compares that file with the backend).
import { readFileSync } from 'node:fs';
import { dirname, join } from 'node:path';
import { fileURLToPath } from 'node:url';

const blueprint = join(dirname(fileURLToPath(import.meta.url)), '..', '..', 'render.demo.yaml');

/** The headers of every page of the site: name and value, in the order of the file. */
export function siteHeaders() {
    const lines = readFileSync(blueprint, 'utf8')
        .split(/\r?\n/)
        .map((line) => line.trim());
    const headers = [];
    for (const [index, line] of lines.entries()) {
        if (line.startsWith('name: ') && lines[index - 1] === '- path: /*') {
            const value = lines[index + 1].slice('value: '.length);
            headers.push([
                line.slice('name: '.length),
                value.startsWith('"') ? JSON.parse(value) : value,
            ]);
        }
    }
    if (headers.length < 6) {
        throw new Error('The headers of the site were not found in render.demo.yaml');
    }
    return headers;
}

/**
 * @param runId the random text that only this application answers
 */
export function webServer(runId) {
    const headers = siteHeaders().map(([name, value]) => `add_header ${name} "${value}" always;`);
    return `# Status, method and path of each request, without its query, body nor session
log_format analysis escape=json '{"at":"$msec","status":$status,"method":"$request_method","path":"$uri",'
                                '"agent":"$http_user_agent"}';

# With a new connection per request, the analysis uses up the ports of this container and the attacks end here, in a 502
upstream backend {
    server backend:8080;
    keepalive 64;
    keepalive_requests 1000000;
}

server {
    listen 80;
    server_tokens off;
    access_log /dev/stdout analysis;
    root /usr/share/nginx/html;
    client_max_body_size 12m;

    location = /disposable-run {
        access_log off;
        default_type text/plain;
        return 200 "${runId}";
    }

    location /api/ {
        proxy_pass http://backend;
        proxy_http_version 1.1;
        proxy_set_header Connection "";
        proxy_set_header Host $http_host;
        proxy_set_header X-Forwarded-For $remote_addr;
        # As Render does; the backend sends HSTS only then
        proxy_set_header X-Forwarded-Proto https;
        proxy_read_timeout 180s;
    }

    # In Render the definition is off (TEC-23): the analysis turns it on and reads it from the backend, never from the site
    location / {
        ${headers.join('\n        ')}
        try_files $uri /index.html;
    }
}
`;
}
