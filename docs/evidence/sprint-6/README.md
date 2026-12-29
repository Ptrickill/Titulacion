# Evidencias — Sprint 6

Evidencias del sprint 6. Los archivos se guardan en esta carpeta con los nombres indicados, y la columna **Estado** se actualiza (✅ entregada, ⏳ pendiente).

| Fecha de inicio | Fecha de cierre | Objetivo del sprint | Versión entregada |
|---|---|---|---|
| 21/12/2026 | 31/12/2026 | Despliegue en Render y pruebas de sistema | v0.8.0 (29/12/2026, la fecha de `CHANGELOG.md`) |

El sprint se planificó hasta el 26/12/2026. El 27/12/2026 se amplió hasta el 31/12/2026 para incorporar tres mejoras que se pidieron el 22/12/2026 (MEJ-22, MEJ-23 y MEJ-24).

## Alcance

Las mejoras están descritas en [`docs/user-stories.md`](../../user-stories.md) (PB-10), su detalle técnico está en `CLAUDE.md` y los cambios, en [`CHANGELOG.md`](../../../CHANGELOG.md). Todos los PR se fusionaron hacia `develop` con los checks Backend, Frontend y SonarQube en verde.

| Tarea | Jira | PR | Migración | Fusionado (hora de Ecuador) | CI |
|---|---|---|---|---|---|
| TEC-19 Problemas de seguridad y fiabilidad de SonarQube Cloud (3 pts) | RHE-109 | [#105](https://github.com/Ptrickill/Titulacion/pull/105) | — | 21/12/2026 14:26 | ✅ [ejecución](https://github.com/Ptrickill/Titulacion/actions/runs/50878711331) |
| TEC-07 Despliegue en Render (5 pts) | RHE-59 | [#106](https://github.com/Ptrickill/Titulacion/pull/106) | — | 22/12/2026 16:53 | ✅ [ejecución](https://github.com/Ptrickill/Titulacion/actions/runs/50920332449) |
| TEC-07 Un Blueprint por entorno | RHE-59 | [#107](https://github.com/Ptrickill/Titulacion/pull/107) | — | 22/12/2026 17:54 | ✅ [ejecución](https://github.com/Ptrickill/Titulacion/actions/runs/51184707320) |
| TEC-07 Dominio propio de cada entorno | RHE-59 | [#108](https://github.com/Ptrickill/Titulacion/pull/108) | — | 22/12/2026 18:30 | ✅ [ejecución](https://github.com/Ptrickill/Titulacion/actions/runs/51197209116) |
| TEC-07 Comprobación de estado sin el servidor de correo | RHE-59 | [#109](https://github.com/Ptrickill/Titulacion/pull/109) | — | 22/12/2026 19:10 | ✅ [ejecución](https://github.com/Ptrickill/Titulacion/actions/runs/51204046305) |
| TEC-07 Correos por la API de Resend | RHE-59 | [#110](https://github.com/Ptrickill/Titulacion/pull/110) | — | 22/12/2026 19:19 | ✅ [ejecución](https://github.com/Ptrickill/Titulacion/actions/runs/51205983981) |
| TEC-21 IP registrada en la auditoría (1 pt) | RHE-114 | [#111](https://github.com/Ptrickill/Titulacion/pull/111) | — | 22/12/2026 21:13 | ✅ [ejecución](https://github.com/Ptrickill/Titulacion/actions/runs/51224987045) |
| TEC-20 Imágenes de los exámenes dentro de la memoria de Render (2 pts) | RHE-110 | [#112](https://github.com/Ptrickill/Titulacion/pull/112) | — | 24/12/2026 01:22 | ✅ [ejecución](https://github.com/Ptrickill/Titulacion/actions/runs/51523410031) |
| TEC-20 Documentación de la subida | RHE-110 | [#113](https://github.com/Ptrickill/Titulacion/pull/113) | — | 27/12/2026 15:21 | ✅ [ejecución](https://github.com/Ptrickill/Titulacion/actions/runs/52165310223) |
| MEJ-22 Consentimiento y contraseña en un solo correo (5 pts) | RHE-111 | [#114](https://github.com/Ptrickill/Titulacion/pull/114) | V29 | 28/12/2026 00:44 | ✅ [ejecución](https://github.com/Ptrickill/Titulacion/actions/runs/52232651691) |
| MEJ-23 CIE-10 completa (3 pts) | RHE-112 | [#115](https://github.com/Ptrickill/Titulacion/pull/115) | V30, V31 | 28/12/2026 01:50 | ✅ [ejecución](https://github.com/Ptrickill/Titulacion/actions/runs/52240767493) |
| MEJ-24 Resumen de IA más completo (5 pts) | RHE-113 | [#116](https://github.com/Ptrickill/Titulacion/pull/116) | V32 | 28/12/2026 03:05 | ✅ [ejecución](https://github.com/Ptrickill/Titulacion/actions/runs/52251961348) |
| PRU-01 Pruebas de sistema con Playwright (5 pts) | RHE-60 | [#117](https://github.com/Ptrickill/Titulacion/pull/117) | — | 28/12/2026 21:10 | ✅ [ejecución](https://github.com/Ptrickill/Titulacion/actions/runs/52426056965) |
| PRU-02 Regresión y corrección de defectos (3 pts) | RHE-61 | [#118](https://github.com/Ptrickill/Titulacion/pull/118) | — | 28/12/2026 23:58 | ✅ [ejecución](https://github.com/Ptrickill/Titulacion/actions/runs/52451363533) |

Tras la prueba en `pruebas`, los dos entornos de Render llevan además el rango del proxy que necesita la auditoría (TEC-21, RHE-114).

El cierre del sprint (DOC-13, 1 pt, RHE-62) sube la versión a 0.8.0 y corrige un detalle que apareció al revisar el PR #118: la cabecera del expediente muestra el diagnóstico nuevo cuando se corrige en un tratamiento ya activo. El sprint suma 33 puntos.

### Migraciones

Cada una tiene su prueba sobre una base en la versión anterior (`FlywayMigrationTests`), y ninguna se editó después de aplicarse.

| Migración | Tarea | Cambio |
|---|---|---|
| V29 | MEJ-22 | Un solo correo de activación y aceptación de las condiciones del personal |
| V30, V31 | MEJ-23 | Columnas y catálogo completo de la CIE-10 |
| V32 | MEJ-24 | Datos calculados por el sistema en los resúmenes de IA |

## Evidencias

| # | Evidencia | Descripción | Archivo / enlace | Estado |
|---|---|---|---|---|
| 1 | Pull requests e integración continua | PR fusionados y sus ejecuciones de la CI | Tabla [Alcance](#alcance) | ✅ |
| 2 | Pruebas de sistema | Flujos de los cuatro roles en cuatro navegadores | [`pru-01-pruebas-de-sistema.md`](pru-01-pruebas-de-sistema.md) y [`pru-02-regresion.md`](pru-02-regresion.md) | ✅ |
| 3 | Pruebas y cobertura | Totales del backend y del frontend | [Resultados de pruebas](#resultados-de-pruebas) | ✅ |
| 4 | Análisis estático | Problemas de SonarQube Cloud, antes y después | [TEC-19](#tec-19--problemas-de-seguridad-y-fiabilidad-de-sonarqube-cloud) | ✅ |
| 5 | Pantallas | Capturas de MEJ-22, MEJ-23 y MEJ-24 | [`mej-22`](../../screenshots/mej-22-single-activation-email/), [`mej-23`](../../screenshots/mej-23-full-icd10-catalog/) y [`mej-24`](../../screenshots/mej-24-richer-ai-summary/) | ✅ |
| 6 | Verificación del despliegue | Cabeceras, 401 sin sesión e IP de la auditoría, comprobadas en `pruebas` el 29/12/2026. Faltan la descarga del informe en PDF y la subida de un examen de casi 8 MB | Comprobaciones de [`render.md`](../../deployment/render.md) | ⏳ |
| 7 | Tablero al cierre | Captura del tablero con las tareas terminadas | `tablero.png` | ⏳ |
| 8 | Burndown | Gráfico de trabajo pendiente del sprint | `burndown.png` | ⏳ |
| 9 | Acta | Revisión del sistema desplegado con la clínica y retrospectiva | `acta-revision-clinica.md` | ⏳ |

## Resultados de pruebas

CI de `develop` tras fusionar el PR #118 ([ejecución](https://github.com/Ptrickill/Titulacion/actions/runs/52452769463), 29/12/2026):

| Comando | Pruebas | Fallos | Cobertura |
|---|---|---|---|
| `./mvnw -B verify` (en `backend/`) | 1645 | 0 | Mínimo de 70 % de líneas cumplido; 95,7 % medido en PRU-02 |
| `ng test --coverage` (en `frontend/`) | 830 en 136 archivos | 0 | Líneas **92,8 %** (7025 de 7568), ramas 87,9 % (4418 de 5025) |

Pruebas de sistema:

- **PRU-02, 28/12/2026:** las 125 pruebas pasan en Chromium, Firefox, Edge y WebKit con `npm run e2e` ([detalle](pru-02-regresion.md)).
- **PR #118 en GitHub:** en verde en Chromium, el navegador que corre en los PR hacia `develop` ([ejecución](https://github.com/Ptrickill/Titulacion/actions/runs/52451363546)).
- **`develop` antes del PR #118:** en verde en los cuatro navegadores ([ejecución](https://github.com/Ptrickill/Titulacion/actions/runs/52432259204)).

## TEC-19 — Problemas de seguridad y fiabilidad de SonarQube Cloud

Jira RHE-109, PR [#105](https://github.com/Ptrickill/Titulacion/pull/105).

El análisis de `develop` del 17/12/2026 aprobaba el quality gate, que evalúa solo el código nuevo. Sobre todo el código, en cambio, quedaban 32 problemas: **seguridad C con 17** y **fiabilidad D con 15**. La API pública de SonarQube Cloud (`api/issues/search`, rama `develop`, sin resolver) devolvió exactamente esos 32, y ningún punto sensible (`api/hotspots/search`: 0).

De los 32, **14 se corrigieron** y **18 son falsos positivos**. Las correcciones no cambian el comportamiento, los mensajes visibles, los endpoints ni el esquema (sin migraciones), y no se usó `//NOSONAR` ni `@SuppressWarnings`.

### Problemas corregidos (14)

| N.º | Clave | Regla | Archivo:línea | Calidad y severidad | Qué decía | Corrección |
|---|---|---|---|---|---|---|
| 1 | AaJjFInhYYFPYO2oT7B7 | javabugs:S2259 | `auth/application/AccountProvisioningService.java:110` | Fiabilidad, BLOCKER | Acceso que puede lanzar `NullPointerException` (correo nulo) | `Objects.requireNonNull` antes de cambiar nada; ningún llamador envía un correo nulo y el tipo de la excepción no cambia. Prueba `aNullEmailIsRejectedBeforeChangingAnything` |
| 2 | AaJjFIogYYFPYO2oT7CH | java:S6218 | `clinicalrecords/application/ExamFileProcessor.java:78` | Fiabilidad, MEDIUM | El record `ProcessedFile` compara su `byte[]` por referencia | `equals` y `hashCode` con `Arrays.equals` y `Arrays.hashCode`. Prueba `ExamByteRecordsTests` |
| 3 | AaJjFIogYYFPYO2oT7CI | java:S6218 | `clinicalrecords/application/ExamFileProcessor.java:171` | Fiabilidad, MEDIUM | Ídem en `StrippedJpeg` | `equals`, `hashCode` y un `toString` que no imprime los bytes. Prueba `ExamByteRecordsTests` |
| 4 | AaJjFIonYYFPYO2oT7CJ | java:S6218 | `clinicalrecords/application/ExamService.java:93` | Fiabilidad, MEDIUM | Ídem en `FileContent` | `equals` y `hashCode`. Prueba `ExamByteRecordsTests` |
| 5 | AaJjFIpjYYFPYO2oT7CP | java:S6218 | `reports/application/ReportService.java:102` | Fiabilidad, MEDIUM | Ídem en `ReportFile` | `equals`, `hashCode` y un `toString` que no imprime el PDF. Prueba `ReportFileTests` |
| 6 | AaJXRMB-_k1TdbTZ3MkI | typescript:S2871 | `features/admin/agenda/booking-wizard-dialog.ts:266` | Fiabilidad, HIGH | `sort()` sin comparador ordena los días (números) como texto | `.sort((a, b) => a - b)`; la prueba de la serie ya envía `[3, 1]` y espera `[1, 3]` |
| 7 | AaJXRMBl_k1TdbTZ3MkH | typescript:S2871 | `features/physiotherapist/body-chart/pain-map-editor.ts:482` | Fiabilidad, HIGH | `sort()` sin comparador | Comparador explícito `(a, b) => (a < b ? -1 : a > b ? 1 : 0)`, sin `localeCompare`: el mismo orden por código de antes, que una prueba nueva fija |
| 8 | AaJXRMCW_k1TdbTZ3MkN | typescript:S7773 | `shared/forms/ec-date-adapter.ts:93` | Fiabilidad, MEDIUM | `isNaN` en lugar de `Number.isNaN` | `Number.isNaN(date.getTime())`; `getTime()` siempre devuelve un número, así que el resultado es el mismo |
| 9 | AaJXRMCW_k1TdbTZ3MkO | typescript:S7773 | `shared/forms/ec-date-adapter.ts:113` | Fiabilidad, MEDIUM | Ídem | Ídem |
| 10 | AaJXRMCS_k1TdbTZ3MkL | typescript:S7773 | `shared/forms/date-field.ts:109` | Fiabilidad, MEDIUM | Ídem | Ídem |
| 11 | AaJjFIqJYYFPYO2oT7CR | java:S8786 | `test/.../patients/domain/DevSeedDataTests.java:131` | Fiabilidad, MEDIUM | Expresión regular con retroceso superlineal | `'([^'@]+@[^']+)'`: la parte local no admite `@`; encuentra las mismas 8 cuentas |
| 12 | AaJjFImBYYFPYO2oT7B5 | java:S2068 | `auth/application/AccountAccessService.java:34` | Seguridad, MEDIUM | "PASSWORD" en la expresión | La constante del mensaje pasa a `CONFIRMATION_MISMATCH`, como en el PR #101; el mensaje no cambia |
| 13 | AaJjFImBYYFPYO2oT7B6 | java:S2068 | `auth/application/AccountAccessService.java:35` | Seguridad, MEDIUM | Ídem | La constante pasa a `CREDENTIAL_TOO_LONG` |
| 14 | AaJjFIpaYYFPYO2oT7CO | java:S1313 | `audit/web/AuditLogController.java:56` | Seguridad, LOW | IP fija en el código | Era el ejemplo de OpenAPI de `ipAddress`: pasa de una IP pública real a `203.0.113.10`, reservada para documentación (RFC 5737) |

Las rutas de los archivos Java parten de `backend/src/main/java/ec/rehabelite/`, y las de TypeScript y HTML, de `frontend/src/app/`.

### Falsos positivos (18)

Se marcan como falsos positivos en SonarQube Cloud, sin cambiar el código.

| Clave | Regla | Archivo | Justificación |
|---|---|---|---|
| AaJjFIo1YYFPYO2oT7CK | java:S2077 | `patients/domain/PatientSearchImpl.java:50` | La SQL une solo fragmentos constantes e índices de parámetros (`?1`); lo que escribe el usuario va siempre enlazado con `setParameter` |
| AaJjFIo1YYFPYO2oT7CL | java:S2077 | `patients/domain/PatientSearchImpl.java:57` | Ídem |
| AaJjFIo1YYFPYO2oT7CM | java:S2077 | `patients/domain/PatientSearchImpl.java:68` | Ídem |
| AaJjFIo1YYFPYO2oT7CN | java:S2077 | `patients/domain/PatientSearchImpl.java:81` | Ídem |
| AaJjFIntYYFPYO2oT7B8 | java:S2077 | `staff/domain/StaffSearchImpl.java:34` | Ídem: fragmentos constantes y parámetros enlazados |
| AaJjFIntYYFPYO2oT7B9 | java:S2077 | `staff/domain/StaffSearchImpl.java:47` | Ídem |
| AaJjFIoMYYFPYO2oT7CC | java:S2077 | `clinicalrecords/domain/TreatmentReportQueriesImpl.java:44` | El JPQL une constantes según los criterios enviados; cada valor es un parámetro con nombre |
| AaJjFIoMYYFPYO2oT7CD | java:S2077 | `clinicalrecords/domain/TreatmentReportQueriesImpl.java:55` | Ídem |
| AaJjFIoMYYFPYO2oT7CE | java:S2077 | `clinicalrecords/domain/TreatmentReportQueriesImpl.java:64` | Ídem |
| AaJjFIoMYYFPYO2oT7CF | java:S2077 | `clinicalrecords/domain/TreatmentReportQueriesImpl.java:71` | Ídem |
| AaJjFIoMYYFPYO2oT7CG | java:S2077 | `clinicalrecords/domain/TreatmentReportQueriesImpl.java:78` | Ídem |
| AaJjFIn9YYFPYO2oT7B- | java:S2077 | `shared/crypto/ClinicalTextEncryptor.java:66` | Las tablas y columnas salen de la lista constante `ClinicalTextColumns.AT_V11`; no entra ningún dato externo |
| AaJjFIn9YYFPYO2oT7B_ | java:S2077 | `shared/crypto/ClinicalTextEncryptor.java:83` | Ídem; los valores van con `setString` |
| AaJXRL_3_k1TdbTZ3MkD | Web:S6843 | `features/physiotherapist/assessment/comparison-charts.html:5` | El `<canvas>` de Chart.js no es enfocable; `role="img"` con `aria-label` es el patrón accesible recomendado y los valores están en la tabla de la comparación |
| AaJXRL_3_k1TdbTZ3MkE | Web:S6843 | `features/physiotherapist/assessment/comparison-charts.html:20` | Ídem |
| AaJXRL_3_k1TdbTZ3MkF | Web:S6843 | `features/physiotherapist/assessment/comparison-charts.html:37` | Ídem |
| AaJXRMBY_k1TdbTZ3MkG | Web:S6843 | `features/physiotherapist/sessions/pain-curve-chart.html:2` | Ídem, con una tabla oculta que repite los puntos para lectores de pantalla |
| AaJXRMC0_k1TdbTZ3MkQ | Web:S7039 | `frontend/src/index.prod.html:10` | `'unsafe-inline'` solo en `style-src`, porque Angular y Material insertan estilos; `script-src` es `'self'`. Un nonce necesita un servidor que genere la CSP en cada respuesta: se revisa en TEC-07 |

**Seguridad.** Ninguna corrección toca CORS, JWT, el cifrado, las cabeceras ni la CSP. Las consultas marcadas por S2077 no concatenan entrada del usuario, y reescribirlas con Criteria podría impedir el uso del índice trigram, que depende de la expresión exacta. En la CSP, el riesgo que se acepta es la inyección de CSS, no la de scripts.

### Pruebas y cobertura

Medidas el 21/12/2026 sobre la rama `fix/RHE-109-sonarqube-security-reliability`:

| Comando | Total | Fallos | Resultado | Cobertura |
|---|---|---|---|---|
| `.\mvnw.cmd clean verify` (en `backend/`) | 1488 pruebas (5 nuevas) | 0 | BUILD SUCCESS, "All coverage checks have been met" | JaCoCo: líneas **95,7 %** (9309 de 9725), ramas 81,1 % (3150 de 3884); mínimo 70 % |
| `npx ng test --watch=false --coverage` (en `frontend/`) | 791 pruebas en 135 archivos (1 nueva) | 0 | Todas en verde | Líneas **92,8 %** (6827 de 7359), ramas 87,9 % (4299 de 4893) |

La CI del PR #105 pasó los checks Backend, Frontend y SonarQube.

### Antes y después

| | Antes (análisis de `develop` del 17/12/2026) | Después (análisis del PR #105) |
|---|---|---|
| Quality gate | Aprobado | **Aprobado** |
| Seguridad | C, 17 problemas sobre todo el código | **A** en el código nuevo, 0 problemas nuevos |
| Fiabilidad | D, 15 problemas sobre todo el código | **A** en el código nuevo, 0 problemas nuevos |
| Mantenibilidad del código nuevo | — | A |
| Cobertura del código nuevo | — | 95,7 % |
| Duplicación del código nuevo | — | 0,0 % |
| Puntos sensibles | 0 | 0 (100 % revisados) |

El análisis de un PR evalúa solo el código que cambia. Las cifras de todo el código cambian al fusionar el PR en `develop`. Entonces, de los 32 problemas quedan abiertos los 18 falsos positivos: 14 de seguridad y 4 de fiabilidad. Cuando se marcan en SonarQube Cloud, no queda ningún problema de seguridad ni de fiabilidad abierto.

## PRU-01 — Pruebas de sistema con Playwright

Jira RHE-60, RNF-07. Detalle por caso, rol y navegador en [`pru-01-pruebas-de-sistema.md`](pru-01-pruebas-de-sistema.md).

Los flujos de los cuatro roles se prueban desde el navegador contra la aplicación completa, que `npm run e2e` levanta en Docker y borra al terminar. En la corrida del 28/12/2026, de 105 pruebas en Chromium, Firefox, Edge y WebKit:

- **101 pasan;**
- **4 llegan a un defecto conocido de la aplicación** (la misma prueba en los cuatro navegadores);
- ninguna falla de otra forma ni quedó inestable.

WebKit aproxima a Safari, no lo reemplaza. Las pruebas encontraron cuatro defectos (dos de severidad media y dos de severidad baja), que se corrigen en RHE-61. La aplicación no cambia en esta tarea: sin migraciones, endpoints ni textos nuevos.

## PRU-02 — Regresión y corrección de defectos

Jira RHE-61. Detalle de cada defecto, con su causa, corrección y prueba, en [`pru-02-regresion.md`](pru-02-regresion.md).

Se corrigieron los cuatro defectos de PRU-01 y siete más que se pidieron o aparecieron al corregirlos: seis de severidad media y cinco de severidad baja en total, ninguno alto. Los principales:

- los ingresos simultáneos de una misma cuenta ya no fallan, y sus intentos fallidos se cuentan todos;
- la cabecera del expediente se actualiza al completar la valoración;
- la recepción tiene su página de inicio;
- la auditoría se lee completa en español.

En la corrida final del 28/12/2026, **las 125 pruebas de sistema pasan** en Chromium, Firefox, Edge y WebKit, sin defectos conocidos ni pruebas inestables. También pasan las 1645 pruebas del backend (95,7 % de líneas) y las 830 del frontend. Quedan cubiertos además CP-06, CP-07, CP-08, CP-10, CP-11, CP-19 y CP-20.
