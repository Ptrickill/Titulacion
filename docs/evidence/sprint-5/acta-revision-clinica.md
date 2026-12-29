# Acta de revisión del sprint 5

| | |
|---|---|
| **Proyecto** | Sistema Web de Gestión Clínica y Seguimiento Terapéutico para la clínica Rehab Elite |
| **Fecha de la revisión** | sábado 19 de diciembre de 2026 |
| **Participantes** | Juan Diego Monta Salazar, dueño y director de fisioterapia de Rehab Elite; Daniel Díaz y José Luis Carvajal Sandoval, integrantes del equipo del proyecto |
| **Periodo del sprint** | del 23 de noviembre al 20 de diciembre de 2026 |
| **Versión revisada** | v0.7.0 |

## Antecedentes

Desde el inicio del sprint 5, el director de fisioterapia formula recomendaciones sobre el control administrativo y el trabajo clínico del fisioterapeuta. Cada recomendación se registra en Jira como una mejora (MEJ) o una tarea técnica (TEC), se implementa en su propia rama y se integra mediante un pull request con las pruebas automatizadas en verde.

## Alcance entregado

El sprint cierra 27 elementos. En el control administrativo, la recepción activa las cuentas por correo (MEJ-01) y registra a pacientes y personal en un solo formulario (MEJ-02, MEJ-03, MEJ-14), que acepta pasaporte (MEJ-15) y la aseguradora privada del paciente (MEJ-17). La recepción y la dirección operativa tienen funciones separadas (MEJ-05). La dirección gestiona horarios y asignaciones (MEJ-04) y la recepción agenda las citas (MEJ-07, MEJ-13). El sistema cumple la LOPDP con consentimientos que el paciente otorga mediante un código enviado a su correo (MEJ-06, MEJ-16), y cada persona completa sus propios datos al activar su cuenta (MEJ-20). En el panel del fisioterapeuta están la valoración estructurada (MEJ-08), el mapa corporal del dolor (MEJ-09), las sesiones en formato SOAP con reevaluaciones (MEJ-10), los exámenes adjuntos (MEJ-11), el catálogo y la reserva de equipos (MEJ-12, MEJ-18), el catálogo CIE-10 ampliado (MEJ-19) y la hoja de reembolso de la aseguradora (MEJ-21). También se entregan los resúmenes de sesiones con IA y su validación por el fisioterapeuta (HU-16, HU-17). Las tareas técnicas cubren el análisis de calidad con SonarQube y JaCoCo (TEC-14), el envío de correos por API (TEC-16), la cancelación de citas huérfanas (TEC-17) y el estándar de diseño de las vistas (TEC-18).

## Demostración

El equipo recorre con el director los flujos de la recepción, de la dirección operativa, del fisioterapeuta y del paciente sobre la versión v0.7.0.

## Observaciones del director

El director indica que el sistema se encuentra en condiciones óptimas para comenzar a utilizarlo en la clínica y expresa su conformidad con lo entregado.

## Acuerdos

1. Se acepta el incremento del sprint 5 y se publica la versión v0.7.0.
2. El sprint 6 despliega el sistema en Render (TEC-07) y ejecuta las pruebas de sistema con Playwright.
3. La prueba de aceptación formal con la clínica y el cuestionario SUS se realizan en el sprint 8 (PRU-07).

## Firmas

- Juan Diego Monta Salazar, Director de fisioterapia
- Daniel Díaz, Integrante del equipo
- José Luis Carvajal Sandoval, Integrante del equipo

---

# Retrospectiva del sprint 5

## Lo que funciona

Cada mejora pasa por un plan aprobado antes de programarse y se entrega en una rama y un pull request propios, lo que permite revisar los cambios uno por uno. La integración continua corre las pruebas en cada pull request y el sprint cierra con 1483 pruebas del backend, con 95,7 % de cobertura, y 790 del frontend, con 92,8 %. Además, las recomendaciones del director llegan directamente al backlog.

## Lo que se mejora

El alcance crece durante el sprint con las mejoras MEJ-14 a MEJ-21, lo que extiende el cierre del 13 al 20 de diciembre. SonarQube aprueba el quality gate del código nuevo, pero el código anterior conserva 17 problemas de seguridad y 15 de confiabilidad. El diagrama de trabajo pendiente llega a cero el 8 de diciembre porque las mejoras registradas después de esa fecha no tienen puntos de historia; desde el sprint 6, cada tarea se estima al crearse.

## Acciones para el sprint 6

1. Registrar en un sprint futuro las mejoras nuevas que surjan, sin ampliar el sprint en curso.
2. Corregir los problemas de seguridad y confiabilidad de SonarQube antes del despliegue.
