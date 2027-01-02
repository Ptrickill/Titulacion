import {
  exampleOf,
  operationsOf,
  rolesOf,
  urlOf,
  type ApiDocs,
  type Operation,
} from './operations';
import { handOver, setting, take, test } from './session';
import type { Example, Role } from './world';

interface Parameter {
  name: string;
  in: string;
}

/**
 * ZAP 2.17.1 cannot import a file, and writes this body as the text of a Java map instead of JSON. walk.spec.ts sends
 * them through its proxy, and ZAP attacks them the same.
 */
const NOT_IMPORTED = ['POST /api/treatments/{treatmentId}/therapy-sessions'];

/** The operation with its real values, which ZAP sends when it imports the definition. */
function withExample(definition: Record<string, unknown>, example: Example): object {
  const values: Record<string, unknown> = { ...example.path, ...example.query };
  const parameters = ((definition['parameters'] ?? []) as Parameter[])
    .filter(({ name }) => name in values)
    .map((parameter) => ({
      name: parameter.name,
      in: parameter.in,
      required: true,
      // Without its closed list: ZAP prefers the first value of the list to the example
      schema: { type: typeof values[parameter.name] },
      example: values[parameter.name],
    }));
  const { requestBody: _, security: __, responses: ___, ...rest } = definition;
  return {
    ...rest,
    parameters,
    responses: { 200: { description: 'OK' } },
    ...(example.body
      ? {
          requestBody: {
            required: true,
            content: {
              'application/json': {
                // The example is the whole body: the schema would only add values of its own
                schema: { type: 'object' },
                example: example.body,
              },
            },
          },
        }
      : {}),
  };
}

/**
 * The data of one analysis and the part of /v3/api-docs that its session may use: the public operations without a
 * session, and those of the role with one. What a role may not use answers 403 before its code: access.spec.ts.
 */
test('prepares the data and the definition of the session', async ({ api, builder }) => {
  const world = await builder.build(setting('ZAP_DIRECTOR_PASSWORD'));
  const session = setting('ZAP_SESSION');
  const role = session === 'PUBLIC' ? null : (session as Role);
  const definition = await take<ApiDocs>(api, 'docs');
  const { components } = definition;
  const mine = (operation: Operation): boolean => {
    const roles = rolesOf(operation);
    return role === null ? roles === null : (roles?.includes(role) ?? false);
  };
  const operations = operationsOf(definition).filter(mine);
  const paths: Record<string, Record<string, object>> = {};
  const sent: { url: string; body?: object }[] = [];
  for (const operation of operations) {
    const example = exampleOf(world.examples, operation, role);
    if (example.file || NOT_IMPORTED.includes(operation.key)) {
      sent.push({ url: urlOf(operation, example), body: example.body });
    } else {
      const method = operation.method.toLowerCase();
      (paths[operation.template] ??= {})[method] = withExample(
        definition.paths[operation.template][method] as Record<string, unknown>,
        example,
      );
    }
  }
  await handOver(api, 'prepared', {
    token: role ? await builder.token(world.accounts[role]) : null,
    account: role ? world.accounts[role] : null,
    operations: operations.map(({ key }) => key),
    definition: { openapi: '3.1.0', info: { title: session, version: '1' }, paths, components },
    sent,
    world: { ...world, examples: undefined },
    secrets: world.secrets,
  });
});
