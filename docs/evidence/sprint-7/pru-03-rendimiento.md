# PRU-03: Prueba de rendimiento con k6

Jira RHE-63, caso CP-13, requisito RNF-05. Mide si 20 fisioterapeutas pueden consultar historiales y registrar sesiones a la vez con los recursos contratados en Render.

La aplicación no cambia: sin migraciones, endpoints ni textos nuevos.

## Resultado

**CP-13 se cumple en las tres corridas** del 01/01/2027. El p95 más alto de una operación completa fue de 103 ms, frente a un máximo de 2 segundos, y no hubo errores.

| Meta | Exigido | Corrida 1 | Corrida 2 | Corrida 3 |
| --- | --- | --- | --- | --- |
| p95 de todas las peticiones | ≤ 2 s | 19 ms | 21 ms | 28 ms |
| p95 de la operación más lenta | ≤ 2 s | 79 ms (abrir el expediente) | 103 ms (buscar) | 93 ms (volver a consultar) |
| Errores | < 1 % | 0 % | 0 % | 0 % |
| Peticiones medidas | — | 3.269 | 3.317 | 3.285 |
| Sesiones registradas | — | 217 | 220 | 219 |

Las sesiones incluyen las de la subida y el cierre de cada corrida. Las 656 respuestas 201 coinciden con las sesiones nuevas de la base, con sus entradas de auditoría y con sus versiones. Ningún tratamiento tiene correlativos repetidos ni saltados.

Estos tiempos no son los que verá un usuario en Render: no incluyen internet y el procesador es otro. Ver [Límites de la medición](#límites-de-la-medición).

## Ambiente

`npm run perf` (en `frontend/`) levanta en Docker una aplicación desechable, en su propio proyecto (`rehab-elite-perf`), y la borra al terminar.

| Parte | Configuración |
| --- | --- |
| Backend | La imagen de `backend/Dockerfile`, sin cambiar las opciones de la JVM, con el perfil `prod`, 0,5 CPU y 512 MB sin swap, como `render.demo.yaml` |
| Base | PostgreSQL 16.15 en disco, con 0,1 CPU y 256 MB sin swap; configuración de fábrica (`shared_buffers` 128 MB, `work_mem` 4 MB, 100 conexiones) |
| Entrada | nginx, con la configuración de las pruebas de sistema |
| Carga | k6 2.4.0, fijado por su digest, en otro contenedor y sin límite de CPU |
| Equipo | Intel Core i7-11800H (16 hilos), 15,7 GB, Windows 11, enchufado; Docker 29.9.2 con 16 CPU y 7,6 GB |
| Código | Commit `ee6933e` |

- La imagen se construye una sola vez. Los contenedores y los datos empiezan de cero en cada corrida.
- Los límites se leen dentro de cada contenedor antes y después de medir.
- La red no tiene salida a internet ni puertos publicados. No se usan `.env`, la base de Windows, los entornos de Render ni la API de Anthropic.
- Las claves y las contraseñas se generan en cada corrida. Las contraseñas se guardan solo como BCrypt y no quedan en archivos, logs ni en esta evidencia.

## Datos

Los crea un generador propio de la prueba (`frontend/perf/data.mjs`), por SQL. Por la API no se podía: todas las sesiones habrían sido del mismo día.

- 10 fisioterapeutas con 20 pacientes cada uno: 200 pacientes con cédula de dígito verificador válido.
- Cada paciente tiene consentimiento vigente, historial, antecedentes y un tratamiento activo con su responsable y la valoración completa: anamnesis, banderas, exploración, escala, mapa del dolor, plan y objetivos.
- 10 sesiones SOAP realizadas por paciente, repartidas en seis semanas: 2.000 en total.
- Los textos clínicos se insertan ya cifrados con la clave de la corrida.
- Después de la carga se ejecuta `VACUUM ANALYZE`, para que PostgreSQL tenga estadísticas de las tablas.

Antes de medir, la prueba cuenta las filas de cada tabla, comprueba que ningún texto clínico quedó sin cifrar y abre un expediente por la API para comparar su contenido.

## Escenario

Los 20 usuarios repiten esta ronda, de unos 30 segundos. Cada cuenta de fisioterapeuta la usan dos usuarios. El ingreso ocurre una vez por cuenta, antes de medir, y no cuenta en el percentil.

| Operación | Peticiones, como las envía la pantalla | Pausa después |
| --- | --- | --- |
| Buscar al paciente | En secuencia: la lista "Asignados a mí"; en la mitad de las rondas, la lista "Todos"; y la búsqueda por apellidos o por cédula | 2 a 4 s |
| Abrir el expediente | En secuencia: el expediente y luego la valoración (en la primera ronda, en paralelo con los catálogos clínicos) | 4 a 8 s |
| Abrir la línea de tiempo | En paralelo: los datos del paciente y la línea de tiempo | 3 a 6 s |
| Abrir el formulario | En paralelo: el paciente, el tratamiento, el número de sesiones y los equipos; luego, el mapa corporal | 8 a 14 s |
| Registrar la sesión | Una petición: la sesión SOAP con mapa del dolor, medición, intervenciones y ejercicios | 1 a 2 s |
| Volver a consultar | En paralelo: el tratamiento y la lista de sesiones; luego, en paralelo, el paciente y la línea de tiempo | 3 a 5 s |

- **Búsqueda:** la mitad de las rondas busca entre los 200 pacientes ("Todos") y la otra mitad entre los 20 propios.
- **Mezcla:** unas 15 lecturas por cada escritura. Casi todas las lecturas clínicas insertan además su entrada de auditoría.
- **Duración:** 30 segundos de subida, que se informan aparte, y 5 minutos medidos. Al final, cada usuario termina su ronda.
- **Sin calentamiento:** la carga empieza sobre un backend recién arrancado.
- **Tiempo de una operación:** desde la primera petición hasta la última respuesta.
- **Error:** un código inesperado o una respuesta 200 o 201 con un contenido que no corresponde.

## Corridas

### Corrida 1

01/01/2027, 16:42 (hora de Quito). El backend arrancó en 27 s. Equipo enchufado al empezar y enchufado al terminar.

| Medida | Muestras | p50 | p95 | Máximo | p95 ≤ 2 s |
| --- | --- | --- | --- | --- | --- |
| **Todas las peticiones** | 3.269 | 9 ms | 19 ms | 709 ms | ✅ |
| Buscar al paciente | 197 | 25 ms | 74 ms | 422 ms | ✅ |
| Abrir el expediente | 199 | 26 ms | 79 ms | 470 ms | ✅ |
| Abrir la línea de tiempo | 198 | 13 ms | 23 ms | 462 ms | ✅ |
| Abrir el formulario | 200 | 18 ms | 63 ms | 811 ms | ✅ |
| Registrar la sesión | 199 | 16 ms | 34 ms | 361 ms | ✅ |
| Volver a consultar | 195 | 21 ms | 29 ms | 499 ms | ✅ |

| Petición | Muestras | p50 | p95 | Máximo |
| --- | --- | --- | --- | --- |
| `GET /api/treatments/{id}/assessment` | 199 | 16 ms | 68 ms | 449 ms |
| `GET /api/physio/patients (todos)` | 198 | 9 ms | 36 ms | 100 ms |
| `POST /api/treatments/{id}/therapy-sessions` | 199 | 16 ms | 33 ms | 360 ms |
| `GET /api/treatments/{id}/body-chart` | 200 | 8 ms | 22 ms | 101 ms |
| `GET /api/treatments/{id}/timeline` | 393 | 11 ms | 20 ms | 461 ms |
| `GET /api/physio/patients (asignados)` | 295 | 10 ms | 17 ms | 318 ms |
| `GET /api/patients/{id}/clinical-record` | 199 | 9 ms | 15 ms | 93 ms |
| `GET /api/treatments/{id}/therapy-sessions` | 395 | 9 ms | 12 ms | 709 ms |
| `GET /api/treatments/{id}` | 395 | 7 ms | 10 ms | 406 ms |
| `GET /api/patients/{id}` | 593 | 5 ms | 7 ms | 506 ms |
| `GET /api/physio/equipment-units` | 200 | 4 ms | 6 ms | 506 ms |

| p95 por minuto | Minuto 1 | Minuto 2 | Minuto 3 | Minuto 4 | Minuto 5 |
| --- | --- | --- | --- | --- | --- |
| Todas las peticiones | 28 ms | 16 ms | 19 ms | 21 ms | 28 ms |
| Buscar al paciente | 118 ms | 33 ms | 234 ms | 38 ms | 30 ms |
| Abrir el expediente | 315 ms | 33 ms | 113 ms | 43 ms | 39 ms |
| Abrir la línea de tiempo | 22 ms | 14 ms | 15 ms | 19 ms | 224 ms |
| Abrir el formulario | 73 ms | 20 ms | 25 ms | 67 ms | 96 ms |
| Registrar la sesión | 173 ms | 21 ms | 22 ms | 35 ms | 21 ms |
| Volver a consultar | 30 ms | 27 ms | 31 ms | 65 ms | 27 ms |
| CPU del backend (del límite) | 19 % | 14 % | 15 % | 15 % | 14 % |
| CPU de la base (del límite) | 21 % | 17 % | 18 % | 18 % | 20 % |

| Comprobación | Valor | Resultado |
| --- | --- | --- |
| Errores en los minutos medidos (menos de 1 %) | 0,00 % | ✅ |
| Errores en toda la corrida | 0 | — |
| Peticiones por segundo | 10,9 | — |
| Sesiones con respuesta 201 y sesiones nuevas en la base | 217 y 217 | ✅ |
| Entradas de auditoría y versiones de esas sesiones | 217 y 217 | ✅ |
| Correlativos repetidos o saltados | 0 | ✅ |
| Reinicios y cierres por memoria | 0 y 0 | ✅ |
| Pausa más larga del equipo (suspensión; más de 5 s anula la corrida) | 0,0 s | ✅ |

| Recurso | Backend | Base |
| --- | --- | --- |
| Límite | 0,5 CPU y 512 MB, sin swap | 0,1 CPU y 256 MB, sin swap |
| CPU promedio / p95 (del límite) | 15 % / 30 % | 19 % / 44 % |
| Periodos frenados por el límite de CPU (toda la carga) | 3 % | 5 % |
| Memoria promedio / máxima | 416 / 418 MB | 117 / 130 MB |
| Memoria máxima del proceso principal | 417 MB | 28 MB |

Otros contenedores: 0,34 % del CPU total (educonnect-kong 0,20 %, rehab-elite-db-1 0,06 %, ms-matriculas 0,02 %, ms-estudiantes 0,02 %, ms-certificados 0,02 %, ms-pagos 0,02 %, rehab-elite-mailpit-1 0,01 %). El equipo entero usó 14 % en promedio.

Subida (no cuenta para la meta): 187 peticiones, p95 68 ms, máximo 342 ms. Por operación, p95: buscar al paciente 183 ms; abrir el expediente 189 ms; abrir la línea de tiempo 119 ms; abrir el formulario 48 ms; registrar la sesión 148 ms; volver a consultar 76 ms.

### Corrida 2

01/01/2027, 16:49 (hora de Quito). El backend arrancó en 33 s. Equipo enchufado al empezar y enchufado al terminar.

| Medida | Muestras | p50 | p95 | Máximo | p95 ≤ 2 s |
| --- | --- | --- | --- | --- | --- |
| **Todas las peticiones** | 3.317 | 9 ms | 21 ms | 459 ms | ✅ |
| Buscar al paciente | 200 | 27 ms | 103 ms | 558 ms | ✅ |
| Abrir el expediente | 201 | 28 ms | 45 ms | 273 ms | ✅ |
| Abrir la línea de tiempo | 203 | 13 ms | 18 ms | 355 ms | ✅ |
| Abrir el formulario | 201 | 19 ms | 49 ms | 380 ms | ✅ |
| Registrar la sesión | 201 | 18 ms | 38 ms | 459 ms | ✅ |
| Volver a consultar | 200 | 21 ms | 52 ms | 343 ms | ✅ |

| Petición | Muestras | p50 | p95 | Máximo |
| --- | --- | --- | --- | --- |
| `POST /api/treatments/{id}/therapy-sessions` | 201 | 17 ms | 38 ms | 459 ms |
| `GET /api/treatments/{id}/assessment` | 201 | 17 ms | 36 ms | 208 ms |
| `GET /api/physio/patients (todos)` | 200 | 9 ms | 24 ms | 104 ms |
| `GET /api/treatments/{id}/timeline` | 403 | 12 ms | 20 ms | 354 ms |
| `GET /api/physio/patients (asignados)` | 300 | 11 ms | 18 ms | 449 ms |
| `GET /api/treatments/{id}/body-chart` | 201 | 9 ms | 16 ms | 295 ms |
| `GET /api/treatments/{id}/therapy-sessions` | 401 | 9 ms | 15 ms | 161 ms |
| `GET /api/patients/{id}/clinical-record` | 201 | 10 ms | 13 ms | 64 ms |
| `GET /api/treatments/{id}` | 401 | 7 ms | 12 ms | 157 ms |
| `GET /api/patients/{id}` | 604 | 5 ms | 7 ms | 316 ms |
| `GET /api/physio/equipment-units` | 201 | 4 ms | 6 ms | 61 ms |

| p95 por minuto | Minuto 1 | Minuto 2 | Minuto 3 | Minuto 4 | Minuto 5 |
| --- | --- | --- | --- | --- | --- |
| Todas las peticiones | 43 ms | 18 ms | 20 ms | 18 ms | 21 ms |
| Buscar al paciente | 130 ms | 45 ms | 85 ms | 35 ms | 215 ms |
| Abrir el expediente | 70 ms | 35 ms | 43 ms | 36 ms | 37 ms |
| Abrir la línea de tiempo | 85 ms | 16 ms | 16 ms | 17 ms | 16 ms |
| Abrir el formulario | 55 ms | 22 ms | 96 ms | 25 ms | 114 ms |
| Registrar la sesión | 42 ms | 21 ms | 25 ms | 20 ms | 354 ms |
| Volver a consultar | 187 ms | 32 ms | 38 ms | 52 ms | 29 ms |
| CPU del backend (del límite) | 22 % | 15 % | 15 % | 15 % | 16 % |
| CPU de la base (del límite) | 22 % | 18 % | 18 % | 19 % | 19 % |

| Comprobación | Valor | Resultado |
| --- | --- | --- |
| Errores en los minutos medidos (menos de 1 %) | 0,00 % | ✅ |
| Errores en toda la corrida | 0 | — |
| Peticiones por segundo | 11,1 | — |
| Sesiones con respuesta 201 y sesiones nuevas en la base | 220 y 220 | ✅ |
| Entradas de auditoría y versiones de esas sesiones | 220 y 220 | ✅ |
| Correlativos repetidos o saltados | 0 | ✅ |
| Reinicios y cierres por memoria | 0 y 0 | ✅ |
| Pausa más larga del equipo (suspensión; más de 5 s anula la corrida) | 0,0 s | ✅ |

| Recurso | Backend | Base |
| --- | --- | --- |
| Límite | 0,5 CPU y 512 MB, sin swap | 0,1 CPU y 256 MB, sin swap |
| CPU promedio / p95 (del límite) | 17 % / 31 % | 19 % / 40 % |
| Periodos frenados por el límite de CPU (toda la carga) | 4 % | 5 % |
| Memoria promedio / máxima | 400 / 402 MB | 107 / 119 MB |
| Memoria máxima del proceso principal | 417 MB | 28 MB |

Otros contenedores: 0,33 % del CPU total (educonnect-kong 0,20 %, rehab-elite-db-1 0,06 %, ms-matriculas 0,02 %, ms-certificados 0,02 %, ms-estudiantes 0,02 %, ms-pagos 0,02 %, rehab-elite-mailpit-1 0,01 %). El equipo entero usó 14 % en promedio.

Subida (no cuenta para la meta): 188 peticiones, p95 106 ms, máximo 594 ms. Por operación, p95: buscar al paciente 396 ms; abrir el expediente 410 ms; abrir la línea de tiempo 182 ms; abrir el formulario 137 ms; registrar la sesión 239 ms; volver a consultar 111 ms.

### Corrida 3

01/01/2027, 16:56 (hora de Quito). El backend arrancó en 34 s. Equipo enchufado al empezar y enchufado al terminar.

| Medida | Muestras | p50 | p95 | Máximo | p95 ≤ 2 s |
| --- | --- | --- | --- | --- | --- |
| **Todas las peticiones** | 3.285 | 9 ms | 28 ms | 813 ms | ✅ |
| Buscar al paciente | 199 | 29 ms | 88 ms | 961 ms | ✅ |
| Abrir el expediente | 200 | 29 ms | 80 ms | 488 ms | ✅ |
| Abrir la línea de tiempo | 200 | 13 ms | 30 ms | 814 ms | ✅ |
| Abrir el formulario | 199 | 19 ms | 61 ms | 699 ms | ✅ |
| Registrar la sesión | 199 | 18 ms | 55 ms | 425 ms | ✅ |
| Volver a consultar | 198 | 22 ms | 93 ms | 498 ms | ✅ |

| Petición | Muestras | p50 | p95 | Máximo |
| --- | --- | --- | --- | --- |
| `GET /api/treatments/{id}/assessment` | 200 | 18 ms | 69 ms | 301 ms |
| `GET /api/physio/patients (todos)` | 198 | 10 ms | 58 ms | 745 ms |
| `POST /api/treatments/{id}/therapy-sessions` | 199 | 18 ms | 54 ms | 424 ms |
| `GET /api/treatments/{id}/timeline` | 398 | 12 ms | 52 ms | 813 ms |
| `GET /api/treatments/{id}/body-chart` | 199 | 9 ms | 45 ms | 199 ms |
| `GET /api/treatments/{id}/therapy-sessions` | 397 | 9 ms | 33 ms | 404 ms |
| `GET /api/physio/patients (asignados)` | 299 | 11 ms | 22 ms | 506 ms |
| `GET /api/treatments/{id}` | 397 | 8 ms | 17 ms | 599 ms |
| `GET /api/patients/{id}/clinical-record` | 200 | 10 ms | 15 ms | 279 ms |
| `GET /api/patients/{id}` | 597 | 5 ms | 7 ms | 710 ms |
| `GET /api/physio/equipment-units` | 199 | 4 ms | 6 ms | 299 ms |

| p95 por minuto | Minuto 1 | Minuto 2 | Minuto 3 | Minuto 4 | Minuto 5 |
| --- | --- | --- | --- | --- | --- |
| Todas las peticiones | 67 ms | 20 ms | 19 ms | 23 ms | 30 ms |
| Buscar al paciente | 311 ms | 64 ms | 57 ms | 82 ms | 96 ms |
| Abrir el expediente | 146 ms | 57 ms | 41 ms | 57 ms | 85 ms |
| Abrir la línea de tiempo | 61 ms | 19 ms | 15 ms | 37 ms | 25 ms |
| Abrir el formulario | 404 ms | 25 ms | 61 ms | 43 ms | 104 ms |
| Registrar la sesión | 77 ms | 27 ms | 22 ms | 19 ms | 160 ms |
| Volver a consultar | 95 ms | 84 ms | 28 ms | 228 ms | 75 ms |
| CPU del backend (del límite) | 23 % | 16 % | 15 % | 14 % | 15 % |
| CPU de la base (del límite) | 23 % | 22 % | 20 % | 19 % | 20 % |

| Comprobación | Valor | Resultado |
| --- | --- | --- |
| Errores en los minutos medidos (menos de 1 %) | 0,00 % | ✅ |
| Errores en toda la corrida | 0 | — |
| Peticiones por segundo | 11,0 | — |
| Sesiones con respuesta 201 y sesiones nuevas en la base | 219 y 219 | ✅ |
| Entradas de auditoría y versiones de esas sesiones | 219 y 219 | ✅ |
| Correlativos repetidos o saltados | 0 | ✅ |
| Reinicios y cierres por memoria | 0 y 0 | ✅ |
| Pausa más larga del equipo (suspensión; más de 5 s anula la corrida) | 0,0 s | ✅ |

| Recurso | Backend | Base |
| --- | --- | --- |
| Límite | 0,5 CPU y 512 MB, sin swap | 0,1 CPU y 256 MB, sin swap |
| CPU promedio / p95 (del límite) | 17 % / 30 % | 21 % / 42 % |
| Periodos frenados por el límite de CPU (toda la carga) | 5 % | 7 % |
| Memoria promedio / máxima | 396 / 399 MB | 124 / 141 MB |
| Memoria máxima del proceso principal | 414 MB | 28 MB |

Otros contenedores: 0,33 % del CPU total (educonnect-kong 0,19 %, rehab-elite-db-1 0,06 %, ms-matriculas 0,02 %, ms-certificados 0,02 %, ms-estudiantes 0,02 %, ms-pagos 0,02 %, rehab-elite-mailpit-1 0,01 %). El equipo entero usó 14 % en promedio.

Subida (no cuenta para la meta): 199 peticiones, p95 195 ms, máximo 506 ms. Por operación, p95: buscar al paciente 298 ms; abrir el expediente 326 ms; abrir la línea de tiempo 163 ms; abrir el formulario 489 ms; registrar la sesión 258 ms; volver a consultar 35 ms.

## Corridas que no cuentan

Antes de las tres oficiales hubo un intento que se interrumpió por problemas del equipo, no de la aplicación. Se repitió completo.

| Corrida | p95 de todas las peticiones | Por qué no cuenta |
| --- | --- | --- |
| Anulada 1 (16:05) | 179 ms | Windows suspendió el equipo cerca de un minuto y medio, a mitad de la medición. El minuto 3 quedó sin peticiones y algunas tardaron hasta 97 s |
| Anulada 2 (16:13) | 14 ms | Fue válida por sí sola y cumplió la meta. Se repitió para que las tres oficiales salieran del mismo comando |
| Anulada 3 (16:20) | Sin resultado | El equipo se reinició; el registro de Windows indica que había una suspensión en curso |

Desde entonces, el comando impide que Windows se suspenda mientras mide y declara no válida una corrida si el equipo se detiene más de 5 segundos. La carga y los umbrales no cambiaron.

**Con batería fue más lento.** La corrida corta de comprobación (`--smoke`, 50 segundos medidos después de 10 de subida) y la anulada 1 empezaron con el equipo desconectado y la batería casi agotada (5 % a las 16:09, cuando se enchufó). El backend arrancó en 59 y 52 segundos, frente a 27 a 34 en las oficiales. En la corrida corta, el p95 de todas las peticiones fue de 1.880 ms, y tres operaciones pasaron de 2 segundos: abrir el expediente (5.483 ms), la línea de tiempo (2.361 ms) y el formulario (2.656 ms). Esa corrida no es un resultado de CP-13, porque mide solo el primer minuto tras el arranque, pero muestra que el margen depende de la velocidad real del procesador. La batería es la causa más probable: las dos cosas coinciden, pero no se hizo una prueba aparte para confirmarlo.

## Límites de la medición

- **Internet:** no se mide la red entre el usuario y Render ni el cifrado TLS.
- **Procesador:** 0,5 CPU de este equipo no equivale exactamente a 0,5 CPU de Render. La proporción de CPU usada es una referencia, no una garantía.
- **Primer minuto:** justo después de un arranque o un despliegue, el backend responde más lento. Con un procesador más lento, algunas operaciones podrían pasar de 2 segundos durante ese minuto.
- **Base de datos:** no se conoce la configuración interna del PostgreSQL de Render, y aquí no hay otros clientes en el mismo servidor.
- **Datos:** las sesiones cargadas por SQL no tienen versiones ni auditoría anteriores. La base ocupa unos 29 MB, poco frente a la de varios años de uso.
- **Alcance:** no se miden los reportes, las exportaciones, las subidas de exámenes, los resúmenes de IA ni los archivos del frontend.

## Cómo repetirla

Con Docker en marcha, el equipo enchufado y sin otros programas pesados, desde `frontend/`:

```powershell
npm run perf -- --smoke   # una corrida de un minuto: comprueba que la prueba funciona
npm run perf              # las tres corridas, unos 25 minutos
npm run -s perf:report    # los resultados, en Markdown
```

El workflow **Performance** de GitHub Actions corre lo mismo a mano y no es un check obligatorio. Solo comprueba que la prueba funciona: los servidores de GitHub cambian de una corrida a otra, así que el resultado de CP-13 es el de este documento.

## Pruebas del backend y del frontend

El 01/01/2027, después de las corridas:

| Comando | Pruebas | Fallos | Resultado |
| --- | --- | --- | --- |
| `.\mvnw.cmd clean verify` (en `backend/`, en una copia del código fuera de VS Code) | 1.646 | 0 | Correcto. Cobertura de líneas 95,7 % (el mínimo es 70 %) |
| `npx ng test --watch=false` (en `frontend/`) | 831 en 136 archivos | 0 | Correcto |
| `npx ng build` (en `frontend/`) | — | — | Correcto |
