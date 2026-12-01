-- =====================================================================
-- V15 - MEJ-08 (Jira RHE-94): structured physiotherapy assessment
-- Medical history of the patient (clinical_backgrounds), anamnesis and flags of each treatment, the initial assessment
-- (physical examination and functional scales; MEJ-10 adds the reassessments), the plan with its ICF diagnosis and
-- interventions, SMART goals and the consent to invasive procedures. Codes come from catalogs in the code, so a new
-- option needs no migration; only the small fixed values have a CHECK. Free text is short and encrypted by the
-- application (EncryptedText, MEJ-06). Every table has its Envers _aud table in this same migration.
-- The free text of the records created before MEJ-08 is kept, read-only ("Notas del registro anterior"): its columns
-- become optional because the new forms no longer write them. V1 to V14 stay as they are.
-- =====================================================================

-- ---------------------------------------------------------------------
-- The free text of the previous forms becomes optional (never deleted)
-- ---------------------------------------------------------------------
ALTER TABLE clinical_records
    ALTER COLUMN habits DROP NOT NULL,
    ALTER COLUMN physical_activity DROP NOT NULL,
    ALTER COLUMN allergies DROP NOT NULL,
    ALTER COLUMN current_medication DROP NOT NULL,
    ALTER COLUMN personal_history DROP NOT NULL,
    ALTER COLUMN surgical_history DROP NOT NULL,
    ALTER COLUMN family_history DROP NOT NULL;

-- treatments_aud already accepts nulls in every column
ALTER TABLE treatments
    ALTER COLUMN current_illness DROP NOT NULL,
    ALTER COLUMN complementary_tests DROP NOT NULL,
    ALTER COLUMN pain_type DROP NOT NULL,
    ALTER COLUMN pain_location DROP NOT NULL,
    ALTER COLUMN pain_frequency DROP NOT NULL,
    ALTER COLUMN session_frequency DROP NOT NULL,
    ALTER COLUMN goal DROP NOT NULL;

-- ---------------------------------------------------------------------
-- Medical history of the patient: one per clinical record
-- ---------------------------------------------------------------------
CREATE TABLE clinical_backgrounds (
    id                  bigserial   NOT NULL,
    clinical_record_id  bigint      NOT NULL,
    physical_activity   varchar(15),
    smoking             varchar(10),
    sleep_quality       varchar(10),
    work_demand         varchar(10),
    has_allergies       boolean,
    allergy_details     text,
    pacemaker           boolean,
    pregnancy           boolean,
    metal_implants      boolean,
    active_cancer       boolean,
    impaired_sensation  boolean,
    note                text,
    created_by          bigint,
    created_at          timestamptz NOT NULL DEFAULT now(),
    updated_by          bigint,
    updated_at          timestamptz,
    CONSTRAINT pk_clinical_backgrounds PRIMARY KEY (id),
    CONSTRAINT uq_clinical_backgrounds_record UNIQUE (clinical_record_id),
    CONSTRAINT ck_clinical_backgrounds_activity CHECK (
        physical_activity IN ('SEDENTARY', 'OCCASIONAL', 'REGULAR', 'ATHLETE')),
    CONSTRAINT ck_clinical_backgrounds_smoking CHECK (smoking IN ('NEVER', 'FORMER', 'CURRENT')),
    CONSTRAINT ck_clinical_backgrounds_sleep CHECK (sleep_quality IN ('GOOD', 'FAIR', 'POOR')),
    CONSTRAINT ck_clinical_backgrounds_work CHECK (work_demand IN ('SEDENTARY', 'LIGHT', 'MODERATE', 'HEAVY')),
    CONSTRAINT fk_clinical_backgrounds_record FOREIGN KEY (clinical_record_id) REFERENCES clinical_records (id)
        ON DELETE RESTRICT,
    CONSTRAINT fk_clinical_backgrounds_created_by FOREIGN KEY (created_by) REFERENCES users (id) ON DELETE RESTRICT,
    CONSTRAINT fk_clinical_backgrounds_updated_by FOREIGN KEY (updated_by) REFERENCES users (id) ON DELETE RESTRICT
);

CREATE TABLE clinical_background_conditions (
    id              bigserial   NOT NULL,
    background_id   bigint      NOT NULL,
    kind            varchar(10) NOT NULL,
    condition_code  varchar(40) NOT NULL,
    other_text      text,
    CONSTRAINT pk_clinical_background_conditions PRIMARY KEY (id),
    CONSTRAINT ck_clinical_background_conditions_kind CHECK (kind IN ('PERSONAL', 'FAMILY')),
    CONSTRAINT fk_clinical_background_conditions_background FOREIGN KEY (background_id)
        REFERENCES clinical_backgrounds (id) ON DELETE RESTRICT
);

CREATE INDEX ix_clinical_background_conditions_background ON clinical_background_conditions (background_id);

CREATE TABLE clinical_background_surgeries (
    id             bigserial NOT NULL,
    background_id  bigint    NOT NULL,
    description    text      NOT NULL,
    surgery_year   integer,
    CONSTRAINT pk_clinical_background_surgeries PRIMARY KEY (id),
    CONSTRAINT ck_clinical_background_surgeries_year CHECK (surgery_year BETWEEN 1900 AND 2100),
    CONSTRAINT fk_clinical_background_surgeries_background FOREIGN KEY (background_id)
        REFERENCES clinical_backgrounds (id) ON DELETE RESTRICT
);

CREATE INDEX ix_clinical_background_surgeries_background ON clinical_background_surgeries (background_id);

CREATE TABLE clinical_background_medications (
    id             bigserial NOT NULL,
    background_id  bigint    NOT NULL,
    name           text      NOT NULL,
    dosage         text,
    CONSTRAINT pk_clinical_background_medications PRIMARY KEY (id),
    CONSTRAINT fk_clinical_background_medications_background FOREIGN KEY (background_id)
        REFERENCES clinical_backgrounds (id) ON DELETE RESTRICT
);

CREATE INDEX ix_clinical_background_medications_background ON clinical_background_medications (background_id);

-- ---------------------------------------------------------------------
-- Anamnesis of a treatment, with its pain factors and its red and yellow flags
-- ---------------------------------------------------------------------
CREATE TABLE treatment_anamneses (
    id               bigserial   NOT NULL,
    treatment_id     bigint      NOT NULL,
    onset_value      integer,
    onset_unit       varchar(10),
    mechanism        varchar(15),
    mechanism_other  text,
    course           varchar(10),
    irritability     varchar(10),
    expectations     text,
    created_by       bigint,
    created_at       timestamptz NOT NULL DEFAULT now(),
    updated_by       bigint,
    updated_at       timestamptz,
    CONSTRAINT pk_treatment_anamneses PRIMARY KEY (id),
    CONSTRAINT uq_treatment_anamneses_treatment UNIQUE (treatment_id),
    CONSTRAINT ck_treatment_anamneses_onset CHECK (onset_value BETWEEN 1 AND 999),
    CONSTRAINT ck_treatment_anamneses_onset_unit CHECK (onset_unit IN ('DAYS', 'WEEKS', 'MONTHS', 'YEARS')),
    CONSTRAINT ck_treatment_anamneses_onset_both CHECK ((onset_value IS NULL) = (onset_unit IS NULL)),
    CONSTRAINT ck_treatment_anamneses_mechanism CHECK (
        mechanism IN ('TRAUMATIC', 'INSIDIOUS', 'POST_SURGICAL', 'OVERUSE', 'OTHER')),
    CONSTRAINT ck_treatment_anamneses_course CHECK (course IN ('IMPROVING', 'SAME', 'WORSENING')),
    CONSTRAINT ck_treatment_anamneses_irritability CHECK (irritability IN ('LOW', 'MEDIUM', 'HIGH')),
    CONSTRAINT fk_treatment_anamneses_treatment FOREIGN KEY (treatment_id) REFERENCES treatments (id)
        ON DELETE RESTRICT,
    CONSTRAINT fk_treatment_anamneses_created_by FOREIGN KEY (created_by) REFERENCES users (id) ON DELETE RESTRICT,
    CONSTRAINT fk_treatment_anamneses_updated_by FOREIGN KEY (updated_by) REFERENCES users (id) ON DELETE RESTRICT
);

CREATE TABLE treatment_anamnesis_factors (
    id            bigserial   NOT NULL,
    anamnesis_id  bigint      NOT NULL,
    factor_code   varchar(40) NOT NULL,
    other_text    text,
    CONSTRAINT pk_treatment_anamnesis_factors PRIMARY KEY (id),
    CONSTRAINT fk_treatment_anamnesis_factors_anamnesis FOREIGN KEY (anamnesis_id)
        REFERENCES treatment_anamneses (id) ON DELETE RESTRICT
);

CREATE INDEX ix_treatment_anamnesis_factors_anamnesis ON treatment_anamnesis_factors (anamnesis_id);

CREATE TABLE treatment_anamnesis_flags (
    id            bigserial   NOT NULL,
    anamnesis_id  bigint      NOT NULL,
    flag_code     varchar(40) NOT NULL,
    positive      boolean     NOT NULL,
    CONSTRAINT pk_treatment_anamnesis_flags PRIMARY KEY (id),
    CONSTRAINT fk_treatment_anamnesis_flags_anamnesis FOREIGN KEY (anamnesis_id)
        REFERENCES treatment_anamneses (id) ON DELETE RESTRICT
);

CREATE INDEX ix_treatment_anamnesis_flags_anamnesis ON treatment_anamnesis_flags (anamnesis_id);

-- ---------------------------------------------------------------------
-- Assessments: the physical examination and the functional scales. One INITIAL per treatment; MEJ-10 adds the
-- reassessments
-- ---------------------------------------------------------------------
CREATE TABLE assessments (
    id              bigserial   NOT NULL,
    treatment_id    bigint      NOT NULL,
    kind            varchar(15) NOT NULL,
    assessed_on     date        NOT NULL,
    posture_note    text,
    palpation_note  text,
    created_by      bigint,
    created_at      timestamptz NOT NULL DEFAULT now(),
    updated_by      bigint,
    updated_at      timestamptz,
    CONSTRAINT pk_assessments PRIMARY KEY (id),
    CONSTRAINT ck_assessments_kind CHECK (kind IN ('INITIAL', 'REASSESSMENT')),
    CONSTRAINT fk_assessments_treatment FOREIGN KEY (treatment_id) REFERENCES treatments (id) ON DELETE RESTRICT,
    CONSTRAINT fk_assessments_created_by FOREIGN KEY (created_by) REFERENCES users (id) ON DELETE RESTRICT,
    CONSTRAINT fk_assessments_updated_by FOREIGN KEY (updated_by) REFERENCES users (id) ON DELETE RESTRICT
);

CREATE INDEX ix_assessments_treatment ON assessments (treatment_id, assessed_on);
CREATE UNIQUE INDEX uq_assessments_initial ON assessments (treatment_id) WHERE kind = 'INITIAL';

CREATE TABLE assessment_findings (
    id             bigserial   NOT NULL,
    assessment_id  bigint      NOT NULL,
    finding_code   varchar(40) NOT NULL,
    CONSTRAINT pk_assessment_findings PRIMARY KEY (id),
    CONSTRAINT fk_assessment_findings_assessment FOREIGN KEY (assessment_id) REFERENCES assessments (id)
        ON DELETE RESTRICT
);

CREATE INDEX ix_assessment_findings_assessment ON assessment_findings (assessment_id);

CREATE TABLE assessment_rom_measurements (
    id               bigserial   NOT NULL,
    assessment_id    bigint      NOT NULL,
    movement_code    varchar(40) NOT NULL,
    side             varchar(5)  NOT NULL,
    active_degrees   integer,
    passive_degrees  integer,
    CONSTRAINT pk_assessment_rom_measurements PRIMARY KEY (id),
    CONSTRAINT ck_assessment_rom_measurements_side CHECK (side IN ('LEFT', 'RIGHT', 'NONE')),
    CONSTRAINT ck_assessment_rom_measurements_value CHECK (active_degrees IS NOT NULL OR passive_degrees IS NOT NULL),
    CONSTRAINT ck_assessment_rom_measurements_range CHECK (
        active_degrees BETWEEN -90 AND 200 AND passive_degrees BETWEEN -90 AND 200),
    CONSTRAINT fk_assessment_rom_measurements_assessment FOREIGN KEY (assessment_id) REFERENCES assessments (id)
        ON DELETE RESTRICT
);

CREATE INDEX ix_assessment_rom_measurements_assessment ON assessment_rom_measurements (assessment_id);

CREATE TABLE assessment_strength_grades (
    id                 bigserial   NOT NULL,
    assessment_id      bigint      NOT NULL,
    muscle_group_code  varchar(40) NOT NULL,
    side               varchar(5)  NOT NULL,
    grade              integer     NOT NULL,
    CONSTRAINT pk_assessment_strength_grades PRIMARY KEY (id),
    CONSTRAINT ck_assessment_strength_grades_side CHECK (side IN ('LEFT', 'RIGHT', 'NONE')),
    -- Daniels scale, 0 to 5
    CONSTRAINT ck_assessment_strength_grades_grade CHECK (grade BETWEEN 0 AND 5),
    CONSTRAINT fk_assessment_strength_grades_assessment FOREIGN KEY (assessment_id) REFERENCES assessments (id)
        ON DELETE RESTRICT
);

CREATE INDEX ix_assessment_strength_grades_assessment ON assessment_strength_grades (assessment_id);

CREATE TABLE assessment_special_tests (
    id             bigserial   NOT NULL,
    assessment_id  bigint      NOT NULL,
    test_code      varchar(40) NOT NULL,
    side           varchar(5)  NOT NULL,
    result         varchar(15) NOT NULL,
    CONSTRAINT pk_assessment_special_tests PRIMARY KEY (id),
    CONSTRAINT ck_assessment_special_tests_side CHECK (side IN ('LEFT', 'RIGHT', 'NONE')),
    CONSTRAINT ck_assessment_special_tests_result CHECK (result IN ('POSITIVE', 'NEGATIVE', 'NOT_PERFORMED')),
    CONSTRAINT fk_assessment_special_tests_assessment FOREIGN KEY (assessment_id) REFERENCES assessments (id)
        ON DELETE RESTRICT
);

CREATE INDEX ix_assessment_special_tests_assessment ON assessment_special_tests (assessment_id);

CREATE TABLE assessment_scale_scores (
    id             bigserial    NOT NULL,
    assessment_id  bigint       NOT NULL,
    scale_code     varchar(20)  NOT NULL,
    scored_on      date         NOT NULL,
    score          numeric(5,1) NOT NULL,
    CONSTRAINT pk_assessment_scale_scores PRIMARY KEY (id),
    CONSTRAINT fk_assessment_scale_scores_assessment FOREIGN KEY (assessment_id) REFERENCES assessments (id)
        ON DELETE RESTRICT
);

CREATE INDEX ix_assessment_scale_scores_assessment ON assessment_scale_scores (assessment_id);

-- ---------------------------------------------------------------------
-- Therapy plan of a treatment: frequency, ICF diagnosis and planned interventions. The estimated number of sessions
-- stays in treatments.planned_sessions
-- ---------------------------------------------------------------------
CREATE TABLE treatment_plans (
    id                  bigserial   NOT NULL,
    treatment_id        bigint      NOT NULL,
    frequency_per_week  integer,
    icf_note            text,
    created_by          bigint,
    created_at          timestamptz NOT NULL DEFAULT now(),
    updated_by          bigint,
    updated_at          timestamptz,
    CONSTRAINT pk_treatment_plans PRIMARY KEY (id),
    CONSTRAINT uq_treatment_plans_treatment UNIQUE (treatment_id),
    CONSTRAINT ck_treatment_plans_frequency CHECK (frequency_per_week BETWEEN 1 AND 7),
    CONSTRAINT fk_treatment_plans_treatment FOREIGN KEY (treatment_id) REFERENCES treatments (id) ON DELETE RESTRICT,
    CONSTRAINT fk_treatment_plans_created_by FOREIGN KEY (created_by) REFERENCES users (id) ON DELETE RESTRICT,
    CONSTRAINT fk_treatment_plans_updated_by FOREIGN KEY (updated_by) REFERENCES users (id) ON DELETE RESTRICT
);

CREATE TABLE treatment_plan_icf_items (
    id        bigserial   NOT NULL,
    plan_id   bigint      NOT NULL,
    icf_code  varchar(10) NOT NULL,
    CONSTRAINT pk_treatment_plan_icf_items PRIMARY KEY (id),
    CONSTRAINT fk_treatment_plan_icf_items_plan FOREIGN KEY (plan_id) REFERENCES treatment_plans (id)
        ON DELETE RESTRICT
);

CREATE INDEX ix_treatment_plan_icf_items_plan ON treatment_plan_icf_items (plan_id);

CREATE TABLE treatment_plan_interventions (
    id                 bigserial   NOT NULL,
    plan_id            bigint      NOT NULL,
    intervention_code  varchar(40) NOT NULL,
    CONSTRAINT pk_treatment_plan_interventions PRIMARY KEY (id),
    CONSTRAINT fk_treatment_plan_interventions_plan FOREIGN KEY (plan_id) REFERENCES treatment_plans (id)
        ON DELETE RESTRICT
);

CREATE INDEX ix_treatment_plan_interventions_plan ON treatment_plan_interventions (plan_id);

-- ---------------------------------------------------------------------
-- SMART goals of a treatment
-- ---------------------------------------------------------------------
CREATE TABLE treatment_goals (
    id                bigserial    NOT NULL,
    treatment_id      bigint       NOT NULL,
    term              varchar(5)   NOT NULL,
    template_code     varchar(40),
    description       text,
    metric            varchar(15)  NOT NULL,
    metric_reference  varchar(40),
    target_value      numeric(6,1),
    target_weeks      integer      NOT NULL,
    status            varchar(15)  NOT NULL DEFAULT 'IN_PROGRESS',
    achieved_on       date,
    created_by        bigint,
    created_at        timestamptz  NOT NULL DEFAULT now(),
    updated_by        bigint,
    updated_at        timestamptz,
    CONSTRAINT pk_treatment_goals PRIMARY KEY (id),
    CONSTRAINT ck_treatment_goals_term CHECK (term IN ('SHORT', 'LONG')),
    CONSTRAINT ck_treatment_goals_metric CHECK (metric IN ('PAIN_SCORE', 'ROM_DEGREES', 'SCALE_SCORE', 'OTHER')),
    CONSTRAINT ck_treatment_goals_weeks CHECK (target_weeks BETWEEN 1 AND 104),
    CONSTRAINT ck_treatment_goals_status CHECK (status IN ('IN_PROGRESS', 'ACHIEVED')),
    -- A goal comes from a template or has its own short text
    CONSTRAINT ck_treatment_goals_text CHECK (template_code IS NOT NULL OR description IS NOT NULL),
    -- An achieved goal has the day it was achieved, and only then
    CONSTRAINT ck_treatment_goals_achieved CHECK ((status = 'ACHIEVED') = (achieved_on IS NOT NULL)),
    CONSTRAINT fk_treatment_goals_treatment FOREIGN KEY (treatment_id) REFERENCES treatments (id) ON DELETE RESTRICT,
    CONSTRAINT fk_treatment_goals_created_by FOREIGN KEY (created_by) REFERENCES users (id) ON DELETE RESTRICT,
    CONSTRAINT fk_treatment_goals_updated_by FOREIGN KEY (updated_by) REFERENCES users (id) ON DELETE RESTRICT
);

CREATE INDEX ix_treatment_goals_treatment ON treatment_goals (treatment_id);

-- ---------------------------------------------------------------------
-- Clinical consent to an invasive procedure (dry needling), distinct from the LOPDP consents: when and who
-- recorded it. Never changed
-- ---------------------------------------------------------------------
CREATE TABLE procedure_consents (
    id                 bigserial   NOT NULL,
    treatment_id       bigint      NOT NULL,
    intervention_code  varchar(40) NOT NULL,
    consented_on       date        NOT NULL,
    recorded_by        bigint      NOT NULL,
    created_at         timestamptz NOT NULL DEFAULT now(),
    CONSTRAINT pk_procedure_consents PRIMARY KEY (id),
    CONSTRAINT uq_procedure_consents_treatment UNIQUE (treatment_id, intervention_code),
    CONSTRAINT fk_procedure_consents_treatment FOREIGN KEY (treatment_id) REFERENCES treatments (id)
        ON DELETE RESTRICT,
    CONSTRAINT fk_procedure_consents_recorded_by FOREIGN KEY (recorded_by) REFERENCES users (id) ON DELETE RESTRICT
);

-- ---------------------------------------------------------------------
-- Envers: every version of the new tables (same columns, all optional, plus rev and revtype)
-- ---------------------------------------------------------------------
CREATE TABLE clinical_backgrounds_aud (
    id                  bigint   NOT NULL,
    rev                 bigint   NOT NULL,
    revtype             smallint,
    clinical_record_id  bigint,
    physical_activity   varchar(15),
    smoking             varchar(10),
    sleep_quality       varchar(10),
    work_demand         varchar(10),
    has_allergies       boolean,
    allergy_details     text,
    pacemaker           boolean,
    pregnancy           boolean,
    metal_implants      boolean,
    active_cancer       boolean,
    impaired_sensation  boolean,
    note                text,
    created_by          bigint,
    created_at          timestamptz,
    updated_by          bigint,
    updated_at          timestamptz,
    CONSTRAINT pk_clinical_backgrounds_aud PRIMARY KEY (id, rev),
    CONSTRAINT fk_clinical_backgrounds_aud_revinfo FOREIGN KEY (rev) REFERENCES revinfo (rev) ON DELETE RESTRICT
);

CREATE TABLE clinical_background_conditions_aud (
    id              bigint   NOT NULL,
    rev             bigint   NOT NULL,
    revtype         smallint,
    background_id   bigint,
    kind            varchar(10),
    condition_code  varchar(40),
    other_text      text,
    CONSTRAINT pk_clinical_background_conditions_aud PRIMARY KEY (id, rev),
    CONSTRAINT fk_clinical_background_conditions_aud_revinfo FOREIGN KEY (rev) REFERENCES revinfo (rev)
        ON DELETE RESTRICT
);

CREATE TABLE clinical_background_surgeries_aud (
    id             bigint   NOT NULL,
    rev            bigint   NOT NULL,
    revtype        smallint,
    background_id  bigint,
    description    text,
    surgery_year   integer,
    CONSTRAINT pk_clinical_background_surgeries_aud PRIMARY KEY (id, rev),
    CONSTRAINT fk_clinical_background_surgeries_aud_revinfo FOREIGN KEY (rev) REFERENCES revinfo (rev)
        ON DELETE RESTRICT
);

CREATE TABLE clinical_background_medications_aud (
    id             bigint   NOT NULL,
    rev            bigint   NOT NULL,
    revtype        smallint,
    background_id  bigint,
    name           text,
    dosage         text,
    CONSTRAINT pk_clinical_background_medications_aud PRIMARY KEY (id, rev),
    CONSTRAINT fk_clinical_background_medications_aud_revinfo FOREIGN KEY (rev) REFERENCES revinfo (rev)
        ON DELETE RESTRICT
);

CREATE TABLE treatment_anamneses_aud (
    id               bigint   NOT NULL,
    rev              bigint   NOT NULL,
    revtype          smallint,
    treatment_id     bigint,
    onset_value      integer,
    onset_unit       varchar(10),
    mechanism        varchar(15),
    mechanism_other  text,
    course           varchar(10),
    irritability     varchar(10),
    expectations     text,
    created_by       bigint,
    created_at       timestamptz,
    updated_by       bigint,
    updated_at       timestamptz,
    CONSTRAINT pk_treatment_anamneses_aud PRIMARY KEY (id, rev),
    CONSTRAINT fk_treatment_anamneses_aud_revinfo FOREIGN KEY (rev) REFERENCES revinfo (rev) ON DELETE RESTRICT
);

CREATE TABLE treatment_anamnesis_factors_aud (
    id            bigint   NOT NULL,
    rev           bigint   NOT NULL,
    revtype       smallint,
    anamnesis_id  bigint,
    factor_code   varchar(40),
    other_text    text,
    CONSTRAINT pk_treatment_anamnesis_factors_aud PRIMARY KEY (id, rev),
    CONSTRAINT fk_treatment_anamnesis_factors_aud_revinfo FOREIGN KEY (rev) REFERENCES revinfo (rev)
        ON DELETE RESTRICT
);

CREATE TABLE treatment_anamnesis_flags_aud (
    id            bigint   NOT NULL,
    rev           bigint   NOT NULL,
    revtype       smallint,
    anamnesis_id  bigint,
    flag_code     varchar(40),
    positive      boolean,
    CONSTRAINT pk_treatment_anamnesis_flags_aud PRIMARY KEY (id, rev),
    CONSTRAINT fk_treatment_anamnesis_flags_aud_revinfo FOREIGN KEY (rev) REFERENCES revinfo (rev)
        ON DELETE RESTRICT
);

CREATE TABLE assessments_aud (
    id              bigint   NOT NULL,
    rev             bigint   NOT NULL,
    revtype         smallint,
    treatment_id    bigint,
    kind            varchar(15),
    assessed_on     date,
    posture_note    text,
    palpation_note  text,
    created_by      bigint,
    created_at      timestamptz,
    updated_by      bigint,
    updated_at      timestamptz,
    CONSTRAINT pk_assessments_aud PRIMARY KEY (id, rev),
    CONSTRAINT fk_assessments_aud_revinfo FOREIGN KEY (rev) REFERENCES revinfo (rev) ON DELETE RESTRICT
);

CREATE TABLE assessment_findings_aud (
    id             bigint   NOT NULL,
    rev            bigint   NOT NULL,
    revtype        smallint,
    assessment_id  bigint,
    finding_code   varchar(40),
    CONSTRAINT pk_assessment_findings_aud PRIMARY KEY (id, rev),
    CONSTRAINT fk_assessment_findings_aud_revinfo FOREIGN KEY (rev) REFERENCES revinfo (rev) ON DELETE RESTRICT
);

CREATE TABLE assessment_rom_measurements_aud (
    id               bigint   NOT NULL,
    rev              bigint   NOT NULL,
    revtype          smallint,
    assessment_id    bigint,
    movement_code    varchar(40),
    side             varchar(5),
    active_degrees   integer,
    passive_degrees  integer,
    CONSTRAINT pk_assessment_rom_measurements_aud PRIMARY KEY (id, rev),
    CONSTRAINT fk_assessment_rom_measurements_aud_revinfo FOREIGN KEY (rev) REFERENCES revinfo (rev)
        ON DELETE RESTRICT
);

CREATE TABLE assessment_strength_grades_aud (
    id                 bigint   NOT NULL,
    rev                bigint   NOT NULL,
    revtype            smallint,
    assessment_id      bigint,
    muscle_group_code  varchar(40),
    side               varchar(5),
    grade              integer,
    CONSTRAINT pk_assessment_strength_grades_aud PRIMARY KEY (id, rev),
    CONSTRAINT fk_assessment_strength_grades_aud_revinfo FOREIGN KEY (rev) REFERENCES revinfo (rev)
        ON DELETE RESTRICT
);

CREATE TABLE assessment_special_tests_aud (
    id             bigint   NOT NULL,
    rev            bigint   NOT NULL,
    revtype        smallint,
    assessment_id  bigint,
    test_code      varchar(40),
    side           varchar(5),
    result         varchar(15),
    CONSTRAINT pk_assessment_special_tests_aud PRIMARY KEY (id, rev),
    CONSTRAINT fk_assessment_special_tests_aud_revinfo FOREIGN KEY (rev) REFERENCES revinfo (rev)
        ON DELETE RESTRICT
);

CREATE TABLE assessment_scale_scores_aud (
    id             bigint   NOT NULL,
    rev            bigint   NOT NULL,
    revtype        smallint,
    assessment_id  bigint,
    scale_code     varchar(20),
    scored_on      date,
    score          numeric(5,1),
    CONSTRAINT pk_assessment_scale_scores_aud PRIMARY KEY (id, rev),
    CONSTRAINT fk_assessment_scale_scores_aud_revinfo FOREIGN KEY (rev) REFERENCES revinfo (rev)
        ON DELETE RESTRICT
);

CREATE TABLE treatment_plans_aud (
    id                  bigint   NOT NULL,
    rev                 bigint   NOT NULL,
    revtype             smallint,
    treatment_id        bigint,
    frequency_per_week  integer,
    icf_note            text,
    created_by          bigint,
    created_at          timestamptz,
    updated_by          bigint,
    updated_at          timestamptz,
    CONSTRAINT pk_treatment_plans_aud PRIMARY KEY (id, rev),
    CONSTRAINT fk_treatment_plans_aud_revinfo FOREIGN KEY (rev) REFERENCES revinfo (rev) ON DELETE RESTRICT
);

CREATE TABLE treatment_plan_icf_items_aud (
    id        bigint   NOT NULL,
    rev       bigint   NOT NULL,
    revtype   smallint,
    plan_id   bigint,
    icf_code  varchar(10),
    CONSTRAINT pk_treatment_plan_icf_items_aud PRIMARY KEY (id, rev),
    CONSTRAINT fk_treatment_plan_icf_items_aud_revinfo FOREIGN KEY (rev) REFERENCES revinfo (rev)
        ON DELETE RESTRICT
);

CREATE TABLE treatment_plan_interventions_aud (
    id                 bigint   NOT NULL,
    rev                bigint   NOT NULL,
    revtype            smallint,
    plan_id            bigint,
    intervention_code  varchar(40),
    CONSTRAINT pk_treatment_plan_interventions_aud PRIMARY KEY (id, rev),
    CONSTRAINT fk_treatment_plan_interventions_aud_revinfo FOREIGN KEY (rev) REFERENCES revinfo (rev)
        ON DELETE RESTRICT
);

CREATE TABLE treatment_goals_aud (
    id                bigint   NOT NULL,
    rev               bigint   NOT NULL,
    revtype           smallint,
    treatment_id      bigint,
    term              varchar(5),
    template_code     varchar(40),
    description       text,
    metric            varchar(15),
    metric_reference  varchar(40),
    target_value      numeric(6,1),
    target_weeks      integer,
    status            varchar(15),
    achieved_on       date,
    created_by        bigint,
    created_at        timestamptz,
    updated_by        bigint,
    updated_at        timestamptz,
    CONSTRAINT pk_treatment_goals_aud PRIMARY KEY (id, rev),
    CONSTRAINT fk_treatment_goals_aud_revinfo FOREIGN KEY (rev) REFERENCES revinfo (rev) ON DELETE RESTRICT
);

CREATE TABLE procedure_consents_aud (
    id                 bigint   NOT NULL,
    rev                bigint   NOT NULL,
    revtype            smallint,
    treatment_id       bigint,
    intervention_code  varchar(40),
    consented_on       date,
    recorded_by        bigint,
    created_at         timestamptz,
    CONSTRAINT pk_procedure_consents_aud PRIMARY KEY (id, rev),
    CONSTRAINT fk_procedure_consents_aud_revinfo FOREIGN KEY (rev) REFERENCES revinfo (rev) ON DELETE RESTRICT
);
