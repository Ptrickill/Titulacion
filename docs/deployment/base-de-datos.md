# Base de datos de producción (Render)

Requisitos de la base PostgreSQL 16 donde se desplegará Rehab Elite (TEC-07, sprint 6). El envío de los correos en producción está en [correo.md](correo.md).

## Extensiones

Las migraciones de Flyway crean estas extensiones con `CREATE EXTENSION IF NOT EXISTS`. El usuario de la aplicación debe poder crearlas, o deben existir antes de la primera migración.

| Extensión | Migración | Para qué |
|---|---|---|
| `pg_trgm` | V1 | Índice trigram de la búsqueda de pacientes por nombre (`ix_patients_full_name_trgm`). |
| `unaccent` | V1 | `normalize_text(text)`: búsqueda sin tildes. |
| `btree_gist` | V8 (MEJ-04) | Restricción `ex_staff_schedule_slots_overlap`: dos franjas del mismo día de un fisioterapeuta no se superponen. Combina la igualdad de columnas simples con la superposición de rangos de horas en un índice GiST. |

**Pendiente de verificar en el sprint 6:** que la base de Render permita `btree_gist`. Es una extensión de confianza (*trusted*) desde PostgreSQL 13, así que el dueño de la base puede crearla sin ser superusuario, y Render la incluye entre sus extensiones disponibles. Si no se pudiera crear, V8 falla y la aplicación no arranca: habría que crearla desde el panel o la consola de Render antes del despliegue.

Comprobación rápida, conectado a la base de Render:

```sql
SELECT name, default_version, installed_version
FROM pg_available_extensions
WHERE name IN ('pg_trgm', 'unaccent', 'btree_gist');
```

Las tres deben aparecer; después de la primera migración, `installed_version` no debe ser nulo.

## Espacio de los exámenes adjuntos (MEJ-11)

Los archivos de los exámenes complementarios se guardan **cifrados dentro de la base** (`exam_files.content`), no en un disco ni en un servicio de archivos: así se respaldan junto con la historia clínica y nunca salen de la base (D67). Eso hace que la base crezca con cada archivo.

- **Plan gratuito de Render:** la base PostgreSQL gratuita tiene **1 GB** de almacenamiento (**a verificar** al desplegar en el sprint 6: el límite y la vigencia del plan gratuito pueden cambiar).
- **Presupuesto de los archivos:** `app.exams.storage-budget` = **800 MB** (`application.yml`), para dejar espacio al resto de las tablas, a los índices y a las tablas `_aud`.
- **Alerta:** al llegar al **80 %** del presupuesto (`app.exams.storage-alert-percent`), la dirección operativa ve en "Reportes" la tarjeta "Almacenamiento de exámenes" en estado de alerta: "Se alcanzó el N % del presupuesto. Coordine ampliar el plan de la base de datos antes de llenarla.". La tarjeta usa `GET /api/operations/exam-storage`, que mide `pg_total_relation_size('exam_files')` (la tabla, su TOAST y sus índices) y el número de archivos; no lee ningún contenido.
- **Qué limita el crecimiento:** cada archivo admite hasta 8 MB (`app.exams.max-file-size`), un examen hasta 10 archivos, y las imágenes se reducen a 2000 px en su lado mayor con calidad JPEG 0,85 antes de guardarlas.
- **Al acercarse al límite:** pasar a un plan de pago de PostgreSQL en Render (con más almacenamiento y respaldos automáticos) y subir `app.exams.storage-budget` en la misma proporción. **A verificar:** el precio y el almacenamiento de cada plan en la página de precios de Render en el momento de contratarlo. Ningún examen ni archivo se borra para liberar espacio (D70).

Comprobación rápida, conectado a la base:

```sql
SELECT pg_size_pretty(pg_total_relation_size('exam_files')) AS archivos,
       pg_size_pretty(pg_database_size(current_database())) AS base;
```

## Jornada de la clínica

V8 fija la jornada más amplia de los horarios en 07:00 a 20:00 (`ck_staff_schedule_slots_clinic_hours`). Las propiedades `app.clinic.opening-time` y `app.clinic.closing-time` (`application.yml`) pueden acotarla, nunca ampliarla: con valores fuera de ese marco la aplicación no arranca. Ampliarla requiere una migración nueva.
