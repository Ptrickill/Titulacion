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

- **Confiamed, BMI Igualas Médicas, Ecuasanitas e Inmedical:** tienen un formulario de reembolso oficial verificado, el que usará la hoja de reembolso de MEJ-21 (Jira RHE-108).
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
