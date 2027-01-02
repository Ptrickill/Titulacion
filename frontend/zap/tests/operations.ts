import { readFileSync } from 'node:fs';
import { join } from 'node:path';
import { ROLES, type Example, type Examples, type Role } from './world';

/** The operations of /v3/api-docs and who may use each one, read from the code: RoleAccessRules and SecurityConfig. */
const CONFIG = join(__dirname, '../../../backend/src/main/java/ec/rehabelite/auth/config');

export interface Operation {
  key: string;
  method: string;
  template: string;
}

export interface ApiDocs {
  paths: Record<string, Record<string, unknown>>;
  components?: unknown;
}

export function operationsOf(docs: ApiDocs): Operation[] {
  return Object.entries(docs.paths).flatMap(([template, methods]) =>
    Object.keys(methods).map((name) => {
      const method = name.toUpperCase();
      return { key: `${method} ${template}`, method, template };
    }),
  );
}

interface Rule {
  method: string | null;
  pattern: string;
  roles: Role[];
}

function accessRules(): Rule[] {
  const source = readFileSync(join(CONFIG, 'RoleAccessRules.java'), 'utf8');
  const list = source.slice(source.indexOf('List<Rule> RULES'));
  return list
    .split('new Rule(')
    .slice(1)
    .map((text) => ({
      method: text.startsWith('HttpMethod.') ? text.slice(11, text.indexOf(',')) : null,
      pattern: text.split('"')[1],
      roles: ROLES.filter((role) => text.slice(0, text.indexOf(')')).includes(`Role.${role}`)),
    }));
}

const RULES = accessRules();

/** The public endpoints, between quotes in the constants of SecurityConfig. */
const PUBLIC = (() => {
  const source = readFileSync(join(CONFIG, 'SecurityConfig.java'), 'utf8');
  return new Set(
    source.split('"').filter((text) => /^\/api\/(auth|legal|consent-requests)\//.test(text)),
  );
})();

/** The Ant pattern of a rule against a path: * is a segment and ** whatever follows. */
function matches(pattern: string, path: string): boolean {
  const expected = pattern.split('/');
  const actual = path.split('/');
  for (const [index, part] of expected.entries()) {
    if (part === '**') {
      return true;
    }
    const value = actual[index];
    if (value === undefined) {
      return false;
    }
    const [start, end] = part.split('*');
    if (end === undefined ? value !== part : !(value.startsWith(start) && value.endsWith(end))) {
      return false;
    }
  }
  return actual.length === expected.length;
}

/** null: public, without a session. */
export function rolesOf({ method, template }: Operation): Role[] | null {
  if (PUBLIC.has(template)) {
    return null;
  }
  const path = template.replace(/\{\w+\}/g, '1');
  const rule = RULES.find(
    (candidate) =>
      (candidate.method === null || candidate.method === method) &&
      matches(candidate.pattern, path),
  );
  return rule ? rule.roles : ROLES;
}

export function exampleOf(examples: Examples, { key }: Operation, role: Role | null): Example {
  const example = examples[key];
  if (example === undefined) {
    throw new Error(`${key} has no example in zap/tests/world.ts: the analysis would not reach it`);
  }
  return typeof example === 'function' ? example(role) : example;
}

export function urlOf({ template }: Operation, { path = {}, query = {} }: Example): string {
  const filled = template.replace(/\{(\w+)\}/g, (_, name: string) => String(path[name]));
  const search = new URLSearchParams(
    Object.entries(query).map(([name, value]) => [name, String(value)]),
  ).toString();
  return search ? `${filled}?${search}` : filled;
}
