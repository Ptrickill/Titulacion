# Rehab Elite

[![CI](https://github.com/Ptrickill/Titulacion/actions/workflows/ci.yml/badge.svg?branch=develop)](https://github.com/Ptrickill/Titulacion/actions/workflows/ci.yml)
<!-- TODO: reemplazar Ptrickill_Titulacion por la clave del proyecto en SonarQube Cloud si es otra (docs/deployment/sonarqube.md) -->
[![Quality Gate Status](https://sonarcloud.io/api/project_badges/measure?project=Ptrickill_Titulacion&metric=alert_status)](https://sonarcloud.io/summary/new_code?id=Ptrickill_Titulacion)
[![Coverage](https://sonarcloud.io/api/project_badges/measure?project=Ptrickill_Titulacion&metric=coverage)](https://sonarcloud.io/summary/new_code?id=Ptrickill_Titulacion)

Clinical management and therapy follow-up web system for a physiotherapy clinic in Quito, Ecuador. Capstone project.

It covers patient registration and clinical records, treatments with ICD-10 diagnoses, therapy sessions with pain-score tracking, AI-assisted treatment summaries (always reviewed by a physiotherapist), a read-only patient portal and reports for the operations director. Every action on clinical data is recorded in an append-only audit log.

The user interface and API error messages are in Spanish; code, database objects and technical documentation are in English.

## Tech stack

| Layer | Technology |
|---|---|
| Backend | Java 21, Spring Boot 4.1, Spring Security (JWT HS256 / OAuth2 Resource Server), Spring Data JPA, Flyway, Spring Modulith, Bean Validation, MapStruct, springdoc-openapi |
| Frontend | Angular 22 + Angular Material |
| Database | PostgreSQL 16 |
| AI | Claude API (Anthropic) |
| Testing | JUnit 5, Mockito, Testcontainers, Vitest, Playwright |
| Quality | JaCoCo and Vitest coverage (v8), SonarQube Cloud |

## Project structure

```
rehab-elite/
├── backend/                         Spring Boot REST API (modular monolith)
│   ├── Dockerfile                   deployment image (Render, compose profile "full")
│   └── src/main/
│       ├── java/ec/rehabelite/
│       │   ├── auth/                users (create, activate/deactivate), JWT login, security
│       │   ├── patients/            patient registration (national ID check), search and personal data updates
│       │   ├── clinicalrecords/     clinical records (full audited view, history edits), treatments, ICD-10 catalog,
│       │   │                        responsible physiotherapists and status changes with their history;
│       │   │                        structured physiotherapy assessment: history, anamnesis, flags, examination,
│       │   │                        functional scales, ICF plan, SMART goals and procedure consents (MEJ-08);
│       │   │                        catalog of the body chart zones and pain map of the initial assessment (MEJ-09);
│       │   │                        reassessments every N sessions, their comparison and the physiotherapist's
│       │   │                        "Inicio" (MEJ-10)
│       │   ├── sessions/            therapy sessions in SOAP format, registered from an appointment or not, their
│       │   │                        optional pain map and the body chart evolution (MEJ-09, MEJ-10)
│       │   ├── aisummary/           AI summaries
│       │   ├── appointments/        agenda of appointments: booking, rescheduling, attendance (MEJ-07);
│       │   │                        cancels the orphan appointments of inactive physiotherapists and of
│       │   │                        patients who can no longer receive care (TEC-17)
│       │   ├── portal/              patient portal (treatment progress, upcoming appointments, colours of the pain map,
│       │   │                        home exercises of each session)
│       │   ├── reports/             operational reports
│       │   ├── audit/               append-only audit log (read-only API: all of it for the director, the patients' part for the reception)
│       │   │                        and Hibernate Envers revisions of treatments and therapy sessions
│       │   └── shared/              cross-cutting config and error handling
│       └── resources/
│           ├── application.yml      common settings
│           ├── application-dev.yml  dev profile: synthetic seed data and debug logs (opt-in)
│           ├── db/migration/        Flyway migrations (data model)
│           └── db/dev-seed/         synthetic development data, loaded only with the dev profile
├── frontend/                        Angular 22 + Material SPA (see frontend/README.md)
├── docs/                            functional documentation (Spanish)
├── docker-compose.yml               optional PostgreSQL 16 (port 5433) + backend
├── .editorconfig
├── .env.example                     environment variable template
└── CLAUDE.md                        permanent project rules
```

Each module is split into `web/` (controllers and DTOs), `application/` (services) and `domain/` (entities and repositories). Modules talk to each other only through the public types in their root package; `ModularityTests` enforces it.

REST endpoints live under `/api` in plural kebab-case (`/api/patients`, `/api/clinical-records`, `/api/therapy-sessions`, `/api/appointments`, `/api/ai-summaries`, `/api/audit-logs`, ...). Errors are returned as RFC 9457 `ProblemDetail`.

## Documentation

Architecture diagrams (C4, domain and data models), the prototype screens and the project documentation are indexed in [docs/README.md](docs/README.md).

Architecture overview (C4 Level 2, containers):

![C4 Level 2 — Containers: Angular SPA, Spring Boot modular REST API, PostgreSQL 16 and the Claude API](docs/diagrams/fig13-c4-level2-containers.png)

## Requirements

- JDK 21 or later
- Node.js `^22.22.3` (required by Angular CLI 22) — frontend only; the CLI runs through `npx`
- PostgreSQL 16 installed locally (main development database, port 5432)
- Docker Desktop (Testcontainers tests, backend image, optional compose environment — see [Docker](#docker))

## Getting started

1. **Environment variables.** Copy the template and fill in every value marked `TODO`:

   ```powershell
   Copy-Item .env.example .env
   ```

   | Variable | Purpose |
   |---|---|
   | `DB_URL`, `DB_USERNAME`, `DB_PASSWORD` | PostgreSQL connection |
   | `POSTGRES_DB` | Database name of the optional Docker PostgreSQL (`docker-compose.yml`) |
   | `JWT_SECRET`, `JWT_EXPIRATION_MINUTES` | Token signing key (≥ 32 chars) and lifetime |
   | `INITIAL_DIRECTOR_EMAIL`, `INITIAL_DIRECTOR_PASSWORD` | Initial operations director account, created only while no active director exists (MEJ-05) |
   | `ANTHROPIC_API_KEY` | Claude API key for the AI session summaries (HU-16). Optional: when empty, the assistant shows as unavailable and nothing is sent. Model, effort, timeout and token limit are `app.ai.*` in `application.yml` |
   | `CORS_ALLOWED_ORIGINS` | Comma-separated allowed origins |
   | `API_DOCS_ENABLED` | `true` publishes the API documentation (`/swagger-ui.html`, `/v3/api-docs`) without a session. Off by default, when both answer 404; the `dev` profile always turns it on |
   | `DEV_SEED_PASSWORD` | Password of the synthetic seed accounts (dev profile only, see [Development data](#development-data-dev-profile)) |
   | `MAIL_FROM`, `APP_FRONTEND_URL` | Sender of the account emails and the public frontend URL their links point to |
   | `MAIL_TRANSPORT` | How the account emails leave: `smtp` (default, also when empty) or `api` (Resend's HTTP API, production; see `docs/deployment/correo.md`) |
   | `MAIL_HOST`, `MAIL_PORT`, `MAIL_USERNAME`, `MAIL_PASSWORD` | SMTP server for `MAIL_TRANSPORT=smtp` (Mailpit on `localhost:1025` in development) |
   | `RESEND_API_KEY` | Resend API key, required with `MAIL_TRANSPORT=api` |
   | `TRUSTED_PROXY_RANGES` | Optional: extra proxies (addresses or CIDR ranges) used to find the client IP; see `docs/deployment/render.md` |
   | `CLINICAL_DATA_KEY` | AES-256 key of the clinical free text (32 random bytes in Base64, MEJ-06). Required: the application does not start without it, and losing it makes the clinical text unreadable, so keep a copy off the server. See `docs/deployment/cifrado.md` |
   | `CLINICAL_DATA_PREVIOUS_KEYS` | Previous keys, comma-separated, only after a key rotation (they only decrypt) |

   `.env` is git-ignored and must never be committed.

2. **Database.** Create the `rehab_elite` database and an owner user. If that user cannot create extensions, run once as `postgres`, connected to `rehab_elite`:

   ```sql
   CREATE EXTENSION IF NOT EXISTS pg_trgm WITH SCHEMA public;
   CREATE EXTENSION IF NOT EXISTS unaccent WITH SCHEMA public;
   CREATE EXTENSION IF NOT EXISTS btree_gist WITH SCHEMA public;
   ```

3. **Backend.** Flyway creates the schema on startup. Without a profile only the common settings apply (no seed data); to get synthetic data, add the `dev` profile (see [Development data](#development-data-dev-profile)):

   ```powershell
   cd backend
   .\mvnw.cmd spring-boot:run
   ```

   - Health: <http://localhost:8080/actuator/health>
   - OpenAPI UI: <http://localhost:8080/swagger-ui.html> (only with the `dev` profile or `API_DOCS_ENABLED=true`; otherwise 404. Use **Authorize** with the token from `POST /api/auth/login`)
   - On start, if no active operations director exists, the account from `INITIAL_DIRECTOR_EMAIL` / `INITIAL_DIRECTOR_PASSWORD` is created, already activated. The operations director registers the rest of the staff, including the reception (role `ADMINISTRATOR`, MEJ-05), which registers the patients

4. **Frontend.** In a second terminal:

   ```powershell
   cd frontend
   npm install
   npm start
   ```

   Open <http://localhost:4200>. Requests to `/api` are proxied to the backend on port 8080.

5. **Tests:**

   ```powershell
   cd backend;  .\mvnw.cmd clean verify        # Docker must be running
   cd frontend; npx ng test --watch=false
   ```

## Development data (dev profile)

The `dev` profile loads synthetic data so the screens can be tried without typing it in. It is **not active by default**: without a profile, with `test` (automated tests) and with `prod` (Docker image) the data is never loaded.

| What | Detail |
|---|---|
| Accounts | 1 reception (role `ADMINISTRATOR`), 1 operations director, 3 physiotherapists and 3 patient-portal accounts, all with emails ending in `@dev-seed.rehabelite.test` (`recepcion@…`, `direccion@…`, `fisio.andrade@…`, `fisio.cevallos@…`, `fisio.paredes@…`, `paciente.ortiz@…`, `paciente.quishpe@…`, `paciente.zambrano@…`) |
| Patients | 15 fictitious patients with valid Ecuadorian national IDs; the three portal accounts are linked to three of them, and eight have a clinical record with a synthetic treatment |
| Schedules | Weekly schedules of the three physiotherapists and different treatment loads (MEJ-04) |
| Appointments | Appointments of the current week for each physiotherapist, inside their schedules, created at startup when the week has none (MEJ-07); past days are attended |
| Consents | Every patient signed the consent to process its data except one, who stays "Consentimiento pendiente"; four also accept email communications (MEJ-06). The synthetic clinical text is encrypted at startup |
| Password | Every seed account uses `DEV_SEED_PASSWORD` from `.env`. At startup it is stored as a BCrypt hash; neither the password nor the hash is in the repository. Change it in `.env` and restart to update it |

The data lives in `backend/src/main/resources/db/dev-seed/R__dev_seed.sql`, a Flyway repeatable migration that `application-dev.yml` adds to the Flyway locations. Every statement is idempotent (`ON CONFLICT DO NOTHING`), so restarting never duplicates rows. The seed already has an active operations director, so `INITIAL_DIRECTOR_EMAIL` / `INITIAL_DIRECTOR_PASSWORD` create nothing on a seeded database.

**Activate it** (from `backend/`), with either:

```powershell
.\mvnw.cmd spring-boot:run "-Dspring-boot.run.profiles=dev"
```

```powershell
$env:SPRING_PROFILES_ACTIVE = "dev"; .\mvnw.cmd spring-boot:run
```

> **Warning:** the data goes into the database in `DB_URL`. If it points to your main development database (Windows PostgreSQL, port 5432), the 6 accounts and 15 patients stay there. To try it without touching that database, point `DB_URL` to the Docker database (port 5433) or run `.\mvnw.cmd spring-boot:test-run "-Dspring-boot.run.profiles=dev"`, which uses a throwaway Testcontainers PostgreSQL.

Starting again without `dev` works on a database that was once seeded: Flyway ignores the missing repeatable migration (`spring.flyway.ignore-migration-patterns`), and the rows stay until they are deleted by hand.

## Docker

Docker is used for three things; **the main development database is still the PostgreSQL installed on Windows** and Docker never modifies it.

| Use | What runs | Command |
|---|---|---|
| Integration tests | A throwaway `postgres:16` started by Testcontainers | `.\mvnw.cmd verify` (in `backend/`) |
| Deployment (Render) | `backend/Dockerfile` | built by Render from the repository |
| Optional full environment | `docker-compose.yml`: `db` (+ `backend` with profile `full`) | see below |

### Ports

| Port | Service |
|---|---|
| `5432` | PostgreSQL installed on Windows — main development database (`DB_URL` in `.env`) |
| `5433` | PostgreSQL 16 in Docker (`db` service). Mapped to 5433 so it never collides with 5432 |
| `8080` | Backend (local `spring-boot:run` **or** the `backend` container — not both at once) |

Inside the compose network the backend reaches the database as `db:5432`; compose overrides `DB_URL` for the container, so `.env` keeps pointing at the Windows database.

### Commands (from the repository root)

```powershell
docker compose up -d db                      # PostgreSQL 16 only, on localhost:5433
docker compose ps                            # status; db should be "healthy"
docker compose --profile full up --build     # db + backend image on http://localhost:8080 (add -d to detach)
docker compose --profile full down           # stop and remove containers; data stays in the db-data volume
docker compose --profile full down -v        # same, and also delete the Docker database volume
```

The compose database reads `POSTGRES_DB`, `DB_USERNAME` and `DB_PASSWORD` from `.env`. To point the local backend or DBeaver at it, use `jdbc:postgresql://localhost:5433/<POSTGRES_DB>`.

### Backend image

`backend/Dockerfile` is a multi-stage build: `eclipse-temurin:21-jdk` compiles with the Maven wrapper (the dependency layer is cached until `pom.xml` or `.mvn/` change) and `eclipse-temurin:21-jre` runs the Spring Boot layered jar as the non-root user `spring`. The image:

- listens on `PORT` (default `8080`; Render sets it),
- runs with profile `prod` (common settings only, no dev debug logging),
- has a `HEALTHCHECK` on `/actuator/health`,
- takes all configuration from environment variables (same names as `.env`); no `.env` is copied into it.

Tests are not run during the image build; run `.\mvnw.cmd verify` before pushing.

### Troubleshooting Testcontainers on Windows

`Could not find a valid Docker environment` means Testcontainers could not reach the Docker daemon:

1. Make sure **Docker Desktop is running** (whale icon steady, `docker version` shows a *Server* section).
2. Docker Desktop → *Settings → General*: keep **Use the WSL 2 based engine** enabled. Testcontainers talks to Docker Desktop through the default named pipe `npipe:////./pipe/docker_engine`; no TCP exposure (port 2375) is needed.
3. If `docker` works only from an elevated terminal, add your Windows user to the `docker-users` group and sign out/in.
4. If you use a non-default context or a remote engine, tell Testcontainers explicitly in `%USERPROFILE%\.testcontainers.properties`:

   ```properties
   docker.host=npipe:////./pipe/docker_engine
   ```

5. `client version 1.xx is too old` errors come from an outdated docker-java client; keep Spring Boot (which manages the Testcontainers version) up to date rather than downgrading Docker Desktop.

## Workflow

Branches `feature/HU-XX-short-description` from `develop`; commits in English following Conventional Commits with the issue number, e.g. `feat(patients): register patient #8`. See [CLAUDE.md](CLAUDE.md) for the full rules.

## Continuous integration

[`.github/workflows/ci.yml`](.github/workflows/ci.yml) runs on every push and pull request to `main` and `develop`:

| Job | Steps |
|---|---|
| Backend | Temurin 21 with Maven cache → `./mvnw -B verify` (Testcontainers uses the Docker engine of `ubuntu-latest`; JaCoCo fails the build below 70 % line coverage) → uploads `surefire-reports`, the JaCoCo HTML report (`jacoco-report`) and the analysis inputs |
| Frontend | Node 22 with npm cache → `npm ci` → `npx ng test --watch=false --coverage` → `npx ng build` → uploads the lcov coverage |
| SonarQube | After both jobs: SonarQube Cloud analysis of the backend and the frontend with their coverage (`sonar-project.properties`). Skipped with a notice while the `SONAR_TOKEN` secret is not set |

[`.github/workflows/e2e.yml`](.github/workflows/e2e.yml) runs the system tests with Playwright against a disposable application (`npm run e2e`): Chromium on every pull request to `develop`; Chromium, Firefox, Edge and WebKit on pull requests to `main`, by hand and every night. Its HTML report, with a video of every flow, is an artifact for 14 days. It is not a required check.

The tests need no secrets: the backend tests use the synthetic values in `application-test.yml`. A pull request should only be merged when the Backend and Frontend jobs are green; the SonarQube quality gate is shown on the PR. Setup and coverage details in [`docs/deployment/sonarqube.md`](docs/deployment/sonarqube.md) (Spanish, TEC-14).

## Project documentation

- [`docs/user-stories.md`](docs/user-stories.md) — user stories and acceptance criteria (Spanish)
- [`docs/evidence/`](docs/evidence/) — sprint evidence (boards, burndown, CI runs, screenshots, minutes)
- [`docs/compliance/lopdp.md`](docs/compliance/lopdp.md) — data protection (LOPDP) compliance matrix and the clinic's responsibilities (Spanish, MEJ-06)
- [`docs/clinical/validacion-clinica.md`](docs/clinical/validacion-clinica.md) — clinical reference values (normal ranges, scale bands, MCID, flags, interventions, special tests, body chart zones, home exercises and the reassessment interval) with their sources, to be validated by the clinic (Spanish, MEJ-08 to MEJ-10)
- [`docs/deployment/cifrado.md`](docs/deployment/cifrado.md) — encryption of the clinical text: the key, its rotation and its backup (Spanish, MEJ-06)
- [`docs/deployment/sonarqube.md`](docs/deployment/sonarqube.md) — static analysis in SonarQube Cloud and test coverage with JaCoCo and Vitest (Spanish, TEC-14)
- GitHub templates: [user story issue](.github/ISSUE_TEMPLATE/user-story.md) and [pull request](.github/pull_request_template.md)
