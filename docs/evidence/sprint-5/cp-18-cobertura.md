# CP-18: Cobertura de pruebas y análisis estático (RNF-06)

Evidencia del caso de prueba CP-18 (Tabla 31, requerimiento RNF-06) y de los indicadores de mantenibilidad de la Tabla 34, entregada con TEC-14 (Jira RHE-57). Configuración y pasos en [`docs/deployment/sonarqube.md`](../../deployment/sonarqube.md).

| Indicador (Tabla 34) | Instrumento | Meta | Resultado al 08/12/2026 | Estado |
|---|---|---|---|---|
| Cobertura de pruebas del backend (líneas) | JaCoCo 0.8.16 | ≥ 70 % | **96,0 %** (8269 de 8615 líneas) | ✅ |
| Violaciones de fronteras entre módulos | Spring Modulith (`ModularityTests`) | 0 | **0** | ✅ |

Medición: `.\mvnw.cmd verify` sobre `develop` con TEC-14 (después de HU-17, PR #90), con 1354 pruebas, 0 fallos y "All coverage checks have been met". La CI repite la medición en cada push y en cada PR, y el build falla si la cobertura de líneas baja de 70 %.

## Backend (JaCoCo)

| Contador | Cubierto | Cobertura |
|---|---|---|
| Líneas | 8269 de 8615 | **96,0 %** |
| Ramas | 2556 de 3176 | 80,5 % |
| Métodos | 2446 de 2600 | 94,1 % |
| Instrucciones | 53 676 de 55 720 | 96,3 % |

Por módulo (Spring Modulith):

| Módulo | Líneas | Ramas |
|---|---|---|
| `aisummary` | 97,0 % | 90,0 % |
| `appointments` | 97,0 % | 81,8 % |
| `assignments` | 99,0 % | 90,0 % |
| `audit` | 95,8 % | 86,3 % |
| `auth` | 96,5 % | 86,6 % |
| `catalogs` | 93,0 % | 77,1 % |
| `clinicalrecords` | 96,0 % | 78,3 % |
| `equipment` | 94,6 % | 68,2 % |
| `patients` | 93,9 % | 74,7 % |
| `portal` | 97,5 % | 96,2 % |
| `reports` | 99,5 % | 98,1 % |
| `sessions` | 97,9 % | 87,3 % |
| `shared` | 93,5 % | 79,5 % |
| `staff` | 95,9 % | 82,6 % |

Se excluyen de la medición `BackendApplication` (solo arranca Spring) y las implementaciones generadas por MapStruct.

![Reporte de JaCoCo del backend](cp-18-jacoco-backend.png)

## Frontend (Vitest con v8, informativo)

Medición: `npx ng test --watch=false --coverage` sobre los 187 archivos `.ts` de `src/` (sin pruebas, datos de prueba ni el catálogo de desarrollo), con 119 archivos de prueba y 671 pruebas.

| Contador | Cobertura |
|---|---|
| Líneas | 92,2 % (5974 de 6481) |
| Sentencias | 91,3 % |
| Ramas | 87,5 % |
| Funciones | 84,4 % |

## Análisis estático (SonarQube Cloud)

El job **SonarQube** de la CI analiza el backend y el frontend, con su cobertura, en cada PR y en cada push a `develop` y `main`. El resultado (quality gate) se muestra en el PR.

| Evidencia | Estado |
|---|---|
| Configuración en la CI (`.github/workflows/ci.yml`, `sonar-project.properties`) | ✅ |
| Análisis en SonarQube Cloud (proyecto `Ptrickill_Titulacion`), en cada PR y en cada push a `develop` | ✅ Quality gate aprobado en `develop` al 17/12/2026 |
| Captura del panel del proyecto (`cp-18-sonarqube.png`) | ⏳ |

## Medición al cierre del sprint 5

El 17/12/2026, sobre `develop` después del PR #101 (detalle en el [README del sprint](README.md#resultados-de-pruebas)):

| Medición | Resultado |
|---|---|
| Pruebas del backend | 1483, 0 fallos ("All coverage checks have been met") |
| Líneas del backend (JaCoCo) | **95,7 %** (9293 de 9708) |
| Ramas del backend (JaCoCo) | 81,0 % (3122 de 3854) |
| Pruebas del frontend | 790 en 135 archivos |
| Líneas del frontend (Vitest con v8) | 92,8 % (6828 de 7357) |
| Quality gate de SonarQube Cloud en `develop` | ✅ Aprobado (cobertura del código nuevo: 91,7 %) |
