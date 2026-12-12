-- MEJ-15 (RHE-102): a patient without an Ecuadorian national ID is identified by a passport.
--
-- identification_type says which identification the patient has: NATIONAL_ID (the cedula, also the one of a resident
-- foreigner) or PASSPORT (the country that issued it, ISO 3166-1 alpha-3, and its number of 5 to 20 capital letters
-- or digits). Exactly one of the two is filled. The staff keeps only the cedula (staff_records does not change).
--
-- The medical record number of a passport patient is assigned by the server as EXT followed by 7 digits of
-- patient_foreign_record_number_seq (EXT0000001), never the passport number. A passport patient who gets a cedula
-- later registers it once, keeping the medical record number.
--
-- The existing patients do not change: all of them stay as NATIONAL_ID.

ALTER TABLE patients ALTER COLUMN national_id DROP NOT NULL;

ALTER TABLE patients
    ADD COLUMN identification_type varchar(15) NOT NULL DEFAULT 'NATIONAL_ID',
    ADD COLUMN passport_country    char(3),
    ADD COLUMN passport_number     varchar(20);

ALTER TABLE patients
    ADD CONSTRAINT ck_patients_identification_type
        CHECK (identification_type IN ('NATIONAL_ID', 'PASSPORT')),
    ADD CONSTRAINT ck_patients_identification CHECK (
        (identification_type = 'NATIONAL_ID' AND national_id IS NOT NULL
            AND passport_country IS NULL AND passport_number IS NULL)
        OR (identification_type = 'PASSPORT' AND national_id IS NULL
            AND passport_country IS NOT NULL AND passport_number IS NOT NULL)),
    ADD CONSTRAINT ck_patients_passport_country CHECK (passport_country ~ '^[A-Z]{3}$'),
    ADD CONSTRAINT ck_patients_passport_number CHECK (passport_number ~ '^[A-Z0-9]{5,20}$'),
    ADD CONSTRAINT uq_patients_passport UNIQUE (passport_country, passport_number);

-- The search by the beginning of the passport number (LIKE 'AB12%')
CREATE INDEX ix_patients_passport_number ON patients (passport_number text_pattern_ops);

CREATE SEQUENCE patient_foreign_record_number_seq START WITH 1 INCREMENT BY 1 MAXVALUE 9999999 NO CYCLE;
