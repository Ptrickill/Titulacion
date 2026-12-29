# Estándar de diseño de las vistas (TEC-18, RHE-100)

Reglas de ancho, densidad y organización de las páginas del frontend. Toda vista nueva las sigue; la prueba unitaria de las rutas y la prueba de Playwright las comprueban.

## 1. Clases de ventana

Se usan las clases de ventana de Material 3. Los puntos de corte viven en `frontend/src/styles/_breakpoints.scss`:

| Clase | Ancho de la ventana | Uso típico |
|---|---|---|
| `compact` | menos de 600 px | teléfono vertical |
| `medium` | 600 a 839 px | teléfono horizontal, tableta vertical |
| `expanded` | 840 a 1199 px | tableta horizontal, portátil pequeña |
| `large` | 1200 a 1599 px | portátil (1366 px) |
| `extra-large` | 1600 px o más | monitor (1920 px) |

En SCSS: `@use 'breakpoints' as bp;` y después `@include bp.from(expanded) { … }` (desde esa clase) o `@include bp.below(medium) { … }` (por debajo de esa clase). `angular.json` agrega `src/styles` a `includePaths`, así que el `@use` funciona en cualquier componente, también en los estilos en línea.

## 2. Tipos de vista (layout)

Cada ruta declara su tipo con `data: layout('…')` (`shared/layout/page-layout.ts`). `AppShell` lee el tipo de la ruta más profunda y pone la clase `layout-<tipo>` en `<main class="page">`, que mide como máximo el ancho del tipo más los dos márgenes (`--re-page-gutter`) y queda centrado: a 1920 px, 1008, 1328 y 1488 px.

| Tipo | Ancho máximo del contenido | Para qué |
|---|---|---|
| `form` | 960 px (`--re-layout-form`) | formularios y fichas: ficha del paciente, ficha del personal, crear o editar el historial, expediente de HU-09. Dos columnas desde `expanded`; las fichas largas usan tres o cuatro (`app-form-section [columns]`). |
| `data` | 1280 px (`--re-layout-data`) | listas y reportes: Registro de Pacientes, Gestión de Personal, Mis Pacientes, Reportes, Auditoría, Solicitudes de eliminación. |
| `board` | 1440 px (`--re-layout-board`) | tableros y espacios de trabajo: los inicios, las agendas, Horarios y asignaciones, Equipos, el portal y el expediente del paciente con sus pestañas ("Registrar sesión", "Valoración"…). |

**Declarar una ruta:**

```ts
import { layout } from '../../shared/layout/page-layout';

{ path: 'patients', title: 'Registro de Pacientes', data: layout('data'), loadComponent: … }
// con otros datos:
{ path: 'edit', data: { mode: 'edit', ...layout('form') } satisfies ClinicalRecordFormData, … }
```

Una ruta hija hereda el tipo de su padre (las pestañas del expediente heredan `board`). `page-layout.spec.ts` recorre de forma recursiva los arreglos de rutas de cada rol, con los hijos y las rutas diferidas, y falla si una página no tiene tipo (propio o heredado) o si el valor no es `form`, `data` ni `board`.

**Rejilla de 12 columnas con paneles laterales:** dentro del ancho del tipo, las vistas anchas reparten el espacio en una columna principal y un panel lateral (7 y 5 columnas: el plan y los objetivos SMART de "Diagnóstico y plan", la reevaluación y el enlace a los exámenes; o una columna fija de 360 px: los datos de la sesión en "Registrar sesión", fijos al desplazarse). Por debajo de `large` el panel pasa debajo de la columna principal.

**Campos legibles:** cada campo conserva un ancho legible y no se estira: texto libre hasta 680 px (`--re-field-max-width`, unos 70 caracteres por línea), nombres, correos y selectores hasta 360 px (`--re-field-medium`) y fechas, horas y números hasta 200 px (`--re-field-short`).

**Etiquetas que nunca se cortan:** la etiqueta flotante de Material es de una sola línea. Una etiqueta larga va encima del campo, en una `label` propia (las notas de "Registrar sesión"); un `mat-select` cuyo valor puede ser largo lleva la clase global `re-wrap-select` (`styles.scss`), que lo parte en líneas (estado de la sesión, provincia, cantón y parroquia, tratamiento del examen, intervenciones y ejercicios); en el teléfono los chips se parten en líneas, la edad va debajo de "Fecha de nacimiento" y el paso activo del registro de personas muestra su nombre completo.

**Tablas:** cada columna mide según su contenido (`width` en `app-data-table`), los números van a la derecha con cifras tabulares (`numeric`), las acciones al final y el encabezado queda fijo justo debajo de la cabecera de `AppShell` (`top: var(--re-header-height)`), sin taparla ni quedar oculto: la cabecera tiene `z-index: 3`, los encabezados fijos 1 o 2. Un contenedor con desplazamiento horizontal rompe `position: sticky`: se usa `overflow-x: clip`.

**Tarjetas de indicadores** del mismo tamaño en cada fila y espaciado en múltiplos de 4 y 8 px (`--re-space-*`).

## 3. Tokens

En `frontend/src/styles/_tokens.scss` (reemplazan a `--re-content-max-width`, que se eliminó):

| Token | Valor |
|---|---|
| `--re-layout-form` | 960px |
| `--re-layout-data` | 1280px |
| `--re-layout-board` | 1440px |
| `--re-field-max-width` | 680px (texto libre) |
| `--re-field-medium` | 360px (nombres, correos, selectores) |
| `--re-field-short` | 200px (fechas, horas, números) |
| `--re-page-gutter` | 24px (16px por debajo de `expanded`) |
| `--re-header-height` | 72px (alto de la cabecera de `AppShell`; `top` de todo encabezado fijo) |

Los colores siguen siendo los tokens `--re-*` de siempre: ninguna vista usa colores sueltos.

## 4. Densidad

En las vistas `data` y `board`, y solo desde `medium` (600 px), se aplica la densidad -1 de Material (`mat.theme((density: -1))` en `styles.scss`) y se reducen el relleno de las tablas (`--re-table-head-y`, `--re-table-cell-y`) y el espacio bajo el encabezado de la página (`--re-page-header-gap`). En `compact` y en las vistas `form` la densidad es la normal, así los objetivos táctiles miden al menos 44 px en el teléfono.

## 5. Organización

- Encabezado de la página, filtros, tarjetas de indicadores y tablas compactos; los filtros en una fila donde caben.
- Tarjetas en rejillas de 2 a 4 columnas; los campos cortos lado a lado.
- Las fichas largas (paciente, personal) usan 2 o 3 columnas, nunca pestañas.
- En la ficha del paciente, el estado de cada consentimiento ("Vigente", "Revocado", "Pendiente"…) y sus botones siempre están a la vista.
- Ningún dato ni acción se quita para ganar espacio.

## 6. Menú del usuario

El bloque del avatar, el nombre y el rol de la cabecera de `AppShell` es un botón que abre un `mat-menu` con el nombre completo, "Rol: …" y "Cerrar sesión". La barra lateral ya no tiene botón de cierre de sesión. El botón conserva `aria-label="Menú de {nombre}"` también por debajo de 600 px, donde solo se ve el avatar; `matMenuTriggerFor` pone `aria-haspopup` y `aria-expanded`.

## 7. Reflujo (WCAG 2.2, criterio 1.4.10)

Ninguna vista se desplaza en horizontal a 390, 768, 1024, 1366, 1568 ni 1920 px. Una tabla ancha se desplaza dentro de su tarjeta, nunca la página.

**Prueba de Playwright** (`frontend/e2e/layout.spec.ts`, `frontend/playwright.config.ts`): recorre las páginas públicas (login, aviso de privacidad y las de los enlaces de las cuentas) y, con cada cuenta del seed `dev`, todas las vistas de su rol, en los seis anchos. Falla si hay desplazamiento horizontal, si el contenido pasa el ancho máximo de su tipo (o no lo alcanza a 1920 px), si una etiqueta se corta (un texto con puntos suspensivos que no cabe o una etiqueta flotante más ancha que su campo) o si el encabezado fijo de una tabla no queda justo debajo de la cabecera. Solo lee; no simula la API. Desde PRU-01 (RHE-60) corre en cada PR hacia `develop`, en el trabajo "E2E" de GitHub Actions. En local:

```powershell
# desde frontend/: levanta una aplicación desechable en Docker, corre la prueba y la apaga
npm run e2e -- --project=layout

# contra una aplicación que ya corre con el perfil dev
$env:E2E_BASE_URL = "http://localhost:4200"          # el frontend a revisar
$env:E2E_SEED_PASSWORD = "<DEV_SEED_PASSWORD>"       # la contraseña de las cuentas del seed
npm run e2e:layout
```

Usa el Chromium de Playwright (`npx playwright install chromium`, una vez).

## 8. Antes y después

Medido con Playwright en el entorno desechable (backend de Testcontainers con el seed `dev`), **con los mismos datos** en `develop` (antes) y en esta rama (después). Además del seed, se registraron por la aplicación, para la paciente con portal (Rosa Ortiz), sesiones SOAP con mediciones, intervenciones y ejercicios, un mapa del dolor, una reevaluación, un examen con su archivo y un resumen IA pendiente, para que el portal, la línea de tiempo, el mapa, los exámenes y los resúmenes no salgan vacíos. **Altura** es el `scrollHeight` del área de contenido (`mat-sidenav-content`); **pantallas** es esa altura entre la visible (768 px a 1366×768 y 1080 px a 1920×1080; una vista que cabe mide una pantalla). **Ancho usado** es el ancho del contenido de `<main>` a 1920 px, sin los márgenes. **Desborde** es el mayor desplazamiento horizontal después, en los seis anchos (390, 768, 1024, 1366, 1568 y 1920 px; en `develop` también era 0).

**Resultado:**

- A 1920 px cada vista usa el ancho de su tipo: `form` 960 px, `data` 1280 px y `board` 1440 px (antes, todas 852 px).
- Las 87 vistas y diálogos (sección 9), en los seis anchos (522 mediciones): **cero desborde, ninguna etiqueta cortada** y los encabezados fijos de las tablas justo debajo de la cabecera de `AppShell`. En `develop` ningún encabezado de tabla era fijo.
- A 1366×768, **43 de las 51 páginas miden dos pantallas o menos**. Las ocho restantes:
  - `patient-dashboard` (3,2, −31 %) y `physio-record-timeline` (3,48, −8 %): listas que crecen con cada sesión (la lista de sesiones del portal y una tarjeta por sesión en la línea de tiempo).
  - `physio-record-session-edit` (2,48, −36 %): corregir una sesión con el SOAP lleno. El mapa del dolor, las mediciones y los ejercicios de una corrección empiezan plegados, con su resumen en la cabecera ("2 mediciones · Flexión 67°, Extensores de tronco 4/5"); en una sesión nueva quedan abiertos. Poner O y A lado a lado desde 1440 px no ayudaba a 1366 px y dejaba las mediciones sin espacio.
  - Las pestañas de la valoración `-7` Diagnóstico y plan (2,4), `-5` Exploración (2,15) y `-4` Antecedentes (2,1), y la reevaluación (2,18): sobre ellas hay unos 590 px de contexto fijo (cabecera del expediente y sus pestañas, encabezado de la valoración con las alertas, la reevaluación pendiente, el enlace a los exámenes, las notas del registro anterior y las pestañas de la valoración) que no se quita, porque ningún dato ni acción se quita para ganar espacio; Diagnóstico y plan muestra además los 29 códigos de la CIF como chips.
  - `physio-agenda` Mi Agenda (2,09): cada cita con sus acciones y sus reservas de equipos, y "Hoy" encima de la semana.
- `physio-record-assessment-2` (Mapa del dolor de la valoración) crece un 7 % (1,98) porque la silueta crece con el ancho del tablero.

| # | Vista | Tipo | 1366×768 antes | 1366×768 después | Cambio | 1920×1080 antes | 1920×1080 después | Ancho usado a 1920 (antes → después) | Desborde (6 anchos) |
|---|---|---|---|---|---|---|---|---|---|
| 1 | patient-dashboard | board | 3540 px (4,61) | 2458 px (3,2) | −31 % | 3542 px (3,28) | 2344 px (2,17) | 852 → 1440 px | 0 |
| 2 | physio-record-session-edit | board | 2980 px (3,88) | 1905 px (2,48) | −36 % | 2981 px (2,76) | 1717 px (1,59) | 852 → 1440 px | 0 |
| 3 | physio-record-timeline | board | 2903 px (3,78) | 2673 px (3,48) | −8 % | 2905 px (2,69) | 2624 px (2,43) | 852 → 1440 px | 0 |
| 4 | physio-record-assessment-7 | board | 2189 px (2,85) | 1843 px (2,4) | −16 % | 2182 px (2,02) | 1685 px (1,56) | 852 → 1440 px | 0 |
| 5 | physio-record-assessment-4 | board | 2043 px (2,66) | 1613 px (2,1) | −21 % | 2041 px (1,89) | 1404 px (1,3) | 852 → 1440 px | 0 |
| 6 | admin-patients | data | 1997 px (2,6) | 1175 px (1,53) | −41 % | 1998 px (1,85) | 1177 px (1,09) | 852 → 1280 px | 0 |
| 7 | physio-record-reassessment | board | 1974 px (2,57) | 1674 px (2,18) | −15 % | 1976 px (1,83) | 1631 px (1,51) | 852 → 1440 px | 0 |
| 8 | physio-record-assessment-5 | board | 1974 px (2,57) | 1651 px (2,15) | −16 % | 1976 px (1,83) | 1523 px (1,41) | 852 → 1440 px | 0 |
| 9 | physio-record-sessions-new | board | 1920 px (2,5) | 1536 px (2) | −20 % | 1922 px (1,78) | 1404 px (1,3) | 852 → 1440 px | 0 |
| 10 | physio-agenda | board | 1905 px (2,48) | 1605 px (2,09) | −16 % | 1901 px (1,76) | 1609 px (1,49) | 852 → 1440 px | 0 |
| 11 | director-audit | data | 1889 px (2,46) | 1213 px (1,58) | −36 % | 1890 px (1,75) | 1210 px (1,12) | 852 → 1280 px | 0 |
| 12 | admin-agenda | board | 1828 px (2,38) | 1482 px (1,93) | −19 % | 1825 px (1,69) | 1426 px (1,32) | 852 → 1440 px | 0 |
| 13 | admin-patient-detail | form | 1789 px (2,33) | 1405 px (1,83) | −21 % | 1782 px (1,65) | 1404 px (1,3) | 852 → 960 px | 0 |
| 14 | admin-patient-detail-no-portal | form | 1789 px (2,33) | 1405 px (1,83) | −21 % | 1782 px (1,65) | 1404 px (1,3) | 852 → 960 px | 0 |
| 15 | admin-patient-detail-pending | form | 1782 px (2,32) | 1421 px (1,85) | −20 % | 1782 px (1,65) | 1426 px (1,32) | 852 → 960 px | 0 |
| 16 | physio-record-assessment-3 | board | 1728 px (2,25) | 1306 px (1,7) | −24 % | 1728 px (1,6) | 1264 px (1,17) | 852 → 1440 px | 0 |
| 17 | physio-clinical-record-view | form | 1720 px (2,24) | 1528 px (1,99) | −11 % | 1728 px (1,6) | 1534 px (1,42) | 852 → 960 px | 0 |
| 18 | director-schedules | board | 1705 px (2,22) | 1444 px (1,88) | −15 % | 1706 px (1,58) | 1447 px (1,34) | 852 → 1440 px | 0 |
| 19 | physio-record-assessment | board | 1636 px (2,13) | 1167 px (1,52) | −29 % | 1631 px (1,51) | 1123 px (1,04) | 852 → 1440 px | 0 |
| 20 | physio-record-assessment-1 | board | 1636 px (2,13) | 1167 px (1,52) | −29 % | 1631 px (1,51) | 1123 px (1,04) | 852 → 1440 px | 0 |
| 21 | director-reports | data | 1605 px (2,09) | 1213 px (1,58) | −24 % | 1598 px (1,48) | 1199 px (1,11) | 852 → 1280 px | 0 |
| 22 | physio-record-body-chart | board | 1498 px (1,95) | 1467 px (1,91) | −2 % | 1490 px (1,38) | 1426 px (1,32) | 852 → 1440 px | 0 |
| 23 | admin-audit | data | 1475 px (1,92) | 968 px (1,26) | −34 % | 1469 px (1,36) | 1080 px (1) | 852 → 1280 px | 0 |
| 24 | director-staff-detail | form | 1452 px (1,89) | 1283 px (1,67) | −12 % | 1458 px (1,35) | 1285 px (1,19) | 852 → 960 px | 0 |
| 25 | physio-record-assessment-2 | board | 1421 px (1,85) | 1521 px (1,98) | +7 % | 1426 px (1,32) | 1706 px (1,58) | 852 → 1440 px | 0 |
| 26 | physio-patients | data | 1413 px (1,84) | 998 px (1,3) | −29 % | 1415 px (1,31) | 1080 px (1) | 852 → 1280 px | 0 |
| 27 | physio-record-ai-summaries | board | 1213 px (1,58) | 1060 px (1,38) | −13 % | 1220 px (1,13) | 1080 px (1) | 852 → 1440 px | 0 |
| 28 | director-staff | data | 1144 px (1,49) | 899 px (1,17) | −21 % | 1145 px (1,06) | 1080 px (1) | 852 → 1280 px | 0 |
| 29 | physio-record-sessions | board | 1075 px (1,4) | 922 px (1,2) | −14 % | 1080 px (1) | 1080 px (1) | 852 → 1440 px | 0 |
| 30 | public-privacy-notice | pública | 1014 px (1,32) | 1014 px (1,32) | 0 % | 1080 px (1) | 1080 px (1) | — → — px | 0 |
| 31 | director-staff-detail-reception | form | 1006 px (1,31) | 837 px (1,09) | −17 % | 1080 px (1) | 1080 px (1) | 852 → 960 px | 0 |
| 32 | physio-record-assessment-6 | board | 968 px (1,26) | 906 px (1,18) | −6 % | 1080 px (1) | 1080 px (1) | 852 → 1440 px | 0 |
| 33 | physio-record-plan | board | 883 px (1,15) | 829 px (1,08) | −6 % | 1080 px (1) | 1080 px (1) | 852 → 1440 px | 0 |
| 34 | admin-equipment | board | 868 px (1,13) | 845 px (1,1) | −3 % | 1080 px (1) | 1080 px (1) | 852 → 1440 px | 0 |
| 35 | director-equipment | board | 868 px (1,13) | 768 px (1) | −12 % | 1080 px (1) | 1080 px (1) | 852 → 1440 px | 0 |
| 36 | physio-equipment | board | 868 px (1,13) | 845 px (1,1) | −3 % | 1080 px (1) | 1080 px (1) | 852 → 1440 px | 0 |
| 37 | physio-my-schedule | board | 806 px (1,05) | 776 px (1,01) | −4 % | 1080 px (1) | 1080 px (1) | 852 → 1440 px | 0 |
| 38 | physio-record-exams | board | 799 px (1,04) | 768 px (1) | −4 % | 1080 px (1) | 1080 px (1) | 852 → 1440 px | 0 |
| 39 | physio-home | board | 783 px (1,02) | 768 px (1) | −2 % | 1080 px (1) | 1080 px (1) | 852 → 1440 px | 0 |
| 40 | physio-clinical-record-edit | form | 783 px (1,02) | 768 px (1) | −2 % | 1080 px (1) | 1080 px (1) | 852 → 960 px | 0 |
| 41 | public-login | pública | 768 px (1) | 768 px (1) | 0 % | 1080 px (1) | 1080 px (1) | — → — px | 0 |
| 42 | public-login-idle | pública | 768 px (1) | 768 px (1) | 0 % | 1080 px (1) | 1080 px (1) | — → — px | 0 |
| 43 | public-forgot-password | pública | 768 px (1) | 768 px (1) | 0 % | 1080 px (1) | 1080 px (1) | — → — px | 0 |
| 44 | public-activate | pública | 768 px (1) | 768 px (1) | 0 % | 1080 px (1) | 1080 px (1) | — → — px | 0 |
| 45 | public-reset | pública | 768 px (1) | 768 px (1) | 0 % | 1080 px (1) | 1080 px (1) | — → — px | 0 |
| 46 | public-activate-no-token | pública | 768 px (1) | 768 px (1) | 0 % | 1080 px (1) | 1080 px (1) | — → — px | 0 |
| 47 | public-confirm-email | pública | 768 px (1) | 768 px (1) | 0 % | 1080 px (1) | 1080 px (1) | — → — px | 0 |
| 48 | admin-home | board | 768 px (1) | 768 px (1) | 0 % | 1080 px (1) | 1080 px (1) | 852 → 1440 px | 0 |
| 49 | director-data-requests | data | 768 px (1) | 768 px (1) | 0 % | 1080 px (1) | 1080 px (1) | 852 → 1280 px | 0 |
| 50 | physio-record-summary | board | 768 px (1) | 768 px (1) | 0 % | 1080 px (1) | 1080 px (1) | 852 → 1440 px | 0 |
| 51 | physio-clinical-record-new | form | 768 px (1) | 768 px (1) | 0 % | 1080 px (1) | 1080 px (1) | 852 → 960 px | 0 |

Las páginas públicas (login, aviso de privacidad y las de los enlaces de las cuentas) no están dentro de `AppShell`: no tienen tipo y su tarjeta mantiene su ancho.

Capturas en `docs/screenshots/tec-18-layout/`: `before-NN-*` (en `develop`, con el seed) y `after-NN-*` (en esta rama, con los datos de arriba), a 1366 y 390 px, de las once vistas más altas del paso 1; `revision-1366/`, la captura a 1366 px de cada vista y diálogo revisado; y `propuesta/`, las muestras de la propuesta del paso 1 (a 390, 1366 y 1920 px).

## 9. Vistas y diálogos revisados

Cada uno se revisó a 390, 768, 1024, 1366, 1568 y 1920 px (desborde de la página y del diálogo, etiquetas cortadas, alto y encabezado fijo). El enlace abre su captura a 1366 px; entre paréntesis, su alto en pantallas a 1366×768 (en un diálogo, el de la página que queda debajo).

- **Páginas públicas** (8): [Activar cuenta](../screenshots/tec-18-layout/revision-1366/public-activate-1366.png) (1); [Activar cuenta sin enlace](../screenshots/tec-18-layout/revision-1366/public-activate-no-token-1366.png) (1); [Confirmar el correo nuevo](../screenshots/tec-18-layout/revision-1366/public-confirm-email-1366.png) (1); [¿Olvidó su contraseña?](../screenshots/tec-18-layout/revision-1366/public-forgot-password-1366.png) (1); [Login](../screenshots/tec-18-layout/revision-1366/public-login-1366.png) (1); [Login tras el cierre por inactividad](../screenshots/tec-18-layout/revision-1366/public-login-idle-1366.png) (1); [Aviso de privacidad](../screenshots/tec-18-layout/revision-1366/public-privacy-notice-1366.png) (1,32); [Restablecer contraseña](../screenshots/tec-18-layout/revision-1366/public-reset-1366.png) (1).
- **Recepción** (23): [Agenda](../screenshots/tec-18-layout/revision-1366/admin-agenda-1366.png) (1,93); [Auditoría](../screenshots/tec-18-layout/revision-1366/admin-audit-1366.png) (1,26); [Equipos (ocupación)](../screenshots/tec-18-layout/revision-1366/admin-equipment-1366.png) (1,1); [Inicio](../screenshots/tec-18-layout/revision-1366/admin-home-1366.png) (1); [Ficha del paciente con portal](../screenshots/tec-18-layout/revision-1366/admin-patient-detail-1366.png) (1,83); [Ficha del paciente sin portal](../screenshots/tec-18-layout/revision-1366/admin-patient-detail-no-portal-1366.png) (1,83); [Ficha con "Consentimiento pendiente"](../screenshots/tec-18-layout/revision-1366/admin-patient-detail-pending-1366.png) (1,85); [Registro de Pacientes](../screenshots/tec-18-layout/revision-1366/admin-patients-1366.png) (1,53). Diálogos: [Agendar cita desde un espacio libre](../screenshots/tec-18-layout/revision-1366/admin-dlg-appointment-1366.png) (1,93); [Asistente "Agendar cita"](../screenshots/tec-18-layout/revision-1366/admin-dlg-booking-1366.png) (1,93); [Asistente "Agendar serie"](../screenshots/tec-18-layout/revision-1366/admin-dlg-booking-series-1366.png) (1,93); [Cancelar cita](../screenshots/tec-18-layout/revision-1366/admin-dlg-cancel-appointment-1366.png) (1,93); [Crear acceso al portal](../screenshots/tec-18-layout/revision-1366/admin-dlg-create-portal-1366.png) (1,83); [Registrar firma (texto del consentimiento)](../screenshots/tec-18-layout/revision-1366/admin-dlg-legal-text-1366.png) (1,85); [Editar paciente: identificación](../screenshots/tec-18-layout/revision-1366/admin-dlg-person-edit-1-1366.png) (1,83); [Editar paciente: datos personales y contacto](../screenshots/tec-18-layout/revision-1366/admin-dlg-person-edit-2-1366.png) (1,83); [Editar paciente: datos de admisión](../screenshots/tec-18-layout/revision-1366/admin-dlg-person-edit-3-1366.png) (1,83); [Editar paciente: revisión](../screenshots/tec-18-layout/revision-1366/admin-dlg-person-edit-4-1366.png) (1,83); [Registrar usuario: tipo de usuario](../screenshots/tec-18-layout/revision-1366/admin-dlg-person-new-1366.png) (1,53); [Registrar usuario: cédula ya registrada](../screenshots/tec-18-layout/revision-1366/admin-dlg-person-new-id-duplicate-1366.png) (1,53); [Registrar solicitud del titular](../screenshots/tec-18-layout/revision-1366/admin-dlg-register-request-1366.png) (1,83); [Resolver solicitud del titular](../screenshots/tec-18-layout/revision-1366/admin-dlg-request-response-1366.png) (1,83); [Revocar consentimiento](../screenshots/tec-18-layout/revision-1366/admin-dlg-revoke-consent-1366.png) (1,83).
- **Dirección operativa** (18): [Auditoría](../screenshots/tec-18-layout/revision-1366/director-audit-1366.png) (1,58); [Solicitudes de eliminación](../screenshots/tec-18-layout/revision-1366/director-data-requests-1366.png) (1); [Equipos (catálogo)](../screenshots/tec-18-layout/revision-1366/director-equipment-1366.png) (1); [Reportes](../screenshots/tec-18-layout/revision-1366/director-reports-1366.png) (1,58); [Horarios y asignaciones](../screenshots/tec-18-layout/revision-1366/director-schedules-1366.png) (1,88); [Gestión de Personal](../screenshots/tec-18-layout/revision-1366/director-staff-1366.png) (1,17); [Ficha de un fisioterapeuta](../screenshots/tec-18-layout/revision-1366/director-staff-detail-1366.png) (1,67); [Ficha de la recepción](../screenshots/tec-18-layout/revision-1366/director-staff-detail-reception-1366.png) (1,09). Diálogos: [Desactivar cuenta (aviso de citas)](../screenshots/tec-18-layout/revision-1366/director-dlg-deactivate-1366.png) (1,67); [Aceptar eliminación](../screenshots/tec-18-layout/revision-1366/director-dlg-erasure-accept-1366.png) (1); [Rechazar eliminación](../screenshots/tec-18-layout/revision-1366/director-dlg-erasure-reject-1366.png) (1); [Programar mantenimiento](../screenshots/tec-18-layout/revision-1366/director-dlg-maintenance-1366.png) (1); [Reasignar fisioterapeuta](../screenshots/tec-18-layout/revision-1366/director-dlg-reassign-1366.png) (1,88); [Editar horario](../screenshots/tec-18-layout/revision-1366/director-dlg-schedule-editor-1366.png) (1,88); [Editar personal](../screenshots/tec-18-layout/revision-1366/director-dlg-staff-edit-1366.png) (1,67); [Registrar usuario: personal y rol](../screenshots/tec-18-layout/revision-1366/director-dlg-staff-new-1366.png) (1,17); [Registrar personal: identificación](../screenshots/tec-18-layout/revision-1366/director-dlg-staff-new-id-1366.png) (1,17); [Registrar equipo](../screenshots/tec-18-layout/revision-1366/director-dlg-unit-1366.png) (1).
- **Fisioterapeuta** (36): [Mi Agenda](../screenshots/tec-18-layout/revision-1366/physio-agenda-1366.png) (2,09); [Editar historial](../screenshots/tec-18-layout/revision-1366/physio-clinical-record-edit-1366.png) (1); [Nuevo historial](../screenshots/tec-18-layout/revision-1366/physio-clinical-record-new-1366.png) (1); [Historial y exportación (HU-09)](../screenshots/tec-18-layout/revision-1366/physio-clinical-record-view-1366.png) (1,99); [Equipos (ocupación)](../screenshots/tec-18-layout/revision-1366/physio-equipment-1366.png) (1,1); [Inicio](../screenshots/tec-18-layout/revision-1366/physio-home-1366.png) (1); [Mi horario](../screenshots/tec-18-layout/revision-1366/physio-my-schedule-1366.png) (1,01); [Mis Pacientes](../screenshots/tec-18-layout/revision-1366/physio-patients-1366.png) (1,3); [Expediente: Resúmenes IA](../screenshots/tec-18-layout/revision-1366/physio-record-ai-summaries-1366.png) (1,38); [Expediente: Valoración](../screenshots/tec-18-layout/revision-1366/physio-record-assessment-1366.png) (1,52); [Valoración: Anamnesis](../screenshots/tec-18-layout/revision-1366/physio-record-assessment-1-1366.png) (1,52); [Valoración: Mapa del dolor](../screenshots/tec-18-layout/revision-1366/physio-record-assessment-2-1366.png) (1,98); [Valoración: Banderas](../screenshots/tec-18-layout/revision-1366/physio-record-assessment-3-1366.png) (1,7); [Valoración: Antecedentes](../screenshots/tec-18-layout/revision-1366/physio-record-assessment-4-1366.png) (2,1); [Valoración: Exploración](../screenshots/tec-18-layout/revision-1366/physio-record-assessment-5-1366.png) (2,15); [Valoración: Escalas funcionales](../screenshots/tec-18-layout/revision-1366/physio-record-assessment-6-1366.png) (1,18); [Valoración: Diagnóstico y plan](../screenshots/tec-18-layout/revision-1366/physio-record-assessment-7-1366.png) (2,4); [Expediente: Mapa del dolor (evolución)](../screenshots/tec-18-layout/revision-1366/physio-record-body-chart-1366.png) (1,91); [Expediente: Exámenes](../screenshots/tec-18-layout/revision-1366/physio-record-exams-1366.png) (1); [Expediente: Plan y asignación](../screenshots/tec-18-layout/revision-1366/physio-record-plan-1366.png) (1,08); [Reevaluación y comparación](../screenshots/tec-18-layout/revision-1366/physio-record-reassessment-1366.png) (2,18); [Corregir sesión (SOAP lleno)](../screenshots/tec-18-layout/revision-1366/physio-record-session-edit-1366.png) (2,48); [Lista de sesiones](../screenshots/tec-18-layout/revision-1366/physio-record-sessions-1366.png) (1,2); [Registrar sesión](../screenshots/tec-18-layout/revision-1366/physio-record-sessions-new-1366.png) (2); [Expediente: Resumen](../screenshots/tec-18-layout/revision-1366/physio-record-summary-1366.png) (1); [Expediente: Sesiones y línea de tiempo](../screenshots/tec-18-layout/revision-1366/physio-record-timeline-1366.png) (3,48). Diálogos: [Validar el resumen IA](../screenshots/tec-18-layout/revision-1366/physio-dlg-approve-summary-1366.png) (1,38); [Cambiar responsable](../screenshots/tec-18-layout/revision-1366/physio-dlg-change-responsible-1366.png) (1,08); [Cambiar estado del tratamiento](../screenshots/tec-18-layout/revision-1366/physio-dlg-change-status-1366.png) (1,08); [Descartar el resumen IA](../screenshots/tec-18-layout/revision-1366/physio-dlg-discard-summary-1366.png) (1,38); [Registrar examen](../screenshots/tec-18-layout/revision-1366/physio-dlg-exam-1366.png) (1); [Visor de la imagen de un examen](../screenshots/tec-18-layout/revision-1366/physio-dlg-exam-viewer-1366.png) (1); [Objetivo SMART](../screenshots/tec-18-layout/revision-1366/physio-dlg-goal-1366.png) (2,4); [Reservar equipo](../screenshots/tec-18-layout/revision-1366/physio-dlg-reserve-equipment-1366.png) (2,09); [Versiones de una sesión](../screenshots/tec-18-layout/revision-1366/physio-dlg-session-versions-1366.png) (1,2); [Datos que se enviarán al asistente IA](../screenshots/tec-18-layout/revision-1366/physio-dlg-summary-input-1366.png) (1,38).
- **Paciente** (2): [Portal del paciente](../screenshots/tec-18-layout/revision-1366/patient-dashboard-1366.png) (3,2). Diálogos: [Aceptar un consentimiento](../screenshots/tec-18-layout/revision-1366/patient-dlg-consent-1366.png) (3,2).
