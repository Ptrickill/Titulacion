-- =====================================================================
-- V18 - MEJ-13 (Jira RHE-99): admission flow
-- A new treatment starts "In assessment" (IN_ASSESSMENT) with only its chief complaint and, optionally, the referring
-- physician: the ICD-10 diagnosis, the severity and the estimated sessions come from "Diagnóstico y plan", and the
-- initial EVA from the pain map of the initial assessment. Those columns accept nulls; an ACTIVE or COMPLETED
-- treatment always has them (ck_treatments_assessed), an ABANDONED one may lack them if it was abandoned during the
-- assessment. treatments_aud already accepts nulls in every column.
-- assigned_specialists keeps the physiotherapist of the initial assessment appointment of a patient who has no open
-- treatment yet ("Pendiente de valoración"). V1 to V17 stay as they are; no row is lost and no value changes.
-- =====================================================================

-- ---------------------------------------------------------------------
-- Treatments: the status "In assessment" and the values that come from the assessment
-- ---------------------------------------------------------------------
ALTER TABLE treatments
    ALTER COLUMN diagnosis_code DROP NOT NULL,
    ALTER COLUMN referring_physician DROP NOT NULL,
    ALTER COLUMN severity DROP NOT NULL,
    ALTER COLUMN initial_pain_score DROP NOT NULL,
    ALTER COLUMN planned_sessions DROP NOT NULL;

ALTER TABLE treatments DROP CONSTRAINT ck_treatments_status;
ALTER TABLE treatments ADD CONSTRAINT ck_treatments_status
    CHECK (status IN ('IN_ASSESSMENT', 'ACTIVE', 'COMPLETED', 'ABANDONED'));
ALTER TABLE treatments ADD CONSTRAINT ck_treatments_assessed CHECK (
    status NOT IN ('ACTIVE', 'COMPLETED')
    OR (diagnosis_code IS NOT NULL AND severity IS NOT NULL AND initial_pain_score IS NOT NULL
        AND planned_sessions IS NOT NULL));

-- An assessment that was not completed can be abandoned, and reactivating it goes back to IN_ASSESSMENT
ALTER TABLE treatment_status_changes DROP CONSTRAINT ck_treatment_status_changes_previous_status;
ALTER TABLE treatment_status_changes DROP CONSTRAINT ck_treatment_status_changes_new_status;
ALTER TABLE treatment_status_changes ADD CONSTRAINT ck_treatment_status_changes_previous_status
    CHECK (previous_status IN ('IN_ASSESSMENT', 'ACTIVE', 'COMPLETED', 'ABANDONED'));
ALTER TABLE treatment_status_changes ADD CONSTRAINT ck_treatment_status_changes_new_status
    CHECK (new_status IN ('IN_ASSESSMENT', 'ACTIVE', 'COMPLETED', 'ABANDONED'));

-- ---------------------------------------------------------------------
-- Assigned specialist: the physiotherapist of the initial assessment appointment, until a treatment is opened
-- ---------------------------------------------------------------------
CREATE TABLE assigned_specialists (
    patient_id       bigint      NOT NULL,
    staff_record_id  bigint      NOT NULL,
    -- The account of that staff record, which never changes: "Mis Pacientes" filters by it
    physiotherapist_id bigint    NOT NULL,
    appointment_id   bigint      NOT NULL,
    assigned_at      timestamptz NOT NULL,
    CONSTRAINT pk_assigned_specialists PRIMARY KEY (patient_id),
    CONSTRAINT fk_assigned_specialists_patient FOREIGN KEY (patient_id) REFERENCES patients (id) ON DELETE RESTRICT,
    CONSTRAINT fk_assigned_specialists_staff_record FOREIGN KEY (staff_record_id) REFERENCES staff_records (id)
        ON DELETE RESTRICT,
    CONSTRAINT fk_assigned_specialists_physiotherapist FOREIGN KEY (physiotherapist_id) REFERENCES users (id)
        ON DELETE RESTRICT,
    CONSTRAINT fk_assigned_specialists_appointment FOREIGN KEY (appointment_id) REFERENCES appointments (id)
        ON DELETE RESTRICT
);

CREATE INDEX ix_assigned_specialists_physiotherapist_id ON assigned_specialists (physiotherapist_id);

-- Existing data: a patient without an active treatment who has a scheduled or attended initial assessment since the
-- start of their last treatment (or without treatments) is assigned to the physiotherapist of the latest one
INSERT INTO assigned_specialists (patient_id, staff_record_id, physiotherapist_id, appointment_id, assigned_at)
SELECT DISTINCT ON (a.patient_id) a.patient_id, a.staff_record_id, sr.user_id, a.id, now()
FROM appointments a
JOIN staff_records sr ON sr.id = a.staff_record_id
LEFT JOIN clinical_records cr ON cr.patient_id = a.patient_id
WHERE a.appointment_type = 'INITIAL_ASSESSMENT'
  AND a.status IN ('SCHEDULED', 'ATTENDED')
  AND NOT EXISTS (SELECT 1 FROM treatments t WHERE t.clinical_record_id = cr.id AND t.status = 'ACTIVE')
  AND a.appointment_date >= COALESCE(
        (SELECT max(t.start_date) FROM treatments t WHERE t.clinical_record_id = cr.id), DATE '-infinity')
ORDER BY a.patient_id, a.appointment_date DESC, a.start_time DESC, a.id DESC;
