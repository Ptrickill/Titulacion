# Catálogo CIE-10 de Rehab Elite

Catálogo de diagnósticos de la tabla `icd10_diagnoses`, que usan el historial clínico, la valoración (MEJ-08 y MEJ-13), los reportes y la exportación clínica. Se busca con `GET /api/icd10-diagnoses` (`Icd10Picker` en el frontend), por el inicio del código o por la descripción sin tildes.

Desde MEJ-23 (Jira RHE-112, V30 y V31) el catálogo es la **lista tabular completa** de la CIE-10: 12.548 códigos. Los 152 de V2 y V25 siguen y son los "frecuentes".

## Fuente de la lista completa (MEJ-23)

| Dato | Valor |
|---|---|
| Clasificación | CIE-10. © Organización Mundial de la Salud (OMS); la edición en español es de la Organización Panamericana de la Salud (OPS). |
| Publica el archivo | Departamento de Estadísticas e Información de Salud (DEIS), Ministerio de Salud de Chile. **No** es una publicación del Ministerio de Salud Pública del Ecuador. |
| Documento | "Lista tabular CIE-10 - agosto 2026" (`Lista tabular CIE-10 - agosto 2026.xlsx`, 445.670 bytes) |
| Página | `https://deis.minsal.cl/centrofic/` |
| Fecha de descarga | 27/12/2026 (fecha del archivo descargado; la página rechaza las descargas automáticas, así que se bajó a mano) |
| SHA-256 del archivo | `0d5e19d5d68856aee9379cc91ec16ac931cbfb60dcd06575dec5089cc0a5a75a` |
| Conversión | `tools/catalogs/icd10_deis_to_sql.py` (solo la biblioteca estándar de Python) genera `V31__icd10_full_catalog.sql`. El archivo no se guarda en el repositorio. |
| Comparación con el Volumen 1 de la OPS | **No se hizo.** La lista del DEIS se cargó tal como viene, sin cruzarla con el Volumen 1 (Publicación Científica N.º 554) que se usó en V25. |

### Hojas del archivo

| Hoja | Códigos | `code_kind` | ¿Se puede elegir? |
|---|---|---|---|
| "Códigos, más (cruz o daga)" | 8.910 | `PRINCIPAL` | Sí, salvo U82–U85 (19 códigos): 8.891 |
| "Códigos (asterisco)" | 331 | `COMPLEMENTARY` | No: solo acompaña a otro código |
| "Códigos (causa externa)" | 3.307 | `EXTERNAL_CAUSE` | No: describe la causa, no el diagnóstico |
| **Total** | **12.548** | | **8.891** |

- La hoja de asterisco tiene unas 529 filas vacías, que se omiten. El archivo no trae filas de títulos de categoría: hay 2.053 categorías de tres caracteres, que solo existen en `parent_code`, sin fila propia ni clave foránea.
- U82–U85 (resistencia a antimicrobianos y a antineoplásicos) están en la hoja principal, pero son códigos de uso especial de la OMS que se usan junto a otro diagnóstico: se cargan sin poder elegirse. Ningún código V–Y está en la hoja principal.
- La descripción más larga tiene 253 caracteres y cabe en `varchar(255)`. Se guardan sin espacios dobles.

### Formato de los códigos

La lista del DEIS escribe cada código con cuatro caracteres y sin punto (`M545`), y completa con X las 254 categorías de tres caracteres que no tienen subdivisiones (`G20X`, `U85X`). La base conserva el formato que ya tenía: con punto (`M54.5`) y sin la X (`G20`). El buscador acepta los tres (`M54.5`, `M545`, `G20X`).

### Descripciones que cambian

De los 152 códigos que ya estaban, 147 tienen en la lista del DEIS el mismo texto. Entre ellos están G20, G35, I64, M45 y R42, que solo cambian por la X. Los otros 5 toman el texto del DEIS (V31 los actualiza):

| Código | Decía (V25, OPS) | Dice (DEIS) |
|---|---|---|
| G80.0 | Parálisis cerebral espástica | Parálisis cerebral espástica cuadripléjica |
| G80.1 | Diplejía espástica | Parálisis cerebral espástica dipléjica |
| G80.9 | Parálisis cerebral infantil, sin otra especificación | Parálisis cerebral, sin otra especificación |
| S46.0 | Traumatismo del tendón del manguito rotatorio del hombro | Traumatismo del músculo(s) y tendón(es) del manguito rotatorio del hombro |
| S83.6 | Esguinces y torceduras de otras partes y las no especificadas de la rodilla | Esguinces y torceduras de otras partes y de las no especificadas de la rodilla |

Ningún tratamiento cambia: guardan el código.

### Los 152 códigos anteriores

Antes de escribir V31 se comprobó que **los 152 códigos de V2 y V25 están en la hoja de diagnóstico principal y fuera de U82–U85**, también los Z (Z47, Z50.1, Z54.0, Z89, Z96, Z98), T90.5, T91.3 e I69. Siguen siendo elegibles. `Icd10CatalogIntegrationTests.theCodesLoadedBeforeTheFullListArePrincipalSelectableAndFrequent` lo comprueba: lee los códigos de las propias migraciones V2 y V25.

## Selección y búsqueda (MEJ-23)

- **Elegibles** (`selectable`): solo los de la hoja principal sin U82–U85. Los demás se cargan, pero el buscador no los ofrece y `PUT /api/treatments/{id}/plan` los rechaza con 422 "Ese código CIE-10 no se puede usar como diagnóstico principal. Elija otro del catálogo.". Hay una excepción: el diagnóstico que el tratamiento ya tiene se puede volver a guardar.
- **Frecuentes** (`frequent`): los 152 de V2 y V25, más M79.7 (Fibromialgia), G21.4 (Parkinsonismo vascular) y R29.6 ("Tendencia a caer, no clasificada en otra parte"), que estaban pendientes desde MEJ-19 y vienen en la lista del DEIS. En total son 155. El buscador los ofrece primero y el selector los marca con "Frecuente".
- **Orden de la búsqueda:** primero los frecuentes, después los que empiezan por el código buscado y luego el resto, cada grupo por código. Devuelve como máximo 20.
- **Índices** (V30):
  - `ix_icd10_diagnoses_description_trgm`: trigramas sobre `normalize_text(description)`;
  - `ix_icd10_diagnoses_code_prefix`: `replace(code, '.', '')` con `text_pattern_ops`, para buscar por el inicio del código sin el punto.

  `Icd10CatalogIntegrationTests.theSearchPredicatesUseTheirIndexes` comprueba que la búsqueda los usa, tras `ANALYZE`.
- **Restricciones** (V30):
  - `ck_icd10_diagnoses_code_kind`: los tres tipos de código;
  - `ck_icd10_diagnoses_selectable`: solo un código principal se puede elegir;
  - `ck_icd10_diagnoses_parent_code`: `parent_code` son los tres primeros caracteres, o es nulo en un código de tres.

  V31 quita los valores por defecto, así que un código nuevo debe decir su tipo y si se puede elegir.
- **Medición** (D170): V31 es una migración SQL generada (1,39 MB), no una migración Java. En un PostgreSQL 16 limitado a 0,1 CPU y 256 MB, como la base de `demostracion`, V30 tardó 0,7 s y V31 5,0 s. La tabla quedó en 8 MB con sus índices y el contenedor usó 42 MiB.

## Historia: V2 y V25 (MEJ-19)

**Fuente de V25:** Clasificación Estadística Internacional de Enfermedades y Problemas Relacionados con la Salud, Décima Revisión (CIE-10), Volumen 1: Lista tabular. Organización Panamericana de la Salud (OPS/OMS), Publicación Científica N.º 554, edición en español.

- Copia consultada: la que publica el Instituto Nacional de Rehabilitación del Perú (`https://app.inr.gob.pe/cajaherramientas/download/51253`), consultada el 14/12/2026.
- Cada descripción se copió **textualmente** del título del código en la lista tabular, sin las notas de inclusión ni de exclusión. Las 126 descripciones de V25 (118 nuevas y 8 corregidas) se compararon una por una con el texto de esa edición.
- **No** se usa la CIE-10-ES de España (Ministerio de Sanidad): es una modificación clínica con otros códigos y otras descripciones.

### Contenido hasta MEJ-19

| Migración | Códigos | Qué contiene |
|---|---|---|
| `V2__icd10_initial_catalog.sql` (HU-07) | 34 | Subconjunto inicial de prueba: columna, hombro y miembro superior, rodilla, tobillo y pie, fracturas, neurológicos y estados postquirúrgicos |
| `V25__icd10_physiotherapy_catalog.sql` (MEJ-19, Jira RHE-106) | 118 nuevos | Ver los bloques de abajo; además corrige 8 descripciones de V2 |
| **Total hasta MEJ-19** | **152** | |
| `V30__icd10_catalog_columns.sql` y `V31__icd10_full_catalog.sql` (MEJ-23, Jira RHE-112) | 12.548 en total | La lista completa del DEIS (ver arriba) |

#### Bloques de V25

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

#### Descripciones de V2 corregidas por V25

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

### Pendientes de MEJ-19 (D36), resueltos por MEJ-23

M79.7, G21.4 y R29.6 no estaban en la edición de la OPS que se consultó (la OMS los agregó después), así que quedaron fuera de V25. Vienen en la lista del DEIS y V31 los carga como frecuentes.

## Reglas

- **Actualizar la lista:** se baja la versión nueva del archivo del DEIS y se registran su fecha, su SHA-256 y sus conteos en este documento. El script genera una **migración nueva** (`python tools/catalogs/icd10_deis_to_sql.py <archivo> <migración>`, cambiando la versión y el nombre del archivo de salida). **Nunca se edita V2, V25 ni V31.** Como usa `ON CONFLICT (code) DO UPDATE`, la migración nueva actualiza las descripciones y agrega los códigos nuevos.
- Un código nunca se borra ni cambia: lo usan tratamientos ya registrados. Si una versión nueva quitara un código, se deja de ofrecer (`selectable = false`) y no se borra.
- `code varchar(7)` y `description varchar(255)`. La búsqueda no distingue tildes (`normalize_text`).
- Pruebas:
  - `FlywayMigrationTests.v25ExtendsTheIcd10CatalogAndCorrectsTheV2Descriptions` (V25 sobre una base en V24 con un tratamiento);
  - `FlywayMigrationTests.v30AndV31LoadTheFullIcd10ListKeepingTheCodesOfTheTreatments` (V30 y V31 sobre una base en V29 con un tratamiento por cada uno de los 152 códigos);
  - `Icd10CatalogIntegrationTests` (conteos, los 152, búsqueda, códigos no elegibles, índices);
  - `Icd10CatalogServiceTests` (el código con y sin punto o con la X);
  - `PhysioPatientsIntegrationTests.searchesTheCatalogByCodeOrDescriptionIgnoringAccents`;
  - `tools/catalogs/test_icd10_deis_to_sql.py` (`python -m unittest discover -s tools/catalogs -p "test_*.py"`);
  - en el frontend, `icd10-picker.spec.ts`.
