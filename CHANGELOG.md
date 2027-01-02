# Registro de cambios

Todos los cambios relevantes de Rehab Elite se registran en este archivo.

El formato sigue [Keep a Changelog](https://keepachangelog.com/es-ES/1.1.0/) y el proyecto usa [versionado semántico](https://semver.org/lang/es/). Las versiones anteriores a 0.7.0 están descritas en sus [releases de GitHub](https://github.com/Ptrickill/Titulacion/releases).

## [Sin publicar]

### Agregado

- **Prueba de rendimiento (PRU-03, RHE-63):** `npm run perf` mide con k6 a 20 fisioterapeutas que consultan historiales y registran sesiones durante 5 minutos, sobre 200 pacientes y 2.000 sesiones sintéticas, contra una aplicación desechable en Docker con los recursos de Render. CP-13 se cumple en las tres corridas: el p95 más alto de una operación fue de 103 ms (máximo 2 s), sin errores. El detalle está en [la evidencia de PRU-03](docs/evidence/sprint-7/pru-03-rendimiento.md). La aplicación no cambia.
- **Análisis de seguridad (PRU-04, RHE-64):** `npm run zap` ataca con OWASP ZAP una aplicación desechable en Docker, sin sesión y con los cuatro roles, y comprueba quién puede usar cada una de las 137 operaciones de la API. Los errores que encontró la primera ronda se corrigieron en TEC-23; la segunda terminó sin errores 5xx y sin vulnerabilidades altas ni medias pendientes. Queda aceptado, desde TEC-07, el aviso medio de los estilos en línea que necesita Angular Material. El análisis pasivo del entorno `pruebas` (`npm run zap:pruebas`) comprobó la redirección a HTTPS, TLS 1.3, el certificado y los encabezados. CP-16 se cumple. El detalle está en [la evidencia de PRU-04](docs/evidence/sprint-7/pru-04-seguridad.md). La aplicación no cambia.

### Cambiado

- **Documentación de la API (TEC-23, RHE-116):** `/swagger-ui.html` y `/v3/api-docs` están apagadas por defecto y responden 404. Se activan con `API_DOCS_ENABLED=true` o con el perfil `dev`.
- **Valores de listas cerradas (TEC-23, RHE-116):** la API solo los acepta por su nombre; un número responde 400.

### Corregido

- **Validación de las peticiones (TEC-23, RHE-116):** una petición con parámetros, archivos o caracteres que el servidor no puede leer responde 400, o 413 si supera el tamaño, con el mensaje en español de siempre. Un formulario donde la API espera JSON responde 415. Un fallo del servidor sigue respondiendo 500.

## [0.8.0] - 2026-12-29

Sprint 6. Incluye todo lo fusionado en `develop` después de v0.7.0: el despliegue en Render (TEC-07), las mejoras MEJ-22 a MEJ-24, las pruebas de sistema con Playwright (PRU-01 y PRU-02) y las tareas técnicas TEC-19 a TEC-21. Migraciones V29 a V32. El detalle está en [la evidencia del sprint 6](docs/evidence/sprint-6/README.md).

### Agregado

- **Despliegue en Render (TEC-07, RHE-59):** dos entornos descritos en el repositorio, `pruebas` (rama `develop`, `render.yaml`) y `demostracion` (rama `main`, `render.demo.yaml`), cada uno con su dominio propio y su base de datos.
- **Condiciones del personal (MEJ-22, RHE-111):** el personal acepta las condiciones de uso y confidencialidad (versión 1.0) al activar su cuenta. Quien ya tenía la cuenta activa las acepta en su próximo ingreso; hasta aceptarlas, solo puede cerrar la sesión. La aceptación queda registrada y auditada (V29, `staff_terms_acceptances`).
- **CIE-10 completa (MEJ-23, RHE-112):** el buscador de diagnósticos tiene la lista tabular completa de la CIE-10 (12.548 códigos, de la "Lista tabular CIE-10 - agosto 2026" que publica el DEIS del Ministerio de Salud de Chile; © OMS, edición en español de la OPS). Solo se pueden elegir los 8.891 códigos de diagnóstico principal: los de asterisco, los de causa externa y U82–U85 se cargan, pero no se ofrecen y el plan los rechaza. Los 155 frecuentes en fisioterapia (los 152 de antes, Fibromialgia, Parkinsonismo vascular y Tendencia a caer) salen primero, marcados "Frecuente". La búsqueda acepta el código sin el punto (M545) o con la X de la lista (G20X) (V30 y V31).
- **Pruebas de sistema (PRU-01, RHE-60):** los flujos de los cuatro roles se prueban con Playwright en Chromium, Firefox, Edge y WebKit, contra una aplicación real que `npm run e2e` levanta en Docker y borra al terminar. Corren en cada PR hacia `develop` (Chromium) y, con los cuatro navegadores, en los PR hacia `main`, a mano y cada noche. `npm run e2e:pruebas` comprueba el entorno `pruebas` sin modificar nada. La aplicación no cambia.
- **Inicio de la recepción (RHE-61):** muestra las citas de hoy, los indicadores de los pacientes y los accesos a sus tareas, en lugar del aviso "próximamente".

### Cambiado

- **Resumen de IA más completo (MEJ-24, RHE-113):** el resumen pasa de cinco a nueve secciones (síntesis, estado inicial, evolución del dolor y funcional, respuesta al tratamiento, intervenciones, objetivos, asistencia y puntos a revisar) y se apoya también en las valoraciones, el mapa del dolor, los antecedentes y la anamnesis codificados, y los objetivos. Encima de cada resumen, "Calculado por el sistema" muestra la EVA, la asistencia, los objetivos, la reevaluación y las alertas (V32, `ai_summaries.system_facts`). Los resúmenes anteriores se siguen leyendo, validando y exportando. Si la respuesta se corta, la pestaña sigue en "Sintetizando…" y busca el resumen cada 10 segundos, hasta 5 minutos; el servidor no admite dos generaciones a la vez del mismo tratamiento.
- **Textos legales 1.1 (MEJ-24, RHE-113):** el aviso de privacidad nombra cada dato codificado que recibe el asistente de IA, y el consentimiento del tratamiento de datos cita esa versión. Los consentimientos dados con la 1.0 siguen vigentes y el paciente puede aceptar la 1.1 en el portal.
- **Descripciones CIE-10 (MEJ-23, RHE-112):** G80.0, G80.1, G80.9, S46.0 y S83.6 toman el texto de la lista del DEIS. Los tratamientos conservan su código.
- **Un solo correo para el consentimiento y el acceso al portal (MEJ-22, RHE-111):** al registrar a un paciente con correo sale un solo correo, "Acepte el consentimiento y cree su acceso a Rehab Elite". Trae el código para el mostrador y el enlace. Desde el enlace, en tres pasos (leer, marcar y crear la contraseña), el paciente o su representante acepta y crea su acceso al portal en una sola operación. Si aceptó con el código en el mostrador, el mismo enlace sigue sirviendo para crear la contraseña. Revocar el tratamiento de datos cierra el enlace abierto.
- **Textos legales 1.0 (MEJ-22, RHE-111):** el aviso de privacidad, los dos consentimientos y las condiciones del personal tienen ya los datos de la clínica y dejan de ser borradores. Los consentimientos firmados con la versión anterior siguen vigentes.
- **Proveedor de correo (TEC-07, RHE-59):** los correos de las cuentas salen en producción por la API de Resend en lugar de la de Brevo. La variable `BREVO_API_KEY` se reemplaza por `RESEND_API_KEY`.
- Versión 0.8.0 en `backend/pom.xml` y en `frontend/package.json`.

### Corregido

- **Ingreso con la misma cuenta a la vez (RHE-61):** dos ingresos correctos simultáneos ya no responden 500, y los intentos fallidos simultáneos se cuentan todos, así que ya no esquivan el bloqueo de cinco. Lo mismo vale para la contraseña actual al cambiar el propio correo.
- **Cambios simultáneos de una cuenta (RHE-61):** un cambio ya no deshace otro hecho a la vez (por ejemplo, un ingreso que volvía a activar una cuenta recién desactivada).
- **Cabecera del expediente (RHE-61):** al completar la valoración, o al cambiar el estado en "Plan y asignación", se actualiza sin volver a abrir la página y ofrece "Registrar sesión". Lo escrito en otras pestañas de la valoración se conserva. También muestra el diagnóstico nuevo cuando se corrige en un tratamiento ya activo (RHE-62).
- **"Siguiente" al registrar a una persona (RHE-61):** si se pulsa mientras se comprueba la cédula o el correo, el formulario lo indica y avanza al terminar.
- **Auditoría en español (RHE-61):** todas las acciones, entidades y áreas tienen su etiqueta, también en los filtros. Faltaban "Anonimización" y "Código de consentimiento enviado".
- **Saludo en el teléfono (RHE-61):** un nombre largo ya no queda cortado en la cabecera.
- **Memoria al subir imágenes de exámenes (TEC-20, RHE-110):** una imagen grande ya no agota los 512 MB del backend en Render. La imagen se lee reducida: como máximo 16 megapíxeles y 48 MB, y nunca por debajo de 2000 px de lado salvo una imagen PNG con transparencia o de 16 bits. Las subidas de exámenes se procesan de a una, también los PDF: el turno cubre la subida completa (el archivo se lee de la petición solo dentro del turno) y se espera fuera de la transacción; una subida espera su turno hasta 2 minutos y después responde 503 sin guardar nada (`app.exams.processing-wait`). Un archivo que el examen no admite (demasiado grande, examen lleno) se rechaza sin esperar. Un JPG de varios barridos (progresivo) cuyo búfer pasaría de 40 MB responde 422 y pide guardarlo como JPG estándar o PNG. La página de exámenes sube los archivos de a uno ("En espera") y sigue con los demás si uno falla. El Dockerfile limita el montón de la JVM al 37,5 %, usa solo el compilador C1 y devuelve la memoria nativa de cada imagen al terminar.

### Seguridad

- **Problemas de SonarQube Cloud (TEC-19, RHE-109):** de los 32 problemas de seguridad y fiabilidad del código anterior, 14 se corrigen y 18 son falsos positivos revisados.
- **IP de la auditoría (TEC-21, RHE-114):** el cliente ya no puede escribir la IP que se registra. El backend lee `X-Forwarded-For` desde el final, omite los proxies conocidos e ignora la cabecera `Forwarded`. La variable opcional `TRUSTED_PROXY_RANGES` agrega otros proxies; en Render lleva el del rewrite de la API.

## [0.7.0] - 2026-12-15

Sprint 5. Incluye todo lo fusionado en `develop` después de v0.6.0: los resúmenes con IA (PB-08), las mejoras pedidas por la clínica (MEJ-01 a MEJ-21) y las tareas técnicas TEC-14, TEC-16, TEC-17 y TEC-18. Migraciones V5 a V28. El detalle de cada historia está en [la evidencia del sprint 5](docs/evidence/sprint-5/README.md).

### Agregado

- **Resúmenes con IA (HU-16, RHE-32):** el fisioterapeuta genera con Claude un resumen de las sesiones de un tratamiento. Solo se envían datos codificados, sin nombres, cédula, fechas ni textos libres, y antes de generar se pueden ver los datos que saldrán. Si el servicio de IA falla, se muestra un aviso y no se guarda nada (V21).
- **Revisión de los resúmenes (HU-17, RHE-33):** quien generó el resumen lo valida, editado o no, y entonces se anexa a la historia clínica con su nombre y la fecha. Lo descarta su autor o el responsable del tratamiento, con un motivo, y entonces queda solo en la auditoría.
- **Activación de cuentas y restablecimiento de contraseña (MEJ-01, RHE-84):** la cuenta se crea sin contraseña y su titular la define desde un enlace de un solo uso que recibe por correo. "Olvidé mi contraseña" responde igual exista o no la cuenta (V5).
- **Registro unificado de personas (MEJ-02, RHE-85):** pacientes y personal se registran con los mismos datos personales, y su cuenta se crea desde ese registro. La cédula es única entre pacientes y personal, y un correo nuevo se confirma desde su bandeja (V7).
- **Campos de registro (MEJ-03, RHE-86):** el formulario va por pasos, con la dirección estructurada del catálogo del INEC, la regla del teléfono y "¿Tiene seguro de salud?" (V6).
- **Horarios y asignaciones (MEJ-04, RHE-87):** la dirección registra el horario semanal de cada fisioterapeuta y reasigna tratamientos según la disponibilidad y la carga (V8).
- **Cumplimiento de la LOPDP (MEJ-06, RHE-90):**
  - consentimientos y solicitudes del titular;
  - eliminación aceptada por la dirección, que bloquea al paciente y borra su contacto sin tocar la historia clínica;
  - exportación de los datos personales y de la historia clínica;
  - textos clínicos cifrados con AES-256-GCM;
  - cierre de sesión por inactividad (V10, V11).
- **Agenda de citas (MEJ-07, RHE-91):**
  - la recepción agenda, reprograma y cancela citas dentro del horario de cada fisioterapeuta;
  - el fisioterapeuta ve "Mi agenda" y registra la asistencia;
  - el paciente ve sus próximas citas (V12, V13).
- **Valoración estructurada (MEJ-08, RHE-94):** antecedentes, anamnesis, banderas rojas y amarillas, exploración con goniometría y fuerza, escalas funcionales, plan con la CIF, objetivos SMART y consentimientos del procedimiento (V15).
- **Mapa corporal del dolor (MEJ-09, RHE-95):** 51 zonas con su intensidad, tipo e irradiación, en la valoración y en cada sesión. Muestra la evolución por sesión, y el portal ve una versión simplificada (V16).
- **Sesiones SOAP y reevaluaciones (MEJ-10, RHE-96):**
  - sesión desde la cita, con mediciones, intervenciones aplicadas y ejercicios para casa;
  - reevaluación cada N sesiones, comparada con las valoraciones anteriores y con los objetivos;
  - "Inicio" del fisioterapeuta y su expediente por pestañas (V17).
- **Exámenes complementarios (MEJ-11, RHE-97):** archivos PDF, JPG o PNG adjuntos al historial. Se guardan cifrados en la base, sin metadatos y con las imágenes reducidas; la dirección ve el espacio que ocupan (V19).
- **Equipos y su agenda (MEJ-12, RHE-98):**
  - catálogo, estado y mantenimiento de los equipos;
  - reservas del fisioterapeuta para sus citas, con el aviso de contraindicaciones;
  - ocupación sin datos de pacientes y uso de cada equipo (V20).
- **Flujo de admisión (MEJ-13, RHE-99):**
  - el tratamiento nace "En valoración" y pasa a activo al completar el diagnóstico, el plan y el mapa del dolor;
  - la evaluación inicial asigna al especialista;
  - la recepción agenda con un asistente y por series (V18).
- **Pasaporte para pacientes extranjeros (MEJ-15, RHE-102):** el paciente sin cédula se registra con su pasaporte y recibe el N.º de historia `EXT` y un correlativo (V23).
- **Consentimiento dado por el paciente (MEJ-16, RHE-103):**
  - el paciente acepta o revoca su consentimiento con un código o un enlace que recibe por correo;
  - un menor de 15 años lo hace por medio de su representante legal;
  - sin correo, la recepción registra la firma física con un motivo (V24).
- **Aseguradoras privadas (MEJ-17, RHE-104):** lista cerrada de aseguradoras, con el tipo de plan de BMI y la opción "Otra" (V26).
- **Equipos, intervenciones y material (MEJ-18, RHE-105):** seis tipos de equipo nuevos, las intervenciones agrupadas, el material no reservable de cada intervención y tres contraindicaciones nuevas (V27).
- **Catálogo CIE-10 de fisioterapia (MEJ-19, RHE-106):** 118 códigos nuevos, con las descripciones copiadas de la CIE-10 de la OPS (V25).
- **Datos personales completados por la propia persona (MEJ-20, RHE-107):**
  - "Mis datos" en el menú del usuario, y la revisión se ofrece al ingresar;
  - el titular completa su contacto y su dirección;
  - cambiar el correo exige la contraseña actual (V28).
- **Hoja de reembolso (MEJ-21, RHE-108):** el fisioterapeuta imprime en blanco la hoja oficial de la aseguradora del paciente.
- **Cobertura y análisis estático (TEC-14, RHE-57):** JaCoCo con un mínimo de 70 % de líneas en el backend, cobertura del frontend y SonarQube Cloud en cada PR.
- **Correo por API HTTP (TEC-16, RHE-88):** en producción, los correos de las cuentas salen por la API de Brevo.

### Cambiado

- **Separación de funciones (MEJ-05, RHE-89):** el rol `ADMINISTRATOR` pasa a ser la recepción, que gestiona solo pacientes. La dirección operativa gestiona el personal, y la cuenta inicial es una dirección operativa (V9).
- Se eliminaron "Gestión de Usuarios", `POST /api/users` y `GET /api/users`: las cuentas se crean y se listan con su persona (MEJ-02).
- La recepción ya no marca ni firma consentimientos por el paciente, y el correo del paciente es opcional (MEJ-16).
- Crear un historial o un tratamiento pide solo el motivo de consulta y el médico remitente; el diagnóstico y el plan se registran en la valoración (MEJ-08, MEJ-13).
- El menú del fisioterapeuta pasa a "Inicio", "Mi Agenda", "Mis Pacientes" y "Equipos", y "Mi horario" queda como pestaña de "Mi Agenda" (MEJ-10).
- **Validaciones de los formularios de personas (MEJ-14, RHE-101):** nombres, edad, correo, dirección, fecha de ingreso y ocupación, de una lista cerrada, usan las mismas reglas en el backend y en el frontend. Los correos se guardan normalizados (V22).
- **Estándar de diseño (TEC-18, RHE-100):**
  - cada página declara su ancho (formulario, datos o tablero);
  - ninguna vista se desplaza en horizontal;
  - el menú del usuario agrupa su nombre, su rol y "Cerrar sesión".
- Versión 0.7.0 en `backend/pom.xml` y en `frontend/package.json`.

### Corregido

- **Citas futuras huérfanas (TEC-17, RHE-92):** se cancelan solas las citas pendientes de un fisioterapeuta desactivado y de un paciente que revocó su consentimiento o fue bloqueado (V14).
- La CI de SonarQube resuelve el plugin de dependencias de Maven por sus coordenadas completas (RHE-57).
- Las pruebas de integración generan cédulas únicas y sin prefijos comunes, para no chocar en la base compartida.
- Se corrigieron 8 descripciones CIE-10 del catálogo inicial que no coincidían con la OPS (MEJ-19).

[Sin publicar]: https://github.com/Ptrickill/Titulacion/compare/v0.8.0...HEAD
[0.8.0]: https://github.com/Ptrickill/Titulacion/compare/v0.7.0...v0.8.0
[0.7.0]: https://github.com/Ptrickill/Titulacion/compare/v0.6.0...v0.7.0
