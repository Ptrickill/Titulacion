# Evidencias — Sprint 5

Evidencias del sprint 5. Los archivos se guardan en esta carpeta con los nombres indicados, y la columna **Estado** se actualiza (✅ entregada, ⏳ pendiente).

| Fecha de inicio | Fecha de cierre | Objetivo del sprint | Versión entregada |
|---|---|---|---|
| 23/11/2026 | 20/12/2026 | Entregar el resumen asistido por IA (PB-08: HU-16 y HU-17), la cobertura y el análisis estático (TEC-14) y las mejoras del panel del fisioterapeuta, de la recepción y de los formularios de personas que pidió la clínica | v0.7.0 (fecha del release: 15/12/2026, la de `CHANGELOG.md`; [etiqueta y release en GitHub](https://github.com/Ptrickill/Titulacion/releases/tag/v0.7.0)) |

## Alcance

Todo lo que se fusionó en `develop` después de [v0.6.0](https://github.com/Ptrickill/Titulacion/releases/tag/v0.6.0) forma parte de v0.7.0. Las mejoras MEJ-01 a MEJ-07 y TEC-16 se fusionaron entre el 22 y el 29 de noviembre, después de la versión v0.6.0, y no están en la evidencia del sprint 4. Por eso se registran aquí, en su propia tabla.

Las historias y mejoras están descritas en [`docs/user-stories.md`](../../user-stories.md) (PB-08 y PB-09); su detalle técnico está en `CLAUDE.md`, y los cambios, en [`CHANGELOG.md`](../../../CHANGELOG.md).

### Historias y mejoras del sprint

| Historia o mejora | Jira | PR | Migración | Fusionado (hora de Ecuador) |
|---|---|---|---|---|
| TEC-17 Citas futuras huérfanas | RHE-92 | [#75](https://github.com/Ptrickill/Titulacion/pull/75) | V14 | 29/11/2026 22:25 |
| MEJ-08 Valoración fisioterapéutica estructurada | RHE-94 | [#77](https://github.com/Ptrickill/Titulacion/pull/77) | V15 | 30/11/2026 22:09 |
| MEJ-09 Mapa corporal del dolor | RHE-95 | [#79](https://github.com/Ptrickill/Titulacion/pull/79) | V16 | 30/11/2026 23:12 |
| MEJ-10 Sesiones SOAP, reevaluaciones y menú del fisioterapeuta | RHE-96 | [#81](https://github.com/Ptrickill/Titulacion/pull/81) | V17 | 02/12/2026 00:10 |
| MEJ-13 Flujo de admisión | RHE-99 | [#83](https://github.com/Ptrickill/Titulacion/pull/83) | V18 | 02/12/2026 17:44 |
| Cédulas únicas en las pruebas de integración | — | [#84](https://github.com/Ptrickill/Titulacion/pull/84) | — | 02/12/2026 18:20 |
| MEJ-11 Exámenes complementarios adjuntos | RHE-97 | [#86](https://github.com/Ptrickill/Titulacion/pull/86) | V19 | 03/12/2026 00:20 |
| MEJ-12 Equipos y su agenda | RHE-98 | [#88](https://github.com/Ptrickill/Titulacion/pull/88) | V20 | 06/12/2026 00:01 |
| HU-16 Resumen de las sesiones con IA (8 pts) | RHE-32 | [#89](https://github.com/Ptrickill/Titulacion/pull/89) | V21 | 08/12/2026 00:44 |
| HU-17 Validar, editar o descartar el resumen (3 pts) | RHE-33 | [#90](https://github.com/Ptrickill/Titulacion/pull/90) | — | 08/12/2026 11:56 |
| TEC-14 SonarQube Cloud y cobertura con JaCoCo | RHE-57 | [#91](https://github.com/Ptrickill/Titulacion/pull/91), [#92](https://github.com/Ptrickill/Titulacion/pull/92) | — | 08/12/2026 14:44 y 10/12/2026 22:27 |
| TEC-18 Estándar de diseño y menú del usuario | RHE-100 | [#93](https://github.com/Ptrickill/Titulacion/pull/93) | — | 10/12/2026 22:05 |
| MEJ-14 Validaciones de los formularios de personas | RHE-101 | [#94](https://github.com/Ptrickill/Titulacion/pull/94) | V22 | 11/12/2026 23:26 |
| MEJ-15 Pasaporte para pacientes extranjeros | RHE-102 | [#95](https://github.com/Ptrickill/Titulacion/pull/95) | V23 | 12/12/2026 00:54 |
| MEJ-16 Consentimiento dado por el paciente | RHE-103 | [#96](https://github.com/Ptrickill/Titulacion/pull/96) | V24 | 14/12/2026 11:17 |
| MEJ-19 Catálogo CIE-10 de fisioterapia | RHE-106 | [#97](https://github.com/Ptrickill/Titulacion/pull/97) | V25 | 14/12/2026 15:11 |
| MEJ-17 Aseguradoras privadas | RHE-104 | [#98](https://github.com/Ptrickill/Titulacion/pull/98) | V26 | 15/12/2026 09:48 |
| MEJ-21 Hoja de reembolso | RHE-108 | [#99](https://github.com/Ptrickill/Titulacion/pull/99) | — | 15/12/2026 13:36 |
| MEJ-18 Equipos, intervenciones y material | RHE-105 | [#100](https://github.com/Ptrickill/Titulacion/pull/100) | V27 | 15/12/2026 16:38 |
| MEJ-20 Datos personales completados por la propia persona | RHE-107 | [#101](https://github.com/Ptrickill/Titulacion/pull/101) | V28 | 15/12/2026 18:07 |

### Fusionado después de v0.6.0 y entregado en v0.7.0

| Mejora | Jira | PR | Migración | Fusionado (hora de Ecuador) |
|---|---|---|---|---|
| MEJ-01 Activación de cuentas y restablecimiento de contraseña | RHE-84 | [#65](https://github.com/Ptrickill/Titulacion/pull/65) | V5 | 22/11/2026 16:29 |
| MEJ-03 Campos de registro del paciente | RHE-86 | [#66](https://github.com/Ptrickill/Titulacion/pull/66) | V6 | 22/11/2026 22:24 |
| MEJ-02 Registro unificado de personas | RHE-85 | [#67](https://github.com/Ptrickill/Titulacion/pull/67), [#68](https://github.com/Ptrickill/Titulacion/pull/68) | V7 | 23/11/2026 23:31 y 24/11/2026 12:38 |
| MEJ-04 Horarios de los fisioterapeutas y asignaciones | RHE-87 | [#69](https://github.com/Ptrickill/Titulacion/pull/69) | V8 | 24/11/2026 16:18 |
| TEC-16 Correos por la API HTTP de Brevo | RHE-88 | [#70](https://github.com/Ptrickill/Titulacion/pull/70) | — | 24/11/2026 21:03 |
| MEJ-05 Separación de funciones | RHE-89 | [#71](https://github.com/Ptrickill/Titulacion/pull/71) | V9 | 26/11/2026 00:18 |
| MEJ-06 Cumplimiento de la LOPDP | RHE-90 | [#72](https://github.com/Ptrickill/Titulacion/pull/72) | V10, V11 (Java) | 28/11/2026 00:51 |
| MEJ-07 Agenda de citas | RHE-91 | [#73](https://github.com/Ptrickill/Titulacion/pull/73) | V12, V13 | 29/11/2026 01:26 |

### Migraciones

V14 a V28 corresponden a las historias del sprint, y V5 a V13 a las mejoras de la segunda tabla. Cada una tiene su prueba sobre una base en la versión anterior (`FlywayMigrationTests`), y ninguna se editó después de aplicarse.

| Migración | Historia | Cambio |
|---|---|---|
| V14 | TEC-17 | Motivo de cancelación de las citas |
| V15 | MEJ-08 | Tablas de la valoración estructurada (con Envers) |
| V16 | MEJ-09 | Zonas del mapa del dolor de la valoración y de las sesiones |
| V17 | MEJ-10 | Detalles SOAP, sesión desde la cita y reevaluaciones |
| V18 | MEJ-13 | Estado "En valoración" y especialista asignado |
| V19 | MEJ-11 | Exámenes y sus archivos cifrados |
| V20 | MEJ-12 | Equipos, mantenimientos y reservas |
| V21 | HU-16 | Modelo, alcance y motivo de descarte de los resúmenes de IA |
| V22 | MEJ-14 | Correos normalizados y ocupación de una lista cerrada |
| V23 | MEJ-15 | Pasaporte y N.º de historia `EXT` |
| V24 | MEJ-16 | Solicitudes de consentimiento y representante legal |
| V25 | MEJ-19 | 118 códigos CIE-10 de fisioterapia y 8 correcciones |
| V26 | MEJ-17 | Aseguradora privada y tipo de plan |
| V27 | MEJ-18 | Tipos de equipo nuevos, material y contraindicaciones nuevas |
| V28 | MEJ-20 | Fecha de revisión de los datos personales por su titular |

## Evidencias

| # | Evidencia | Descripción | Archivo / enlace | Estado |
|---|---|---|---|---|
| 1 | Tablero al inicio | Captura del tablero con el backlog comprometido | `board-start.png` | ⏳ |
| 2 | Tablero al cierre | Captura del tablero con las historias terminadas | [`tablero.png`](tablero.png) (ver [Revisión con la clínica y cierre](#revisión-con-la-clínica-y-cierre)) | ✅ |
| 3 | Burndown | Gráfico de puntos restantes por día del sprint | [`burndown.png`](burndown.png) (ver [Revisión con la clínica y cierre](#revisión-con-la-clínica-y-cierre)) | ✅ |
| 4 | Pull requests | PR fusionados hacia `develop`, con la CI en verde y la lista de verificación completada por el autor | Tabla [Pull requests](#pull-requests) | ✅ |
| 5 | Integración continua | Ejecución en verde del workflow **CI** (backend, frontend y SonarQube) | [Ejecución del PR #101](https://github.com/Ptrickill/Titulacion/actions/runs/49669126491) y [en `develop` tras su fusión](https://github.com/Ptrickill/Titulacion/actions/runs/49670547295) | ✅ |
| 6 | Pruebas | Totales de `mvnw clean verify` y de `ng test` | [Resultados de pruebas](#resultados-de-pruebas) | ✅ |
| 7 | Cobertura y análisis estático (CP-18, RNF-06) | JaCoCo, cobertura del frontend y SonarQube Cloud | [`cp-18-cobertura.md`](cp-18-cobertura.md) y [`cp-18-jacoco-backend.png`](cp-18-jacoco-backend.png) | ✅ |
| 8 | Pantallas | Capturas de las funcionalidades entregadas | [`docs/screenshots/`](../../screenshots/) (detalle en [Pantallas](#pantallas)) | ✅ |
| 9 | Acta | Acta de la revisión y retrospectiva (asistentes, acuerdos, acciones de mejora) | [`acta-revision-clinica.md`](acta-revision-clinica.md) | ✅ |

## Revisión con la clínica y cierre

El 19/12/2026 el equipo revisó la versión v0.7.0 con el director de fisioterapia de Rehab Elite, que aceptó el incremento del sprint. Los acuerdos, las firmas y la retrospectiva están en el [acta de la revisión](acta-revision-clinica.md).

### Burndown

![Burndown del sprint 5](burndown.png)

`burndown.png`: la gráfica de trabajo pendiente del sprint 5 en Jira, en puntos de historia, del 23/11 al 20/12/2026.

> **Nota:** el trabajo restante llega a 0 el 8/12 porque las mejoras MEJ-14 a MEJ-21 y TEC-18, registradas después, no tienen puntos de historia. Se implementaron y se cerraron hasta el 15/12, pero no suman a la gráfica. Desde el sprint 6, cada tarea se estima al crearse.

### Tablero

![Tablero del sprint 5 al cierre](tablero.png)

`tablero.png`: el tablero de Jira al cierre, con 27 elementos en *Done* y DOC-12 (RHE-58) en *In Review*.

### SonarQube Cloud

![Proyecto Rehab Elite en SonarQube Cloud](sonarqube.png)

`sonarqube.png`: la tarjeta del proyecto en SonarQube Cloud tras el último análisis (17/12/2026 23:45), con el quality gate aprobado, cobertura de 91,3 %, duplicación de 0,5 % y los problemas del código anterior: 17 de seguridad (C), 15 de fiabilidad (D) y 28 de mantenibilidad (A).

## Pull requests

Todos los PR se fusionaron hacia `develop` con los checks Backend y Frontend en verde, y desde TEC-14 también con SonarQube. Los enlaces llevan a la ejecución de la CI del PR.

| PR | Jira | Estado CI |
|---|---|---|
| [#65](https://github.com/Ptrickill/Titulacion/pull/65) | RHE-84 | ✅ [ejecución](https://github.com/Ptrickill/Titulacion/actions/runs/45067965557) |
| [#66](https://github.com/Ptrickill/Titulacion/pull/66) | RHE-86 | ✅ [ejecución](https://github.com/Ptrickill/Titulacion/actions/runs/45099394864) |
| [#67](https://github.com/Ptrickill/Titulacion/pull/67) | RHE-85 | ✅ [ejecución](https://github.com/Ptrickill/Titulacion/actions/runs/45326362208) |
| [#68](https://github.com/Ptrickill/Titulacion/pull/68) | RHE-85 | ✅ [ejecución](https://github.com/Ptrickill/Titulacion/actions/runs/45442161899) |
| [#69](https://github.com/Ptrickill/Titulacion/pull/69) | RHE-87 | ✅ [ejecución](https://github.com/Ptrickill/Titulacion/actions/runs/45488314271) |
| [#70](https://github.com/Ptrickill/Titulacion/pull/70) | RHE-88 | ✅ [ejecución](https://github.com/Ptrickill/Titulacion/actions/runs/45513469986) |
| [#71](https://github.com/Ptrickill/Titulacion/pull/71) | RHE-89 | ✅ [ejecución](https://github.com/Ptrickill/Titulacion/actions/runs/45556697919) |
| [#72](https://github.com/Ptrickill/Titulacion/pull/72) | RHE-90 | ✅ [ejecución](https://github.com/Ptrickill/Titulacion/actions/runs/46112315987) |
| [#73](https://github.com/Ptrickill/Titulacion/pull/73) | RHE-91 | ✅ [ejecución](https://github.com/Ptrickill/Titulacion/actions/runs/46233030434) |
| [#75](https://github.com/Ptrickill/Titulacion/pull/75) | RHE-92 | ✅ [ejecución](https://github.com/Ptrickill/Titulacion/actions/runs/46346617200) |
| [#77](https://github.com/Ptrickill/Titulacion/pull/77) | RHE-94 | ✅ [ejecución](https://github.com/Ptrickill/Titulacion/actions/runs/46362991095) |
| [#79](https://github.com/Ptrickill/Titulacion/pull/79) | RHE-95 | ✅ [ejecución](https://github.com/Ptrickill/Titulacion/actions/runs/46572749830) |
| [#81](https://github.com/Ptrickill/Titulacion/pull/81) | RHE-96 | ✅ [ejecución](https://github.com/Ptrickill/Titulacion/actions/runs/46754359674) |
| [#83](https://github.com/Ptrickill/Titulacion/pull/83) | RHE-99 | ✅ [ejecución](https://github.com/Ptrickill/Titulacion/actions/runs/46986115099) |
| [#84](https://github.com/Ptrickill/Titulacion/pull/84) | — | ✅ [ejecución](https://github.com/Ptrickill/Titulacion/actions/runs/46992684844) |
| [#86](https://github.com/Ptrickill/Titulacion/pull/86) | RHE-97 | ✅ [ejecución](https://github.com/Ptrickill/Titulacion/actions/runs/47040526535) |
| [#88](https://github.com/Ptrickill/Titulacion/pull/88) | RHE-98 | ✅ [ejecución](https://github.com/Ptrickill/Titulacion/actions/runs/47273319951) |
| [#89](https://github.com/Ptrickill/Titulacion/pull/89) | RHE-32 | ✅ [ejecución](https://github.com/Ptrickill/Titulacion/actions/runs/47995014505) |
| [#90](https://github.com/Ptrickill/Titulacion/pull/90) | RHE-33 | ✅ [ejecución](https://github.com/Ptrickill/Titulacion/actions/runs/48107456470) |
| [#91](https://github.com/Ptrickill/Titulacion/pull/91) | RHE-57 | ✅ [ejecución](https://github.com/Ptrickill/Titulacion/actions/runs/48129211691) |
| [#92](https://github.com/Ptrickill/Titulacion/pull/92) | RHE-57 | ✅ [ejecución](https://github.com/Ptrickill/Titulacion/actions/runs/48174753018) |
| [#93](https://github.com/Ptrickill/Titulacion/pull/93) | RHE-100 | ✅ [ejecución](https://github.com/Ptrickill/Titulacion/actions/runs/48700500556) |
| [#94](https://github.com/Ptrickill/Titulacion/pull/94) | RHE-101 | ✅ [ejecución](https://github.com/Ptrickill/Titulacion/actions/runs/48930173967) |
| [#95](https://github.com/Ptrickill/Titulacion/pull/95) | RHE-102 | ✅ [ejecución](https://github.com/Ptrickill/Titulacion/actions/runs/48937974437) |
| [#96](https://github.com/Ptrickill/Titulacion/pull/96) | RHE-103 | ✅ [ejecución](https://github.com/Ptrickill/Titulacion/actions/runs/49329350023) |
| [#97](https://github.com/Ptrickill/Titulacion/pull/97) | RHE-106 | ✅ [ejecución](https://github.com/Ptrickill/Titulacion/actions/runs/49356566826) |
| [#98](https://github.com/Ptrickill/Titulacion/pull/98) | RHE-104 | ✅ [ejecución](https://github.com/Ptrickill/Titulacion/actions/runs/49412400300) |
| [#99](https://github.com/Ptrickill/Titulacion/pull/99) | RHE-108 | ✅ [ejecución](https://github.com/Ptrickill/Titulacion/actions/runs/49603339254) |
| [#100](https://github.com/Ptrickill/Titulacion/pull/100) | RHE-105 | ✅ [ejecución](https://github.com/Ptrickill/Titulacion/actions/runs/49648365428) |
| [#101](https://github.com/Ptrickill/Titulacion/pull/101) | RHE-107 | ✅ [ejecución](https://github.com/Ptrickill/Titulacion/actions/runs/49669126491) |

## Resultados de pruebas

Totales finales del sprint, medidos el 17/12/2026 sobre `develop` (commit `2efc061`, fusión del PR #101):

| Comando | Total | Fallos | Errores | Omitidas | Resultado |
|---|---|---|---|---|---|
| `.\mvnw.cmd clean verify` (en `backend/`) | 1483 | 0 | 0 | 0 | BUILD SUCCESS, "All coverage checks have been met" |
| `npx ng test --watch=false --coverage` (en `frontend/`) | 790 (135 archivos) | 0 | 0 | 0 | Todas en verde |

Al cierre del sprint 4 eran 722 pruebas del backend y 354 del frontend.

### Cobertura

| Medición | Instrumento | Meta | Resultado |
|---|---|---|---|
| Líneas del backend | JaCoCo 0.8.16 | ≥ 70 % (el build falla por debajo) | **95,7 %** (9293 de 9708) |
| Ramas del backend | JaCoCo 0.8.16 | Informativa | 81,0 % (3122 de 3854) |
| Líneas del frontend | Vitest con v8 | Informativa | 92,8 % (6828 de 7357) |
| Ramas del frontend | Vitest con v8 | Informativa | 87,9 % (4298 de 4889) |

### SonarQube Cloud

Consultado el 17/12/2026 en el proyecto `Ptrickill_Titulacion`:

| Análisis | Quality gate | Condiciones sobre el código nuevo |
|---|---|---|
| Rama `develop` | ✅ **Aprobado** | Fiabilidad, seguridad y mantenibilidad A; cobertura 91,7 %; duplicación 0,0 %; puntos sensibles revisados 100 % |
| PR #101 (último del sprint) | ✅ **Aprobado** | Fiabilidad, seguridad y mantenibilidad A; cobertura 88,4 %; duplicación 0,0 % |

Sobre todo el código, el último análisis (17/12/2026 23:45, captura [`sonarqube.png`](sonarqube.png)) muestra:

- cobertura de 91,3 % y duplicación de 0,5 %;
- mantenibilidad A, con 28 problemas;
- fiabilidad D, con 15 problemas;
- seguridad C, con 17 problemas;
- puntos sensibles revisados al 100 %.

El quality gate evalúa solo el código nuevo de cada análisis. Esos hallazgos vienen de código anterior y quedan para revisarse antes del despliegue (TEC-07, sprint 6).

## Pantallas

| Historia | Carpeta |
|---|---|
| HU-16 | [`hu-16-ai-summaries`](../../screenshots/hu-16-ai-summaries/) |
| HU-17 | [`hu-17-ai-summary-review`](../../screenshots/hu-17-ai-summary-review/) |
| MEJ-01 | [`mej-01-account-activation`](../../screenshots/mej-01-account-activation/) |
| MEJ-02 | [`mej-02-unified-registry`](../../screenshots/mej-02-unified-registry/) |
| MEJ-03 | [`mej-03-registration-fields`](../../screenshots/mej-03-registration-fields/) |
| MEJ-04 | [`mej-04-physio-schedules`](../../screenshots/mej-04-physio-schedules/) |
| MEJ-05 | [`mej-05-role-separation`](../../screenshots/mej-05-role-separation/) |
| MEJ-06 | [`mej-06-lopdp`](../../screenshots/mej-06-lopdp/) |
| MEJ-07 | [`mej-07-appointments`](../../screenshots/mej-07-appointments/) |
| MEJ-08 | [`mej-08-structured-assessment`](../../screenshots/mej-08-structured-assessment/) |
| MEJ-09 | [`mej-09-body-chart`](../../screenshots/mej-09-body-chart/) |
| MEJ-10 | [`mej-10-soap-sessions`](../../screenshots/mej-10-soap-sessions/) |
| MEJ-11 | [`mej-11-exam-attachments`](../../screenshots/mej-11-exam-attachments/) |
| MEJ-12 | [`mej-12-equipment`](../../screenshots/mej-12-equipment/) |
| MEJ-13 | [`mej-13-admission-flow`](../../screenshots/mej-13-admission-flow/) |
| TEC-17 | [`tec-17-orphan-appointments`](../../screenshots/tec-17-orphan-appointments/) |
| TEC-18 | [`tec-18-layout`](../../screenshots/tec-18-layout/) |

No hay capturas de MEJ-14 a MEJ-21: sus pruebas de integración y del frontend son la evidencia.

## Observaciones

- **Alcance ampliado:** las mejoras se agregaron al sprint a pedido de la clínica, una por PR, cada una con su plan aprobado antes de implementarla.
- **SonarQube Cloud:** está configurado desde TEC-14 y analiza cada PR. El quality gate se muestra en el PR, pero no es un check obligatorio para fusionar. El análisis del PR #101 marcó un falso positivo de contraseña escrita en el código: dos nombres de constantes de mensajes contenían "PASSWORD". Se corrigió renombrándolas, sin cambiar los mensajes.
