# Análisis estático y cobertura (SonarQube Cloud y JaCoCo)

Configuración del análisis estático en cada solicitud de cambio y de la cobertura de pruebas (TEC-14, Jira RHE-57, requerimiento RNF-06, caso de prueba CP-18). La evidencia del indicador está en [`docs/evidence/sprint-5/cp-18-cobertura.md`](../evidence/sprint-5/cp-18-cobertura.md).

## Qué se mide

| Indicador | Instrumento | Meta | Dónde se exige |
|---|---|---|---|
| Cobertura de líneas del backend | JaCoCo 0.8.16 (`backend/pom.xml`) | ≥ 70 % (RNF-06) | `.\mvnw.cmd verify` falla por debajo (`jacoco:check`), también en la CI |
| Cobertura del frontend | Vitest con v8 (`@vitest/coverage-v8`) | Solo se informa | Ninguna |
| Calidad del código nuevo de cada PR | SonarQube Cloud, quality gate "Sonar way" | La del quality gate | Se muestra en el PR; no bloquea la fusión |
| Violaciones de fronteras entre módulos | Spring Modulith (`ModularityTests`) | 0 | `.\mvnw.cmd verify` |

El quality gate de SonarQube Cloud mide sobre todo el **código nuevo**: así protege contra regresiones aunque la cobertura total ya supere la meta.

## Cobertura en local

Backend (desde `backend/`):

```powershell
.\mvnw.cmd verify    # pruebas, reporte y comprobación del 70 %
```

El reporte queda en `backend/target/site/jacoco/index.html` (HTML), `jacoco.xml` (el que lee SonarQube) y `jacoco.csv`.

- Se excluyen de la cobertura `BackendApplication` (solo arranca Spring) y las implementaciones que genera MapStruct (`*MapperImpl`).
- El mínimo es la propiedad `jacoco.minimum-line-coverage` del `pom.xml` (0.70).
- Si VS Code compiló las clases (`target/classes`), JaCoCo puede avisar "Execution data … does not match": las clases no son las que instrumentó. Se corrige compilando de nuevo con Maven.

Frontend (desde `frontend/`):

```powershell
npx ng test --watch=false --coverage
```

El resumen sale en la consola y el `lcov` en `frontend/coverage/rehab-elite/lcov.info`. La configuración está en `angular.json` (`coverageReporters`, `coverageInclude` y `coverageExclude`):

- cuenta todos los `.ts` de `src/`, también los que ninguna prueba carga;
- excluye los `*.spec.ts`, los `*-testing.ts` y `src/app/features/dev/**` (el catálogo `/ui-kit`, que solo existe en desarrollo).

## Cómo corre en la CI

El workflow `CI` (`.github/workflows/ci.yml`) tiene tres jobs:

1. **Backend:** `./mvnw verify` con JaCoCo. Sube los artefactos `jacoco-report` (el reporte HTML, para descargarlo) y `backend-analysis` (`classes`, `test-classes` y `jacoco.xml`, para el análisis).
2. **Frontend:** `ng test --coverage` y `ng build`. Sube `frontend-coverage`.
3. **SonarQube:** corre después de los dos anteriores:
   - descarga los artefactos en las mismas rutas relativas a la raíz (`backend/target/...` y `frontend/coverage/...`);
   - hace el checkout con todo el historial (`fetch-depth: 0`), para que SonarQube distinga el código nuevo del PR y asigne cada línea a su autor;
   - ejecuta `SonarSource/sonarqube-scan-action` con [`sonar-project.properties`](../../sonar-project.properties), en la raíz.

Detalles del job **SonarQube**:

- **Dependencias de Java:** antes del análisis, `mvnw dependency:build-classpath` arma desde la caché de Maven el classpath de compilación y el de pruebas, y los pasa como `sonar.java.libraries` y `sonar.java.test.libraries`. Sin ellos el analizador de Java no resuelve los tipos de las bibliotecas (Spring, Hibernate…). Avisaría "Dependencies/libraries were not provided for analysis of SOURCE files" y algunas reglas darían menos hallazgos o falsos positivos.
- **Rutas del `lcov`:** Vitest escribe las rutas `SF:` relativas a `frontend/` (`src/app/...`), pero el analizador las busca desde la raíz. El job les antepone `frontend/` y comprueba que **cada archivo existe**; si falta alguno, el job falla en vez de perder la cobertura en silencio.
- **Sin token:** si falta el secret `SONAR_TOKEN` (todavía no configurado, o un PR desde un fork, que no recibe secrets), todos los pasos se saltan. El job termina en verde con el aviso "SonarQube omitido: falta SONAR_TOKEN" en el resumen. Un secret no se puede leer en el `if` de un job: por eso el job lo copia a `env` y cada paso pregunta por `env.SONAR_TOKEN`.

Los checks obligatorios de la regla de fusión siguen siendo **Backend** y **Frontend**. Si se decide que el quality gate bloquee la fusión, se agrega **SonarQube** al ruleset "Protección develop y main" y se activa la espera del resultado (`sonar.qualitygate.wait=true`).

## Qué se analiza

- **Código:** `backend/src/main/java` y `frontend/src`.
- **Pruebas:** `backend/src/test/java` y los `*.spec.ts`.
- **Fuera del análisis:**
  - las migraciones SQL, los catálogos JSON y los textos legales de `backend/src/main/resources`;
  - los `*-testing.ts` (datos de prueba);
  - `frontend/src/app/features/dev/**`.
- **Fuera de la cobertura:** `BackendApplication.java` y `frontend/src/main.ts`, que solo arrancan la aplicación.

## Configuración en SonarQube Cloud (una sola vez)

El repositorio es público, así que el plan gratuito de SonarQube Cloud lo analiza sin límite de líneas.

1. Entrar en [sonarcloud.io](https://sonarcloud.io) con la cuenta de GitHub e importar la organización y el repositorio `Ptrickill/Titulacion` (**Analyze new project**). Así se instala la aplicación de GitHub de SonarQube Cloud, que comenta el resultado en cada PR.
2. Comprobar la clave de la organización y la del proyecto, y ajustarlas en `sonar-project.properties` si no son `ptrickill` y `Ptrickill_Titulacion` (están marcadas con `# TODO`). Ajustar también la insignia del README.
3. En **Administration → Analysis Method**, **desactivar "Automatic Analysis"**. El análisis lo hace la CI: con los dos activos, el de la CI falla.
4. En **My Account → Security**, generar un token y guardarlo en GitHub (**Settings → Secrets and variables → Actions → New repository secret**) con el nombre `SONAR_TOKEN`. Nunca se escribe en el repositorio ni en `.env`.
5. En **Administration → New Code**, elegir "Previous version" o "Number of days", según cómo se quiera medir el código nuevo de las ramas largas (`develop`, `main`). En los PR, el código nuevo es siempre lo que cambia el PR.
6. Volver a ejecutar la CI de un PR (o hacer un push a `develop`). El job **SonarQube** deja de mostrar el aviso y el PR recibe el quality gate.

Después del primer análisis se revisan sus hallazgos y se decide si **SonarQube** pasa a ser un check obligatorio.
