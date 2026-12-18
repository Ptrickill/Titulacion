# Aseguradoras privadas de Rehab Elite

Lista cerrada de aseguradoras y compañías de medicina prepagada que la recepción registra para un paciente con seguro de salud (MEJ-17, Jira RHE-104). Vive en el enum `patients.domain.HealthInsurer` (columna `patients.health_insurer_code`, migración `V26__patient_health_insurer.sql`) y en `frontend/src/app/shared/people/health-insurers.ts`; `HealthInsurerCatalogTests` comprueba que ambas listas tengan los mismos códigos, en el mismo orden y con las mismas etiquetas.

Corte: 14/12/2026, con los ajustes de Daniel en los comentarios de RHE-104.

## Lista

| Código | Se muestra como | Dato adicional |
|---|---|---|
| `CONFIAMED` | Confiamed | — |
| `BMI_IGUALAS` | BMI Igualas Médicas | **Tipo de plan obligatorio** (`health_plan_type`): `INDIVIDUAL` "Individual" o `CORPORATE` "Corporativo" |
| `ECUASANITAS` | Ecuasanitas | — |
| `INMEDICAL` | Inmedical | — |
| `SALUDSA` | Saludsa | — |
| `OTHER` | Otra (especifique) | **Texto obligatorio** de 2 a 60 caracteres (`health_insurer_other`) |

En la ficha, el expediente y la exportación se muestra el nombre; con BMI, con su plan ("BMI Igualas Médicas (Corporativo)"); con "Otra", el texto escrito.

## Motivo de la lista

- **Confiamed, BMI Igualas Médicas, Ecuasanitas e Inmedical:** tienen un formulario de reembolso oficial verificado, el que imprime la hoja de reembolso de MEJ-21 (Jira RHE-108; ver "Hojas de reembolso").
- **Saludsa:** gestiona el reembolso en línea, sin un formulario en papel.
- **Las demás** aseguradoras privadas se registran como "Otra (especifique)", con su nombre.

## Fuera de la lista

- **IESS, ISSFA e ISSPOL** (seguridad social pública): no son aseguradoras privadas.
- **Aseguradoras internacionales**: solo entran aseguradoras privadas que operan 100 % en Ecuador. Un paciente con una de ellas se registra como "Otra (especifique)".

## Reglas

- Se mantiene la pregunta "¿Tiene seguro de salud?" (Sí/No). Con **Sí**, la aseguradora es obligatoria; con **No**, la aseguradora, el plan y el texto van nulos (400 "Sin seguro de salud no se indica una aseguradora." si llegan).
- El tipo de plan solo se indica para BMI Igualas Médicas y el texto solo para "Otra"; cada regla responde 400 en su campo con su mensaje en español (`PatientInsurer`, `@ValidHealthInsurer`). La base lo respalda con `ck_patients_health_insurer`, `ck_patients_health_insurer_other` y `ck_patients_health_plan_type`.
- **Pacientes registrados antes de MEJ-17:** V26 no inventa datos. Los que tenían seguro quedan sin aseguradora y con "Datos por completar" hasta que la recepción la registre al editar su ficha.
- La ven la recepción (formulario, ficha y exportación de los datos personales) y el fisioterapeuta (expediente, solo el nombre). El portal, los reportes y el resumen de IA nunca la reciben.
- Una eliminación aceptada (MEJ-06) borra la aseguradora, el plan y el texto de "Otra", como el resto de los datos de admisión.

## Cambios

Una aseguradora nueva, o una que se retira, va en una migración nueva (el `CHECK` de `ck_patients_health_insurer`) y en las dos listas, con su motivo en este documento.

## Hojas de reembolso (MEJ-21, Jira RHE-108)

El fisioterapeuta imprime desde el expediente la hoja de reembolso oficial **en blanco** de la aseguradora del paciente, llena a mano la sección del médico tratante y se la entrega. La aplicación no llena ningún campo ni hace el trámite del reembolso.

Cada hoja se guarda **sin modificar** en `backend/src/main/resources/reimbursement-forms/`, tal como la publica la aseguradora; la aplicación la entrega con los mismos bytes. Daniel descargó los PDF desde el sitio oficial de cada aseguradora y verificó que fueran la versión vigente.

| Aseguradora y plan | Archivo | URL oficial | Descarga | Versión que figura en el documento | Comprobación |
|---|---|---|---|---|---|
| Confiamed | `confiamed.pdf` | <https://www.confiamed.com/wp-content/uploads/2026/01/Solicitud-de-reembolso-2023-ed.pdf> | 15/12/2026 | "Solicitud pago reembolsos"; no trae un número de versión impreso (archivo "Solicitud de reembolso 2023", creado el 07/07/2023). 2 páginas | Igual byte a byte a la URL el 15/12/2026 |
| BMI Igualas Médicas, plan Individual | `bmi-igualas-individual.pdf` | <https://www.bmicos.com/ecuador/wp-content/uploads/sites/9/2026/03/Formulario_de_Reembolsos_de_Gastos_Medicos_Individual-IgualasMedicas-EDITABLE-1-1.pdf> | 15/12/2026 | "Formulario de Reembolsos de Gastos Médicos Individual", registro de la Superintendencia de Compañías, Valores y Seguros N.º 53632 del 29/06/2021 (archivo de marzo de 2026). 1 página | Igual byte a byte a la URL el 15/12/2026 |
| BMI Igualas Médicas, plan Corporativo | `bmi-igualas-corporate.pdf` | <https://www.bmicos.com/ecuador/wp-content/uploads/sites/9/2025/05/Formulario_de_Reclamos_de_Gastos_Medicos_Corporativo-igualas-EDITABLE_15.10.2024-1.pdf> | 15/12/2026 | "Formulario de Reembolsos de Gastos Médicos Corporativo", versión V3_15_10_2024. 2 páginas | Igual byte a byte a la URL el 15/12/2026 |
| Ecuasanitas | `ecuasanitas.pdf` | <https://www.ecuasanitas.com/assets/files/SolicitudReembolso.pdf> | 15/12/2026 | "Formulario 4. Reclamación para gastos médicos", registro de la Superintendencia de Compañías, Valores y Seguros N.º 60798, oficio SCVS-IRCVSQ-DRS-2026-00038843-O del 26/02/2026. 2 páginas | No comparado con la URL el 15/12/2026; versión según el documento |
| Inmedical | `inmedical.pdf` | <https://inmedical.com.ec/wp-content/uploads/2025/04/form_reemb2025.pdf> | 15/12/2026 | "Formulario de reembolso"; no trae un número de versión impreso (archivo "form_reemb2025", del 22/04/2025). 1 página | Igual byte a byte a la URL el 15/12/2026 |

- **Saludsa** no tiene hoja: el expediente muestra "Esta aseguradora gestiona el reembolso en línea."
- **"Otra (especifique)"**: el expediente muestra "Formulario no disponible: el paciente lo solicita a su aseguradora."
- **Sin seguro**, o con seguro y la aseguradora aún por registrar: el expediente no muestra nada del reembolso.
- El anexo "Consentimiento Pagos a Terceros" de BMI (opcional, cuando el reembolso se paga a otra persona) no se incluye (ajuste de Daniel del 14/12/2026).
- Ninguno de los PDF está cifrado ni tiene contraseña, scripts ni archivos adjuntos (revisados con PDFBox el 15/12/2026).

**Actualizar una hoja:** cuando una aseguradora publique una versión nueva, se descarga desde su sitio oficial, se **reemplaza el archivo** con el mismo nombre (sin modificarlo) y se actualiza su fila en esta tabla (URL, fecha de descarga y versión). No hace falta una migración. Si falta un archivo de la lista, o no es un PDF, la aplicación no arranca (`ReimbursementFormCatalog`).
