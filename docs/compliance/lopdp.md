# Cumplimiento de la LOPDP

Matriz de cumplimiento de la Ley Orgánica de Protección de Datos Personales del Ecuador (LOPDP) en Rehab Elite (MEJ-06, Jira RHE-90). Para cada principio u obligación que aplica al sistema indica la medida que lo cumple y su evidencia: un archivo, una prueba o una captura.

> **Alcance.** Este documento describe lo que hace el sistema. No es una opinión legal. Los números de artículo, los plazos y las obligaciones marcados **a verificar** deben confirmarse con el texto vigente de la ley, su reglamento y la normativa sanitaria antes del despliegue. La sección [Responsabilidades de la clínica](#responsabilidades-de-la-clínica) lista lo que el sistema no puede cumplir por sí solo.

Las capturas están en `docs/screenshots/mej-06-lopdp/`. Las pruebas del backend están en `backend/src/test/java/ec/rehabelite/` y las del frontend junto a cada componente (`*.spec.ts`).

## Matriz de cumplimiento

### 1. Licitud y consentimiento

| Medida | Evidencia |
|---|---|
| **Registrar un paciente exige su consentimiento para el tratamiento de datos personales y de salud** (`DATA_PROCESSING`), porque registrar ya es tratar datos. La recepción lo marca en el paso de revisión, con el texto vigente a la vista. El consentimiento de comunicaciones por correo (`EMAIL_COMMUNICATIONS`) es opcional. | `PatientConsentIntegrationTests.registeringAPatientRequiresTheConsentToProcessTheDataForTheTextInForce`; `person-form-dialog.spec.ts`; captura `03` |
| Cada consentimiento guarda el tipo, la versión del texto, el medio (firma física o portal), la fecha, quién lo registró y su revocación (tabla `patient_consents`, V10). Nunca se borra. Hay un solo consentimiento vigente por paciente y tipo. | `V10__consents_and_data_subject_requests.sql`; `FlywayMigrationTests.v10KeepsOneOpenConsentPerTypeAndClosesRequestsWithAResponse` |
| **Sin consentimiento vigente no hay atención nueva:** ni historia clínica, ni tratamiento, ni sesión, ni acceso al portal (422 con mensaje claro). Los pacientes registrados antes de MEJ-06 quedan con "Consentimiento pendiente" y su ficha lo muestra. | `PatientConsentIntegrationTests.aPatientWithoutConsentGetsNoNewCareNorPortalUntilTheReceptionRecordsIt`; captura `04` |
| **Revocación:** revocar el tratamiento de datos desactiva el portal y bloquea la atención nueva; lo ya registrado se conserva. El paciente revoca las comunicaciones por correo en el portal; el tratamiento de datos lo revoca en recepción, porque le cierra el acceso. | `PatientConsentIntegrationTests.revokingTheDataConsentClosesThePortalAndBlocksNewCareButKeepsTheRecordReadable`; `PortalConsentIntegrationTests`; capturas `05` y `11` |
| Los textos del consentimiento y del aviso de privacidad están versionados en el repositorio (`backend/src/main/resources/legal/*.md`, marcados **BORRADOR**). Una versión nueva no invalida los consentimientos anteriores: la ficha muestra "Versión anterior" y el paciente puede aceptar la nueva en el portal. | `LegalTextCatalog`; `PatientConsentIntegrationTests.aConsentOfAnEarlierVersionStaysValidUntilTheNewOneReplacesIt` |
| Los correos de la cuenta del portal (activación, restablecimiento, confirmación y aviso de cambio de correo) son necesarios para la cuenta y se envían siempre. Las comunicaciones no esenciales, ninguna por ahora, solo se envían con `EMAIL_COMMUNICATIONS` (`MailConsentPolicy`). | `MailDispatcherTests`; `PatientConsentIntegrationTests.portalAccessNeedsOnlyTheDataConsentAndItsAccountEmailsAlwaysLeave` |

### 2. Transparencia: aviso de privacidad

| Medida | Evidencia |
|---|---|
| Página pública `/privacy-notice` con la versión vigente del aviso, enlazada desde el inicio de sesión y desde el portal del paciente. `GET /api/legal/privacy-notice` no pide sesión. | `RoleAccessIntegrationTests.thePrivacyNoticeIsPublicAndTheConsentTextsNeedASession`; `privacy-notice-page.spec.ts`; `login.spec.ts`; capturas `01`, `02` y `11` |

### 3. Finalidad

| Medida | Evidencia |
|---|---|
| Los datos se usan para la atención fisioterapéutica, el seguimiento del tratamiento y la gestión de la clínica, como dice el aviso. No hay usos secundarios: ni publicidad ni perfiles. El correo del paciente solo se usa para su cuenta mientras no acepte comunicaciones. | `legal/privacy-notice.md`; `MailDispatcher` |

### 4. Minimización y proporcionalidad

| Medida | Evidencia |
|---|---|
| Cada rol ve solo lo que necesita (HU-04, MEJ-05). La recepción no ve datos clínicos. Los reportes de la dirección no llevan cédula ni datos de contacto. La vista de asignaciones no lleva diagnóstico. | `RoleAccessIntegrationTests`; `OperationsIntegrationTests`; `ReportTreatmentsIntegrationTests` |
| La exportación de la recepción incluye datos personales, consentimientos y solicitudes, nunca datos clínicos. La exportación clínica la hace el fisioterapeuta e identifica al paciente sin sus datos de contacto. | `PatientDataExportIntegrationTests`; `ClinicalRecordExportIntegrationTests` |
| La dirección solo ve el nombre y la cédula del paciente en una solicitud de eliminación, para confirmarla. | `DataSubjectRequestIntegrationTests`; captura `07` |
| **Resúmenes de IA (HU-16):** a Anthropic solo se envían datos codificados del tratamiento: diagnóstico CIE-10, estado, severidad, EVA inicial, sesiones planificadas, frecuencia, intervenciones del plan, objetivos de las plantillas y, por sesión, su número, el día relativo al inicio ("día 15 del tratamiento"), el estado, la EVA y los detalles SOAP de los catálogos. **Nunca** se envían nombres, cédula, número de historia, fechas, contacto, textos libres (observaciones, indicaciones, notas, motivo de consulta), la evolución interna de la sesión, banderas amarillas ni archivos. El fisioterapeuta ve antes, en "Ver datos que se enviarán", exactamente el texto que se enviaría. Cada envío audita `EXPORT Treatment`. | `SummaryInputTests`; `AiSummaryIntegrationTests`; `LogPrivacyIntegrationTests`; `SessionsPublicApiPrivacyTests` |
| El resumen generado es una sugerencia: queda "Pendiente de validación" hasta que un fisioterapeuta lo revise (HU-17), no emite diagnósticos y se guarda cifrado (`ai_summaries.generated_content`). | `ClinicalDataEncryptionIntegrationTests` |
| **Revisión humana (HU-17):** solo quien generó el resumen lo valida, tal cual o editado, y solo el validado se anexa a la historia clínica y a su exportación, con quién lo generó, quién lo validó y si se editó; el texto final también se guarda cifrado (`ai_summaries.final_content`). Un resumen descartado (por su autor o por el responsable del tratamiento, con un motivo codificado) nunca vuelve a mostrarse: queda solo en la auditoría (`STATUS_CHANGE AiSummary`). El portal y los reportes nunca leen resúmenes. | `AiSummaryReviewIntegrationTests`; `ClinicalAuditIntegrationTests.reviewingAnAiSummaryIsAuditedAsAStatusChangeAndAStrangerAsAccessDenied` |

### 5. Datos sensibles de salud

| Medida | Evidencia |
|---|---|
| **Los textos clínicos libres se guardan cifrados con AES-256-GCM:** historia clínica, motivos y planes de tratamiento, motivos de cambio de estado, sesiones y resúmenes de IA. También se cifran las tablas `_aud` de Envers. La clave viene de `CLINICAL_DATA_KEY`; sin ella la aplicación no arranca. | `ClinicalDataEncryptionIntegrationTests`; `ClinicalDataCipherTests`; `SecurityPropertiesTests`; `docs/deployment/cifrado.md` |
| La migración V11 cifra los datos existentes. | `FlywayMigrationTests.v11EncryptsTheExistingClinicalTextOfADatabaseAtV9` |
| Solo el fisioterapeuta accede a la historia clínica. Toda lectura o cambio de datos clínicos queda en la auditoría (HU-18). | `ClinicalAuditIntegrationTests` |
| **Valoración estructurada (MEJ-08, V15):** la valoración se registra casi entera con catálogos (chips, selectores, deslizadores y tablas), así que guarda menos texto libre. Los pocos textos cortos que quedan se cifran igual: detalle de alergias y nota de los antecedentes, el "otro" de enfermedades y factores del dolor, cirugías, nombre y dosis de la medicación, mecanismo "otro" y expectativas de la anamnesis, notas de postura y de palpación, nota de la CIF y descripción de los objetivos (`ClinicalTextColumns.MEJ_08`, también en sus tablas `_aud`). Cada entidad nueva tiene versiones en Envers. | `ClinicalDataEncryptionIntegrationTests`; `FlywayMigrationTests.v15KeepsTheFreeTextOfTheExistingRecordsAndAddsTheStructuredAssessment` |
| La valoración la lee y la edita **solo el fisioterapeuta**; la recepción, la dirección y el portal reciben 403 (`ACCESS_DENIED`). Cada lectura audita `READ Treatment` y cada parte guardada su propia entidad (`ClinicalBackground`, `Anamnesis`, `Assessment`, `TreatmentPlan`, `TreatmentGoal`, `ProcedureConsent`). Ningún dato existente se pierde: los textos anteriores a MEJ-08 se muestran como "Notas del registro anterior", de solo lectura. | `StructuredAssessmentIntegrationTests`; `ClinicalAuditIntegrationTests.theStructuredAssessmentIsAuditedByPart`; `RoleAccessIntegrationTests` |
| **Las banderas amarillas** (factores psicosociales) son de uso interno del fisioterapeuta: no salen en el portal ni en la exportación de la recepción, y en la exportación clínica van con la etiqueta "Uso interno del fisioterapeuta". | `StructuredAssessmentIntegrationTests.theExportOfTheRecordHasTheAssessmentAndMarksTheYellowFlags` |
| Sin consentimiento vigente para el tratamiento de datos, o con el paciente bloqueado, la valoración queda de solo lectura con el motivo. | `StructuredAssessmentIntegrationTests.anInactiveTreatmentOrAPatientWithoutConsentIsReadOnly` |
| Los logs de la valoración solo llevan ids y códigos. | `LogPrivacyIntegrationTests` |
| **Mapa corporal del dolor (MEJ-09, V16):** el mapa de la valoración inicial y el de cada sesión guardan, por zona, el código de la zona, la intensidad (EVA), los tipos de dolor, si es constante o intermitente, superficial o profundo, y la zona hacia la que irradia. **Estos códigos no se cifran**, a diferencia del texto libre, por tres motivos: (1) son valores de catálogos cerrados en el código (`BodyZone` y `PainZone`), sin texto libre, así que no pueden llevar un nombre, una cédula ni una nota; (2) cifrarlos impediría consultarlos y agruparlos en SQL (la regla del proyecto prohíbe filtrar u ordenar por una columna cifrada), y MEJ-11 enlaza un examen con una zona; (3) siguen protegidos como dato de salud por las demás medidas: solo los lee el fisioterapeuta (403 para la recepción y la dirección), cada lectura y cada cambio se auditan, Envers guarda sus versiones (`assessment_pain_zones_aud`, `therapy_session_pain_zones_aud`) y las copias de la base quedan bajo el contrato con el proveedor (**a verificar**: si el PostgreSQL de Render cifra en reposo). El campo anterior "Zona del dolor" (texto libre, cifrado) se conserva como nota del registro anterior. | `BodyChartIntegrationTests.theInitialAssessmentRecordsItsPainMapAndStartsTheAssessment`; `FlywayMigrationTests.v16AddsThePainMapsWithoutChangingTheExistingRows` |
| **El portal ve una versión simplificada del mapa:** solo la etiqueta, la fecha y, por zona, el código y la intensidad (los colores). Nunca los tipos de dolor ni la irradiación. Cada consulta se audita como `READ Treatment`; un tratamiento de otro paciente responde 403. | `BodyChartIntegrationTests.thePortalSeesOnlyTheZonesAndTheirIntensity` |
| La lectura del mapa y su evolución audita `READ Treatment`; guardar el mapa de la valoración audita `CREATE` o `UPDATE Assessment`, y el de una sesión, la corrección de la sesión (`UPDATE TherapySession`). Los logs llevan solo ids y el número de mapas. | `ClinicalAuditIntegrationTests.theBodyChartIsAuditedAsPartOfTheAssessmentAndAsARead`; `LogPrivacyIntegrationTests` |
| **Sesiones SOAP (MEJ-10, V17):** la sesión guarda además la comparación con la anterior, la tolerancia, las mediciones clave, las intervenciones aplicadas con su duración y los ejercicios para casa con su dosis. Son **códigos y números de catálogos cerrados**, sin texto libre, así que no se cifran (el mismo criterio que los códigos de zona de MEJ-09); el único texto nuevo posible ("Otras actividades") es la columna `activities_performed` de siempre, que sigue cifrada. Envers guarda sus versiones (`therapy_session_measurements_aud`, `_interventions_aud`, `_home_exercises_aud`). | `SoapSessionIntegrationTests`; `FlywayMigrationTests.v17AddsTheSoapDetailsWithoutChangingTheExistingRows` |
| **Flujo de admisión (MEJ-13, V18):** la recepción ve en el Registro de Pacientes y en el asistente de citas **solo el nombre** del especialista del paciente (el responsable de su tratamiento o el fisioterapeuta de su evaluación inicial), nunca el diagnóstico, el estado clínico ni otro dato del tratamiento. La asignación (`assigned_specialists`) guarda solo ids del paciente, del registro del personal, de su cuenta y de la cita. Un tratamiento "En valoración" no aparece en el portal ni en los reportes de la dirección, y uno abandonado durante la valoración se muestra "Sin diagnóstico (valoración no completada)". | `AssignedSpecialistIntegrationTests.theRegistryShowsOnlyTheNameOfTheSpecialist`; `AdmissionFlowIntegrationTests`; `FlywayMigrationTests.v18AddsTheAssessmentStatusAndAssignsTheSpecialistsOfTheInitialAssessments` |
| **El portal ve de la sesión SOAP solo lo que es para el paciente (D66):** los ejercicios para casa con su dosis y, en "Actividades realizadas", los nombres de las intervenciones aplicadas. Nunca la comparación, la tolerancia, las mediciones ni la duración, además de las observaciones clínicas y la evolución de siempre. Cada sesión del portal tiene exactamente diez propiedades. | `SoapSessionIntegrationTests.thePortalSeesTheExercisesAndTheInterventionsButNeverTheOtherSoapDetails`; `PortalSessionsIntegrationTests` |
| **Sesión desde la cita (D61):** solo el fisioterapeuta de la cita registra su sesión (otro recibe 403, auditado como `ACCESS_DENIED`), solo para el paciente de la cita, y la cita pasa a atendida (`STATUS_CHANGE Appointment`). "Mi agenda" solo recibe el id de la sesión, nunca su contenido. | `SoapSessionIntegrationTests.anAppointmentOfAnotherPhysiotherapistIsForbiddenAndAudited` |
| **Exámenes complementarios adjuntos (MEJ-11, V19):** el fisioterapeuta registra cada examen (tipo, fecha, zona del cuerpo opcional y hallazgos) y le adjunta sus archivos (PDF, JPG o PNG, hasta 8 MB y 10 por examen). **Los hallazgos y el nombre original del archivo se cifran** (`ClinicalTextColumns.MEJ_11`) y **el contenido de cada archivo se guarda cifrado con AES-256-GCM en la base**, con la misma clave que los textos clínicos: nunca va al disco del servidor ni a un servicio externo (D67). Envers guarda las versiones del examen (`exams_aud`). | `ExamIntegrationTests.aJpegIsStoredEncryptedWithoutItsMetadataAndEachViewOrDownloadIsAudited`; `ClinicalDataEncryptionIntegrationTests`; `FlywayMigrationTests.v19AddsTheExamsAndTheirFilesWithoutChangingTheExistingRows`; `docs/deployment/cifrado.md` |
| **Minimización de los archivos (D69):** antes de guardarlo, la aplicación comprueba el tipo real por su contenido (no por la extensión que dice), rechaza un PDF cifrado o con contraseña y **quita los metadatos**: EXIF (con la ubicación GPS y el equipo), comentarios y textos de las imágenes, y la información del documento y el XMP del PDF. Las imágenes de más de 2000 px se reducen. El archivo se descarga siempre como `examen-<id>-<n>.<ext>`, nunca con su nombre original, que puede llevar datos del paciente. | `ExamFileProcessorTests`; `ExamIntegrationTests.imagesAreReducedAndPdfsLoseTheirMetadata`; `ExamIntegrationTests.aFakeTypeAnEncryptedPdfOrATooLargeFileIsRefusedAndNothingIsStored` |
| Solo el fisioterapeuta lee, registra y adjunta exámenes; la recepción, la dirección y el portal reciben 403 (`ACCESS_DENIED`). La lista audita `READ Exam` por cada examen, ver un archivo audita `READ ExamFile` y descargarlo `EXPORT ExamFile`. Las respuestas de los archivos llevan `Cache-Control: no-store`, `X-Content-Type-Options: nosniff` y una CSP `sandbox`. **Ningún examen ni archivo se borra** (D70). Sin consentimiento vigente o con el paciente bloqueado, los exámenes quedan de solo lectura. La exportación de la historia clínica lista los exámenes, sin los archivos (D72). La dirección solo ve cuánto ocupan los archivos en total, nunca su contenido ni a qué paciente pertenecen. | `ClinicalAuditIntegrationTests.examsAreAuditedByExamAndTheirFilesAsReadToViewAndExportToDownload`; `RoleAccessIntegrationTests`; `LogPrivacyIntegrationTests` |
| **Equipos y su agenda (MEJ-12, V20):** el equipo no es un dato clínico: sus tablas (`equipment_units`, `equipment_maintenance_blocks`, `equipment_reservations`) guardan solo el equipo, ids de la cita y del registro del personal, fechas y horas, y el motivo del mantenimiento (operativo, nunca clínico). **La ocupación que ven la recepción, los fisioterapeutas y la dirección nunca lleva al paciente**: solo la hora, el equipo y el nombre del fisioterapeuta. El aviso de contraindicaciones lo ve solo el fisioterapeuta de la cita (otro recibe 403, auditado), y leerlo audita `READ ClinicalRecord`; confirmar el aviso guarda quién y cuándo, y audita `CREATE ContraindicationOverride`. El uso de los equipos de la dirección cuenta minutos por equipo, sin pacientes. Ninguna reserva ni mantenimiento se borra: se liberan o se cancelan, con su motivo. | `EquipmentIntegrationTests.theOccupancyShowsThePhysiotherapistButNeverThePatient`; `EquipmentIntegrationTests.theReservationWarnsAboutTheContraindicationsAndKeepsTheConfirmation`; `ClinicalAuditIntegrationTests.theEquipmentOptionsAreAuditedAsReadOfTheClinicalRecordAndTheReservationByReservation`; `FlywayMigrationTests.v20AddsTheEquipmentWithoutChangingTheExistingRows` |
| **Reevaluaciones e "Inicio" (D65):** la reevaluación audita `CREATE Assessment` y `UPDATE TreatmentGoal` por cada objetivo confirmado; la comparación, `READ Treatment`. "Inicio" lista las reevaluaciones pendientes y las banderas rojas **solo de los tratamientos activos de los que el fisioterapeuta es el responsable vigente**, y audita `READ Treatment` por cada uno en un solo `INSERT`. Las banderas amarillas no salen en "Inicio". | `ReassessmentIntegrationTests`; `ClinicalAuditIntegrationTests.theReassessmentIsAuditedAsAnAssessmentAndItsComparisonAsARead` |

### 6. Seguridad e integridad

| Medida | Evidencia |
|---|---|
| Contraseñas con BCrypt, bloqueo tras 5 intentos fallidos, JWT con expiración, cuentas desactivables y enlaces de un solo uso (HU-01, HU-03, MEJ-01). | `AuthControllerIntegrationTests`; `AccountActivationIntegrationTests` |
| **Cierre de sesión por inactividad:** tras 15 minutos sin actividad (`app.session.idle-timeout`), con aviso 2 minutos antes ("Seguir conectado"). El límite máximo sigue siendo la expiración del JWT. | `idle-session.spec.ts`; `app-shell.spec.ts`; `AuthControllerIntegrationTests`; captura `12` |
| **Cabeceras de seguridad** en todas las respuestas del backend: `Content-Security-Policy`, `X-Content-Type-Options`, `X-Frame-Options`, `Referrer-Policy` y `Permissions-Policy`. `Strict-Transport-Security` solo va por HTTPS. El frontend de producción lleva su CSP en una etiqueta `<meta>`, verificada en el navegador sin violaciones. | `SecurityHeadersIntegrationTests`; `frontend/src/index.prod.html` |
| `audit_logs` es de solo inserción (trigger) y registra usuario, acción, entidad, fecha e IP. Los 403 quedan como `ACCESS_DENIED`. | `AuditLogAppendOnlyIntegrationTests`; `RoleAccessIntegrationTests` |

### 7. Confidencialidad

| Medida | Evidencia |
|---|---|
| **Los logs nunca llevan** nombres, cédulas, correos, teléfonos ni textos clínicos: solo ids y códigos. Una prueba recorre los flujos principales y busca cada valor sintético en la salida. | `LogPrivacyIntegrationTests` |
| Los archivos exportados se envían con `Cache-Control: no-store`. La auditoría guarda solo metadatos, nunca los correos ni los tokens. | `PatientDataExportIntegrationTests`; `ClinicalRecordExportIntegrationTests`; `EmailChangeIntegrationTests` |

### 8. Derechos del titular

| Medida | Evidencia |
|---|---|
| **Registro de solicitudes** (acceso, rectificación, actualización, oposición, eliminación y portabilidad) en la ficha del paciente: fecha de recepción, estado, respuesta, fecha límite y días transcurridos. Cada cambio queda auditado. | `DataSubjectRequestIntegrationTests`; `data-requests-panel.spec.ts`; captura `05` |
| **Plazo de respuesta:** `app.compliance.request-response-days = 15` días calendario desde la recepción (**a verificar**: confirmar el plazo y si se cuenta en días hábiles). | `application.yml` |
| **Acceso y portabilidad:** la recepción exporta los datos personales, los consentimientos y las solicitudes. El fisioterapeuta exporta la historia clínica completa. Ambos en PDF y JSON, y cada descarga se audita como `EXPORT`. | `PatientDataExportIntegrationTests`; `ClinicalRecordExportIntegrationTests`; capturas `06` y `10` |
| **Rectificación y actualización:** la recepción edita los datos personales (HU-06), y la edición queda auditada. | `PatientUpdateIntegrationTests` |
| **Eliminación:** la recepción registra la solicitud y solo la dirección operativa la acepta, escribiendo la cédula del paciente. Aceptarla bloquea al paciente, borra su correo, teléfono y dirección y, desde el ajuste entregado con MEJ-07 (migración V13), también su ocupación, nivel de instrucción, seguro de salud, autoidentificación étnica y religión, revoca sus consentimientos, desactiva y anonimiza su cuenta del portal y, desde TEC-17, cancela sus citas que aún no empiezan. Se conservan los nombres, la cédula, el número de historia, la fecha de nacimiento, el sexo, la fecha de ingreso y la historia clínica (ver conservación). Es irreversible. | `DataSubjectRequestIntegrationTests.theReceptionNeverAcceptsAnErasureAndTheDirectorConfirmsItWithTheNationalId`; `erasure-dialog.spec.ts`; capturas `07`, `08` y `09` |
| **Citas de quien ya no puede recibir atención (TEC-17):** al revocar el consentimiento del tratamiento de datos o al aceptar una eliminación, el sistema cancela en la misma transacción las citas agendadas del paciente que aún no empiezan (motivos `CONSENT_REVOKED` y `PATIENT_BLOCKED`), para que la agenda no siga mostrando ni usando sus datos para una atención que ya no puede recibir. Lo mismo ocurre con las citas de un fisioterapeuta desactivado (`PHYSIOTHERAPIST_INACTIVE`). Antes de confirmar, la interfaz dice cuántas citas se cancelarán; cada cancelación queda auditada (`STATUS_CHANGE Appointment`) y los logs solo registran el número de citas y el motivo. La recepción ve las canceladas en "Canceladas por el sistema", con el nombre del paciente y del fisioterapeuta, nunca datos clínicos. | `OrphanAppointmentsIntegrationTests`; `LogPrivacyIntegrationTests`; `patient-consents-panel.spec.ts`; `erasure-dialog.spec.ts`; capturas `docs/screenshots/tec-17-orphan-appointments` |

### 9. Conservación

| Medida | Evidencia |
|---|---|
| **La historia clínica nunca se borra:** los tratamientos cambian de estado, las cuentas se desactivan y una eliminación aceptada bloquea al paciente sin borrar su historia, que el fisioterapeuta sigue leyendo. El plazo de conservación lo fija la normativa sanitaria del MSP (**a verificar**). | CLAUDE.md, regla de datos 4; `DataSubjectRequestIntegrationTests` |
| De un paciente bloqueado solo quedan los datos que identifican su historia clínica (nombres, cédula, número de historia, fecha de nacimiento, sexo y fecha de ingreso). Su ocupación, nivel de instrucción, seguro de salud, autoidentificación étnica y religión se borran junto con el contacto (ajuste entregado con MEJ-07; V13 vuelve opcionales esas columnas, que el registro y la edición siguen exigiendo). La ficha, el expediente y la exportación los muestran como "Sin dato" o "—". | `Patient.blockAndClearPersonalData`; `DataSubjectRequestIntegrationTests.theReceptionNeverAcceptsAnErasureAndTheDirectorConfirmsItWithTheNationalId` |

### 10. Transferencia internacional

| Medida | Evidencia |
|---|---|
| El sistema envía datos a encargados del tratamiento que pueden estar fuera del Ecuador: el alojamiento en Render (backend y base de datos), los correos de la cuenta por Brevo (destinatario, nombre y enlace) y, desde HU-16, Anthropic para los resúmenes de IA (solo los datos codificados de la sección 4, sin identificar al paciente; el plazo de retención de Anthropic y su uso para entrenamiento según el contrato comercial, **a verificar**). Sin `ANTHROPIC_API_KEY` no sale nada: el asistente se muestra como no disponible. El sistema no puede garantizar las condiciones de esas transferencias: ver responsabilidades de la clínica (**a verificar**: requisitos de la LOPDP para la transferencia internacional). | `docs/deployment/correo.md`; `docs/deployment/base-de-datos.md` |

### 11. Notificación de vulneraciones

| Medida | Evidencia |
|---|---|
| La auditoría (`audit_logs`, accesos denegados, exportaciones) y los logs sin datos personales permiten reconstruir qué pasó y qué datos se vieron afectados. El procedimiento y los plazos de notificación a la autoridad y a los titulares son de la clínica (**a verificar**). | `AuditLogControllerIntegrationTests` |

## Responsabilidades de la clínica

Lo que el sistema no puede cumplir por sí solo:

1. **Delegado de protección de datos:** designarlo si la ley lo exige para el tratamiento de datos de salud (**a verificar**) y publicar su contacto en el aviso de privacidad.
2. **Textos legales:** redactar las versiones definitivas del aviso de privacidad y de los consentimientos, que reemplazan los BORRADOR de `backend/src/main/resources/legal/`, y subir su versión en la cabecera de cada archivo.
3. **Procedimiento de notificación de vulneraciones:** quién detecta, quién decide, a quién se notifica (autoridad de protección de datos y titulares) y en qué plazo (**a verificar**). El sistema aporta la auditoría.
4. **Contratos con los encargados del tratamiento:** Render (alojamiento y base de datos), Brevo (correo) y Anthropic (resúmenes de IA, HU-16). Cada contrato debe cubrir la confidencialidad, la seguridad, la transferencia internacional y la devolución o eliminación de los datos al terminar (**a verificar**).
5. **Custodia de la clave de cifrado:** conservar `CLINICAL_DATA_KEY` y sus anteriores fuera del servidor, con acceso restringido. Si se pierde, los textos clínicos quedan ilegibles (`docs/deployment/cifrado.md`).
6. **Plazos:** confirmar el plazo de respuesta a las solicitudes del titular (hoy 15 días) y el de conservación de la historia clínica.
7. **Registro de actividades de tratamiento** y evaluación de impacto, si la ley los exige para datos de salud (**a verificar**).
8. **Cabeceras en el hosting (TEC-07):** al desplegar el frontend, el servidor estático debe enviar la CSP como cabecera, junto con `frame-ancestors 'none'`, que no vale en una etiqueta `<meta>`.
9. **Capacitación** del personal en el manejo de datos de salud y en el registro de los consentimientos firmados.

## Catálogos de terceros

| Catálogo | Titular y licencia | Uso |
|---|---|---|
| **CIF** (Clasificación Internacional del Funcionamiento, de la Discapacidad y de la Salud), 29 categorías en `PlanCatalog.IcfItem` (MEJ-08) | © Organización Mundial de la Salud, 2001. Licencia **CC BY-NC-SA 3.0 IGO**. | Académico, no comercial, con atribución. Un uso comercial del sistema requiere revisar la licencia con la OMS. |
| CIE-10 (`icd10_diagnoses`) | Organización Mundial de la Salud | Catálogo de diagnósticos (HU-07) |
| Silueta del mapa corporal (MEJ-09) | Propia del proyecto: polígonos dibujados para Rehab Elite (`frontend/src/app/shared/body-chart/body-zones.ts`), sin figuras de terceros. | Libre dentro del proyecto. |
| Plantillas de ejercicios para casa (MEJ-10) | Propias del proyecto: nombres genéricos en `PlanCatalog.HomeExercise`, sin textos, imágenes ni protocolos de terceros. | Libre dentro del proyecto; validación clínica en `docs/clinical/validacion-clinica.md`. |
| Escalas funcionales (Oswestry, NDI, QuickDASH, LEFS, Lysholm) | Sus autores | El sistema solo guarda el nombre, el rango y el puntaje; **nunca reproduce los cuestionarios**. Fuentes de las bandas en `docs/clinical/validacion-clinica.md`. |

## Capturas de MEJ-06

| Captura | Qué muestra |
|---|---|
| `01` | Inicio de sesión con el enlace al aviso de privacidad |
| `02` | Aviso de privacidad público |
| `03` | Registro de un paciente: consentimientos en el paso de revisión |
| `04` | Ficha de un paciente con "Consentimiento pendiente" |
| `05` | Consentimientos y solicitudes del titular en la ficha |
| `06` | "Exportar datos" de la recepción |
| `07`, `08` | Solicitudes de eliminación de la dirección y su confirmación con la cédula |
| `09` | Ficha de un paciente bloqueado |
| `10` | "Exportar historia clínica" del fisioterapeuta |
| `11` | "Mis consentimientos" en el portal del paciente |
| `12` | Aviso de cierre por inactividad |
| `21`–`26` | Las mismas pantallas a 390 px |
