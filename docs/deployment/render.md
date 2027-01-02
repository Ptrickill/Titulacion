# Despliegue en Render

Cómo se despliega Rehab Elite en Render (TEC-07, Jira RHE-59): los Blueprints `render.yaml` y `render.demo.yaml`, las variables de cada entorno, la verificación después del despliegue y los límites del plan gratuito. La base de datos está en [base-de-datos.md](base-de-datos.md), el correo en [correo.md](correo.md) y la clave de cifrado en [cifrado.md](cifrado.md).

Los datos de Render de este documento se verificaron en su documentación el 21/12/2026. Los precios y los límites pueden cambiar: revisarlos en la página de Render antes de contratar.

## Entornos

Hay dos entornos, cada uno con su base, su backend y su frontend, en la región `virginia` (Estados Unidos). **Cada entorno es un Blueprint aparte, con su archivo en la raíz del repositorio y su propio proyecto en Render:**

| Entorno | Archivo | Proyecto en Render | Costo |
|---|---|---|---|
| `pruebas` | `render.yaml` | `rehab-elite-pruebas` | Gratuito |
| `demostracion` | `render.demo.yaml` | `rehab-elite-demo` | De pago |

Un Blueprint crea todos los recursos que declara. Con los dos entornos en un solo archivo, crear `pruebas` iniciaba también el cobro de `demostracion`, que además no arranca hasta que `main` tenga TEC-07. Un recurso nunca se declara en los dos archivos: Render no admite que dos Blueprints gestionen el mismo recurso.


| Entorno | Rama | Base PostgreSQL 16 | Backend (Docker) | Frontend (sitio estático) | Uso |
|---|---|---|---|---|---|
| `pruebas` | `develop` | `rehab-elite-db-pruebas`, gratuita | `rehab-elite-api-pruebas`, gratuito | `rehab-elite-web-pruebas` | Pruebas de integración y Playwright (sprint 6) |
| `demostracion` | `main` | `rehab-elite-db-demo`, `0.1c-256mb` con 1 GB | `rehab-elite-api-demo`, `0.5c-512mb` | `rehab-elite-web-demo` | Demostración a la clínica y UptimeRobot (sprints 7 y 8). k6 y ZAP no corren aquí: corren en Docker, contra una aplicación desechable ([PRU-03](../evidence/sprint-7/pru-03-rendimiento.md)); ZAP hace además un análisis pasivo sobre `pruebas` |

- **Despliegue automático:** `autoDeployTrigger: checksPass`. Cada push a la rama despliega solo después de que los checks de GitHub (Backend y Frontend) pasan. `buildFilter` limita cada servicio a su carpeta: un cambio solo en `frontend/` no reconstruye el backend.
- **Base solo interna:** `ipAllowList: []`. Nadie se conecta a la base desde internet; el backend la usa por la red interna de Render.
- **Protección:** el entorno `demostracion` tiene `permissions.protection: enabled`: solo los administradores del espacio de trabajo pueden cambiarlo o borrarlo.
- **Costo de la demostración** (al 21/12/2026): backend US$ 7, base US$ 6 más 1 GB a US$ 0,30: **unos US$ 13,30 al mes**. El entorno `pruebas` no cuesta nada mientras quepa en las 750 horas gratuitas del espacio de trabajo.

## Conexión con la base

Render entrega la conexión como `postgresql://usuario:contraseña@host:puerto/base`, y Spring necesita una URL JDBC sin credenciales. Cada Blueprint pasa al backend tres valores de la base (`fromDatabase`): `DATABASE_URL` (`connectionString`), `DB_USERNAME` (`user`) y `DB_PASSWORD` (`password`).

`shared.config.RenderDatabaseUrl` (un `EnvironmentPostProcessor` de Spring Boot 4, registrado en `META-INF/spring.factories` con la clave `org.springframework.boot.EnvironmentPostProcessor`) arma al arrancar `DB_URL` = `jdbc:postgresql://host:puerto/base?sslmode=require`:

- **sin el usuario ni la contraseña**, que siguen en `DB_USERNAME` y `DB_PASSWORD`;
- solo si `DB_URL` no está definida: en desarrollo, `DB_URL` de `.env` siempre gana;
- con `sslmode=require` (la conexión interna de Render admite TLS);
- el log dice solo `Database JDBC URL derived from DATABASE_URL (credentials excluded, sslmode=require)`, nunca la URL. Una `DATABASE_URL` mal formada detiene el arranque con un mensaje que tampoco la repite.

Pruebas: `RenderDatabaseUrlTests` y `RenderDatabaseUrlIntegrationTests` (una aplicación Spring real que arma `spring.datasource.url` desde `DATABASE_URL`).

## Crear los Blueprints

Primero `pruebas`. `demostracion` se crea después de la versión del sprint 6 (`develop` → `main`): antes, `main` no tiene `render.demo.yaml` ni `RenderDatabaseUrl`.

| | `pruebas` | `demostracion` |
|---|---|---|
| **Branch** | `develop` | `main` |
| **Blueprint Path** | `render.yaml` (por defecto) | `render.demo.yaml` |

Para cada uno:

1. En Render, **New → Blueprint**, conectar el repositorio `Ptrickill/Titulacion` y elegir la rama y el **Blueprint Path** de la tabla.
2. Comprobar que Render muestra **solo los tres recursos de ese entorno** (base, backend y frontend) y, en `pruebas`, que ninguno es de pago. Cargar las variables con `sync: false` según la tabla de abajo, **por entorno** (nunca la misma clave en los dos).
3. **Apply.** Render crea la base, construye la imagen del backend con `backend/Dockerfile` y el frontend con `npm ci && npx ng build` (Node 22, `NODE_VERSION`).
4. Esperar a que el backend pase el health check (`/actuator/health`). Render espera hasta 15 minutos; el arranque medido está en "Memoria y arranque". El health check comprueba la base, no el correo (`management.health.mail.enabled: false`): con `MAIL_TRANSPORT=api` no hay un servidor SMTP al que conectarse, y sin esa propiedad respondía 503 y Render marcaba el despliegue como fallido.
5. Si Render agrega un sufijo a un nombre ocupado (p. ej. `rehab-elite-api-pruebas-x1y2.onrender.com`), corregir en el archivo de ese entorno el `destination` del rewrite `/api/*` y `CORS_ALLOWED_ORIGINS`, en un PR, y ajustar `RenderBlueprintTests`.
6. Publicar el dominio del entorno (sección "Dominio propio").
7. Hacer la verificación de abajo.

## Dominio propio

El dominio es `rehabeliteec.com`, registrado en Cloudflare el 22/12/2026. Cada sitio estático declara el suyo en `domains`:

| Entorno | Dirección pública | Registro en Cloudflare (**DNS → Registros**) |
|---|---|---|
| `pruebas` | `https://pruebas.rehabeliteec.com` | CNAME `pruebas` → `rehab-elite-web-pruebas.onrender.com` |
| `demostracion` | `https://rehabeliteec.com` (`www` redirige a ella) | CNAME `@` y CNAME `www` → `rehab-elite-web-demo.onrender.com` |

1. Crear el registro con el **estado de proxy en "Solo DNS"** (nube gris): con el proxy activo, Render no puede verificar el dominio ni emitir el certificado. No debe haber registros AAAA con ese nombre.
2. En Render, en el sitio estático, **Settings → Custom Domains**, pulsar **Verify** hasta que el dominio quede verificado y con certificado. Puede tardar unos minutos.
3. Mantener "Solo DNS" también después: con el proxy de Cloudflare delante cambiarían la cadena de `X-Forwarded-For` (la IP de la auditoría) y las cabeceras que se verifican abajo.

`APP_FRONTEND_URL` es la dirección pública, así que los enlaces de los correos abren el dominio propio. `CORS_ALLOWED_ORIGINS` admite además la dirección `onrender.com` del mismo sitio, que sigue respondiendo. El plan Hobby incluye dos dominios propios, los dos que se usan. Los registros del correo (DKIM, DMARC) van en el mismo DNS: ver [correo.md](correo.md).

## Variables

Ningún valor real va en el repositorio. Los secretos son `sync: false` (Render los pide) o los genera Render (`generateValue`). `RenderBlueprintTests` falla si un secreto aparece con un valor escrito, si falta alguno o si aparece `DEV_SEED_PASSWORD`, `SPRING_PROFILES_ACTIVE`, `CLINICAL_DATA_PREVIOUS_KEYS` o `API_DOCS_ENABLED`. La imagen fija el perfil `prod`; **nunca se activa `dev`** en Render.

| Variable | Origen | Cómo obtenerla |
|---|---|---|
| `DATABASE_URL`, `DB_USERNAME`, `DB_PASSWORD` | `fromDatabase` | Las pone Render desde la base del mismo entorno. |
| `JWT_SECRET` | `generateValue` | Render genera 256 bits en Base64. Cambiarla cierra todas las sesiones. |
| `JWT_EXPIRATION_MINUTES` | `30` | Fija. |
| `CLINICAL_DATA_KEY` | `sync: false` | Generarla **en su computadora**, una por entorno, con el comando de [cifrado.md](cifrado.md). **Primero guardarla en el gestor de contraseñas o la bóveda de la clínica, después pegarla en Render.** Si se pierde, los textos clínicos y los archivos de los exámenes son ilegibles. No poner `CLINICAL_DATA_PREVIOUS_KEYS` hasta la primera rotación. |
| `INITIAL_DIRECTOR_EMAIL` | `sync: false` | El correo de la dirección operativa inicial. |
| `INITIAL_DIRECTOR_PASSWORD` | `sync: false` | Una contraseña de 8 a 72 caracteres con letras y números, generada con el gestor de contraseñas. La cuenta se crea una vez, al primer arranque, ya activada; después se puede quitar la variable. |
| `MAIL_TRANSPORT` | `api` | Fija: Render bloquea el SMTP saliente. |
| `RESEND_API_KEY` | `sync: false` | Resend, **API Keys**, con permiso **Sending access**, una por entorno ([correo.md](correo.md)). Sin ella el backend no arranca. |
| `MAIL_FROM` | `sync: false` | `no-reply@rehabeliteec.com`, de un dominio verificado en Resend: ver "Remitente" en [correo.md](correo.md). |
| `APP_FRONTEND_URL`, `CORS_ALLOWED_ORIGINS` | fijas | El dominio propio del entorno; CORS admite también la dirección `onrender.com` del mismo sitio. |
| `ANTHROPIC_API_KEY` | `sync: false`, **solo en `demostracion`** | Opcional. Vacía, el asistente de IA se muestra como no disponible y nada sale. En `pruebas` no existe. Antes de cargarla, fijar un **límite de gasto mensual** en la Console de Anthropic (**Settings → Limits**) para la clave de la demostración. |
| `TRUSTED_PROXY_RANGES` | `74.220.48.0/24` | Fija: el proxy de Render por el que pasa el rewrite de `/api/*`. Cambiarla solo si la prueba de [IP del cliente](#ip-del-cliente-x-forwarded-for) lo pide. |
| `NODE_VERSION` (frontend) | `22` | Fija, la misma versión que la CI. |

`PORT` la pone Render (10000) y el backend la lee (`server.port`).

**`API_DOCS_ENABLED` no se define en Render (TEC-23):** sin ella, la documentación de la API está apagada en los dos entornos. Para consultarla, arrancar el backend en la computadora con el perfil `dev`.

## Frontend: rutas y cabeceras

El frontend es un sitio estático de Render. Sus rutas, en este orden:

1. **`/api/*` → `https://rehab-elite-api-<entorno>.onrender.com/api/*`** (rewrite, D135 opción a): el navegador ve una sola dirección, así que la CSP del frontend queda en `connect-src 'self'` y el backend no recibe peticiones de otro origen. El navegador no es redirigido.
2. **`/*` → `/index.html`**: las rutas de Angular (`/login`, `/activar-cuenta?token=…`, `/physio/...`) cargan la aplicación; un archivo que existe se sirve primero.

Cabeceras de todas las respuestas del sitio:

| Cabecera | Valor |
|---|---|
| `Content-Security-Policy` | La de `frontend/src/index.prod.html` más `frame-ancestors 'none'` (una CSP en `<meta>` no admite `frame-ancestors`). |
| `Strict-Transport-Security` | `max-age=31536000` |
| `X-Content-Type-Options` | `nosniff` |
| `X-Frame-Options` | `DENY` |
| `Referrer-Policy` | `no-referrer` (los enlaces de los correos llevan el token en la URL) |
| `Permissions-Policy` | `camera=(), microphone=(), geolocation=()`, la misma del backend (`SecurityConfig.PERMISSIONS_POLICY`) |

`RenderBlueprintTests` compara la CSP con la de `index.prod.html` y la `Permissions-Policy` con la del backend: si alguien cambia una sin la otra, el build falla.

**Riesgo aceptado: `style-src 'unsafe-inline'`.** Angular y Angular Material insertan estilos en línea al renderizar, y sin `'unsafe-inline'` la aplicación se ve rota. El riesgo es acotado: `script-src 'self'` no admite scripts en línea ni de otros orígenes, así que una inyección de marcado no ejecuta código; a lo sumo cambia estilos. Es la regla S7039 de SonarQube, aceptada para el proyecto.

**Respaldo (D135 opción b), solo si el rewrite falla la verificación:** el frontend llamaría al backend por su URL absoluta (`connect-src` con esa URL) y el backend permitiría ese origen en `CORS_ALLOWED_ORIGINS`. Se haría en otro PR.

## Memoria y arranque

Medido el 21/12/2026 (TEC-07, con las opciones de la JVM anteriores a TEC-20) con la imagen de `backend/Dockerfile` en Docker con los límites del plan gratuito (`--memory=512m --memory-swap=512m --cpus=0.1`) y PostgreSQL 16 con TLS:

| Configuración | Resultado |
|---|---|
| Con `spring-modulith-runtime`, `-observability-core` y `-actuator` (antes de TEC-07) | Se queda sin memoria (OOMKilled) a los 8 minutos, sin terminar de arrancar, también con opciones de JVM más ajustadas. |
| Sin esos tres módulos (desde TEC-07) | Arranca en **251 s** con 0,1 CPU (`Started BackendApplication`; el proceso, 258 s) y en **41 s** con 0,5 CPU. RSS de **431 MB** en reposo y **469 MB** como máximo con 150 peticiones de la dirección seguidas y 80 en paralelo (PDF del informe, listas, auditoría, catálogo). Un examen con una imagen de 12 megapíxeles sube en 16,6 s con 0,1 CPU y en 3,1 s con 0,5; una de 24 megapíxeles, también. |

Los tres módulos solo servían para observar los módulos en ejecución (un análisis de ArchUnit al arrancar, trazas y un endpoint del actuator que nunca se expuso). Las reglas de la arquitectura siguen comprobándose en `ModularityTests` con `spring-modulith-starter-test`.

### Imágenes de los exámenes y opciones de la JVM (TEC-20, RHE-110)

Hasta TEC-20, `ExamFileProcessor` solo leía reducida una imagen con el lado mayor de 8000 px o más: una imagen PNG de 6000 × 6000 px (36 megapíxeles, dentro del límite de 80 de MEJ-11) se decodificaba entera y el sistema mataba el backend, con 0,1 y con 0,5 CPU. Desde TEC-20:

- **La imagen se lee reducida** con el menor paso que la deja en 16 megapíxeles y 48 MB como máximo; con hasta 3 bytes por píxel (gris, RGB de 8 bits) el lado leído nunca queda por debajo de 2000 px (`app.exams.max-image-side`). Con 4 o más (PNG con transparencia o de 16 bits) manda la memoria: un RGBA de 3800 px se lee a 1900 px y uno de 16 bits de 3000 px, a 1500 px. Se probó primero un límite de 64 MB y no cupo junto con el búfer de un JPG progresivo.
- **Un JPG de varios barridos** (progresivo, o secuencial con un barrido por componente) obliga a libjpeg a guardar todos los coeficientes, además de la imagen leída. Si pasan de 40 MB, 422 "La imagen JPG es demasiado grande para procesarla en este formato. Guárdela de nuevo como JPG estándar o como PNG y adjúntela otra vez.". Una foto de 12 megapíxeles a color 4:2:0 (36 MB) pasa.
- **Una subida a la vez, de cualquier tipo:** el turno cubre la subida completa, también la de un PDF: el archivo se lee de la petición (hasta entonces queda en el archivo temporal del multipart), se procesa, se cifra y se guarda dentro del turno, así solo una subida tiene sus bytes y sus copias en memoria. Las demás esperan su turno hasta 2 minutos (`app.exams.processing-wait`), fuera de la transacción (no ocupan una conexión de la base), y después reciben 503 sin que su archivo se lea. Un archivo que el examen no admite (más de 8 MB, examen con 10 archivos, paciente sin atención) se rechaza antes, sin esperar. El frontend sube los archivos de un examen de a uno.
- **Opciones de la JVM** (`backend/Dockerfile`): fuera del montón la JVM ocupa unos 260 MB (metaspace 112, símbolos 50, clases 35, código y bibliotecas), así que con el montón de 75 % (384 MB) que tenía la imagen una sola foto de 80 megapíxeles mataba el backend. Ahora: `-XX:MaxRAMPercentage=37.5` (192 MB; con 31,25 % una imagen RGBA de 48 MB agota el montón), `-XX:TieredStopAtLevel=1` (solo el compilador C1: unos 70 MB menos y la mitad del arranque) y `MALLOC_ARENA_MAX=2`, `MALLOC_MMAP_THRESHOLD_=131072` y `MALLOC_TRIM_THRESHOLD_=131072`, para que la memoria nativa del decodificador vuelva al sistema después de cada imagen (sin los dos umbrales quedaba retenida y el backend moría a la tercera imagen pesada seguida). **Cambiar cualquiera de estas opciones exige repetir esta medición.**

Medido el 24/12/2026, con el turno que cubre la subida completa, con la imagen de `backend/Dockerfile` (`--memory=512m --memory-swap=512m`), PostgreSQL 16 y el backend **ya caliente** (después de las 150 peticiones de la dirección de TEC-07). Arranque: **159 s** con 0,1 CPU y **30 s** con 0,5 CPU (135 y 23 s en la medición del 22/12: varía con la máquina); RSS en reposo de 388 a 401 MB. Tiempos de la subida completa (validación, espera del turno, lectura, procesamiento, cifrado y guardado) y pico de RSS del proceso:

| Archivo | Resultado | 0,5 CPU | 0,1 CPU |
|---|---|---|---|
| PDF de 7,9 MB | 201 | 1,0 s · 421 MB | 6,9 s · 420 MB |
| JPG estándar 6000 × 6000 (36 MP) | 201 | 1,6 s · 447 MB | 11,7 s · 448 MB |
| JPG estándar 10 000 × 8000 (80 MP) | 201 | 2,4 s · 451 MB | 12,9 s · 450 MB |
| PNG RGB 6000 × 6000 (36 MP) | 201 | 2,0 s · 451 MB | 16,6 s · 450 MB |
| PNG RGB 10 000 × 8000 (80 MP) | 201 | 2,0 s · 451 MB | 14,0 s · 450 MB |
| JPG progresivo 4:2:0 de 4000 × 3000 (12 MP, 36 MB de coeficientes) | 201 | 5,8 s · 483 MB | 38,1 s · 484 MB |
| JPG progresivo 4:2:0 de 4300 × 3100 (13 MP, 40 MB) | 201 | 7,8 s · 480 MB | 39,9 s · 488 MB |
| JPG secuencial de varios barridos 4:4:4 de 2640 × 2640 (7 MP, casi 40 MB) | 201 | 1,3 s · 480 MB | 8,7 s · 490 MB |
| PNG RGBA 3464 × 3464 (48 MB) | 201 | 5,2 s · 439 MB | 11,7 s · 451 MB |
| PNG RGBA 4000 × 4000 (64 MB, se lee a 2000 px) | 201 | 1,9 s · 440 MB | 10,7 s · 451 MB |
| PNG RGBA de 16 bits 3000 × 3000 (72 MB, se lee a 1500 px) | 201 | 1,2 s · 440 MB | 9,3 s · 450 MB |
| JPG progresivo de 16, 21, 36 y 80 MP; de varios barridos de 11 y 12 MP | 422 (el mensaje nuevo) | 0,0 a 0,9 s | 0,2 a 7,6 s |
| Cinco JPG de 80 MP seguidos | 201 los cinco | 1,8 a 3,0 s; pico 449 MB, estable | 13,9 a 16,0 s; pico 458 MB, estable |
| JPG y PNG de 80 MP y el PDF a la vez, con ingresos y `/actuator/health` durante la subida | 201 los tres, uno tras otro; login y health siempre 200 | 3,0, 6,1 y 7,3 s; login ≤ 0,8 s, health ≤ 0,1 s; pico 455 MB | 21,2, 34,2 y 51,2 s; login ≤ 5,3 s, health ≤ 0,4 s; pico 466 MB |
| Las cinco más pesadas, tres veces seguidas | 201 las 15 | picos de 481 a 491 MB, vuelve a 450 | picos de 466 a 508 MB, vuelve a 468 |

En ninguna corrida el sistema mató el backend (`OOMKilled=false`; con 0,1 CPU, `memory.failcnt` en 0). Las tres subidas a la vez terminan una tras otra: el PDF también espera su turno. La memoria nativa vuelve después de cada imagen: el RSS en reposo pasa de unos 395 MB a unos 450 MB tras las primeras subidas (el montón y el código ya cargados) y, con 0,1 CPU, a 468 MB al final, con el montón de 192 MB ya ocupado entero.

El pico más alto (508 MB de RSS con 0,1 CPU, en las rondas de las cinco más pesadas) es el montón entero más los coeficientes de un JPG progresivo de 40 MB. De esos 508 MB, unos 20 son páginas de archivos mapeados (bibliotecas, que el sistema puede liberar): la memoria anónima llegó a **494 MiB**.

**El margen sigue siendo corto** (unos 18 MiB de memoria anónima en el peor caso medido): un pico de memoria reinicia el backend y Render lo levanta de nuevo (en `pruebas`, unos 2 a 3 minutos sin servicio). El resumen de IA no se midió con estos límites; se comprueba en la verificación de `demostracion`. Si el backend se reinicia por memoria con un uso normal, la demostración puede pasar a `1c-2g` (US$ 25).

**Calentar el backend de `pruebas` antes de Playwright.** El backend gratuito se duerme a los 15 minutos sin tráfico y, al despertar, vuelve a arrancar la JVM: unos 2 minutos y medio con 0,1 CPU, más lo que tarde Render en levantar la imagen. Antes de correr Playwright (o cualquier prueba contra `pruebas`), pedir el health check hasta que responda, con un tiempo de espera de 10 minutos:

```bash
until curl -fsS https://rehab-elite-api-pruebas.onrender.com/actuator/health; do sleep 15; done
```

`npm run e2e:pruebas` ya hace esta espera.

### Comprobación con Playwright (`e2e:pruebas`)

PRU-01 (RHE-60). Se corre a mano, desde `frontend/`. Espera hasta 10 minutos a que el backend responda, abre el ingreso y el aviso de privacidad y, con cada rol que tenga sus credenciales, ingresa y abre su inicio.

```powershell
npx playwright install chromium                       # una vez
$env:E2E_RECEPTION_EMAIL = "<correo>"                 # TODO: una cuenta de recepción de pruebas
$env:E2E_RECEPTION_PASSWORD = "<contraseña>"          # TODO: su contraseña
# E2E_PHYSIOTHERAPIST_*, E2E_PATIENT_* y E2E_DIRECTION_*, igual, con _EMAIL y _PASSWORD
npm run e2e:pruebas
```

- Las variables viven solo en esa ventana de PowerShell. No van a `.env` ni al repositorio. Un rol sin credenciales aparece como omitido (`skipped`).
- **Solo lee.** El navegador bloquea toda petición que no sea una lectura o el ingreso, así que no crea datos ni envía correos. El ingreso y las lecturas de datos clínicos quedan en la auditoría, como con cualquier usuario.
- No guarda trazas, videos ni capturas, porque las credenciales son reales.
- Si una cuenta del personal aún no aceptó las condiciones de uso, la prueba lo dice y se detiene: hay que aceptarlas a mano. La revisión de los datos personales se deja para "Más tarde".
- `E2E_PRUEBAS_URL` cambia la dirección; sin ella, `https://pruebas.rehabeliteec.com`.

### Análisis pasivo con OWASP ZAP (`zap:pruebas`)

PRU-04 (RHE-64, CP-16). Lo ejecuta solo Daniel Díaz, a mano, desde `frontend/` y con Docker encendido. Tarda unos 10 minutos.

```powershell
npm run zap:pruebas
```

- Pide escribir el dominio antes de empezar y no acepta otro.
- Despierta el ambiente, comprueba el certificado, la redirección a HTTPS y los encabezados, y ZAP lee las páginas públicas.
- **Solo lee:** envía `GET`, uno por segundo, sin sesión ni formularios.
- El resultado queda en `frontend/zap-results/pruebas.json`, que Git ignora. El del 01/01/2027, sin alertas altas ni medias pendientes, está en [la evidencia de PRU-04](../evidence/sprint-7/pru-04-seguridad.md).

El análisis activo (`npm run zap`) nunca se dirige a Render.

## Verificación después del despliegue

En cada entorno, después del primer despliegue y de cualquier cambio en su Blueprint. `<web>` es la URL del frontend y `<api>` la del backend.

### Base y arranque

1. En los logs del backend: `Database JDBC URL derived from DATABASE_URL (credentials excluded, sslmode=require)`, `Account emails transport=API` y `Started BackendApplication`.
2. En el **Shell** de la base (panel de Render), las extensiones y la última migración:

   ```sql
   SELECT name, installed_version FROM pg_available_extensions
   WHERE name IN ('pg_trgm', 'unaccent', 'btree_gist');
   SELECT max(version::int) FROM flyway_schema_history WHERE success;   -- 28
   ```

3. Ingresar en `<web>/login` con la dirección inicial.
4. Registrar un miembro del personal de prueba con un correo propio y comprobar que llega el correo de activación (con el dominio de `MAIL_FROM` verificado en Resend, ver [correo.md](correo.md)).

### Cabeceras

```bash
curl -sI <web>/            # CSP con frame-ancestors 'none', HSTS, nosniff, DENY, no-referrer, Permissions-Policy
curl -sI <web>/login       # las mismas cabeceras: la ruta de Angular devuelve index.html con 200
curl -sI <web>/api/legal/privacy-notice   # 200, con las cabeceras del backend
```

### Rewrite de la API (obligatoria, D135)

Render no documenta todos los detalles de un rewrite hacia otro servicio. Comprobar, desde el navegador en `<web>` o con `curl` contra `<web>/api/...`:

| Comprobación | Resultado esperado |
|---|---|
| `POST /api/auth/login` | 200 con el token: el cuerpo y el método pasan. |
| Una lista con `Authorization: Bearer …` (p. ej. `GET /api/staff?page=0&size=5`) | 200: la cabecera y la consulta (`?page=0&size=5`) pasan. |
| Sin token, `GET /api/staff` | 401 con el `ProblemDetail` en español. |
| Con el token de la dirección, `PUT /api/reports/summary` | 405 con la cabecera `Allow: GET`. |
| Exportar el informe PDF de la dirección | `Content-Disposition: attachment` y el archivo se descarga. |
| Subir un examen con un PDF de casi 8 MB (fisioterapeuta) | 201: el rewrite admite el cuerpo multipart. Una foto de 80 megapíxeles también sube (TEC-20, ver "Memoria y arranque"). |
| Generar un resumen de IA (solo `demostracion`, con la clave) | Responde aunque tarde hasta 90 s. |
| Auditoría de la dirección | La IP del ingreso es la del cliente, no la del proxy. |

Si alguna falla, pasar a la opción b (ver "Frontend: rutas y cabeceras") en otro PR.

### IP del cliente (`X-Forwarded-For`)

El backend toma de `X-Forwarded-For` la IP de la auditoría y la del límite de enlaces de consentimiento no válidos, porque está detrás de los proxies de Render. Render **conserva** lo que el cliente escribe en la cabecera y **agrega** al final las direcciones reales: la primera prueba en `pruebas` (22/12/2026) registró la dirección falsa. Por eso el backend lee la cadena desde el final (`TrustedForwardedHeaderFilter`, TEC-21): omite los proxies conocidos de `app.proxies` (redes privadas y Cloudflare, que está delante de Render) y toma la primera dirección que no es uno de ellos. La cabecera `Forwarded` se ignora.

El rewrite del sitio estático agrega otro salto: el backend recibe la petición desde `74.220.48.4` o `74.220.48.5`. Por eso los dos Blueprints ponen `TRUSTED_PROXY_RANGES=74.220.48.0/24`. Con ese rango, la prueba del 29/12/2026 en `pruebas` registró la IP de quien la hizo, aunque la petición llevaba una dirección falsa. Render no documenta este rango, así que puede cambiar. Las entradas anteriores conservan la IP del proxy: la auditoría no se modifica.

**No agregar los rangos de Connect → Outbound** (en Virginia, `74.220.49.0/24` y `74.220.57.0/24`): desde ellos salen los servicios de todos los clientes de Render en la región, que podrían falsear su IP.

Comprobarlo después de cada cambio en los proxies o en el dominio:

```bash
curl -s -X POST <web>/api/auth/forgot-password -H "Content-Type: application/json" \
  -H "X-Forwarded-For: 203.0.113.99" -d '{"email":"nadie@rehabeliteec.com"}'
```

En "Auditoría", la "Solicitud de restablecimiento" debe mostrar la IP pública de quien hizo la prueba (la que muestra cualquier página de "cuál es mi IP"):

| IP de la auditoría | Qué significa |
|---|---|
| La de quien hizo la prueba | Correcto. |
| Otra dirección pública, la misma para cualquier usuario | Es un proxy de Render que falta en la lista. No se puede falsear, pero no identifica a nadie. Agregarla en la variable `TRUSTED_PROXY_RANGES` del backend y repetir la prueba. |
| `203.0.113.99` | Se puede falsear: revisar que `TRUSTED_PROXY_RANGES` no tenga un rango demasiado amplio. |

Quien se conecta desde un rango de confianza podría escribir otra dirección. Por eso la lista tiene solo proxies, sin los rangos de Cloudflare desde los que navegan los usuarios de WARP, y no se debe agregar un rango mayor que el necesario.

## Límites del plan gratuito (entorno `pruebas`)

| Límite | Efecto |
|---|---|
| Backend: 512 MB y 0,1 CPU | Arranque lento (ver "Memoria y arranque"). |
| Se duerme a los 15 minutos sin tráfico | La primera petición espera el arranque completo. |
| 750 horas al mes por espacio de trabajo, compartidas | Un backend despierto todo el mes usa unas 744. No mantenerlo despierto con un monitor: eso es para la demostración. |
| Sin SMTP saliente | Los correos salen por la API de Resend ([correo.md](correo.md)). |
| Base: 1 GB, una por espacio de trabajo | El presupuesto de los exámenes es de 800 MB ([base-de-datos.md](base-de-datos.md)). |
| La base vence a los 30 días, con 14 de gracia, y no tiene respaldos | Ver abajo. |
| Plan Hobby: 500 minutos de construcción al mes | Cada imagen Docker del backend los usa: el `buildFilter` evita construir lo que no cambió. |

### Cuando vence la base gratuita

Render avisa por correo antes del vencimiento. Los datos de `pruebas` son sintéticos y desechables, así que lo normal es **recrearla**:

1. Borrar la base vencida en el panel de Render.
2. **Blueprints → el de `pruebas` → Manual sync**: Render crea una base nueva con el mismo nombre y actualiza `DATABASE_URL`, `DB_USERNAME` y `DB_PASSWORD` del backend.
3. El backend vuelve a desplegar, Flyway crea el esquema hasta V28 y la dirección inicial se crea de nuevo. `CLINICAL_DATA_KEY` puede ser la misma (no hay datos que leer).

Si hiciera falta conservar los datos: antes del vencimiento, agregar temporalmente la IP propia a `ipAllowList` en el panel, hacer `pg_dump` con la URL externa, crear la base nueva, `pg_restore` y volver a cerrar `ipAllowList`. La base de `demostracion` es de pago: no vence y tiene recuperación a un punto en el tiempo de 3 días.

## Seguridad

- **Sin secretos en el repositorio:** los dos Blueprints no tienen ningún valor secreto, y `RenderBlueprintTests` lo comprueba.
- **Sin secretos en los logs:** ni la URL de la base, ni las claves, ni los correos (`LogPrivacyIntegrationTests`, `RenderDatabaseUrlTests`).
- **`CLINICAL_DATA_KEY`:** una por entorno, generada localmente, guardada primero en la bóveda de la clínica y nunca en el mismo lugar que los respaldos de la base ([cifrado.md](cifrado.md)).
- **Documentación de la API apagada (TEC-23):** `/swagger-ui.html` y `/v3/api-docs` del backend responden 404. Comprobarlo después de cada despliegue que cambie la configuración: `curl.exe -s -o NUL -w "%{http_code}" https://rehab-elite-api-pruebas.onrender.com/v3/api-docs` debe escribir `404`.
- **Transferencia internacional:** la base y los servicios están en Estados Unidos (`virginia`). Render es encargado del tratamiento: ver [lopdp.md](../compliance/lopdp.md).
