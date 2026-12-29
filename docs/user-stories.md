# Historias de usuario — Rehab Elite

> El sprint 3 incorpora las historias de PB-03, PB-04, PB-05 y HU-18, planificadas originalmente para el sprint 4; por eso PB-06 y PB-07 pasan al sprint 4 y PB-08 al sprint 5. El sprint 6 se dedica a TEC-07 (despliegue en Render), a las pruebas con Playwright (PRU-01 y PRU-02) y a las mejoras MEJ-22 a MEJ-24, y forma parte de la versión v0.8.0; los sprints 7 y 8, a las pruebas no funcionales, la aceptación y el cierre. El sprint 5 entregó PB-08 y, además, las mejoras pedidas por la clínica (MEJ-01 a MEJ-21) y las tareas técnicas TEC-14, TEC-16, TEC-17 y TEC-18, registradas en la sección PB-09; todo forma parte de la versión v0.7.0.

Formato: Como <rol>, quiero <acción>, para <propósito>. Criterios en Dado/Cuando/Entonces. Puntos en Fibonacci. Anexo 18 del documento.

## PB-01 Autenticación y control de acceso (Sprint 3)
- HU-01 (3 pts) Como usuario registrado, quiero iniciar sesión con correo y contraseña, para acceder a las funciones de mi rol.
  - Dado credenciales válidas, cuando ingreso, entonces el sistema me dirige al panel de mi rol.
  - Dado credenciales inválidas, cuando ingreso, entonces el sistema muestra un mensaje genérico sin indicar qué dato falló.
  - Dado 5 intentos fallidos consecutivos, cuando intento de nuevo, entonces la cuenta se bloquea 15 minutos.
- HU-02 (5 pts) Como administrador, quiero crear usuarios y asignarles un rol, para controlar quién accede al sistema.
  - Dado un correo ya registrado, cuando creo el usuario, entonces el sistema rechaza el registro.
  - Dado un usuario creado, entonces su contraseña se almacena cifrada con BCrypt y su estado inicial es Activo.
  - Dado el rol Paciente, cuando creo la cuenta, entonces el sistema exige vincularla a un paciente registrado.
- HU-03 (2 pts) Como administrador, quiero activar o desactivar cuentas, para retirar el acceso del personal que deja la clínica.
  - Dado una cuenta inactiva, cuando el usuario inicia sesión, entonces el sistema rechaza el acceso.
  - Cada cambio de estado registra usuario, fecha y hora en la auditoría.
- HU-04 (3 pts) Como usuario autenticado, quiero que el sistema bloquee las funciones ajenas a mi rol, para proteger la información clínica.
  - Dado una petición a un recurso no autorizado, entonces la API responde 403 y registra el intento en la auditoría.
  - Dado una ruta no autorizada en el frontend, entonces el sistema redirige al panel del rol.

## PB-02 Gestión de pacientes (Sprint 3)
- HU-05 (5 pts) Como administrador, quiero registrar un paciente con sus datos de admisión y personales, para crear su registro único.
  - Dado una cédula con dígito verificador inválido, entonces el sistema rechaza el registro.
  - Dado una cédula existente, entonces el sistema muestra el aviso y el acceso al registro existente.
  - Dado un registro válido, entonces el sistema genera el número de historia clínica desde la cédula y calcula la edad desde la fecha de nacimiento.
  - Autoidentificación étnica y religión son opcionales.
- HU-06 (3 pts) Como administrador, quiero buscar pacientes por cédula o nombre y actualizar sus datos, para mantener la información vigente.
  - La búsqueda acepta coincidencias parciales y sin tildes.
  - Cada actualización registra usuario y fecha.
  - El administrador no visualiza datos clínicos.

## PB-03 Historial clínico (Sprint 3)
- HU-07 (8 pts) Como fisioterapeuta, quiero crear el historial clínico con hábitos, antecedentes, diagnóstico CIE-10, evaluación inicial del dolor y plan terapéutico, para documentar la valoración inicial.
  - Dado un paciente sin historial, cuando lo creo, entonces el historial queda asociado al paciente y el tratamiento queda con estado Activo.
  - El diagnóstico se selecciona desde el catálogo CIE-10.
  - La EVA inicial acepta valores de 0 a 10 y las sesiones planificadas son mayores a 0.
- HU-08 (3 pts) Como fisioterapeuta, quiero asignar el fisioterapeuta responsable y actualizar el estado del tratamiento (Activo, Finalizado, Abandonado), para mantener la trazabilidad.
  - Cada tratamiento mantiene un único responsable vigente y conserva el histórico de cambios.
  - Cada cambio de estado registra usuario, fecha y motivo.
- HU-09 (3 pts) Como fisioterapeuta, quiero consultar el historial antes de la sesión, para preparar la atención.
  - La consulta responde en menos de 2 segundos.
  - Solo los fisioterapeutas acceden; cada consulta queda en la auditoría.
  - Desde el expediente, el fisioterapeuta edita los hábitos y antecedentes (sin modificar los tratamientos); cada edición registra usuario y fecha y queda en la auditoría.
  - API: `GET` y `PUT /api/patients/{patientId}/clinical-record`.
- HU-18 (5 pts, técnica) Como dirección operativa, quiero que el sistema registre quién crea, modifica o consulta información clínica, para cumplir la LOPDP.
  - Cada operación sobre datos clínicos registra usuario, acción, entidad, fecha y hora.
  - Ningún rol modifica ni elimina registros de auditoría.

## PB-04 Registro de sesiones (Sprint 3)
- HU-10 (8 pts) Como fisioterapeuta, quiero registrar una sesión con fecha, tipo, actividades realizadas, observaciones clínicas, indicaciones para el paciente, EVA, estado de la sesión y evolución, para documentar el avance.
  - Dado un campo obligatorio vacío o una EVA fuera de 0–10, entonces el sistema rechaza el registro.
  - El sistema asigna el correlativo y toma como responsable al usuario autenticado, sin permitir editarlo.
  - Una sesión registrada no se elimina; su corrección conserva la versión anterior.
  - Solo el fisioterapeuta que registró la sesión la corrige.

## PB-05 Línea de tiempo (Sprint 3)
- HU-11 (5 pts) Como fisioterapeuta, quiero ver las sesiones en orden cronológico con su EVA y responsable, para comprender la evolución cuando otro profesional atendió al paciente.
  - La vista muestra la curva de EVA por sesión desde la evaluación inicial y permite filtrar por rango de fechas.
  - Las sesiones reprogramadas y las inasistencias aparecen en la línea de tiempo y no en la curva.

## PB-06 Portal del paciente (Sprint 4)
- HU-12 (5 pts) Como paciente, quiero ver mis sesiones realizadas frente a las planificadas y la evolución de mi dolor, para conocer el avance de mi tratamiento.
  - Dado un intento de acceso a datos de otro paciente, entonces la API responde 403.
  - El portal no ofrece opciones de edición.
- HU-13 (3 pts) Como paciente, quiero leer las indicaciones del fisioterapeuta y el listado de mis sesiones, para seguir mi tratamiento.
  - El portal muestra las indicaciones para el paciente y excluye las observaciones clínicas internas.

## PB-07 Reportes (Sprint 4)
- HU-14 (5 pts) Como dirección operativa, quiero ver los tratamientos activos, finalizados y abandonados y las sesiones registradas, para controlar la operación.
  - Los indicadores se calculan desde el estado del tratamiento (HU-08); la vista es de solo lectura.
- HU-15 (5 pts) Como dirección operativa, quiero filtrar por fisioterapeuta, estado y rango de fechas y exportar el reporte a PDF, para revisar la carga de cada profesional.
  - Dado un filtro aplicado, entonces el reporte y la exportación reflejan el mismo resultado.

## PB-08 Resumen asistido por IA (Sprint 5)
- HU-16 (8 pts) Como fisioterapeuta, quiero generar un resumen de las sesiones registradas, para revisar la evolución antes de atender.
  - El sistema envía al servicio de IA solo información registrada y sin nombre ni cédula.
  - El resumen queda en estado Pendiente de validación.
  - Dado un fallo del servicio de IA, entonces el sistema muestra un aviso y el resto de funciones sigue operativo.
- HU-17 (3 pts) Como fisioterapeuta, quiero validar, editar o descartar el resumen, para conservar mi criterio profesional.
  - Solo el resumen validado se anexa al historial con usuario y fecha; el descartado queda únicamente en la auditoría.
  - Lo descarta quien lo generó o el responsable vigente del tratamiento.

## PB-09 Mejoras de la clínica y tareas técnicas (Sprint 5)

Mejoras (MEJ) y tareas técnicas (TEC) que pidió la clínica o que exigió el despliegue, cada una con su clave de Jira. No tienen puntos de historia; su detalle está en `CLAUDE.md` y en [la evidencia del sprint 5](evidence/sprint-5/README.md).

### Cuentas y personas
- MEJ-01 (RHE-84) Como persona registrada, quiero activar mi cuenta y restablecer mi contraseña con un enlace en mi correo, para que nadie defina mi contraseña por mí.
  - El enlace es de un solo uso y vence (48 h la activación, 1 h el restablecimiento); "Olvidé mi contraseña" responde lo mismo exista o no la cuenta.
- MEJ-02 (RHE-85) Como recepción o dirección, quiero registrar pacientes y personal con los mismos datos personales y crear su cuenta desde ese registro, para no ingresar dos veces el nombre ni el correo.
  - La cédula es única entre pacientes y personal; cambiar el correo de una cuenta activa exige confirmarlo desde el correo nuevo.
- MEJ-03 (RHE-86) Como recepción, quiero registrar al paciente por pasos con la dirección del catálogo del INEC, un teléfono válido y si tiene seguro, para tener datos de admisión completos.
- MEJ-05 (RHE-89) Como dirección operativa, quiero que la recepción gestione solo pacientes y la dirección solo el personal, para separar funciones.
- MEJ-14 (RHE-101) Como recepción, quiero que el formulario valide nombres, edad, correo, dirección, fecha de ingreso y ocupación con las mismas reglas que el servidor, para registrar datos correctos.
- MEJ-15 (RHE-102) Como recepción, quiero registrar a un paciente extranjero con su pasaporte, para atenderlo aunque no tenga cédula.
  - El N.º de historia es `EXT` y un correlativo; el pasaporte es único por país y número.
- MEJ-20 (RHE-107) Como paciente o miembro del personal, quiero revisar y completar mis propios datos de contacto, para mantenerlos al día sin pasar por la recepción.
  - Se ofrece al ingresar y se puede dejar para más tarde; la identificación, los nombres, la fecha de nacimiento, la aseguradora y el rol son de solo lectura; cambiar el correo exige la contraseña actual.

### Cumplimiento de la LOPDP
- MEJ-06 (RHE-90) Como dirección operativa, quiero registrar consentimientos, solicitudes del titular y eliminaciones, exportar los datos del paciente y cifrar los textos clínicos, para cumplir la LOPDP.
  - Una eliminación aceptada bloquea al paciente y borra sus datos de contacto, nunca su historia clínica.
- MEJ-16 (RHE-103) Como paciente, quiero dar y revocar yo mismo mi consentimiento con un código o un enlace en mi correo, para que nadie lo firme por mí.
  - Un menor de 15 años necesita a su representante legal; sin correo, la recepción registra la firma física con un motivo.

### Agenda, horarios y equipos
- MEJ-04 (RHE-87) Como dirección operativa, quiero registrar el horario semanal de cada fisioterapeuta y reasignar tratamientos según su disponibilidad y su carga, para repartir el trabajo.
- MEJ-07 (RHE-91) Como recepción, quiero agendar, reprogramar y cancelar citas dentro del horario de cada fisioterapeuta, para organizar la atención.
  - El fisioterapeuta ve "Mi agenda" y registra la asistencia; el paciente ve sus próximas citas.
- MEJ-12 (RHE-98) Como fisioterapeuta, quiero reservar los equipos para mis citas con el aviso de contraindicaciones, y como dirección, gestionar su catálogo, mantenimiento y uso, para no cruzar reservas.
- MEJ-13 (RHE-99) Como fisioterapeuta, quiero valorar al paciente antes de diagnosticarlo y planificar, y como recepción, agendar con el especialista sugerido, para seguir el flujo de admisión de la clínica.
- MEJ-18 (RHE-105) Como fisioterapeuta, quiero registrar las intervenciones, los equipos y el material que pidió la clínica, con sus contraindicaciones, para documentar la técnica aplicada.

### Valoración y sesiones
- MEJ-08 (RHE-94) Como fisioterapeuta, quiero una valoración estructurada (antecedentes, anamnesis, banderas, exploración, escalas, plan con la CIF y objetivos SMART), para reemplazar el texto libre.
- MEJ-09 (RHE-95) Como fisioterapeuta, quiero marcar el dolor en un mapa corporal y ver su evolución por sesión, para comparar con la evaluación inicial.
  - El portal muestra solo las zonas y su intensidad.
- MEJ-10 (RHE-96) Como fisioterapeuta, quiero registrar las sesiones en formato SOAP desde la cita y reevaluar cada cierto número de sesiones, para medir el progreso frente a los objetivos.
- MEJ-11 (RHE-97) Como fisioterapeuta, quiero adjuntar exámenes complementarios (PDF, JPG o PNG) al historial, cifrados y sin metadatos, para tenerlos con la historia clínica.
- MEJ-19 (RHE-106) Como fisioterapeuta, quiero un catálogo CIE-10 de fisioterapia con las descripciones oficiales de la OPS, para elegir el diagnóstico correcto.

### Aseguradoras
- MEJ-17 (RHE-104) Como recepción, quiero registrar la aseguradora privada del paciente de una lista cerrada, para conocer su cobertura.
- MEJ-21 (RHE-108) Como fisioterapeuta, quiero imprimir la hoja de reembolso oficial en blanco de la aseguradora del paciente, para llenarla a mano.
  - Nada se llena ni se envía; el trámite del reembolso queda fuera del alcance.

### Tareas técnicas
- TEC-14 (RHE-57) Cobertura con JaCoCo (mínimo 70 % de líneas en el backend) y análisis estático en SonarQube Cloud en cada PR.
- TEC-16 (RHE-88) Envío de los correos de las cuentas por una API HTTP en producción (Brevo; Resend desde TEC-07), donde Render no permite SMTP.
- TEC-17 (RHE-92) Cancelación automática de las citas futuras de un fisioterapeuta desactivado y de un paciente que revocó su consentimiento o fue bloqueado.
- TEC-18 (RHE-100) Estándar de diseño (anchos por tipo de página, reflujo sin desplazamiento horizontal) y menú del usuario.

## PB-10 Mejoras de la clínica (Sprint 6)

Mejoras que pidió la clínica después de v0.7.0, cada una con su clave de Jira. Su detalle está en `CLAUDE.md`.

- MEJ-22 (RHE-111) Como paciente, quiero recibir un solo correo para aceptar mi consentimiento y crear mi acceso al portal, para no seguir dos enlaces distintos.
  - Desde el enlace leo, marco y creo la contraseña en tres pasos; si acepté con el código en el mostrador, el mismo enlace crea mi acceso.
  - Como miembro del personal, acepto las condiciones de uso y confidencialidad al activar mi cuenta o en mi próximo ingreso.
- MEJ-23 (RHE-112) Como fisioterapeuta, quiero buscar el diagnóstico en la CIE-10 completa, para registrar cualquier diagnóstico principal y no solo los más frecuentes.
  - El buscador ofrece primero los códigos frecuentes en fisioterapia, marcados "Frecuente", y acepta el código con o sin el punto (M54.5, M545) o con la X (G20X).
  - Solo puedo elegir códigos de diagnóstico principal; los de asterisco, de causa externa y U82–U85 no se ofrecen. Un tratamiento conserva el código que ya tenía.
- MEJ-24 (RHE-113) Como fisioterapeuta, quiero un resumen de IA que use también las valoraciones, el mapa del dolor y los objetivos, para preparar la atención con una visión completa del tratamiento.
  - El resumen tiene nueve secciones y, aparte, lo que el sistema calculó: EVA, asistencia, objetivos, reevaluación y alertas. Los resúmenes anteriores se siguen leyendo.
  - Al servicio de IA solo van datos codificados que el aviso de privacidad nombra, y puedo ver exactamente el texto antes de enviarlo.
  - Dado que la respuesta se corta, entonces la pestaña sigue esperando y muestra el resumen cuando está listo, sin pedirlo dos veces.

Tareas técnicas y de pruebas del sprint 6:

- TEC-07 (RHE-59) Despliegue en Render, con un entorno `pruebas` y otro `demostracion`.
- TEC-19 (RHE-109) Corrección de los problemas de seguridad y fiabilidad de SonarQube Cloud.
- TEC-20 (RHE-110) Imágenes de los exámenes procesadas dentro de la memoria del servidor.
- TEC-21 (RHE-114) IP de la auditoría que el cliente no puede falsear.
- PRU-01 (RHE-60) Pruebas de sistema con Playwright para los cuatro roles.
- PRU-02 (RHE-61) Regresión y corrección de los defectos encontrados.
