# PRU-04: Análisis de seguridad con OWASP ZAP

Jira RHE-64, caso CP-16, requisito RNF-02. Busca vulnerabilidades en la aplicación con las sesiones de los cuatro roles y sin sesión.

Ningún texto visible, endpoint ni migración cambia con esta tarea. Lo que se corrigió por sus hallazgos está en TEC-23 (RHE-116, PR 123).

## Resultado

**CP-16 se cumple.** Las dos partes terminaron el 01/01/2027 sin alertas altas reales ni medias pendientes:

- **Análisis activo, segunda ronda:** ningún error 5xx, ninguna alerta alta ni media sin veredicto y las 137 operaciones de la API atacadas con una sesión que llega a su código.
- **Análisis pasivo de `https://pruebas.rehabeliteec.com`:** las 31 comprobaciones de transporte y encabezados correctas, ninguna alerta alta y una media, la misma que se aceptó en TEC-07.

Las dos rondas del análisis activo:

| Condición | Primera ronda | Segunda ronda |
| --- | --- | --- |
| Versión | `368550d`, antes de TEC-23 | `6e179a6`: `develop` con TEC-23 (`1d8c793`) más esta herramienta |
| Respuestas 5xx | 233 | **0** |
| Alertas altas reales | 0 | **0** |
| Alertas altas falsas, por campo y sesión | 46 | 30, todas con veredicto y prueba |
| Alertas medias | 1, aceptada en TEC-07 | 1, la misma |
| Operaciones que respondieron 2xx | 137 de 137 | 137 de 137 |
| Accesos con la respuesta esperada | 1.029 de 1.029 | 1.029 de 1.029 |
| Páginas o correos que interpretaron marcado guardado | 0 | 0 |

## Alcance

Hay dos análisis que nunca se mezclan:

| | Activo | Pasivo |
| --- | --- | --- |
| Comando | `npm run zap` | `npm run zap:pruebas` |
| Objetivo | Una aplicación desechable en Docker. El comando no tiene opción para elegir otro | Solo `https://pruebas.rehabeliteec.com`, y pide escribir el dominio |
| Qué hace | Ataca | Lee las páginas públicas: solo `GET`, una por segundo, sin sesión ni formularios |
| Quién lo ejecuta | Cualquiera, o el flujo **Security** de GitHub a mano | Solo Daniel Díaz |

**Ambiente del análisis activo.** Cada sesión empieza con una aplicación nueva y vacía, en una red de Docker sin salida a internet:

- el backend es la imagen de `backend/Dockerfile` con el perfil `prod`, y el frontend, el build de producción con los encabezados de `render.demo.yaml`;
- PostgreSQL 16 en memoria, Mailpit para los correos y un sustituto local de la API de Anthropic;
- OWASP ZAP 2.17.1, fijado por su digest y sin actualizaciones, para que la misma versión dé el mismo análisis;
- las claves y las contraseñas se generan en cada corrida. No se usan `.env`, la base de Windows ni los ambientes de Render.

**Datos.** La herramienta crea por la API, con datos sintéticos, lo que necesita cada operación. Así ZAP parte de una petición correcta, que responde 2xx, y ataca cada uno de sus campos.

## Primera ronda: qué se encontró

Del 01/01/2027, sobre la versión anterior a TEC-23.

| Hallazgo | Detalle | Qué se hizo |
| --- | --- | --- |
| Respuesta 500 a una subida mal formada | 127 veces, al adjuntar archivos de exámenes. También ocurría sin sesión en los `POST` públicos | Responde 400. El 413 por tamaño no cambió, y un fallo del servidor sigue en 500 |
| Respuesta 500 a parámetros de la URL mal formados | 106 veces, en 21 consultas `GET` | Responde 400, o su propio código 4xx |
| Listas cerradas que aceptaban la posición | `2` o `"2"` elegía el tercer valor de la lista | Solo se acepta el nombre; lo demás, 400 |
| Carácter nulo en un texto o una búsqueda | Respondía 409, con un mensaje que no correspondía | Responde 400. Las restricciones reales siguen en 409 |
| Documentación de la API pública | `/swagger-ui.html` y `/v3/api-docs` abiertos en la dirección del backend | Apagados por defecto, responden 404 |
| Respuesta 500 a un formulario mal formado en `PUT` y `PATCH` | La encontró la revisión de la corrección, no ZAP | Esos métodos solo reciben JSON: responde 415 |

Ninguna respuesta 500 mostró datos ni detalles internos, y el backend no se reinició. Todo se corrigió en TEC-23 (RHE-116, PR 123), con pruebas sobre un servidor real.

Las alertas altas de esta ronda se comprobaron a mano una por una: ninguna era real. De las 46, 16 venían de las listas cerradas que aceptaban la posición y desaparecieron con la corrección. Las otras 30 son las de la segunda ronda.

### Corridas que no cuentan

- **Una corrida completa, descartada.** El nginx de la aplicación desechable abría una conexión nueva con el backend por cada petición y agotó sus puertos (unos 28.000). Desde ese momento respondió 502 él mismo: 9.457 veces en la sesión de recepción, 21.492 en la del fisioterapeuta y 9.280 en la de dirección. Esos ataques nunca llegaron al backend, así que su resultado no decía nada de la aplicación. Se corrigió reutilizando las conexiones y se repitió todo.
- **El análisis del fisioterapeuta, repetido una vez en la primera ronda.** ZAP escribía mal el cuerpo de una operación (registrar una sesión terapéutica) y nunca llegaba a su código. Ahora la herramienta envía esa petición exacta a través de ZAP.
- **Un ensayo de los cinco análisis antes de fusionar TEC-23.** Sirvió para buscar otros errores 500. No cuenta como segunda ronda, porque no corrió sobre la versión final.

## Segunda ronda: resultado

Del 01/01/2027, de 22:02 a 22:26 (hora de Quito), en el equipo de Daniel Díaz. Los cinco análisis y las comprobaciones de acceso se repitieron completos sobre `6e179a6`.

| Sesión | Operaciones atacadas | Respondieron 2xx | Peticiones a la API | 2xx | 4xx | 5xx |
| --- | --- | --- | --- | --- | --- | --- |
| Sin sesión | 11 | 11 | 2.997 | 323 | 2.674 | 0 |
| Recepción | 37 | 37 | 21.168 | 4.000 | 17.168 | 0 |
| Fisioterapeuta | 61 | 61 | 40.789 | 7.547 | 33.242 | 0 |
| Paciente | 12 | 12 | 3.344 | 1.385 | 1.959 | 0 |
| Dirección operativa | 38 | 38 | 19.224 | 3.409 | 15.815 | 0 |

Cada operación de la API aparece en el [anexo](#anexo-operaciones-atacadas) con las sesiones que la atacaron. Además de la API, ZAP recorrió y atacó las páginas: en total envió 306.547 peticiones.

### Alertas por riesgo

| Riesgo | Regla | Alerta | Lugares | Sesiones | Veredicto | Motivo | Prueba |
| --- | --- | --- | --- | --- | --- | --- | --- |
| Alta | 6-5 | Path Traversal | 6 | Recepción, Fisioterapeuta, Dirección operativa | Falso positivo | El valor es un identificador, un número o un código que la operación admite; nunca es el nombre de un archivo. | `InputIsDataIntegrationTests.anIdentifierOrANumberIsNeverAPath` |
| Alta | 6-5 | Path Traversal | 4 | Recepción, Fisioterapeuta, Paciente, Dirección operativa | Falso positivo | El número de calle se guarda y se devuelve como texto: la respuesta correcta es la misma con cualquier valor que la regla admite. | `InputIsDataIntegrationTests.theStreetNumberIsStoredAndReturnedAsText` |
| Alta | 40018 | SQL Injection | 5 | Recepción, Fisioterapeuta, Dirección operativa | Falso positivo | La búsqueda quita `%` y las comillas y envía el texto como parámetro. ZAP comparó una búsqueda que encuentra datos con otra que no existe. | `InputIsDataIntegrationTests.aSearchReadsWildcardsAndSqlAsText` |
| Alta | 40018 | SQL Injection | 2 | Recepción, Dirección operativa | Falso positivo | El número de calle se guarda y se devuelve como texto: la respuesta correcta es la misma con cualquier valor que la regla admite. | `InputIsDataIntegrationTests.theStreetNumberIsStoredAndReturnedAsText` |
| Alta | 40018 | SQL Injection | 1 | Recepción | Falso positivo | Las dos respuestas comparadas solo se diferencian en los intentos que quedan: son dos códigos equivocados. | `InputIsDataIntegrationTests.aConsentCodeWithSqlIsJustAWrongCode` |
| Media | 10055-6 | CSP: style-src unsafe-inline | 5 | Sin sesión, Recepción, Fisioterapeuta, Paciente, Dirección operativa | Aceptada | Angular Material inserta sus estilos en la página y necesita `style-src 'unsafe-inline'`. La política sigue sin admitir scripts en línea. Riesgo aceptado en TEC-07. | — |
| Baja | 2 | Private IP Disclosure | 1 | Recepción, Dirección operativa | — | — | — |
| Baja | 10096 | Timestamp Disclosure - Unix | 5 | Recepción, Fisioterapeuta, Dirección operativa | — | — | — |
| Baja | 40014-2 | Cross Site Scripting Weakness (Persistent in JSON Response) | 1 | Fisioterapeuta | — | — | — |
| Informativa | 10024 | Information Disclosure - Sensitive Information in URL | 5 | Sin sesión, Recepción, Fisioterapeuta, Paciente, Dirección operativa | — | — | — |
| Informativa | 10104 | User Agent Fuzzer | 16 | Sin sesión, Recepción, Fisioterapeuta, Paciente, Dirección operativa | — | — | — |
| Informativa | 10109 | Modern Web Application | 5 | Sin sesión, Recepción, Fisioterapeuta, Paciente, Dirección operativa | — | — | — |
| Informativa | 10111 | Authentication Request Identified | 3 | Sin sesión, Recepción, Fisioterapeuta, Paciente, Dirección operativa | — | — | — |
| Informativa | 10112 | Session Management Response Identified | 1 | Sin sesión, Recepción, Fisioterapeuta, Paciente, Dirección operativa | — | — | — |

"Lugares" son las operaciones o páginas distintas. ZAP no mostró ningún veredicto sobrante.

**Media.** ZAP limita a cinco las páginas de este aviso; el encabezado es el mismo en todas.

**Bajas**, revisadas aunque no exigen veredicto:

- **Marcas de tiempo (10096):** son las cédulas sintéticas, números de diez dígitos que ZAP toma por fechas.
- **Dirección IP privada (2):** es la IP que muestra la auditoría, su función. En Docker es una dirección interna.
- **Marcado en una respuesta JSON (40014-2):** la exportación de la historia clínica devuelve el texto tal como se guardó, como JSON y como archivo para descargar. Ninguna página lo interpreta (ver [Textos guardados con marcado](#textos-guardados-con-marcado)).

**Informativas:** ninguna indica un problema. La 10024 señala el `token` de los enlaces que llegan por correo; es de un solo uso, vence, y la página lo quita de la barra y no lo envía a otros sitios.

### Veredictos de las alertas altas

Todas son de dos reglas que deciden por comparación. ZAP envía dos valores y, si las respuestas se parecen o se diferencian como esperaría en una vulnerabilidad, avisa.

Cada veredicto coincide exactamente con regla, operación, campo y sesión (`frontend/zap/verdicts.json`), lleva su motivo y nombra la prueba automática que lo respalda. Cualquier otra alerta alta deja el comando en rojo. Si alguien borra o renombra la prueba, el comando no arranca.

| Regla | Operación | Campo | Sesión | Prueba |
| --- | --- | --- | --- | --- |
| 6-5 | `GET /api/people/matches` | `nationalId` | Recepción | `anIdentifierOrANumberIsNeverAPath` |
| 6-5 | `PUT /api/patients/{id}` | `streetNumber` | Recepción | `theStreetNumberIsStoredAndReturnedAsText` |
| 6-5 | `PUT /api/staff/me/personal-data` | `streetNumber` | Recepción | `theStreetNumberIsStoredAndReturnedAsText` |
| 40018 | `GET /api/patients` | `q` | Recepción | `aSearchReadsWildcardsAndSqlAsText` |
| 40018 | `GET /api/people` | `q` | Recepción | `aSearchReadsWildcardsAndSqlAsText` |
| 40018 | `POST /api/patients` | `streetNumber` | Recepción | `theStreetNumberIsStoredAndReturnedAsText` |
| 40018 | `POST /api/patients/{patientId}/consents/code-acceptance` | `code` | Recepción | `aConsentCodeWithSqlIsJustAWrongCode` |
| 6-5 | `GET /api/patients/{patientId}/clinical-record/exams/{examId}/files/{fileId}` | identificador de la ruta | Fisioterapeuta | `anIdentifierOrANumberIsNeverAPath` |
| 6-5 | `PUT /api/patients/{patientId}/clinical-record/exams/{examId}` | `treatmentId` | Fisioterapeuta | `anIdentifierOrANumberIsNeverAPath` |
| 6-5 | `PUT /api/staff/me/personal-data` | `streetNumber` | Fisioterapeuta | `theStreetNumberIsStoredAndReturnedAsText` |
| 6-5 | `PUT /api/therapy-sessions/{sessionId}` | `durationMinutes` | Fisioterapeuta | `anIdentifierOrANumberIsNeverAPath` |
| 6-5 | `PUT /api/therapy-sessions/{sessionId}` | `intensity` | Fisioterapeuta | `anIdentifierOrANumberIsNeverAPath` |
| 6-5 | `PUT /api/therapy-sessions/{sessionId}` | `painScore` | Fisioterapeuta | `anIdentifierOrANumberIsNeverAPath` |
| 6-5 | `PUT /api/therapy-sessions/{sessionId}` | `repetitions` | Fisioterapeuta | `anIdentifierOrANumberIsNeverAPath` |
| 6-5 | `PUT /api/therapy-sessions/{sessionId}` | `sets` | Fisioterapeuta | `anIdentifierOrANumberIsNeverAPath` |
| 6-5 | `PUT /api/therapy-sessions/{sessionId}` | `timesPerDay` | Fisioterapeuta | `anIdentifierOrANumberIsNeverAPath` |
| 6-5 | `PUT /api/therapy-sessions/{sessionId}` | `value` | Fisioterapeuta | `anIdentifierOrANumberIsNeverAPath` |
| 6-5 | `PUT /api/treatments/{treatmentId}/goals/{goalId}` | identificador de la ruta | Fisioterapeuta | `anIdentifierOrANumberIsNeverAPath` |
| 6-5 | `PUT /api/treatments/{treatmentId}/goals/{goalId}` | `targetValue` | Fisioterapeuta | `anIdentifierOrANumberIsNeverAPath` |
| 6-5 | `PUT /api/treatments/{treatmentId}/goals/{goalId}` | `targetWeeks` | Fisioterapeuta | `anIdentifierOrANumberIsNeverAPath` |
| 40018 | `GET /api/icd10-diagnoses` | `q` | Fisioterapeuta | `aSearchReadsWildcardsAndSqlAsText` |
| 40018 | `GET /api/patients` | `q` | Fisioterapeuta | `aSearchReadsWildcardsAndSqlAsText` |
| 40018 | `GET /api/physio/patients` | `q` | Fisioterapeuta | `aSearchReadsWildcardsAndSqlAsText` |
| 6-5 | `PUT /api/portal/personal-data` | `streetNumber` | Paciente | `theStreetNumberIsStoredAndReturnedAsText` |
| 6-5 | `GET /api/people/matches` | `nationalId` | Dirección operativa | `anIdentifierOrANumberIsNeverAPath` |
| 6-5 | `POST /api/equipment/units` | `code` | Dirección operativa | `anIdentifierOrANumberIsNeverAPath` |
| 6-5 | `PUT /api/staff/{id}` | `streetNumber` | Dirección operativa | `theStreetNumberIsStoredAndReturnedAsText` |
| 6-5 | `PUT /api/staff/me/personal-data` | `streetNumber` | Dirección operativa | `theStreetNumberIsStoredAndReturnedAsText` |
| 40018 | `GET /api/staff` | `q` | Dirección operativa | `aSearchReadsWildcardsAndSqlAsText` |
| 40018 | `POST /api/staff` | `streetNumber` | Dirección operativa | `theStreetNumberIsStoredAndReturnedAsText` |

Las pruebas están en `InputIsDataIntegrationTests`:

- `aSearchReadsWildcardsAndSqlAsText`: `%` y `' OR '1'='1` no cambian el resultado de ninguna búsqueda.
- `aSearchNeverRunsTheSqlOfItsText`: un `pg_sleep` de 20 segundos no demora ninguna búsqueda.
- `theStreetNumberIsStoredAndReturnedAsText`: el número de calle se guarda y se devuelve tal cual; las comillas se rechazan.
- `aConsentCodeWithSqlIsJustAWrongCode`: solo gasta un intento, y el código correcto sigue sirviendo.
- `anIdentifierOrANumberIsNeverAPath`: los números son números y un texto en su lugar responde 400.

### Accesos por rol

Cada operación se pidió con cada sesión y con tres tokens falsos. Se esperaba 2xx para los roles con acceso, 403 para los demás y 401 sin una sesión válida.

| Sesión o token | 2xx | 401 | 403 | Inesperadas |
| --- | --- | --- | --- | --- |
| Sin sesión | 11 | 126 | 0 | 0 |
| Token alterado (otro rol) | 0 | 126 | 0 | 0 |
| Token vencido | 0 | 126 | 0 | 0 |
| Token sin firma | 0 | 126 | 0 | 0 |
| Recepción | 37 | 0 | 89 | 0 |
| Paciente | 13 | 1 | 122 | 0 |
| Dirección operativa | 38 | 0 | 88 | 0 |
| Fisioterapeuta | 61 | 0 | 65 | 0 |

El 401 del paciente es a propósito: al final revoca su consentimiento y su sesión deja de servir. Entre los 403 del paciente están ocho consultas al tratamiento de otra persona o a uno que no existe, que responden igual.

### Textos guardados con marcado

Se guardó código HTML en los 84 campos de texto libre y se abrieron las páginas de los cuatro roles:

- 76 campos lo guardan. 63 se vieron como texto en alguna página; los otros 13 no aparecieron en las páginas recorridas.
- 8 campos de nombres lo rechazan con 400.
- Ninguna página lo interpretó.
- Los 2 correos con datos escritos por una persona los envían escapados. Se revisaron en Mailpit.

### Encabezados

La aplicación desechable envía los de `render.demo.yaml`, y `RenderBlueprintTests` comprueba que coincidan con el frontend y el backend: `Content-Security-Policy`, `Strict-Transport-Security`, `X-Content-Type-Options`, `X-Frame-Options`, `Referrer-Policy` y `Permissions-Policy`. La única observación de ZAP es la media de arriba. Lo que entrega Render de verdad está en la sección siguiente.

## Análisis pasivo de `pruebas`

Lo ejecutó Daniel Díaz el 01/01/2027 y terminó a las 22:47 (hora de Quito), con OWASP ZAP 2.17.1. Solo envió `GET`, uno por segundo, sin sesión ni formularios.

Estaban desplegados el backend de `1d8c793`, con TEC-23, y el frontend de `368550d`, porque TEC-23 no lo cambió.

### Transporte

| Comprobación | Resultado |
| --- | --- |
| Redirección a HTTPS | `http://pruebas.rehabeliteec.com/login` responde 301 hacia la misma página con `https://` |
| Versión de TLS | TLS 1.3 (se exige 1.2 o superior) |
| Certificado | Válido para el dominio, de Google Trust Services, hasta el 20/02/2027. Lo emite y lo renueva Render |

### Encabezados por ruta

Las cuatro rutas responden lo esperado y llevan los seis encabezados.

| Encabezado | `/` (200) y `/login` (200) | `/api/legal/privacy-notice` (200) y `/api/patients` (401, sin sesión) |
| --- | --- | --- |
| `Strict-Transport-Security` | `max-age=31536000` | `max-age=31536000 ; includeSubDomains` |
| `Content-Security-Policy` | La de `render.yaml`, completa (ver abajo) | `default-src 'none'; frame-ancestors 'none'` |
| `X-Content-Type-Options` | `nosniff` | `nosniff` |
| `X-Frame-Options` | `DENY` | `DENY` |
| `Referrer-Policy` | `no-referrer` | `no-referrer` |
| `Permissions-Policy` | `camera=(), microphone=(), geolocation=()` | `camera=(), microphone=(), geolocation=()` |

La política de las páginas:

```text
default-src 'self'; script-src 'self'; style-src 'self' 'unsafe-inline' https://fonts.googleapis.com; font-src 'self' https://fonts.gstatic.com; img-src 'self' data: blob:; connect-src 'self'; object-src 'none'; base-uri 'self'; form-action 'self'; frame-ancestors 'none'
```

### Alertas

| Riesgo | Regla | Alerta | Dónde | Explicación |
| --- | --- | --- | --- | --- |
| Media | 10055-6 | CSP: style-src unsafe-inline | `/` y `/sitemap.xml` | Aceptada en TEC-07: Angular Material inserta sus estilos en la página. La política no admite scripts en línea |
| Baja | 10035-1 | Strict-Transport-Security Header Not Set | `/robots.txt` | La respuesta es un 404 de Render, no de la aplicación (ver abajo) |
| Informativa | 10109 | Modern Web Application | `/` y `/sitemap.xml` | Reconoce que es una aplicación de una sola página. No señala un problema |
| Informativa | 10015 | Re-examine Cache-control Directives | `/` y `/sitemap.xml` | Render guarda la página hasta 5 minutos (`public, max-age=0, s-maxage=300`). Es el mismo `index.html` para todos, sin datos de nadie |
| Informativa | 10050-2 | Retrieved from Cache | `/` | La página llegó de la caché de Render, por el motivo anterior |

`/sitemap.xml` no existe en la aplicación: Render responde con `index.html`, como con cualquier ruta que no es un archivo, y por eso repite las alertas de `/`.

**La alerta baja, 10035-1.** La aplicación tampoco tiene un `robots.txt`, pero en esa dirección Render no entrega `index.html`: responde él mismo 404, con el texto `Not Found`. Una lectura posterior de la dirección lo confirmó: la respuesta trae el identificador de Render (`rndr-id`) y ninguno de los encabezados del sitio, salvo `X-Content-Type-Options`.

- **Por qué falta el encabezado:** `render.yaml` lo pide para todas las rutas (`/*`), pero Render no aplica los encabezados del sitio a esta respuesta suya. Su documentación no describe este caso para los sitios estáticos.
- **Por qué no es un riesgo:** la respuesta no lleva datos ni código. El navegador recuerda la regla de usar HTTPS desde cualquier otra página del sitio, y todas las comprobadas la envían.
- **Qué se hace:** nada en esta tarea. La causa no está en `render.yaml` ni en el código.

## Límites

- **Abrir `/error` directamente responde 500.** Es la página de errores de Spring Boot cuando no hay un error que mostrar. Se acepta porque no dice nada: solo la fecha, el estado `999` y `None`, sin la excepción, la traza ni lo que envió el cliente, aunque los pida. Lo comprueba `ErrorPageIntegrationTests`.
- **Límites de envío.** Se subieron los de los consentimientos (`app.consents.max-invalid-links` y `max-sends-per-hour`), porque con los normales los ataques se detienen antes de llegar al código. El de restablecer la contraseña, 3 por hora, no es configurable y se dejó: después del tercer enlace, ZAP solo ve la respuesta genérica. Los límites tienen sus propias pruebas.
- **Render, Cloudflare y el TLS no se atacan.** Son de un proveedor: solo se leyó lo que responden.
- **El análisis pasivo cubre `pruebas`, sin sesión.** `demostracion` no se analizó. Sus encabezados son los mismos, y `RenderBlueprintTests` comprueba los dos archivos.
- **ZAP no entiende las reglas de la clínica.** Por eso la matriz de accesos y las pruebas de integración comprueban quién puede ver y cambiar qué.
- **Un análisis sin alertas no demuestra que no haya vulnerabilidades.** Dice que estas reglas, en esta versión, no encontraron ninguna.
- **Cuatro reglas activas no enviaron peticiones** (10058, 40044, 90023 y 90024), porque no encontraron a qué aplicarse: la API no recibe XML ni formularios, y sus parámetros no van cifrados.
- **Veintisiete acciones respondieron 2xx una sola vez.** Son las que solo se pueden hacer una vez, como activar una cuenta, validar un resumen o agendar un espacio. La primera petición la cumple, y los ataques siguientes reciben el rechazo de la validación o del estado. En el anexo tienen 1 en la última columna. Los textos que guardan se comprobaron aparte, en [Textos guardados con marcado](#textos-guardados-con-marcado).

## Cómo repetirlo

Desde `frontend/`, con Docker encendido. Tarda unos 25 minutos.

```powershell
npm run zap                     # los accesos y los cinco análisis
npm run zap -- --role=patient   # uno solo: checks, public, reception, physiotherapist, patient o direction
npm run zap -- --smoke          # cuatro reglas, solo para saber que la herramienta funciona
npm run -s zap:report           # los resultados, en Markdown
npm run zap:pruebas             # el pasivo; lo ejecuta solo Daniel Díaz
```

El comando termina en rojo con cualquier 5xx, alerta alta o media sin veredicto, operación sin 2xx, acceso inesperado, regla sin terminar o secreto en un archivo de resultados. El detalle queda en `frontend/zap-results/`, fuera de Git. El flujo **Security** de GitHub solo muestra conteos si no termina en verde, porque el repositorio es público.

## Anexo: reglas activas

| Regla | Nombre | Peticiones | Estado |
| --- | --- | --- | --- |
| 0 | Directory Browsing | 366 | Completa |
| 6 | Path Traversal | 22.204 | Completa |
| 7 | Remote File Inclusion | 19.940 | Completa |
| 10045 | Source Code Disclosure - /WEB-INF Folder | 240 | Completa |
| 10048 | Remote Code Execution - Shell Shock | 3.988 | Completa |
| 10058 | GET for POST | 0 | Completa |
| 10104 | User Agent Fuzzer | 4.392 | Completa |
| 20019 | External Redirect | 17.946 | Completa |
| 40003 | CRLF Injection | 13.958 | Completa |
| 40008 | Parameter Tampering | 9.369 | Completa |
| 40009 | Server Side Include | 3.988 | Completa |
| 40012 | Cross Site Scripting (Reflected) | 11.001 | Completa |
| 40014 | Cross Site Scripting (Persistent) | 29 | Completa |
| 40016 | Cross Site Scripting (Persistent) - Prime | 1.994 | Completa |
| 40017 | Cross Site Scripting (Persistent) - Spider | 366 | Completa |
| 40018 | SQL Injection | 91.886 | Completa |
| 40022 | SQL Injection - PostgreSQL (Time Based) | 19.940 | Completa |
| 40026 | Cross Site Scripting (DOM Based) | 339 | Completa |
| 40034 | .env Information Leak | 140 | Completa |
| 40035 | Hidden File Finder | 520 | Completa |
| 40042 | Spring Actuator Information Leak | 20 | Completa |
| 40044 | Exponential Entity Expansion (Billion Laughs Attack) | 0 | Completa |
| 40045 | Spring4Shell | 679 | Completa |
| 90017 | XSLT Injection | 4.372 | Completa |
| 90020 | Remote OS Command Injection | 13.958 | Completa |
| 90021 | XPath Injection | 5.982 | Completa |
| 90023 | XML External Entity Attack | 0 | Completa |
| 90024 | Generic Padding Oracle | 0 | Completa |
| 90034 | Cloud Metadata Potentially Exposed | 130 | Completa |
| 90035 | Server Side Template Injection | 27.916 | Completa |
| 90036 | Server Side Template Injection (Blind) | 11.964 | Completa |
| 90037 | Remote OS Command Injection (Time Based) | 11.964 | Completa |
| 100043 | Swagger UI Secret & Vulnerability Detector | 405 | Completa |

No se ejecutan, por ser de productos que la aplicación no tiene o por el motivo indicado:

- 10047: Contenido HTTPS por HTTP: la aplicación desechable no usa TLS; lo comprueba zap:pruebas.
- 10106: Sitio solo HTTP: la aplicación desechable no usa TLS; lo comprueba zap:pruebas.
- 20015: Heartbleed: la aplicación desechable no usa TLS; en Render, el TLS es del proveedor.
- 20017: PHP en modo CGI: no hay PHP.
- 20018: PHP en modo CGI: no hay PHP.
- 30001: Desbordamiento de búfer, de programas en C: el backend es Java.
- 30002: Cadenas de formato, de programas en C: el backend es Java.
- 40019: MySQL: la base es PostgreSQL.
- 40020: Hypersonic SQL: la base es PostgreSQL.
- 40021: Oracle: la base es PostgreSQL.
- 40027: SQL Server: la base es PostgreSQL.
- 40028: ELMAH, de ASP.NET: no hay .NET.
- 40029: Trace.axd, de ASP.NET: no hay .NET.
- 40032: .htaccess, de Apache: el servidor es Nginx o el de Render.
- 40043: Log4Shell: necesita un servidor externo y la red no tiene salida; la aplicación usa Logback, no Log4j.
- 40048: React: la interfaz es Angular.
- 50000: Reglas propias en scripts: no hay ninguna.
- 90019: Inyección de código PHP y ASP: no hay ninguno de los dos.
- 90026: SOAP: no hay servicios SOAP.
- 90029: SOAP: no hay servicios SOAP.

## Anexo: operaciones atacadas

Las 137 operaciones. Con varias sesiones, los números van en el mismo orden.

| Operación | Sesiones | Peticiones | Con 2xx |
| --- | --- | --- | --- |
| `POST /api/ai-summaries/{id}/approve` | Fisioterapeuta | 2.704 | 1 |
| `POST /api/ai-summaries/{id}/discard` | Fisioterapeuta | 282 | 1 |
| `POST /api/appointments` | Recepción | 739 | 1 |
| `GET /api/appointments/agenda` | Recepción | 514 | 80 |
| `GET /api/appointments/cancellation-preview` | Recepción, Dirección operativa | 190 / 190 | 35 / 35 |
| `GET /api/appointments/free-slots` | Recepción | 338 | 40 |
| `POST /api/appointments/series` | Recepción | 1.068 | 60 |
| `GET /api/appointments/suggested-specialist` | Recepción | 342 | 39 |
| `PUT /api/appointments/{id}` | Recepción | 700 | 46 |
| `PATCH /api/appointments/{id}/status` | Recepción, Fisioterapeuta | 281 / 281 | 1 / 1 |
| `GET /api/audit-logs` | Recepción, Dirección operativa | 1.447 / 1.447 | 275 / 275 |
| `GET /api/audit-logs/entity-types` | Recepción, Dirección operativa | 33 / 33 | 33 / 33 |
| `GET /api/audit-logs/users` | Recepción, Dirección operativa | 33 / 33 | 33 / 33 |
| `POST /api/auth/activate` | Sin sesión | 609 | 1 |
| `POST /api/auth/activation/lookup` | Sin sesión | 189 | 38 |
| `POST /api/auth/confirm-email` | Sin sesión | 183 | 1 |
| `POST /api/auth/forgot-password` | Sin sesión | 186 | 182 |
| `POST /api/auth/login` | Sin sesión | 331 | 1 |
| `POST /api/auth/reset-password` | Sin sesión | 465 | 1 |
| `GET /api/catalogs/locations` | Recepción, Fisioterapeuta, Paciente, Dirección operativa | 33 / 33 / 33 / 33 | 33 / 33 / 33 / 33 |
| `GET /api/clinical-catalogs` | Fisioterapeuta | 33 | 33 |
| `POST /api/clinical-records/{clinicalRecordId}/treatments` | Fisioterapeuta | 426 | 1 |
| `POST /api/consent-requests/acceptance` | Sin sesión | 753 | 1 |
| `POST /api/consent-requests/lookup` | Sin sesión | 184 | 1 |
| `GET /api/data-requests/erasures` | Dirección operativa | 33 | 33 |
| `POST /api/data-requests/erasures/{requestId}/acceptance` | Dirección operativa | 431 | 1 |
| `POST /api/data-requests/erasures/{requestId}/rejection` | Dirección operativa | 287 | 1 |
| `POST /api/equipment/maintenance-blocks/{id}/cancellation` | Dirección operativa | 139 | 1 |
| `GET /api/equipment/occupancy` | Recepción, Fisioterapeuta, Dirección operativa | 519 / 519 / 334 | 81 / 81 / 43 |
| `GET /api/equipment/units` | Dirección operativa | 35 | 35 |
| `POST /api/equipment/units` | Dirección operativa | 470 | 6 |
| `PUT /api/equipment/units/{id}` | Dirección operativa | 561 | 178 |
| `POST /api/equipment/units/{id}/maintenance-blocks` | Dirección operativa | 726 | 1 |
| `PATCH /api/equipment/units/{id}/status` | Dirección operativa | 294 | 42 |
| `GET /api/equipment/usage` | Dirección operativa | 334 | 42 |
| `GET /api/icd10-diagnoses` | Fisioterapeuta | 161 | 155 |
| `GET /api/legal/consents` | Sin sesión | 32 | 32 |
| `GET /api/legal/privacy-notice` | Sin sesión | 33 | 33 |
| `GET /api/legal/staff-terms` | Sin sesión | 32 | 32 |
| `GET /api/operations/availability` | Dirección operativa | 479 | 43 |
| `GET /api/operations/exam-storage` | Dirección operativa | 33 | 33 |
| `GET /api/operations/schedules` | Dirección operativa | 33 | 33 |
| `GET /api/operations/treatments` | Dirección operativa | 880 | 148 |
| `PUT /api/operations/treatments/{id}/responsible` | Dirección operativa | 286 | 42 |
| `GET /api/patients` | Recepción, Fisioterapeuta | 515 / 516 | 221 / 219 |
| `POST /api/patients` | Recepción | 3.170 | 1 |
| `GET /api/patients/{id}` | Recepción, Fisioterapeuta | 668 / 468 | 153 / 67 |
| `PUT /api/patients/{id}` | Recepción | 3.197 | 899 |
| `POST /api/patients/{id}/portal-account` | Recepción | 135 | 1 |
| `GET /api/patients/{patientId}/clinical-record` | Fisioterapeuta | 167 | 64 |
| `POST /api/patients/{patientId}/clinical-record` | Fisioterapeuta | 427 | 1 |
| `PUT /api/patients/{patientId}/clinical-record` | Fisioterapeuta | 1.081 | 922 |
| `PUT /api/patients/{patientId}/clinical-record/background` | Fisioterapeuta | 1.928 | 778 |
| `GET /api/patients/{patientId}/clinical-record/exams` | Fisioterapeuta | 174 | 71 |
| `POST /api/patients/{patientId}/clinical-record/exams` | Fisioterapeuta | 871 | 134 |
| `PUT /api/patients/{patientId}/clinical-record/exams/{examId}` | Fisioterapeuta | 938 | 131 |
| `POST /api/patients/{patientId}/clinical-record/exams/{examId}/files` | Fisioterapeuta | 544 | 10 |
| `GET /api/patients/{patientId}/clinical-record/exams/{examId}/files/{fileId}` | Fisioterapeuta | 602 | 60 |
| `GET /api/patients/{patientId}/clinical-record/export.json` | Fisioterapeuta | 321 | 218 |
| `GET /api/patients/{patientId}/clinical-record/export.pdf` | Fisioterapeuta | 143 | 40 |
| `GET /api/patients/{patientId}/clinical-record/reimbursement-form` | Fisioterapeuta | 143 | 40 |
| `GET /api/patients/{patientId}/consents` | Recepción | 306 | 100 |
| `POST /api/patients/{patientId}/consents/code` | Recepción | 142 | 39 |
| `POST /api/patients/{patientId}/consents/code-acceptance` | Recepción | 571 | 1 |
| `POST /api/patients/{patientId}/consents/physical-signature` | Recepción | 433 | 1 |
| `POST /api/patients/{patientId}/consents/{type}/revocation` | Recepción | 391 | 1 |
| `GET /api/patients/{patientId}/data-export.json` | Recepción | 139 | 36 |
| `GET /api/patients/{patientId}/data-export.pdf` | Recepción | 139 | 36 |
| `GET /api/patients/{patientId}/data-requests` | Recepción | 283 | 74 |
| `POST /api/patients/{patientId}/data-requests` | Recepción | 442 | 42 |
| `PATCH /api/patients/{patientId}/data-requests/{requestId}` | Recepción | 532 | 136 |
| `GET /api/people` | Recepción | 1.116 | 389 |
| `GET /api/people/matches` | Recepción, Dirección operativa | 633 / 633 | 334 / 334 |
| `GET /api/people/stats` | Recepción | 34 | 34 |
| `GET /api/physio/appointments` | Fisioterapeuta | 219 | 71 |
| `GET /api/physio/appointments/{appointmentId}/equipment-options` | Fisioterapeuta | 445 | 50 |
| `GET /api/physio/appointments/{appointmentId}/equipment-reservations` | Fisioterapeuta | 145 | 42 |
| `POST /api/physio/appointments/{appointmentId}/equipment-reservations` | Fisioterapeuta | 571 | 1 |
| `GET /api/physio/equipment-reservations` | Fisioterapeuta | 218 | 70 |
| `POST /api/physio/equipment-reservations/{reservationId}/release` | Fisioterapeuta | 140 | 1 |
| `GET /api/physio/equipment-units` | Fisioterapeuta | 33 | 33 |
| `GET /api/physio/home` | Fisioterapeuta | 33 | 33 |
| `GET /api/physio/patients` | Fisioterapeuta | 608 | 174 |
| `GET /api/physio/physiotherapists` | Fisioterapeuta | 32 | 32 |
| `GET /api/physio/schedule` | Fisioterapeuta | 33 | 33 |
| `GET /api/portal/appointments` | Paciente | 33 | 33 |
| `GET /api/portal/consents` | Paciente | 35 | 35 |
| `POST /api/portal/consents` | Paciente | 337 | 29 |
| `POST /api/portal/consents/{type}/revocation` | Paciente | 138 | 28 |
| `GET /api/portal/personal-data` | Paciente | 36 | 36 |
| `PUT /api/portal/personal-data` | Paciente | 2.123 | 994 |
| `GET /api/portal/treatments` | Paciente | 33 | 33 |
| `GET /api/portal/treatments/{treatmentId}/body-chart` | Paciente | 144 | 41 |
| `GET /api/portal/treatments/{treatmentId}/instructions` | Paciente | 144 | 41 |
| `GET /api/portal/treatments/{treatmentId}/progress` | Paciente | 144 | 41 |
| `GET /api/portal/treatments/{treatmentId}/sessions` | Paciente | 144 | 41 |
| `GET /api/reports/physiotherapists` | Dirección operativa | 33 | 33 |
| `GET /api/reports/summary` | Dirección operativa | 658 | 85 |
| `GET /api/reports/summary.pdf` | Dirección operativa | 626 | 53 |
| `GET /api/reports/treatments` | Dirección operativa | 1.276 | 105 |
| `GET /api/staff` | Dirección operativa | 1.263 | 397 |
| `POST /api/staff` | Dirección operativa | 2.175 | 1 |
| `GET /api/staff/me/personal-data` | Recepción, Fisioterapeuta, Dirección operativa | 41 / 40 / 40 | 41 / 40 / 40 |
| `PUT /api/staff/me/personal-data` | Recepción, Fisioterapeuta, Dirección operativa | 1.439 / 1.439 / 1.439 | 561 / 561 / 561 |
| `GET /api/staff/stats` | Dirección operativa | 33 | 33 |
| `GET /api/staff/{id}` | Dirección operativa | 691 | 35 |
| `PUT /api/staff/{id}` | Dirección operativa | 2.094 | 449 |
| `GET /api/staff/{id}/schedule` | Recepción, Dirección operativa | 139 / 142 | 36 / 39 |
| `PUT /api/staff/{id}/schedule` | Dirección operativa | 564 | 46 |
| `GET /api/therapy-sessions/{sessionId}` | Fisioterapeuta | 233 | 33 |
| `PUT /api/therapy-sessions/{sessionId}` | Fisioterapeuta | 4.148 | 499 |
| `GET /api/therapy-sessions/{sessionId}/versions` | Fisioterapeuta | 139 | 36 |
| `GET /api/treatments/{treatmentId}` | Fisioterapeuta | 423 | 94 |
| `GET /api/treatments/{treatmentId}/ai-summaries` | Fisioterapeuta | 283 | 74 |
| `POST /api/treatments/{treatmentId}/ai-summaries` | Fisioterapeuta | 137 | 3 |
| `GET /api/treatments/{treatmentId}/ai-summaries/input` | Fisioterapeuta | 143 | 40 |
| `PUT /api/treatments/{treatmentId}/anamnesis` | Fisioterapeuta | 1.517 | 527 |
| `GET /api/treatments/{treatmentId}/assessment` | Fisioterapeuta | 211 | 108 |
| `GET /api/treatments/{treatmentId}/assessments/comparison` | Fisioterapeuta | 158 | 55 |
| `GET /api/treatments/{treatmentId}/body-chart` | Fisioterapeuta | 140 | 37 |
| `PUT /api/treatments/{treatmentId}/flags` | Fisioterapeuta | 286 | 38 |
| `POST /api/treatments/{treatmentId}/goals` | Fisioterapeuta | 1.025 | 58 |
| `PUT /api/treatments/{treatmentId}/goals/{goalId}` | Fisioterapeuta | 1.222 | 69 |
| `GET /api/treatments/{treatmentId}/history` | Fisioterapeuta | 140 | 37 |
| `PUT /api/treatments/{treatmentId}/initial-assessment` | Fisioterapeuta | 2.512 | 260 |
| `PUT /api/treatments/{treatmentId}/initial-assessment/pain-map` | Fisioterapeuta | 1.011 | 62 |
| `PUT /api/treatments/{treatmentId}/plan` | Fisioterapeuta | 1.255 | 130 |
| `POST /api/treatments/{treatmentId}/procedure-consents` | Fisioterapeuta | 425 | 1 |
| `POST /api/treatments/{treatmentId}/reassessments` | Fisioterapeuta | 1.767 | 98 |
| `PUT /api/treatments/{treatmentId}/responsible` | Fisioterapeuta | 282 | 38 |
| `PATCH /api/treatments/{treatmentId}/status` | Fisioterapeuta | 431 | 1 |
| `GET /api/treatments/{treatmentId}/therapy-sessions` | Fisioterapeuta | 907 | 109 |
| `POST /api/treatments/{treatmentId}/therapy-sessions` | Fisioterapeuta | 4.357 | 670 |
| `GET /api/treatments/{treatmentId}/timeline` | Fisioterapeuta | 728 | 230 |
| `POST /api/users/me/staff-terms` | Recepción, Fisioterapeuta, Dirección operativa | 191 / 191 / 191 | 38 / 38 / 38 |
| `POST /api/users/{id}/resend-invitation` | Recepción, Dirección operativa | 138 / 138 | 35 / 35 |
| `PATCH /api/users/{id}/status` | Recepción, Dirección operativa | 137 / 137 | 34 / 34 |
