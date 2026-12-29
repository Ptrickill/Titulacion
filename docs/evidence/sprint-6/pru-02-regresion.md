# PRU-02: Regresión y corrección de defectos

Jira RHE-61. Corrige los cuatro defectos que encontró [PRU-01](pru-01-pruebas-de-sistema.md) y los que aparecieron al corregirlos. Completa además los casos del plan que faltaban en las pruebas de sistema.

Sin migraciones ni endpoints nuevos. Ningún defecto tiene severidad alta.

## Resultado

**Pruebas de sistema.** Corrida del 28/12/2026 a las 23:29 (hora de Quito), en Windows 11, con el comando `npm run e2e`:

| Navegador | Versión | Pruebas | Pasan | Fallan | Inestables |
|---|---|---|---|---|---|
| Chromium | 159.0.8154.6 | 30 | 30 | 0 | 0 |
| Firefox | 159.0 | 30 | 30 | 0 | 0 |
| Edge | 159.0.4402.78 | 30 | 30 | 0 | 0 |
| WebKit | 27.2 | 30 | 30 | 0 | 0 |
| Anchos de TEC-18 (Chromium) | 159.0.8154.6 | 5 | 5 | 0 | 0 |
| **Total** | | **125** | **125** | **0** | **0** |

Las pruebas tardaron 5 min 9 s, sin reintentos. Ya no queda ninguna marcada como defecto conocido. Los límites de WebKit, de Edge y del teléfono son los mismos de [PRU-01](pru-01-pruebas-de-sistema.md#resultado).

**Pruebas del backend y del frontend**, el mismo día:

| Comando | Pruebas | Fallos | Resultado |
|---|---|---|---|
| `.\mvnw.cmd clean verify` (en `backend/`) | 1645 | 0 | BUILD SUCCESS. Cobertura de líneas **95,7 %** (10 020 de 10 468) y de ramas 81,7 % (3559 de 4358); el mínimo es 70 % |
| `npx ng test --watch=false` (en `frontend/`) | 830 en 136 archivos | 0 | Todas en verde |
| `npx ng build` (en `frontend/`) | — | — | Correcto, sin avisos |

Dos comandos se repitieron por causas del equipo, no de la aplicación:

- `clean verify` corrió en una copia idéntica del código, fuera de VS Code. En la carpeta del proyecto, la extensión de Java reescribía `target/classes` durante la compilación y el contexto de Spring no arrancaba.
- `ng test` corrió con cuatro procesos (`VITEST_MAX_WORKERS=4`). Con más, el equipo se quedó sin recursos: hubo dos pruebas que pasaron de su límite de tiempo y, en otra corrida, procesos que no arrancaron.

## Defectos corregidos

Cada corrección tiene una prueba que falla sin el cambio y pasa con él.

| N.º | Defecto | Severidad | Origen |
|---|---|---|---|
| 1 | Dos ingresos simultáneos con la misma cuenta responden 500 | Media | PRU-01 |
| 2 | Los intentos fallidos simultáneos no se cuentan todos | Media | RHE-61, pedido para confirmar |
| 3 | La contraseña actual equivocada, enviada varias veces a la vez, no se cuenta completa | Media | RHE-61 |
| 4 | Dos cambios simultáneos del propio correo responden 500 | Media | RHE-61 |
| 5 | Un cambio de la cuenta deshace otro hecho a la vez | Media | RHE-61 |
| 6 | La cabecera del expediente sigue "En valoración" al completar la valoración | Media | PRU-01 |
| 7 | La cabecera no cambia al finalizar o abandonar el tratamiento en "Plan y asignación" | Baja | RHE-61 |
| 8 | "Siguiente" no responde mientras se comprueba la cédula o el correo | Baja | PRU-01 |
| 9 | El inicio de la recepción es una página vacía | Baja | PRU-01 |
| 10 | La auditoría muestra entidades en inglés y le faltan dos acciones | Baja | Pedido de RHE-61 |
| 11 | En el teléfono, un nombre largo queda cortado en la cabecera | Baja | RHE-61 |

### 1 a 5. Operaciones simultáneas sobre una cuenta

**Causa**

- **Interbloqueo (1 y 4).** Insertar en `audit_logs` o en `account_tokens` bloquea en modo compartido la fila del usuario, por la clave foránea. Después, el `UPDATE` de esa fila necesitaba el bloqueo exclusivo, porque escribía todas las columnas, también el correo, que es único. Dos operaciones a la vez se esperaban una a la otra y PostgreSQL cancelaba una.
- **Intentos perdidos (2 y 3).** La cuenta se leía sin bloqueo. Varios intentos en paralelo leían el mismo número y guardaban el mismo resultado: varios contaban como uno, y así se esquivaba el bloqueo de cinco (CP-02).
- **Cambios deshechos (5).** Al escribir todas las columnas, una operación volvía a guardar los valores que había leído antes. Dos casos comprobados: un ingreso volvía a activar una cuenta recién desactivada, y un restablecimiento de contraseña deshacía la confirmación simultánea del correo nuevo.

**Corrección**

- `AuthService.login` calcula BCrypt sin bloqueo. Después bloquea la cuenta, antes de escribir en la auditoría, y decide con lo que dice la fila bloqueada. Si la contraseña cambió entre tanto, compara otra vez, hasta tres veces.
- Un correo que no existe recorre los mismos pasos. Los mensajes no cambian y el tiempo de respuesta no revela si la cuenta existe.
- La comprobación de la contraseña actual (`PasswordCheckAttempts`) también bloquea la cuenta.
- `User` escribe solo las columnas que cambian (`@DynamicUpdate`).

**Prueba:** `AccountConcurrencyIntegrationTests`, con siete casos contra PostgreSQL. Sin la corrección fallaban los seis casos escritos primero. El séptimo, la desactivación, falla si se quita `@DynamicUpdate`. `AuthServiceTests` cubre el cambio de contraseña y la desactivación durante un ingreso.

### 6 y 7. Cabecera del expediente

- **Causa:** la valoración y "Plan y asignación" cambiaban el tratamiento, pero la cabecera del expediente conservaba los datos con que se abrió.
- **Corrección:** las páginas avisan el cambio al expediente, que actualiza el estado, el diagnóstico y "Registrar sesión" sin otra lectura. La valoración refresca solo su propia cabecera, así que lo escrito en otra pestaña se conserva.
- **Prueba:** `patient-record.spec.ts`, `assessment-page.spec.ts` y dos flujos de sistema. "El expediente abierto ofrece registrar la sesión al completar la valoración" ya no lleva `test.fail()`, y "un tratamiento finalizado no vuelve a activo" comprueba que el botón desaparece.

### 8. "Siguiente" durante la comprobación

- **Causa:** el paso no es válido mientras espera la respuesta del servidor, y el clic se ignoraba.
- **Corrección:** el botón muestra "Comprobando…" y el formulario avanza solo cuando termina y el paso es válido. Con un duplicado no avanza y muestra el aviso de siempre. Cambiar el valor cancela la espera.
- **Prueba:** cuatro casos en `person-form-dialog.spec.ts`. Los flujos de registro (CP-04) y de cédula repetida (CP-05) pulsan ahora "Siguiente" de inmediato.

### 9. Inicio de la recepción

- **Causa:** la página nunca se completó.
- **Corrección:** muestra las citas de hoy, los cuatro indicadores de los pacientes y los accesos a sus tareas, con los endpoints que ya existían y sin datos clínicos. Cada parte carga por su lado, con su estado vacío y su error.
- **Prueba:** `admin-dashboard.spec.ts`, un flujo de sistema y los anchos de TEC-18.

### 10. Auditoría en español

- **Causa:** las etiquetas no se actualizaron con las historias nuevas. Faltaban las acciones "Anonimización" y "Código de consentimiento enviado", y 18 entidades se veían en inglés.
- **Corrección:** todas las acciones y entidades tienen su etiqueta, también en los filtros. Un acceso denegado muestra el área en español ("Área: Pacientes").
- **Prueba:** `AuditLabelCatalogTests` falla si `AuditAction` gana un valor sin etiqueta o si un servicio audita una entidad sin ella. `AuditAreaLabelsIntegrationTests` hace lo mismo con las áreas de la API.

### 11. Saludo en el teléfono

- **Causa:** a 390 px, el nombre largo y la etiqueta del rol ocupaban tres líneas en una cabecera de 72 px. El saludo empezaba 11,5 px por encima del borde.
- **Corrección:** la etiqueta del rol no se muestra en el teléfono; sigue en el menú del usuario.
- **Prueba:** el flujo de la recepción en `phone.spec.ts` (CP-14).

## Revisión de textos

Se buscaron "próximamente", "prueba", "borrador" y "ejemplo" en los textos de la interfaz, los mensajes de la API, los correos y los textos legales.

- **"Próximamente"** solo estaba en el inicio de la recepción.
- **"Sección en construcción"** estaba en `PlaceholderPage`, una página que ya nadie usaba. Se eliminó.
- **"Borrador"** no aparece, ni **"prueba"** como entorno.
- Quedan los usos correctos: "prueba especial" (exploración física), "como prueba de lo que usted autorizó" (aviso de privacidad) y "por ejemplo" en las ayudas de los campos.

## Trazabilidad con el plan de pruebas

| Caso | Qué comprueba el flujo | Rol |
|---|---|---|
| CP-06 | La EVA no sale de 0 a 10 y las sesiones estimadas no pueden ser 0, en la página y en la API. Desde MEJ-13 estos datos se registran en la valoración, no al crear el historial | Fisioterapeuta |
| CP-07 | Registra una sesión SOAP. El número y el responsable los pone el servidor | Fisioterapeuta |
| CP-08 | La línea de tiempo ordena las sesiones por fecha y hora, aunque se registren al revés, con la curva de la EVA | Fisioterapeuta |
| CP-10 | Filtra el reporte y descarga el PDF, que contiene solo el tratamiento filtrado | Dirección |
| CP-11 | Genera y valida un resumen de IA. En PRU-01 estaba anotado como CP-12 | Fisioterapeuta |
| CP-12 | Con la IA caída ve el aviso y sigue registrando sesiones | Fisioterapeuta |
| CP-19 | Un tratamiento finalizado no vuelve a activo, ni en la página ni en la API | Fisioterapeuta |
| CP-20 | La dirección cambia al responsable. El nuevo lo ve en sus pacientes y el anterior queda en el historial | Dirección |
| — | Reserva un equipo desde su cita, y la recepción ve la ocupación sin el nombre del paciente | Fisioterapeuta |
| — | La recepción ve su inicio y registra a un paciente desde él | Recepción |

CP-01 a CP-05, CP-09 y CP-14 siguen cubiertos por los flujos de PRU-01.

## Detalle de la corrida

| Caso | Flujo | Rol | Navegador | Resultado | Duración |
|---|---|---|---|---|---|
| — | layout standard › public pages | Todos | Chromium (anchos) | ✅ Pasó | 38,3 s |
| — | layout standard › signed in › reception | Todos | Chromium (anchos) | ✅ Pasó | 42,3 s |
| — | layout standard › signed in › operations director | Todos | Chromium (anchos) | ✅ Pasó | 50,0 s |
| — | layout standard › signed in › physiotherapist | Todos | Chromium (anchos) | ✅ Pasó | 121,1 s |
| — | layout standard › signed in › patient portal | Todos | Chromium (anchos) | ✅ Pasó | 7,1 s |
| CP-01 | Ingreso y acceso por rol › la recepción ingresa y llega a su área | Recepción | Chromium | ✅ Pasó | 2,8 s |
| CP-01 | Ingreso y acceso por rol › la recepción ingresa y llega a su área | Recepción | Firefox | ✅ Pasó | 4,8 s |
| CP-01 | Ingreso y acceso por rol › la recepción ingresa y llega a su área | Recepción | Edge | ✅ Pasó | 2,4 s |
| CP-01 | Ingreso y acceso por rol › la recepción ingresa y llega a su área | Recepción | WebKit | ✅ Pasó | 2,8 s |
| CP-01 | Ingreso y acceso por rol › la dirección ingresa y llega a su área | Dirección | Chromium | ✅ Pasó | 2,8 s |
| CP-01 | Ingreso y acceso por rol › la dirección ingresa y llega a su área | Dirección | Firefox | ✅ Pasó | 4,6 s |
| CP-01 | Ingreso y acceso por rol › la dirección ingresa y llega a su área | Dirección | Edge | ✅ Pasó | 2,5 s |
| CP-01 | Ingreso y acceso por rol › la dirección ingresa y llega a su área | Dirección | WebKit | ✅ Pasó | 2,9 s |
| CP-01 | Ingreso y acceso por rol › el fisioterapeuta ingresa y llega a su área | Fisioterapeuta | Chromium | ✅ Pasó | 2,8 s |
| CP-01 | Ingreso y acceso por rol › el fisioterapeuta ingresa y llega a su área | Fisioterapeuta | Firefox | ✅ Pasó | 5,0 s |
| CP-01 | Ingreso y acceso por rol › el fisioterapeuta ingresa y llega a su área | Fisioterapeuta | Edge | ✅ Pasó | 2,5 s |
| CP-01 | Ingreso y acceso por rol › el fisioterapeuta ingresa y llega a su área | Fisioterapeuta | WebKit | ✅ Pasó | 2,4 s |
| CP-01 | Ingreso y acceso por rol › el paciente ingresa y llega a su área | Paciente | Chromium | ✅ Pasó | 3,1 s |
| CP-01 | Ingreso y acceso por rol › el paciente ingresa y llega a su área | Paciente | Firefox | ✅ Pasó | 6,4 s |
| CP-01 | Ingreso y acceso por rol › el paciente ingresa y llega a su área | Paciente | Edge | ✅ Pasó | 2,7 s |
| CP-01 | Ingreso y acceso por rol › el paciente ingresa y llega a su área | Paciente | WebKit | ✅ Pasó | 3,1 s |
| CP-02 | Ingreso y acceso por rol › cinco intentos fallidos bloquean la cuenta, también con la contraseña correcta | Todos | Chromium | ✅ Pasó | 8,0 s |
| CP-02 | Ingreso y acceso por rol › cinco intentos fallidos bloquean la cuenta, también con la contraseña correcta | Todos | Firefox | ✅ Pasó | 4,6 s |
| CP-02 | Ingreso y acceso por rol › cinco intentos fallidos bloquean la cuenta, también con la contraseña correcta | Todos | Edge | ✅ Pasó | 3,0 s |
| CP-02 | Ingreso y acceso por rol › cinco intentos fallidos bloquean la cuenta, también con la contraseña correcta | Todos | WebKit | ✅ Pasó | 5,0 s |
| CP-03 | Ingreso y acceso por rol › cada rol vuelve a su área al abrir la de otro | Todos | Chromium | ✅ Pasó | 10,6 s |
| CP-03 | Ingreso y acceso por rol › cada rol vuelve a su área al abrir la de otro | Todos | Firefox | ✅ Pasó | 13,3 s |
| CP-03 | Ingreso y acceso por rol › cada rol vuelve a su área al abrir la de otro | Todos | Edge | ✅ Pasó | 7,4 s |
| CP-03 | Ingreso y acceso por rol › cada rol vuelve a su área al abrir la de otro | Todos | WebKit | ✅ Pasó | 10,1 s |
| CP-03 | Ingreso y acceso por rol › la API rechaza con 403 a quien altera su rol en el navegador | Fisioterapeuta | Chromium | ✅ Pasó | 7,0 s |
| CP-03 | Ingreso y acceso por rol › la API rechaza con 403 a quien altera su rol en el navegador | Fisioterapeuta | Firefox | ✅ Pasó | 4,8 s |
| CP-03 | Ingreso y acceso por rol › la API rechaza con 403 a quien altera su rol en el navegador | Fisioterapeuta | Edge | ✅ Pasó | 2,3 s |
| CP-03 | Ingreso y acceso por rol › la API rechaza con 403 a quien altera su rol en el navegador | Fisioterapeuta | WebKit | ✅ Pasó | 2,6 s |
| — | Ingreso y acceso por rol › quien olvidó su contraseña define otra desde el correo | Todos | Chromium | ✅ Pasó | 7,5 s |
| — | Ingreso y acceso por rol › quien olvidó su contraseña define otra desde el correo | Todos | Firefox | ✅ Pasó | 5,9 s |
| — | Ingreso y acceso por rol › quien olvidó su contraseña define otra desde el correo | Todos | Edge | ✅ Pasó | 3,5 s |
| — | Ingreso y acceso por rol › quien olvidó su contraseña define otra desde el correo | Todos | WebKit | ✅ Pasó | 4,6 s |
| — | Dirección › registra a un fisioterapeuta, edita su horario y él activa su cuenta con las condiciones | Dirección | Chromium | ✅ Pasó | 8,4 s |
| — | Dirección › registra a un fisioterapeuta, edita su horario y él activa su cuenta con las condiciones | Dirección | Firefox | ✅ Pasó | 14,2 s |
| — | Dirección › registra a un fisioterapeuta, edita su horario y él activa su cuenta con las condiciones | Dirección | Edge | ✅ Pasó | 12,2 s |
| — | Dirección › registra a un fisioterapeuta, edita su horario y él activa su cuenta con las condiciones | Dirección | WebKit | ✅ Pasó | 15,3 s |
| CP-20 | Dirección › reasigna al responsable de un tratamiento activo y él lo recibe con su historial | Dirección | Chromium | ✅ Pasó | 5,8 s |
| CP-20 | Dirección › reasigna al responsable de un tratamiento activo y él lo recibe con su historial | Dirección | Firefox | ✅ Pasó | 9,5 s |
| CP-20 | Dirección › reasigna al responsable de un tratamiento activo y él lo recibe con su historial | Dirección | Edge | ✅ Pasó | 8,7 s |
| CP-20 | Dirección › reasigna al responsable de un tratamiento activo y él lo recibe con su historial | Dirección | WebKit | ✅ Pasó | 8,8 s |
| CP-10 | Dirección › filtra los reportes por fisioterapeuta y descarga el PDF con el mismo resultado | Dirección | Chromium | ✅ Pasó | 4,4 s |
| CP-10 | Dirección › filtra los reportes por fisioterapeuta y descarga el PDF con el mismo resultado | Dirección | Firefox | ✅ Pasó | 5,0 s |
| CP-10 | Dirección › filtra los reportes por fisioterapeuta y descarga el PDF con el mismo resultado | Dirección | Edge | ✅ Pasó | 4,9 s |
| CP-10 | Dirección › filtra los reportes por fisioterapeuta y descarga el PDF con el mismo resultado | Dirección | WebKit | ✅ Pasó | 4,8 s |
| CP-01 | Paciente › con un solo correo acepta el consentimiento, crea su contraseña e ingresa | Paciente | Chromium | ✅ Pasó | 3,6 s |
| CP-01 | Paciente › con un solo correo acepta el consentimiento, crea su contraseña e ingresa | Paciente | Firefox | ✅ Pasó | 5,6 s |
| CP-01 | Paciente › con un solo correo acepta el consentimiento, crea su contraseña e ingresa | Paciente | Edge | ✅ Pasó | 6,1 s |
| CP-01 | Paciente › con un solo correo acepta el consentimiento, crea su contraseña e ingresa | Paciente | WebKit | ✅ Pasó | 5,7 s |
| CP-09 | Paciente › ve su tratamiento, sus sesiones, las indicaciones, el mapa del dolor y sus citas | Paciente | Chromium | ✅ Pasó | 2,6 s |
| CP-09 | Paciente › ve su tratamiento, sus sesiones, las indicaciones, el mapa del dolor y sus citas | Paciente | Firefox | ✅ Pasó | 3,4 s |
| CP-09 | Paciente › ve su tratamiento, sus sesiones, las indicaciones, el mapa del dolor y sus citas | Paciente | Edge | ✅ Pasó | 4,8 s |
| CP-09 | Paciente › ve su tratamiento, sus sesiones, las indicaciones, el mapa del dolor y sus citas | Paciente | WebKit | ✅ Pasó | 3,2 s |
| CP-09 | Paciente › no puede ver el tratamiento de otro paciente | Paciente | Chromium | ✅ Pasó | 2,3 s |
| CP-09 | Paciente › no puede ver el tratamiento de otro paciente | Paciente | Firefox | ✅ Pasó | 3,4 s |
| CP-09 | Paciente › no puede ver el tratamiento de otro paciente | Paciente | Edge | ✅ Pasó | 2,9 s |
| CP-09 | Paciente › no puede ver el tratamiento de otro paciente | Paciente | WebKit | ✅ Pasó | 3,1 s |
| CP-14 | En un teléfono (390 px) › el paciente ingresa y ve su tratamiento | Paciente | Chromium | ✅ Pasó | 2,1 s |
| CP-14 | En un teléfono (390 px) › el paciente ingresa y ve su tratamiento | Paciente | Firefox | ✅ Pasó | 3,6 s |
| CP-14 | En un teléfono (390 px) › el paciente ingresa y ve su tratamiento | Paciente | Edge | ✅ Pasó | 2,4 s |
| CP-14 | En un teléfono (390 px) › el paciente ingresa y ve su tratamiento | Paciente | WebKit | ✅ Pasó | 2,5 s |
| CP-14 | En un teléfono (390 px) › la recepción abre el menú y el formulario de registro | Recepción | Chromium | ✅ Pasó | 2,7 s |
| CP-14 | En un teléfono (390 px) › la recepción abre el menú y el formulario de registro | Recepción | Firefox | ✅ Pasó | 5,3 s |
| CP-14 | En un teléfono (390 px) › la recepción abre el menú y el formulario de registro | Recepción | Edge | ✅ Pasó | 3,4 s |
| CP-14 | En un teléfono (390 px) › la recepción abre el menú y el formulario de registro | Recepción | WebKit | ✅ Pasó | 3,2 s |
| CP-07, CP-08 | Fisioterapeuta › crea el historial, completa la valoración, registra una sesión SOAP y ve la línea de tiempo | Fisioterapeuta | Chromium | ✅ Pasó | 8,9 s |
| CP-07, CP-08 | Fisioterapeuta › crea el historial, completa la valoración, registra una sesión SOAP y ve la línea de tiempo | Fisioterapeuta | Firefox | ✅ Pasó | 14,1 s |
| CP-07, CP-08 | Fisioterapeuta › crea el historial, completa la valoración, registra una sesión SOAP y ve la línea de tiempo | Fisioterapeuta | Edge | ✅ Pasó | 11,8 s |
| CP-07, CP-08 | Fisioterapeuta › crea el historial, completa la valoración, registra una sesión SOAP y ve la línea de tiempo | Fisioterapeuta | WebKit | ✅ Pasó | 18,7 s |
| — | Fisioterapeuta › registra un examen y adjunta su imagen | Fisioterapeuta | Chromium | ✅ Pasó | 4,1 s |
| — | Fisioterapeuta › registra un examen y adjunta su imagen | Fisioterapeuta | Firefox | ✅ Pasó | 5,6 s |
| — | Fisioterapeuta › registra un examen y adjunta su imagen | Fisioterapeuta | Edge | ✅ Pasó | 5,5 s |
| — | Fisioterapeuta › registra un examen y adjunta su imagen | Fisioterapeuta | WebKit | ✅ Pasó | 4,8 s |
| CP-11 | Fisioterapeuta › genera un resumen de IA y lo valida | Fisioterapeuta | Chromium | ✅ Pasó | 5,2 s |
| CP-11 | Fisioterapeuta › genera un resumen de IA y lo valida | Fisioterapeuta | Firefox | ✅ Pasó | 5,8 s |
| CP-11 | Fisioterapeuta › genera un resumen de IA y lo valida | Fisioterapeuta | Edge | ✅ Pasó | 5,8 s |
| CP-11 | Fisioterapeuta › genera un resumen de IA y lo valida | Fisioterapeuta | WebKit | ✅ Pasó | 5,0 s |
| CP-12 | Fisioterapeuta › con la IA caída ve el aviso y sigue registrando sesiones | Fisioterapeuta | Chromium | ✅ Pasó | 5,0 s |
| CP-12 | Fisioterapeuta › con la IA caída ve el aviso y sigue registrando sesiones | Fisioterapeuta | Firefox | ✅ Pasó | 8,9 s |
| CP-12 | Fisioterapeuta › con la IA caída ve el aviso y sigue registrando sesiones | Fisioterapeuta | Edge | ✅ Pasó | 8,9 s |
| CP-12 | Fisioterapeuta › con la IA caída ve el aviso y sigue registrando sesiones | Fisioterapeuta | WebKit | ✅ Pasó | 8,3 s |
| CP-06 | Fisioterapeuta › la valoración rechaza una EVA fuera de 0 a 10 y cero sesiones | Fisioterapeuta | Chromium | ✅ Pasó | 5,1 s |
| CP-06 | Fisioterapeuta › la valoración rechaza una EVA fuera de 0 a 10 y cero sesiones | Fisioterapeuta | Firefox | ✅ Pasó | 8,7 s |
| CP-06 | Fisioterapeuta › la valoración rechaza una EVA fuera de 0 a 10 y cero sesiones | Fisioterapeuta | Edge | ✅ Pasó | 7,7 s |
| CP-06 | Fisioterapeuta › la valoración rechaza una EVA fuera de 0 a 10 y cero sesiones | Fisioterapeuta | WebKit | ✅ Pasó | 7,3 s |
| CP-08 | Fisioterapeuta › la línea de tiempo ordena las sesiones por fecha y hora, con la curva de la EVA | Fisioterapeuta | Chromium | ✅ Pasó | 2,8 s |
| CP-08 | Fisioterapeuta › la línea de tiempo ordena las sesiones por fecha y hora, con la curva de la EVA | Fisioterapeuta | Firefox | ✅ Pasó | 3,6 s |
| CP-08 | Fisioterapeuta › la línea de tiempo ordena las sesiones por fecha y hora, con la curva de la EVA | Fisioterapeuta | Edge | ✅ Pasó | 4,9 s |
| CP-08 | Fisioterapeuta › la línea de tiempo ordena las sesiones por fecha y hora, con la curva de la EVA | Fisioterapeuta | WebKit | ✅ Pasó | 2,7 s |
| CP-19 | Fisioterapeuta › un tratamiento finalizado no vuelve a activo | Fisioterapeuta | Chromium | ✅ Pasó | 3,9 s |
| CP-19 | Fisioterapeuta › un tratamiento finalizado no vuelve a activo | Fisioterapeuta | Firefox | ✅ Pasó | 4,5 s |
| CP-19 | Fisioterapeuta › un tratamiento finalizado no vuelve a activo | Fisioterapeuta | Edge | ✅ Pasó | 4,4 s |
| CP-19 | Fisioterapeuta › un tratamiento finalizado no vuelve a activo | Fisioterapeuta | WebKit | ✅ Pasó | 4,2 s |
| — | Fisioterapeuta › reserva un equipo desde su cita y la ocupación no muestra al paciente | Fisioterapeuta | Chromium | ✅ Pasó | 4,7 s |
| — | Fisioterapeuta › reserva un equipo desde su cita y la ocupación no muestra al paciente | Fisioterapeuta | Firefox | ✅ Pasó | 6,4 s |
| — | Fisioterapeuta › reserva un equipo desde su cita y la ocupación no muestra al paciente | Fisioterapeuta | Edge | ✅ Pasó | 6,0 s |
| — | Fisioterapeuta › reserva un equipo desde su cita y la ocupación no muestra al paciente | Fisioterapeuta | WebKit | ✅ Pasó | 6,4 s |
| RHE-61 | Fisioterapeuta › el expediente abierto ofrece registrar la sesión al completar la valoración | Fisioterapeuta | Chromium | ✅ Pasó | 4,3 s |
| RHE-61 | Fisioterapeuta › el expediente abierto ofrece registrar la sesión al completar la valoración | Fisioterapeuta | Firefox | ✅ Pasó | 7,8 s |
| RHE-61 | Fisioterapeuta › el expediente abierto ofrece registrar la sesión al completar la valoración | Fisioterapeuta | Edge | ✅ Pasó | 5,7 s |
| RHE-61 | Fisioterapeuta › el expediente abierto ofrece registrar la sesión al completar la valoración | Fisioterapeuta | WebKit | ✅ Pasó | 6,2 s |
| — | Recepción › desde su inicio ve las citas de hoy y los indicadores, y registra a un paciente | Recepción | Chromium | ✅ Pasó | 1,9 s |
| — | Recepción › desde su inicio ve las citas de hoy y los indicadores, y registra a un paciente | Recepción | Firefox | ✅ Pasó | 3,6 s |
| — | Recepción › desde su inicio ve las citas de hoy y los indicadores, y registra a un paciente | Recepción | Edge | ✅ Pasó | 3,5 s |
| — | Recepción › desde su inicio ve las citas de hoy y los indicadores, y registra a un paciente | Recepción | WebKit | ✅ Pasó | 2,6 s |
| CP-04 | Recepción › registra a un paciente, acepta el consentimiento con el código y crea su acceso | Recepción | Chromium | ✅ Pasó | 7,6 s |
| CP-04 | Recepción › registra a un paciente, acepta el consentimiento con el código y crea su acceso | Recepción | Firefox | ✅ Pasó | 10,8 s |
| CP-04 | Recepción › registra a un paciente, acepta el consentimiento con el código y crea su acceso | Recepción | Edge | ✅ Pasó | 9,3 s |
| CP-04 | Recepción › registra a un paciente, acepta el consentimiento con el código y crea su acceso | Recepción | WebKit | ✅ Pasó | 11,5 s |
| CP-04 | Recepción › rechaza una cédula con el dígito verificador equivocado | Recepción | Chromium | ✅ Pasó | 2,2 s |
| CP-04 | Recepción › rechaza una cédula con el dígito verificador equivocado | Recepción | Firefox | ✅ Pasó | 3,9 s |
| CP-04 | Recepción › rechaza una cédula con el dígito verificador equivocado | Recepción | Edge | ✅ Pasó | 3,9 s |
| CP-04 | Recepción › rechaza una cédula con el dígito verificador equivocado | Recepción | WebKit | ✅ Pasó | 3,9 s |
| CP-05 | Recepción › rechaza una cédula registrada y ofrece la ficha existente | Recepción | Chromium | ✅ Pasó | 2,6 s |
| CP-05 | Recepción › rechaza una cédula registrada y ofrece la ficha existente | Recepción | Firefox | ✅ Pasó | 4,9 s |
| CP-05 | Recepción › rechaza una cédula registrada y ofrece la ficha existente | Recepción | Edge | ✅ Pasó | 5,5 s |
| CP-05 | Recepción › rechaza una cédula registrada y ofrece la ficha existente | Recepción | WebKit | ✅ Pasó | 4,4 s |
| — | Recepción › agenda, reprograma y cancela una cita | Recepción | Chromium | ✅ Pasó | 6,6 s |
| — | Recepción › agenda, reprograma y cancela una cita | Recepción | Firefox | ✅ Pasó | 12,0 s |
| — | Recepción › agenda, reprograma y cancela una cita | Recepción | Edge | ✅ Pasó | 9,0 s |
| — | Recepción › agenda, reprograma y cancela una cita | Recepción | WebKit | ✅ Pasó | 9,9 s |
