-- MEJ-23 (RHE-112): the columns and indexes of the full ICD-10 catalog, which V31 loads.
--
-- * parent_code: the 3-character category of a 4-character code (M54 for M54.5), null for a 3-character code. The
--   source list has no row for a divided category, so it is not a foreign key.
-- * code_kind: the sheet of the source list: PRINCIPAL (allowed as the principal diagnosis), COMPLEMENTARY (asterisk
--   codes, only with another code) or EXTERNAL_CAUSE (V01-Y98).
-- * selectable: whether a treatment can take it as its diagnosis: only PRINCIPAL codes, except U82-U85. The 152 codes
--   of V2 and V25 are principal; V31 drops the defaults once every row has its values.
-- * frequent: the codes of V2 and V25 and three more (V31); the search lists them first.
--
-- Indexes of the search (D169): the trigram index uses the exact expression of the query on the description, and the
-- code prefix is compared without the dot (M545 finds M54.5).
--
-- The only data change: parent_code of the existing 4-character codes.

ALTER TABLE icd10_diagnoses
    ADD COLUMN parent_code varchar(3),
    ADD COLUMN code_kind   varchar(20) NOT NULL DEFAULT 'PRINCIPAL',
    ADD COLUMN selectable  boolean     NOT NULL DEFAULT true,
    ADD COLUMN frequent    boolean     NOT NULL DEFAULT false;

UPDATE icd10_diagnoses SET parent_code = left(code, 3) WHERE length(code) > 3;

ALTER TABLE icd10_diagnoses
    ADD CONSTRAINT ck_icd10_diagnoses_code_kind
        CHECK (code_kind IN ('PRINCIPAL', 'COMPLEMENTARY', 'EXTERNAL_CAUSE')),
    ADD CONSTRAINT ck_icd10_diagnoses_selectable CHECK (NOT selectable OR code_kind = 'PRINCIPAL'),
    ADD CONSTRAINT ck_icd10_diagnoses_parent_code
        CHECK (CASE WHEN length(code) > 3 THEN parent_code IS NOT DISTINCT FROM left(code, 3)
                    ELSE parent_code IS NULL END);

CREATE INDEX ix_icd10_diagnoses_description_trgm
    ON icd10_diagnoses USING gin (normalize_text(description) gin_trgm_ops);

CREATE INDEX ix_icd10_diagnoses_code_prefix ON icd10_diagnoses (replace(code, '.', '') text_pattern_ops);
