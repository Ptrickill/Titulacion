-- =====================================================================
-- V12 - MEJ-07 (Jira RHE-91): agenda of appointments
-- An appointment of a patient with a physiotherapist (its staff record): the day, the start and the end in local
-- time of Quito, the type and the status. No clinical free text: the content of the care is in the clinical record.
-- V1 to V11 stay as they are; the range type time_range comes from V8.
-- =====================================================================

CREATE TABLE appointments (
    id                bigserial   NOT NULL,
    patient_id        bigint      NOT NULL,
    staff_record_id   bigint      NOT NULL,
    appointment_date  date        NOT NULL,
    start_time        time        NOT NULL,
    end_time          time        NOT NULL,
    appointment_type  varchar(20) NOT NULL,
    status            varchar(15) NOT NULL DEFAULT 'SCHEDULED',
    created_by        bigint,
    created_at        timestamptz NOT NULL DEFAULT now(),
    updated_by        bigint,
    updated_at        timestamptz,
    CONSTRAINT pk_appointments PRIMARY KEY (id),
    CONSTRAINT ck_appointments_type CHECK (appointment_type IN ('INITIAL_ASSESSMENT', 'FOLLOW_UP')),
    CONSTRAINT ck_appointments_status CHECK (status IN ('SCHEDULED', 'ATTENDED', 'CANCELLED', 'NO_SHOW')),
    CONSTRAINT ck_appointments_order CHECK (start_time < end_time),
    -- The widest clinic hours, as the schedule slots of V8
    CONSTRAINT ck_appointments_clinic_hours CHECK (start_time >= TIME '07:00' AND end_time <= TIME '20:00'),
    -- Monday (1) to Saturday (6)
    CONSTRAINT ck_appointments_day CHECK (EXTRACT(ISODOW FROM appointment_date) BETWEEN 1 AND 6),
    -- Two appointments that are scheduled or attended never overlap, neither for the physiotherapist nor for the
    -- patient. Half-open ranges [start, end): back-to-back appointments are allowed. Cancelled and no-show
    -- appointments free their time
    CONSTRAINT ex_appointments_staff_overlap EXCLUDE USING gist (
        staff_record_id WITH =,
        appointment_date WITH =,
        time_range(start_time, end_time, '[)') WITH &&) WHERE (status IN ('SCHEDULED', 'ATTENDED')),
    CONSTRAINT ex_appointments_patient_overlap EXCLUDE USING gist (
        patient_id WITH =,
        appointment_date WITH =,
        time_range(start_time, end_time, '[)') WITH &&) WHERE (status IN ('SCHEDULED', 'ATTENDED')),
    CONSTRAINT fk_appointments_patient FOREIGN KEY (patient_id) REFERENCES patients (id) ON DELETE RESTRICT,
    CONSTRAINT fk_appointments_staff_record FOREIGN KEY (staff_record_id) REFERENCES staff_records (id)
        ON DELETE RESTRICT,
    CONSTRAINT fk_appointments_created_by FOREIGN KEY (created_by) REFERENCES users (id) ON DELETE RESTRICT,
    CONSTRAINT fk_appointments_updated_by FOREIGN KEY (updated_by) REFERENCES users (id) ON DELETE RESTRICT
);

CREATE INDEX ix_appointments_staff_date ON appointments (staff_record_id, appointment_date);
CREATE INDEX ix_appointments_patient_date ON appointments (patient_id, appointment_date);
