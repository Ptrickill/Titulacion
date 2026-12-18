-- =====================================================================
-- V19 - MEJ-11 (Jira RHE-97): complementary exams with encrypted attachments
-- An exam belongs to the patient's clinical record and, optionally, to one of its treatments: its type, its day, the
-- body zone it studies (a code of the body chart catalog, MEJ-09) and short findings, encrypted by the application
-- (EncryptedText, as the other clinical text). Each exam has its files (PDF, JPEG or PNG) in exam_files: the original
-- name and the bytes are encrypted by the application with AES-256-GCM and the clinical data key (MEJ-06); nothing is
-- written to disk nor sent to a third party. Exams and files are never deleted (rule 4). exams has its Envers table;
-- a file never changes, so it has none. V1 to V18 stay as they are; no existing row changes.
-- =====================================================================

CREATE TABLE exams (
    id                  bigserial   NOT NULL,
    clinical_record_id  bigint      NOT NULL,
    treatment_id        bigint,
    exam_type           varchar(20) NOT NULL,
    exam_date           date        NOT NULL,
    zone_code           varchar(40),
    findings            text,
    created_by          bigint,
    created_at          timestamptz NOT NULL DEFAULT now(),
    updated_by          bigint,
    updated_at          timestamptz,
    CONSTRAINT pk_exams PRIMARY KEY (id),
    CONSTRAINT ck_exams_type CHECK (exam_type IN ('XRAY', 'MRI', 'CT', 'ULTRASOUND', 'EMG', 'LABORATORY',
                                                  'MEDICAL_REPORT', 'OTHER')),
    CONSTRAINT fk_exams_clinical_record FOREIGN KEY (clinical_record_id) REFERENCES clinical_records (id)
        ON DELETE RESTRICT,
    CONSTRAINT fk_exams_treatment FOREIGN KEY (treatment_id) REFERENCES treatments (id) ON DELETE RESTRICT,
    CONSTRAINT fk_exams_created_by FOREIGN KEY (created_by) REFERENCES users (id) ON DELETE RESTRICT,
    CONSTRAINT fk_exams_updated_by FOREIGN KEY (updated_by) REFERENCES users (id) ON DELETE RESTRICT
);

CREATE INDEX ix_exams_clinical_record ON exams (clinical_record_id);

CREATE TABLE exam_files (
    id                bigserial   NOT NULL,
    exam_id           bigint      NOT NULL,
    -- Encrypted: the name the user gave the file may carry personal data
    original_name     text        NOT NULL,
    content_type      varchar(20) NOT NULL,
    -- Size of the file as stored (after removing its metadata and, for a large image, reducing it), before encryption
    size_bytes        bigint      NOT NULL,
    -- EXIF orientation of a JPEG kept as is (1 to 8); the viewer applies it, because the EXIF data was removed
    exif_orientation  smallint    NOT NULL DEFAULT 1,
    -- Encrypted with AES-256-GCM: version, key id, IV, ciphertext and tag
    content           bytea       NOT NULL,
    created_by        bigint,
    created_at        timestamptz NOT NULL DEFAULT now(),
    CONSTRAINT pk_exam_files PRIMARY KEY (id),
    CONSTRAINT ck_exam_files_content_type CHECK (content_type IN ('application/pdf', 'image/jpeg', 'image/png')),
    CONSTRAINT ck_exam_files_size CHECK (size_bytes > 0),
    CONSTRAINT ck_exam_files_orientation CHECK (exif_orientation BETWEEN 1 AND 8),
    CONSTRAINT fk_exam_files_exam FOREIGN KEY (exam_id) REFERENCES exams (id) ON DELETE RESTRICT,
    CONSTRAINT fk_exam_files_created_by FOREIGN KEY (created_by) REFERENCES users (id) ON DELETE RESTRICT
);

CREATE INDEX ix_exam_files_exam ON exam_files (exam_id);

-- ---------------------------------------------------------------------
-- Envers: every version of an exam (same columns, all optional, plus rev and revtype)
-- ---------------------------------------------------------------------
CREATE TABLE exams_aud (
    id                  bigint      NOT NULL,
    rev                 bigint      NOT NULL,
    revtype             smallint,
    clinical_record_id  bigint,
    treatment_id        bigint,
    exam_type           varchar(20),
    exam_date           date,
    zone_code           varchar(40),
    findings            text,
    created_by          bigint,
    created_at          timestamptz,
    updated_by          bigint,
    updated_at          timestamptz,
    CONSTRAINT pk_exams_aud PRIMARY KEY (id, rev),
    CONSTRAINT fk_exams_aud_revinfo FOREIGN KEY (rev) REFERENCES revinfo (rev) ON DELETE RESTRICT
);
