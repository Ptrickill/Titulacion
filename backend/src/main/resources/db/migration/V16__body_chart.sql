-- =====================================================================
-- V16 - MEJ-09 (Jira RHE-95): interactive body chart of pain
-- The pain map of the initial assessment (assessment_pain_zones) and of each therapy session
-- (therapy_session_pain_zones), with the same columns: the zone of the silhouette, its intensity (EVA 0 to 10), the
-- kinds of pain (codes separated by commas), constant or intermittent, superficial or deep, and the zone it radiates
-- to. pain_map_recorded tells a map recorded without zones (nothing hurts) from a map not recorded. Only codes and
-- numbers of closed catalogs: nothing is encrypted (justified in docs/compliance/lopdp.md). A zone appears once per
-- map, checked by the application: Envers replaces the whole collection on each save, and Hibernate inserts the new
-- rows before deleting the old ones, so a unique constraint would reject saving the same zone again.
-- Every table has its Envers _aud table in this same migration. V1 to V15 stay as they are; no data changes.
-- =====================================================================

-- ---------------------------------------------------------------------
-- Whether the map was recorded (false for every existing row)
-- ---------------------------------------------------------------------
ALTER TABLE assessments ADD COLUMN pain_map_recorded boolean NOT NULL DEFAULT false;
ALTER TABLE assessments_aud ADD COLUMN pain_map_recorded boolean;

ALTER TABLE therapy_sessions ADD COLUMN pain_map_recorded boolean NOT NULL DEFAULT false;
ALTER TABLE therapy_sessions_aud ADD COLUMN pain_map_recorded boolean;

-- ---------------------------------------------------------------------
-- Zones of the pain map of an assessment
-- ---------------------------------------------------------------------
CREATE TABLE assessment_pain_zones (
    id             bigserial   NOT NULL,
    assessment_id  bigint      NOT NULL,
    zone_code      varchar(40) NOT NULL,
    intensity      smallint    NOT NULL,
    pain_types     varchar(80),
    pattern        varchar(15),
    depth          varchar(15),
    radiates_to    varchar(40),
    CONSTRAINT pk_assessment_pain_zones PRIMARY KEY (id),
    CONSTRAINT ck_assessment_pain_zones_intensity CHECK (intensity BETWEEN 0 AND 10),
    CONSTRAINT ck_assessment_pain_zones_types CHECK (pain_types ~ '^[A-Z_]+(,[A-Z_]+)*$'),
    CONSTRAINT ck_assessment_pain_zones_pattern CHECK (pattern IN ('CONSTANT', 'INTERMITTENT')),
    CONSTRAINT ck_assessment_pain_zones_depth CHECK (depth IN ('SUPERFICIAL', 'DEEP')),
    CONSTRAINT ck_assessment_pain_zones_radiation CHECK (radiates_to <> zone_code),
    CONSTRAINT fk_assessment_pain_zones_assessment FOREIGN KEY (assessment_id) REFERENCES assessments (id)
        ON DELETE RESTRICT
);

CREATE INDEX ix_assessment_pain_zones_assessment ON assessment_pain_zones (assessment_id);

-- ---------------------------------------------------------------------
-- Zones of the pain map of a therapy session
-- ---------------------------------------------------------------------
CREATE TABLE therapy_session_pain_zones (
    id                  bigserial   NOT NULL,
    therapy_session_id  bigint      NOT NULL,
    zone_code           varchar(40) NOT NULL,
    intensity           smallint    NOT NULL,
    pain_types          varchar(80),
    pattern             varchar(15),
    depth               varchar(15),
    radiates_to         varchar(40),
    CONSTRAINT pk_therapy_session_pain_zones PRIMARY KEY (id),
    CONSTRAINT ck_therapy_session_pain_zones_intensity CHECK (intensity BETWEEN 0 AND 10),
    CONSTRAINT ck_therapy_session_pain_zones_types CHECK (pain_types ~ '^[A-Z_]+(,[A-Z_]+)*$'),
    CONSTRAINT ck_therapy_session_pain_zones_pattern CHECK (pattern IN ('CONSTANT', 'INTERMITTENT')),
    CONSTRAINT ck_therapy_session_pain_zones_depth CHECK (depth IN ('SUPERFICIAL', 'DEEP')),
    CONSTRAINT ck_therapy_session_pain_zones_radiation CHECK (radiates_to <> zone_code),
    CONSTRAINT fk_therapy_session_pain_zones_session FOREIGN KEY (therapy_session_id)
        REFERENCES therapy_sessions (id) ON DELETE RESTRICT
);

CREATE INDEX ix_therapy_session_pain_zones_session ON therapy_session_pain_zones (therapy_session_id);

-- ---------------------------------------------------------------------
-- Envers versions (every column optional, plus rev and revtype)
-- ---------------------------------------------------------------------
CREATE TABLE assessment_pain_zones_aud (
    id             bigint   NOT NULL,
    rev            bigint   NOT NULL,
    revtype        smallint,
    assessment_id  bigint,
    zone_code      varchar(40),
    intensity      smallint,
    pain_types     varchar(80),
    pattern        varchar(15),
    depth          varchar(15),
    radiates_to    varchar(40),
    CONSTRAINT pk_assessment_pain_zones_aud PRIMARY KEY (id, rev),
    CONSTRAINT fk_assessment_pain_zones_aud_revinfo FOREIGN KEY (rev) REFERENCES revinfo (rev) ON DELETE RESTRICT
);

CREATE TABLE therapy_session_pain_zones_aud (
    id                  bigint   NOT NULL,
    rev                 bigint   NOT NULL,
    revtype             smallint,
    therapy_session_id  bigint,
    zone_code           varchar(40),
    intensity           smallint,
    pain_types          varchar(80),
    pattern             varchar(15),
    depth               varchar(15),
    radiates_to         varchar(40),
    CONSTRAINT pk_therapy_session_pain_zones_aud PRIMARY KEY (id, rev),
    CONSTRAINT fk_therapy_session_pain_zones_aud_revinfo FOREIGN KEY (rev) REFERENCES revinfo (rev)
        ON DELETE RESTRICT
);
