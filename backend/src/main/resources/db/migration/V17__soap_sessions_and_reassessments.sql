-- =====================================================================
-- V17 - MEJ-10 (Jira RHE-96): SOAP therapy sessions and periodic reassessments
-- A therapy session may come from an appointment of "Mi agenda" (appointment_id, at most one session per appointment)
-- and records, besides its current fields, the SOAP details: how the patient compares with the previous session (S),
-- key measurements of range of motion and strength (O), the tolerance (A), and the interventions applied with their
-- duration and the home exercises with their dose (P). The current fields keep their meaning: the EVA of the day is
-- pain_score, the response is progress_status with its short note clinical_observations (internal), and the note of
-- the exercises is patient_instructions. activities_performed becomes optional: a SOAP session names its interventions.
-- An assessment keeps the completed sessions of the treatment when it was made (completed_sessions_at), and the plan
-- may set every how many sessions to reassess (reassessment_every; without it, the application default).
-- Only codes and numbers of closed catalogs: nothing new is free text. Every table has its Envers _aud table in this
-- same migration. V1 to V16 stay as they are; no data changes and no row is lost.
-- =====================================================================

-- ---------------------------------------------------------------------
-- Therapy sessions: the appointment, the comparison and the tolerance
-- ---------------------------------------------------------------------
ALTER TABLE therapy_sessions ALTER COLUMN activities_performed DROP NOT NULL;
ALTER TABLE therapy_sessions ADD COLUMN appointment_id bigint;
ALTER TABLE therapy_sessions ADD COLUMN compared_to_previous varchar(10);
ALTER TABLE therapy_sessions ADD COLUMN tolerance varchar(10);
ALTER TABLE therapy_sessions ADD CONSTRAINT uq_therapy_sessions_appointment UNIQUE (appointment_id);
ALTER TABLE therapy_sessions ADD CONSTRAINT fk_therapy_sessions_appointment FOREIGN KEY (appointment_id)
    REFERENCES appointments (id) ON DELETE RESTRICT;
ALTER TABLE therapy_sessions ADD CONSTRAINT ck_therapy_sessions_compared_to_previous
    CHECK (compared_to_previous IN ('BETTER', 'SAME', 'WORSE'));
ALTER TABLE therapy_sessions ADD CONSTRAINT ck_therapy_sessions_tolerance CHECK (tolerance IN ('GOOD', 'FAIR', 'POOR'));

ALTER TABLE therapy_sessions_aud ADD COLUMN appointment_id bigint;
ALTER TABLE therapy_sessions_aud ADD COLUMN compared_to_previous varchar(10);
ALTER TABLE therapy_sessions_aud ADD COLUMN tolerance varchar(10);

-- ---------------------------------------------------------------------
-- Key measurements of a session: range of motion in degrees or strength in the Daniels scale (0 to 5)
-- ---------------------------------------------------------------------
CREATE TABLE therapy_session_measurements (
    id                  bigserial   NOT NULL,
    therapy_session_id  bigint      NOT NULL,
    kind                varchar(10) NOT NULL,
    code                varchar(40) NOT NULL,
    side                varchar(5)  NOT NULL,
    measured_value      integer     NOT NULL,
    CONSTRAINT pk_therapy_session_measurements PRIMARY KEY (id),
    CONSTRAINT ck_therapy_session_measurements_kind CHECK (kind IN ('ROM', 'STRENGTH')),
    CONSTRAINT ck_therapy_session_measurements_side CHECK (side IN ('LEFT', 'RIGHT', 'NONE')),
    CONSTRAINT ck_therapy_session_measurements_value CHECK (
        (kind = 'ROM' AND measured_value BETWEEN -90 AND 200)
        OR (kind = 'STRENGTH' AND measured_value BETWEEN 0 AND 5)),
    CONSTRAINT fk_therapy_session_measurements_session FOREIGN KEY (therapy_session_id)
        REFERENCES therapy_sessions (id) ON DELETE RESTRICT
);

CREATE INDEX ix_therapy_session_measurements_session ON therapy_session_measurements (therapy_session_id);

-- ---------------------------------------------------------------------
-- Interventions applied in a session, from the catalog of the plan, with their duration
-- ---------------------------------------------------------------------
CREATE TABLE therapy_session_interventions (
    id                  bigserial   NOT NULL,
    therapy_session_id  bigint      NOT NULL,
    intervention_code   varchar(40) NOT NULL,
    duration_minutes    integer     NOT NULL,
    CONSTRAINT pk_therapy_session_interventions PRIMARY KEY (id),
    CONSTRAINT ck_therapy_session_interventions_duration CHECK (duration_minutes BETWEEN 1 AND 120),
    CONSTRAINT fk_therapy_session_interventions_session FOREIGN KEY (therapy_session_id)
        REFERENCES therapy_sessions (id) ON DELETE RESTRICT
);

CREATE INDEX ix_therapy_session_interventions_session ON therapy_session_interventions (therapy_session_id);

-- ---------------------------------------------------------------------
-- Home exercises of a session, from generic templates, with their dose
-- ---------------------------------------------------------------------
CREATE TABLE therapy_session_home_exercises (
    id                  bigserial   NOT NULL,
    therapy_session_id  bigint      NOT NULL,
    exercise_code       varchar(40) NOT NULL,
    sets                integer     NOT NULL,
    repetitions         integer     NOT NULL,
    times_per_day       integer     NOT NULL,
    CONSTRAINT pk_therapy_session_home_exercises PRIMARY KEY (id),
    CONSTRAINT ck_therapy_session_home_exercises_sets CHECK (sets BETWEEN 1 AND 10),
    CONSTRAINT ck_therapy_session_home_exercises_repetitions CHECK (repetitions BETWEEN 1 AND 100),
    CONSTRAINT ck_therapy_session_home_exercises_times CHECK (times_per_day BETWEEN 1 AND 5),
    CONSTRAINT fk_therapy_session_home_exercises_session FOREIGN KEY (therapy_session_id)
        REFERENCES therapy_sessions (id) ON DELETE RESTRICT
);

CREATE INDEX ix_therapy_session_home_exercises_session ON therapy_session_home_exercises (therapy_session_id);

-- ---------------------------------------------------------------------
-- Reassessments: the completed sessions when each assessment was made, and every how many sessions to reassess
-- ---------------------------------------------------------------------
ALTER TABLE assessments ADD COLUMN completed_sessions_at integer;
ALTER TABLE assessments ADD CONSTRAINT ck_assessments_completed_sessions_at CHECK (completed_sessions_at >= 0);
ALTER TABLE assessments_aud ADD COLUMN completed_sessions_at integer;

ALTER TABLE treatment_plans ADD COLUMN reassessment_every integer;
ALTER TABLE treatment_plans ADD CONSTRAINT ck_treatment_plans_reassessment_every
    CHECK (reassessment_every BETWEEN 1 AND 30);
ALTER TABLE treatment_plans_aud ADD COLUMN reassessment_every integer;

-- ---------------------------------------------------------------------
-- Envers versions (every column optional, plus rev and revtype)
-- ---------------------------------------------------------------------
CREATE TABLE therapy_session_measurements_aud (
    id                  bigint   NOT NULL,
    rev                 bigint   NOT NULL,
    revtype             smallint,
    therapy_session_id  bigint,
    kind                varchar(10),
    code                varchar(40),
    side                varchar(5),
    measured_value      integer,
    CONSTRAINT pk_therapy_session_measurements_aud PRIMARY KEY (id, rev),
    CONSTRAINT fk_therapy_session_measurements_aud_revinfo FOREIGN KEY (rev) REFERENCES revinfo (rev)
        ON DELETE RESTRICT
);

CREATE TABLE therapy_session_interventions_aud (
    id                  bigint   NOT NULL,
    rev                 bigint   NOT NULL,
    revtype             smallint,
    therapy_session_id  bigint,
    intervention_code   varchar(40),
    duration_minutes    integer,
    CONSTRAINT pk_therapy_session_interventions_aud PRIMARY KEY (id, rev),
    CONSTRAINT fk_therapy_session_interventions_aud_revinfo FOREIGN KEY (rev) REFERENCES revinfo (rev)
        ON DELETE RESTRICT
);

CREATE TABLE therapy_session_home_exercises_aud (
    id                  bigint   NOT NULL,
    rev                 bigint   NOT NULL,
    revtype             smallint,
    therapy_session_id  bigint,
    exercise_code       varchar(40),
    sets                integer,
    repetitions         integer,
    times_per_day       integer,
    CONSTRAINT pk_therapy_session_home_exercises_aud PRIMARY KEY (id, rev),
    CONSTRAINT fk_therapy_session_home_exercises_aud_revinfo FOREIGN KEY (rev) REFERENCES revinfo (rev)
        ON DELETE RESTRICT
);
