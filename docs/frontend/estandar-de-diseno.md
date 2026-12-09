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

Cada ruta declara su tipo con `data: layout('…')` (`shared/layout/page-layout.ts`). `AppShell` lee el tipo de la ruta más profunda y pone la clase `layout-<tipo>` en `<main class="page">`.

| Tipo | Ancho máximo del contenido | Para qué |
|---|---|---|
| `form` | 1100 px (`--re-layout-form`) | formularios y fichas: ficha del paciente, ficha del personal, crear o editar el historial, expediente de HU-09. Dos columnas desde `expanded`; las fichas largas usan tres o cuatro (`app-form-section [columns]`). |
| `data` | 1440 px (`--re-layout-data`) | listas y reportes: Registro de Pacientes, Gestión de Personal, Mis Pacientes, Reportes, Auditoría, Solicitudes de eliminación. |
| `board` | todo el ancho (`--re-layout-board: none`) | tableros y espacios de trabajo: los inicios, las agendas, Horarios y asignaciones, Equipos, el portal y el expediente del paciente con sus pestañas ("Registrar sesión", "Valoración"…). |

**Declarar una ruta:**

```ts
import { layout } from '../../shared/layout/page-layout';

{ path: 'patients', title: 'Registro de Pacientes', data: layout('data'), loadComponent: … }
// con otros datos:
{ path: 'edit', data: { mode: 'edit', ...layout('form') } satisfies ClinicalRecordFormData, … }
```

Una ruta hija hereda el tipo de su padre (las pestañas del expediente heredan `board`). `page-layout.spec.ts` recorre de forma recursiva los arreglos de rutas de cada rol, con los hijos y las rutas diferidas, y falla si una página no tiene tipo (propio o heredado) o si el valor no es `form`, `data` ni `board`.

**Campos legibles en un `board`:** en los formularios largos que ocupan todo el ancho, las columnas se reparten el espacio, pero cada campo de texto conserva un ancho máximo legible (`--re-field-max-width`, 760 px) y no se estira a 1920 px.

## 3. Tokens

En `frontend/src/styles/_tokens.scss` (reemplazan a `--re-content-max-width`, que se eliminó):

| Token | Valor |
|---|---|
| `--re-layout-form` | 1100px |
| `--re-layout-data` | 1440px |
| `--re-layout-board` | none |
| `--re-field-max-width` | 760px |
| `--re-page-gutter` | 24px (16px por debajo de `expanded`) |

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

**Prueba de Playwright** (`frontend/e2e/layout.spec.ts`, `frontend/playwright.config.ts`): entra con cada cuenta del seed `dev`, recorre todas las vistas de su rol en los seis anchos y falla si hay desplazamiento horizontal o si una vista `data` o `board` mide menos de 1300 px de ancho a 1920 px. Solo lee; no simula la API. Corre en local contra una aplicación con el seed:

```powershell
# desde frontend/, con el backend (perfil dev) y el frontend corriendo
$env:E2E_BASE_URL = "http://localhost:4200"          # el frontend a revisar
$env:E2E_SEED_PASSWORD = "<DEV_SEED_PASSWORD>"       # la contraseña de las cuentas del seed
npm run e2e:layout
```

Usa el Chrome instalado (`channel: 'chrome'`). Entrará a la CI con el trabajo de Playwright del sprint 6.

## 8. Antes y después

Medido con Playwright sobre la aplicación con el seed `dev` (backend de Testcontainers y servidor de desarrollo), antes en `develop` y después en esta rama. **Altura** es el `scrollHeight` del área de contenido (`mat-sidenav-content`); **pantallas** es esa altura entre la altura visible (768 px a 1366×768 y 1080 px a 1920×1080; una vista que cabe mide una pantalla). **Ancho usado** es el ancho del contenido de `<main>` a 1920 px. **Desborde** es el desplazamiento horizontal en los seis anchos (390, 768, 1024, 1366, 1568 y 1920 px).

> **El seed tiene pocos datos clínicos:** un tratamiento tiene pocas sesiones, una sola valoración y ningún examen. Con datos reales, la línea de tiempo, las sesiones, la reevaluación y los exámenes crecen; el ancho y la densidad sí se mantienen.

Las diez vistas más altas antes del cambio (1 a 10) debían quedar en dos pantallas (1536 px) o bajar un 30 %: **todas quedan en dos pantallas o menos**. Antes, a 1920 px, todas las vistas usaban 852 de 1672 px (49 % vacío); ahora las vistas `data` usan 1440 px y las `board` 1624 px (menos de un tercio vacío).

| # | Vista | 1366×768 antes | 1366×768 después | Cambio | 1920×1080 antes | 1920×1080 después | Ancho usado a 1920 (antes → después) | Desborde (6 anchos) |
|---|---|---|---|---|---|---|---|---|
| 1 | physio/session-new | 1920 px (2,5) | 1510 px (1,97) | −21 % | 1920 px (1,78) | 1312 px (1,21) | 852 → 1624 px | 0 → 0 |
| 2 | admin/agenda | 1906 px (2,48) | 1504 px (1,96) | −21 % | 1906 px (1,76) | 1332 px (1,23) | 852 → 1624 px | 0 → 0 |
| 3 | director/audit | 1887 px (2,46) | 1211 px (1,58) | −36 % | 1887 px (1,75) | 1211 px (1,12) | 852 → 1440 px | 0 → 0 |
| 4 | admin/patients | 1793 px (2,33) | 1189 px (1,55) | −34 % | 1793 px (1,66) | 1155 px (1,07) | 852 → 1440 px | 0 → 0 |
| 5 | physio/clinical-record-view | 1743 px (2,27) | 1511 px (1,97) | −13 % | 1743 px (1,61) | 1511 px (1,4) | 852 → 1100 px | 0 → 0 |
| 6 | physio/agenda | 1709 px (2,23) | 1481 px (1,93) | −13 % | 1709 px (1,58) | 1249 px (1,16) | 852 → 1624 px | 0 → 0 |
| 7 | director/schedules | 1702 px (2,22) | 1448 px (1,89) | −15 % | 1702 px (1,58) | 1448 px (1,34) | 852 → 1624 px | 0 → 0 |
| 8 | admin/patient-detail | 1676 px (2,18) | 1296 px (1,69) | −23 % | 1676 px (1,55) | 1296 px (1,2) | 852 → 1100 px | 0 → 0 |
| 9 | physio/record-assessment | 1635 px (2,13) | 1151 px (1,5) | −30 % | 1635 px (1,51) | 1080 px (1) | 852 → 1624 px | 0 → 0 |
| 10 | director/reports | 1602 px (2,09) | 1446 px (1,88) | −10 % | 1602 px (1,48) | 1426 px (1,32) | 852 → 1440 px | 0 → 0 |
| 11 | director/staff-detail | 1455 px (1,89) | 1287 px (1,68) | −12 % | 1455 px (1,35) | 1287 px (1,19) | 852 → 1100 px | 0 → 0 |
| 12 | physio/patients | 1413 px (1,84) | 1001 px (1,3) | −29 % | 1413 px (1,31) | 1080 px (1) | 852 → 1440 px | 0 → 0 |
| 13 | patient/dashboard | 1324 px (1,72) | 1276 px (1,66) | −4 % | 1324 px (1,23) | 1276 px (1,18) | 852 → 1624 px | 0 → 0 |
| 14 | director/staff | 1148 px (1,49) | 848 px (1,1) | −26 % | 1148 px (1,06) | 1080 px (1) | 852 → 1440 px | 0 → 0 |
| 15 | physio/record-timeline | 913 px (1,19) | 877 px (1,14) | −4 % | 1080 px (1) | 1080 px (1) | 852 → 1624 px | 0 → 0 |
| 16 | physio/record-plan | 881 px (1,15) | 829 px (1,08) | −6 % | 1080 px (1) | 1080 px (1) | 852 → 1624 px | 0 → 0 |
| 17 | physio/record-ai-summaries | 877 px (1,14) | 829 px (1,08) | −5 % | 1080 px (1) | 1080 px (1) | 852 → 1624 px | 0 → 0 |
| 18 | admin/equipment | 870 px (1,13) | 842 px (1,1) | −3 % | 1080 px (1) | 1080 px (1) | 852 → 1624 px | 0 → 0 |
| 19 | physio/equipment | 870 px (1,13) | 842 px (1,1) | −3 % | 1080 px (1) | 1080 px (1) | 852 → 1624 px | 0 → 0 |
| 20 | director/equipment | 865 px (1,13) | 768 px (1) | −11 % | 1080 px (1) | 1080 px (1) | 852 → 1624 px | 0 → 0 |
| 21 | physio/my-schedule | 805 px (1,05) | 777 px (1,01) | −3 % | 1080 px (1) | 1080 px (1) | 852 → 1624 px | 0 → 0 |
| 22 | physio/clinical-record-edit | 805 px (1,05) | 769 px (1) | −4 % | 1080 px (1) | 1080 px (1) | 852 → 1100 px | 0 → 0 |
| 23 | physio/home | 784 px (1,02) | 768 px (1) | −2 % | 1080 px (1) | 1080 px (1) | 852 → 1624 px | 0 → 0 |
| 24 | admin/home | 768 px (1) | 768 px (1) | 0 % | 1080 px (1) | 1080 px (1) | 852 → 1624 px | 0 → 0 |
| 25 | admin/audit | 768 px (1) | 768 px (1) | 0 % | 1080 px (1) | 1080 px (1) | 852 → 1440 px | 0 → 0 |
| 26 | director/data-requests | 768 px (1) | 768 px (1) | 0 % | 1080 px (1) | 1080 px (1) | 852 → 1440 px | 0 → 0 |
| 27 | physio/record-summary | 768 px (1) | 768 px (1) | 0 % | 1080 px (1) | 1080 px (1) | 852 → 1624 px | 0 → 0 |
| 28 | physio/record-reassessment | 768 px (1) | 768 px (1) | 0 % | 1080 px (1) | 1080 px (1) | 852 → 1624 px | 0 → 0 |
| 29 | physio/record-body-chart | 768 px (1) | 768 px (1) | 0 % | 1080 px (1) | 1080 px (1) | 852 → 1624 px | 0 → 0 |
| 30 | physio/record-exams | 768 px (1) | 768 px (1) | 0 % | 1080 px (1) | 1080 px (1) | 852 → 1624 px | 0 → 0 |
| 31 | physio/record-sessions | 768 px (1) | 768 px (1) | 0 % | 1080 px (1) | 1080 px (1) | 852 → 1624 px | 0 → 0 |
| 32 | physio/clinical-record-new | 768 px (1) | 768 px (1) | 0 % | 1080 px (1) | 1080 px (1) | 852 → 1100 px | 0 → 0 |

Vistas: `physio/session-new` "Registrar sesión"; `admin/agenda` Agenda de la recepción; `director/audit` y `admin/audit` Auditoría; `admin/patients` Registro de Pacientes; `physio/clinical-record-view` Historial y exportación (HU-09); `physio/agenda` Mi Agenda; `director/schedules` Horarios y asignaciones; `admin/patient-detail` ficha del paciente; `physio/record-assessment` Valoración; `director/reports` Reportes; `director/staff-detail` ficha del personal; `physio/patients` Mis Pacientes; `patient/dashboard` portal del paciente; `director/staff` Gestión de Personal; `physio/record-*` las pestañas del expediente; `*/equipment` Equipos; `physio/my-schedule` Mi horario; `physio/clinical-record-edit` y `-new` editar y crear el historial; `*/home` los inicios; `director/data-requests` Solicitudes de eliminación.

Capturas en `docs/screenshots/tec-18-layout/` (`before-NN-*` y `after-NN-*`, a 1366 y 390 px, de las once vistas más altas).
