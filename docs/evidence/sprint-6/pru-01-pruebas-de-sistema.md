# PRU-01: Pruebas de sistema con Playwright (RNF-07)

Jira RHE-60. Evidencia de los casos de prueba CP-01 a CP-05, CP-09, CP-12 y CP-14: los flujos de los cuatro roles, probados desde el navegador contra la aplicación completa.

## Resultado

Corrida del 28/12/2026 a las 20:22 (hora de Quito), en Windows 11, con el comando `npm run e2e`:

| Navegador | Versión | Pruebas | Pasan | Defecto conocido | Fallan | Inestables |
|---|---|---|---|---|---|---|
| Chromium | 159.0.8154.6 | 25 | 24 | 1 | 0 | 0 |
| Firefox | 159.0 | 25 | 24 | 1 | 0 | 0 |
| Edge | 159.0.4402.78 | 25 | 24 | 1 | 0 | 0 |
| WebKit | 27.2 | 25 | 24 | 1 | 0 | 0 |
| Anchos de TEC-18 (Chromium) | 159.0.8154.6 | 5 | 5 | 0 | 0 | 0 |
| **Total** | | **105** | **101** | **4** | **0** | **0** |

Las pruebas tardaron 5 min 41 s. Con la construcción, el arranque y el apagado de la aplicación, el comando tardó 6 min 26 s.

- **"Defecto conocido"** es una sola prueba, repetida en los cuatro navegadores. Llega hasta un defecto real de la aplicación y falla ahí, como se espera (ver [Defectos encontrados](#defectos-encontrados)). No cuenta como aprobada.
- **WebKit aproxima a Safari, no lo reemplaza.** Playwright usa el motor de Safari compilado para Windows y Linux. Las diferencias propias de macOS y de iOS (teclado, selector de archivos, gestos) no quedan probadas: exigen un equipo de Apple.
- **Edge:** el equipo no tiene la aplicación Edge instalada. La corrida local usa el `msedge.exe` de su motor (EdgeCore), que trae Windows. En GitHub Actions es el Edge estable instalado.
- **Teléfono:** las pruebas de 390 px usan el ancho de un teléfono en los navegadores de escritorio, no un teléfono real.
- **Estabilidad:** antes de esta corrida, las 25 pruebas se repitieron tres veces seguidas en Chromium (75 ejecuciones) sin ningún fallo.

## Contra qué corren

Cada corrida levanta una aplicación nueva en Docker y la borra al terminar. Nada de la API se simula.

| Pieza | Qué es |
|---|---|
| Base de datos | PostgreSQL 16 en memoria, con todas las migraciones y los datos sintéticos del perfil `dev` |
| Backend | La imagen de `backend/Dockerfile`, la misma que usa Render |
| Frontend | El build de producción, con su CSP, servido por nginx con `/api` en el mismo origen. Una prueba falla si la CSP bloquea algo |
| Correo | Mailpit. Las pruebas leen los correos y abren sus enlaces |
| Asistente de IA | Un servidor local que imita la respuesta de Anthropic, y también su caída |

- El backend está en una red de Docker sin salida a internet: ningún dato puede llegar a Anthropic ni salir un correo.
- Las contraseñas y claves se generan en cada corrida. Ninguna está en el repositorio.
- No se usan `.env`, el PostgreSQL de Windows (5432) ni los puertos de desarrollo.
- Cada prueba crea sus personas y cuentas con valores únicos. No depende del orden ni del día o la hora de Quito.

## Cómo repetirla

Desde `frontend/`, con Docker en marcha:

```powershell
npm ci
npx playwright install chromium firefox webkit   # una vez
npm run e2e                                       # los cuatro navegadores y los anchos
npm run e2e -- --project=chromium                 # un solo navegador
npx playwright show-report                        # el reporte, con el video de cada prueba
npm run -s e2e:evidence                           # la tabla de este documento
```

La comprobación del entorno `pruebas` de Render (`npm run e2e:pruebas`) es un comando aparte, que solo lee. Está en [`render.md`](../../deployment/render.md).

## En GitHub Actions

El trabajo "E2E" (`.github/workflows/e2e.yml`) usa el mismo comando. No es un check obligatorio.

| Cuándo | Navegadores |
|---|---|
| PR hacia `develop` | Chromium, con los anchos de TEC-18 |
| PR hacia `main`, a mano y cada noche (02:23 de Quito) sobre `develop` | Chromium, Firefox, Edge y WebKit |

- El reporte HTML, con los videos, queda como artefacto durante 14 días. Las trazas se guardan solo cuando una prueba falla.
- En la CI hay un reintento. Una prueba que pasa al reintentar aparece como inestable en el resumen, no como aprobada.
- GitHub ejecuta la corrida nocturna solo desde la rama por defecto del repositorio. Hoy esa rama es `develop`, así que la corrida empieza cuando el archivo llega a `develop`. Si la rama por defecto pasa a ser `main`, empieza cuando llega a `main`.

## Defectos encontrados

Ninguno se corrige en esta tarea: pasan a RHE-61.

> **Nota posterior:** los cuatro defectos se corrigieron en RHE-61. La corrección y su prueba están en [`pru-02-regresion.md`](pru-02-regresion.md). Los resultados de este documento son los de la corrida original y no cambian.

### 1. Dos ingresos simultáneos con la misma cuenta responden 500 (severidad media)

- **Pasos:** enviar a la vez dos `POST /api/auth/login` correctos de la misma cuenta.
- **Esperado:** los dos ingresan (200).
- **Obtenido:** al menos uno responde 500. Ocurrió en 30 de 30 pares. Con 10 ingresos seguidos, uno tras otro, no hubo fallos.
- **Causa probable:** un interbloqueo en PostgreSQL (`CannotAcquireLockException`). Cada ingreso inserta en `audit_logs`, que bloquea la fila del usuario en modo compartido, y después actualiza esa misma fila (`AuthService.login`).
- **Cobertura:** ninguna prueba de la suite lo muestra, porque depende de que los dos ingresos coincidan. Por eso cada prueba usa cuentas propias.

### 2. El expediente abierto sigue "En valoración" al completar la valoración (severidad media)

- **Pasos:** como fisioterapeuta, abrir el expediente de un paciente en valoración, registrar el mapa del dolor y guardar el diagnóstico y el plan.
- **Esperado:** el tratamiento pasa a activo y el expediente ofrece "Registrar sesión".
- **Obtenido:** la valoración muestra que se completó, pero la cabecera del expediente sigue "En valoración" y sin el botón hasta volver a abrir la página.
- **Causa probable:** `AssessmentPage` vuelve a leer sus datos, pero `PatientRecord` no.
- **Cobertura:** la prueba "el expediente abierto ofrece registrar la sesión al completar la valoración", marcada con `test.fail()`. Cuando se corrija, Playwright avisará que pasó y habrá que quitar la marca.

### 3. "Siguiente" no responde si se pulsa justo después de escribir la cédula (severidad baja)

- **Pasos:** en "Registrar usuario", escribir una cédula válida y pulsar "Siguiente" de inmediato.
- **Esperado:** el formulario avanza al terminar la comprobación de duplicados, o indica que está comprobando.
- **Obtenido:** el clic se ignora sin ningún aviso, en 5 de 5 intentos. Hay que volver a pulsar.
- **Causa probable:** la comprobación de duplicados (300 ms y la petición) sigue pendiente y el paso aún no es válido.
- **Cobertura:** ninguna prueba lo marca. La suite espera la comprobación antes de avanzar.

### 4. El inicio de la recepción es una página vacía (severidad baja)

- **Pasos:** ingresar como recepción y ver `/admin`.
- **Esperado:** indicadores o accesos a las tareas de la recepción. Según `CLAUDE.md`, ninguna ruta muestra una página vacía desde MEJ-10.
- **Obtenido:** "Las operaciones de recepción aparecerán aquí. Indicadores, accesos rápidos y seguimiento semanal estarán disponibles próximamente." (`admin-dashboard.ts`). El menú lateral sí funciona.
- **Cobertura:** ninguna prueba lo marca.

## Detalle de la corrida

| Caso | Flujo | Rol | Navegador | Resultado | Duración |
|---|---|---|---|---|---|
| — | layout standard › public pages | Todos | Chromium (anchos) | ✅ Pasó | 38,7 s |
| — | layout standard › signed in › reception | Todos | Chromium (anchos) | ✅ Pasó | 43,1 s |
| — | layout standard › signed in › operations director | Todos | Chromium (anchos) | ✅ Pasó | 50,5 s |
| — | layout standard › signed in › physiotherapist | Todos | Chromium (anchos) | ✅ Pasó | 122,6 s |
| — | layout standard › signed in › patient portal | Todos | Chromium (anchos) | ✅ Pasó | 7,6 s |
| CP-01 | Ingreso y acceso por rol › la recepción ingresa y llega a su área | Recepción | Chromium | ✅ Pasó | 2,2 s |
| CP-01 | Ingreso y acceso por rol › la recepción ingresa y llega a su área | Recepción | Firefox | ✅ Pasó | 4,3 s |
| CP-01 | Ingreso y acceso por rol › la recepción ingresa y llega a su área | Recepción | Edge | ✅ Pasó | 6,6 s |
| CP-01 | Ingreso y acceso por rol › la recepción ingresa y llega a su área | Recepción | WebKit | ✅ Pasó | 2,7 s |
| CP-01 | Ingreso y acceso por rol › la dirección ingresa y llega a su área | Dirección | Chromium | ✅ Pasó | 2,3 s |
| CP-01 | Ingreso y acceso por rol › la dirección ingresa y llega a su área | Dirección | Firefox | ✅ Pasó | 5,5 s |
| CP-01 | Ingreso y acceso por rol › la dirección ingresa y llega a su área | Dirección | Edge | ✅ Pasó | 6,9 s |
| CP-01 | Ingreso y acceso por rol › la dirección ingresa y llega a su área | Dirección | WebKit | ✅ Pasó | 2,5 s |
| CP-01 | Ingreso y acceso por rol › el fisioterapeuta ingresa y llega a su área | Fisioterapeuta | Chromium | ✅ Pasó | 2,3 s |
| CP-01 | Ingreso y acceso por rol › el fisioterapeuta ingresa y llega a su área | Fisioterapeuta | Firefox | ✅ Pasó | 5,2 s |
| CP-01 | Ingreso y acceso por rol › el fisioterapeuta ingresa y llega a su área | Fisioterapeuta | Edge | ✅ Pasó | 4,8 s |
| CP-01 | Ingreso y acceso por rol › el fisioterapeuta ingresa y llega a su área | Fisioterapeuta | WebKit | ✅ Pasó | 2,1 s |
| CP-01 | Ingreso y acceso por rol › el paciente ingresa y llega a su área | Paciente | Chromium | ✅ Pasó | 2,8 s |
| CP-01 | Ingreso y acceso por rol › el paciente ingresa y llega a su área | Paciente | Firefox | ✅ Pasó | 4,0 s |
| CP-01 | Ingreso y acceso por rol › el paciente ingresa y llega a su área | Paciente | Edge | ✅ Pasó | 5,3 s |
| CP-01 | Ingreso y acceso por rol › el paciente ingresa y llega a su área | Paciente | WebKit | ✅ Pasó | 2,9 s |
| CP-02 | Ingreso y acceso por rol › cinco intentos fallidos bloquean la cuenta, también con la contraseña correcta | Todos | Chromium | ✅ Pasó | 3,4 s |
| CP-02 | Ingreso y acceso por rol › cinco intentos fallidos bloquean la cuenta, también con la contraseña correcta | Todos | Firefox | ✅ Pasó | 5,5 s |
| CP-02 | Ingreso y acceso por rol › cinco intentos fallidos bloquean la cuenta, también con la contraseña correcta | Todos | Edge | ✅ Pasó | 6,8 s |
| CP-02 | Ingreso y acceso por rol › cinco intentos fallidos bloquean la cuenta, también con la contraseña correcta | Todos | WebKit | ✅ Pasó | 5,3 s |
| CP-03 | Ingreso y acceso por rol › cada rol vuelve a su área al abrir la de otro | Todos | Chromium | ✅ Pasó | 7,5 s |
| CP-03 | Ingreso y acceso por rol › cada rol vuelve a su área al abrir la de otro | Todos | Firefox | ✅ Pasó | 13,4 s |
| CP-03 | Ingreso y acceso por rol › cada rol vuelve a su área al abrir la de otro | Todos | Edge | ✅ Pasó | 22,8 s |
| CP-03 | Ingreso y acceso por rol › cada rol vuelve a su área al abrir la de otro | Todos | WebKit | ✅ Pasó | 11,5 s |
| CP-03 | Ingreso y acceso por rol › la API rechaza con 403 a quien altera su rol en el navegador | Fisioterapeuta | Chromium | ✅ Pasó | 1,8 s |
| CP-03 | Ingreso y acceso por rol › la API rechaza con 403 a quien altera su rol en el navegador | Fisioterapeuta | Firefox | ✅ Pasó | 4,7 s |
| CP-03 | Ingreso y acceso por rol › la API rechaza con 403 a quien altera su rol en el navegador | Fisioterapeuta | Edge | ✅ Pasó | 11,9 s |
| CP-03 | Ingreso y acceso por rol › la API rechaza con 403 a quien altera su rol en el navegador | Fisioterapeuta | WebKit | ✅ Pasó | 3,4 s |
| — | Ingreso y acceso por rol › quien olvidó su contraseña define otra desde el correo | Todos | Chromium | ✅ Pasó | 2,9 s |
| — | Ingreso y acceso por rol › quien olvidó su contraseña define otra desde el correo | Todos | Firefox | ✅ Pasó | 8,1 s |
| — | Ingreso y acceso por rol › quien olvidó su contraseña define otra desde el correo | Todos | Edge | ✅ Pasó | 11,7 s |
| — | Ingreso y acceso por rol › quien olvidó su contraseña define otra desde el correo | Todos | WebKit | ✅ Pasó | 5,6 s |
| — | Dirección › registra a un fisioterapeuta, edita su horario y él activa su cuenta con las condiciones | Dirección | Chromium | ✅ Pasó | 10,0 s |
| — | Dirección › registra a un fisioterapeuta, edita su horario y él activa su cuenta con las condiciones | Dirección | Firefox | ✅ Pasó | 18,1 s |
| — | Dirección › registra a un fisioterapeuta, edita su horario y él activa su cuenta con las condiciones | Dirección | Edge | ✅ Pasó | 23,5 s |
| — | Dirección › registra a un fisioterapeuta, edita su horario y él activa su cuenta con las condiciones | Dirección | WebKit | ✅ Pasó | 18,0 s |
| — | Dirección › reasigna al responsable de un tratamiento activo | Dirección | Chromium | ✅ Pasó | 4,9 s |
| — | Dirección › reasigna al responsable de un tratamiento activo | Dirección | Firefox | ✅ Pasó | 8,5 s |
| — | Dirección › reasigna al responsable de un tratamiento activo | Dirección | Edge | ✅ Pasó | 14,3 s |
| — | Dirección › reasigna al responsable de un tratamiento activo | Dirección | WebKit | ✅ Pasó | 7,5 s |
| — | Dirección › filtra los reportes por fisioterapeuta y descarga el PDF | Dirección | Chromium | ✅ Pasó | 5,6 s |
| — | Dirección › filtra los reportes por fisioterapeuta y descarga el PDF | Dirección | Firefox | ✅ Pasó | 7,5 s |
| — | Dirección › filtra los reportes por fisioterapeuta y descarga el PDF | Dirección | Edge | ✅ Pasó | 9,4 s |
| — | Dirección › filtra los reportes por fisioterapeuta y descarga el PDF | Dirección | WebKit | ✅ Pasó | 5,3 s |
| CP-01 | Paciente › con un solo correo acepta el consentimiento, crea su contraseña e ingresa | Paciente | Chromium | ✅ Pasó | 4,3 s |
| CP-01 | Paciente › con un solo correo acepta el consentimiento, crea su contraseña e ingresa | Paciente | Firefox | ✅ Pasó | 8,3 s |
| CP-01 | Paciente › con un solo correo acepta el consentimiento, crea su contraseña e ingresa | Paciente | Edge | ✅ Pasó | 8,9 s |
| CP-01 | Paciente › con un solo correo acepta el consentimiento, crea su contraseña e ingresa | Paciente | WebKit | ✅ Pasó | 7,8 s |
| CP-09 | Paciente › ve su tratamiento, sus sesiones, las indicaciones, el mapa del dolor y sus citas | Paciente | Chromium | ✅ Pasó | 2,5 s |
| CP-09 | Paciente › ve su tratamiento, sus sesiones, las indicaciones, el mapa del dolor y sus citas | Paciente | Firefox | ✅ Pasó | 7,1 s |
| CP-09 | Paciente › ve su tratamiento, sus sesiones, las indicaciones, el mapa del dolor y sus citas | Paciente | Edge | ✅ Pasó | 4,8 s |
| CP-09 | Paciente › ve su tratamiento, sus sesiones, las indicaciones, el mapa del dolor y sus citas | Paciente | WebKit | ✅ Pasó | 3,7 s |
| CP-09 | Paciente › no puede ver el tratamiento de otro paciente | Paciente | Chromium | ✅ Pasó | 2,6 s |
| CP-09 | Paciente › no puede ver el tratamiento de otro paciente | Paciente | Firefox | ✅ Pasó | 5,6 s |
| CP-09 | Paciente › no puede ver el tratamiento de otro paciente | Paciente | Edge | ✅ Pasó | 5,7 s |
| CP-09 | Paciente › no puede ver el tratamiento de otro paciente | Paciente | WebKit | ✅ Pasó | 3,1 s |
| CP-14 | En un teléfono (390 px) › el paciente ingresa y ve su tratamiento | Paciente | Chromium | ✅ Pasó | 2,1 s |
| CP-14 | En un teléfono (390 px) › el paciente ingresa y ve su tratamiento | Paciente | Firefox | ✅ Pasó | 5,2 s |
| CP-14 | En un teléfono (390 px) › el paciente ingresa y ve su tratamiento | Paciente | Edge | ✅ Pasó | 4,5 s |
| CP-14 | En un teléfono (390 px) › el paciente ingresa y ve su tratamiento | Paciente | WebKit | ✅ Pasó | 3,8 s |
| CP-14 | En un teléfono (390 px) › la recepción abre el menú y el formulario de registro | Recepción | Chromium | ✅ Pasó | 2,0 s |
| CP-14 | En un teléfono (390 px) › la recepción abre el menú y el formulario de registro | Recepción | Firefox | ✅ Pasó | 5,4 s |
| CP-14 | En un teléfono (390 px) › la recepción abre el menú y el formulario de registro | Recepción | Edge | ✅ Pasó | 4,7 s |
| CP-14 | En un teléfono (390 px) › la recepción abre el menú y el formulario de registro | Recepción | WebKit | ✅ Pasó | 3,6 s |
| — | Fisioterapeuta › crea el historial, completa la valoración, registra una sesión SOAP y ve la línea de tiempo | Fisioterapeuta | Chromium | ✅ Pasó | 8,9 s |
| — | Fisioterapeuta › crea el historial, completa la valoración, registra una sesión SOAP y ve la línea de tiempo | Fisioterapeuta | Firefox | ✅ Pasó | 22,1 s |
| — | Fisioterapeuta › crea el historial, completa la valoración, registra una sesión SOAP y ve la línea de tiempo | Fisioterapeuta | Edge | ✅ Pasó | 16,7 s |
| — | Fisioterapeuta › crea el historial, completa la valoración, registra una sesión SOAP y ve la línea de tiempo | Fisioterapeuta | WebKit | ✅ Pasó | 16,4 s |
| — | Fisioterapeuta › registra un examen y adjunta su imagen | Fisioterapeuta | Chromium | ✅ Pasó | 4,0 s |
| — | Fisioterapeuta › registra un examen y adjunta su imagen | Fisioterapeuta | Firefox | ✅ Pasó | 7,2 s |
| — | Fisioterapeuta › registra un examen y adjunta su imagen | Fisioterapeuta | Edge | ✅ Pasó | 10,1 s |
| — | Fisioterapeuta › registra un examen y adjunta su imagen | Fisioterapeuta | WebKit | ✅ Pasó | 5,5 s |
| CP-12 | Fisioterapeuta › genera un resumen de IA y lo valida | Fisioterapeuta | Chromium | ✅ Pasó | 5,8 s |
| CP-12 | Fisioterapeuta › genera un resumen de IA y lo valida | Fisioterapeuta | Firefox | ✅ Pasó | 7,4 s |
| CP-12 | Fisioterapeuta › genera un resumen de IA y lo valida | Fisioterapeuta | Edge | ✅ Pasó | 11,1 s |
| CP-12 | Fisioterapeuta › genera un resumen de IA y lo valida | Fisioterapeuta | WebKit | ✅ Pasó | 5,4 s |
| CP-12 | Fisioterapeuta › con la IA caída ve el aviso y sigue registrando sesiones | Fisioterapeuta | Chromium | ✅ Pasó | 6,2 s |
| CP-12 | Fisioterapeuta › con la IA caída ve el aviso y sigue registrando sesiones | Fisioterapeuta | Firefox | ✅ Pasó | 11,5 s |
| CP-12 | Fisioterapeuta › con la IA caída ve el aviso y sigue registrando sesiones | Fisioterapeuta | Edge | ✅ Pasó | 12,0 s |
| CP-12 | Fisioterapeuta › con la IA caída ve el aviso y sigue registrando sesiones | Fisioterapeuta | WebKit | ✅ Pasó | 9,4 s |
| Defecto RHE-61 | Fisioterapeuta › el expediente abierto ofrece registrar la sesión al completar la valoración | Fisioterapeuta | Chromium | 🐞 Defecto conocido: falla esperada | 20,2 s |
| Defecto RHE-61 | Fisioterapeuta › el expediente abierto ofrece registrar la sesión al completar la valoración | Fisioterapeuta | Firefox | 🐞 Defecto conocido: falla esperada | 26,1 s |
| Defecto RHE-61 | Fisioterapeuta › el expediente abierto ofrece registrar la sesión al completar la valoración | Fisioterapeuta | Edge | 🐞 Defecto conocido: falla esperada | 24,4 s |
| Defecto RHE-61 | Fisioterapeuta › el expediente abierto ofrece registrar la sesión al completar la valoración | Fisioterapeuta | WebKit | 🐞 Defecto conocido: falla esperada | 21,7 s |
| CP-04 | Recepción › registra a un paciente, acepta el consentimiento con el código y crea su acceso | Recepción | Chromium | ✅ Pasó | 8,0 s |
| CP-04 | Recepción › registra a un paciente, acepta el consentimiento con el código y crea su acceso | Recepción | Firefox | ✅ Pasó | 14,4 s |
| CP-04 | Recepción › registra a un paciente, acepta el consentimiento con el código y crea su acceso | Recepción | Edge | ✅ Pasó | 12,2 s |
| CP-04 | Recepción › registra a un paciente, acepta el consentimiento con el código y crea su acceso | Recepción | WebKit | ✅ Pasó | 12,9 s |
| CP-04 | Recepción › rechaza una cédula con el dígito verificador equivocado | Recepción | Chromium | ✅ Pasó | 2,2 s |
| CP-04 | Recepción › rechaza una cédula con el dígito verificador equivocado | Recepción | Firefox | ✅ Pasó | 5,4 s |
| CP-04 | Recepción › rechaza una cédula con el dígito verificador equivocado | Recepción | Edge | ✅ Pasó | 5,7 s |
| CP-04 | Recepción › rechaza una cédula con el dígito verificador equivocado | Recepción | WebKit | ✅ Pasó | 3,7 s |
| CP-05 | Recepción › rechaza una cédula registrada y ofrece la ficha existente | Recepción | Chromium | ✅ Pasó | 2,4 s |
| CP-05 | Recepción › rechaza una cédula registrada y ofrece la ficha existente | Recepción | Firefox | ✅ Pasó | 5,7 s |
| CP-05 | Recepción › rechaza una cédula registrada y ofrece la ficha existente | Recepción | Edge | ✅ Pasó | 6,5 s |
| CP-05 | Recepción › rechaza una cédula registrada y ofrece la ficha existente | Recepción | WebKit | ✅ Pasó | 4,0 s |
| — | Recepción › agenda, reprograma y cancela una cita | Recepción | Chromium | ✅ Pasó | 5,8 s |
| — | Recepción › agenda, reprograma y cancela una cita | Recepción | Firefox | ✅ Pasó | 21,6 s |
| — | Recepción › agenda, reprograma y cancela una cita | Recepción | Edge | ✅ Pasó | 7,0 s |
| — | Recepción › agenda, reprograma y cancela una cita | Recepción | WebKit | ✅ Pasó | 8,9 s |
