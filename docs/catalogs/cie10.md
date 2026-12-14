# Catálogo CIE-10 de Rehab Elite

Catálogo de diagnósticos de la tabla `icd10_diagnoses`, que usan el historial clínico, la valoración (MEJ-08 y MEJ-13), los reportes y la exportación clínica. Se busca con `GET /api/icd10-diagnoses` (`Icd10Picker` en el frontend), por el inicio del código o por la descripción sin tildes.

## Fuente

**Clasificación Estadística Internacional de Enfermedades y Problemas Relacionados con la Salud, Décima Revisión (CIE-10), Volumen 1: Lista tabular.** Organización Panamericana de la Salud (OPS/OMS), Publicación Científica N.º 554, edición en español. Es la edición de la OPS que adopta el Ministerio de Salud Pública del Ecuador.

- Copia consultada: la que publica el Instituto Nacional de Rehabilitación del Perú (`https://app.inr.gob.pe/cajaherramientas/download/51253`), consultada el 14/12/2026.
- Cada descripción se copia **textualmente** del título del código en la lista tabular, sin las notas de inclusión ni de exclusión. Las 126 descripciones de V25 (118 nuevas y 8 corregidas) se compararon una por una con el texto de esa edición.
- **No** se usa la CIE-10-ES de España (Ministerio de Sanidad): es una modificación clínica con otros códigos y otras descripciones.

## Contenido

| Migración | Códigos | Qué contiene |
|---|---|---|
| `V2__icd10_initial_catalog.sql` (HU-07) | 34 | Subconjunto inicial de prueba: columna, hombro y miembro superior, rodilla, tobillo y pie, fracturas, neurológicos y estados postquirúrgicos |
| `V25__icd10_physiotherapy_catalog.sql` (MEJ-19, Jira RHE-106) | 118 nuevos | Ver los bloques de abajo; además corrige 8 descripciones de V2 |
| **Total** | **152** | |

### Bloques de V25

Todos los códigos son de la fuente de arriba. El capítulo de la CIE-10 va entre paréntesis.

| Bloque | Códigos |
|---|---|
| Columna (XIII, M40–M54; M96) | M40.2, M43.1, M45, M47.1, M47.2, M48.0, M50.2, M51.2, M53.0, M53.2, M54.1, M54.3, M54.6, M54.9, M96.1 |
| Artrosis y articulaciones (XIII, M15–M25) | M15.0, M16.0, M16.1, M16.9, M17.0, M17.1, M18.1, M19.0, M19.9, M20.1, M21.4, M24.5, M25.5, M25.6 |
| Tejidos blandos (XIII, M60–M79) | M62.5, M65.3, M65.4, M70.2, M70.4, M70.6, M75.2, M75.3, M76.3, M76.5, M77.0, M79.6 |
| Esguinces, luxaciones y tendones (XIX, S00–T98) | S13.4, S33.5, S43.0, S43.4, S46.0, S63.5, S83.0, S83.4, S83.6, S86.0 |
| Fracturas (XIX) | S22.0, S32.0, S42.0, S42.3, S52.6, S62.0, S72.1, S72.3, S82.0, S82.1, S82.2, S82.5, S82.8, S92.0, S92.3 |
| Neurológicos: enfermedad cerebrovascular (IX, I60–I69) | I61.9, I63.9, I64, I69.0, I69.1, I69.8 |
| Neurológicos: parálisis (VI, G80–G83) | G80.0, G80.1, G80.9, G81.0, G81.1, G81.9, G82.0, G82.1, G82.2, G82.3, G82.4, G82.5 |
| Neurológicos: médula espinal y secuelas (XIX) | S14.1, S24.1, S34.1, T90.5, T91.3 |
| Neurológicos: otros (VI) | G12.2, G21.9, G51.0, G54.0, G56.2, G57.0, G57.3, G61.0, G62.9, G93.1 |
| Marcha y equilibrio (XVIII, R25–R29, R42; VIII, H81) | R26.0, R26.1, R26.2, R26.8, R27.0, R42, H81.1 |
| Postquirúrgicos y otros (XXI, Z; XIX, T84; IX, I89 e I97; XIV, N39) | Z47.0, Z47.9, Z50.1, Z54.0, Z89.5, Z89.6, Z96.7, Z98.1, T84.0, I89.0, I97.2, N39.3 |

Los bloques neurológicos y de marcha justifican las intervenciones de neurorrehabilitación, equilibrio y marcha (MEJ-18): secuelas de ACV, hemiplejía, Parkinson y parkinsonismo, lesiones medulares, parálisis cerebral, polineuropatías y alteraciones de la marcha.

### Descripciones de V2 corregidas por V25

| Código | Decía (V2) | Dice (OPS) |
|---|---|---|
| M22.2 | Trastornos rotulianofemorales | Trastornos rotulofemorales |
| M51.1 | Trastorno de disco lumbar y otros, con radiculopatía | Trastornos de disco lumbar y otros, con radiculopatía |
| S83.5 | Esguince y torcedura que compromete el ligamento cruzado (anterior) (posterior) de la rodilla | Esguinces y torceduras que comprometen el ligamento cruzado (anterior) (posterior) de la rodilla |
| S93.4 | Esguince y torcedura del tobillo | Esguinces y torceduras del tobillo |
| S72.0 | Fractura del cuello del fémur | Fractura del cuello de fémur |
| I69.4 | Secuelas de accidente vascular encefálico, no especificado como hemorrágico o por isquemia | Secuelas de accidente vascular encefálico, no especificado como hemorrágico o isquémico |
| Z96.6 | Presencia de implantes articulares ortopédicos | Presencia de implante ortopédico articular |
| Z47.8 | Otros cuidados especificados de control ortopédico | Otros cuidados especificados posteriores a la ortopedia |

Corregir una descripción no cambia ningún tratamiento: guardan el código. Sí cambia el texto que muestran el expediente, los reportes, el portal y los PDF.

## Pendientes (D36)

Estos códigos los agregó la OMS en actualizaciones de la CIE-10 posteriores a la edición consultada, así que no se pueden verificar con su texto. Entran en una migración nueva cuando se tenga el Volumen 1 de la edición vigente de la OPS:

| Código | Diagnóstico | Situación en la edición consultada |
|---|---|---|
| M79.7 | Fibromialgia | No existe; la fibromialgia aparece como término de inclusión de M79.0 |
| G21.4 | Parkinsonismo vascular | No existe |
| R29.6 | Caídas repetidas (tendencia a caer) | No existe |

## Reglas

- Un código nuevo o una corrección van siempre en una **migración nueva** (nunca se edita V2 ni V25), con la descripción copiada de la OPS y una fila en este documento.
- Un código nunca se borra ni cambia: lo usan tratamientos ya registrados.
- `code varchar(7)` y `description varchar(255)`. La búsqueda no distingue tildes (`normalize_text`).
- Pruebas: `FlywayMigrationTests.v25ExtendsTheIcd10CatalogAndCorrectsTheV2Descriptions` (V25 sobre una base en V24 con un tratamiento) y `PhysioPatientsIntegrationTests.searchesTheCatalogByCodeOrDescriptionIgnoringAccents`.
