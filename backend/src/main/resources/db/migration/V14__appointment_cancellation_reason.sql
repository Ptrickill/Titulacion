-- =====================================================================
-- V14 - TEC-17 (Jira RHE-92): reason of the appointments cancelled by the system
-- When a physiotherapist's account is deactivated, a patient's DATA_PROCESSING consent is revoked or a patient's
-- erasure is accepted, the system cancels their future scheduled appointments and keeps why. A cancellation made by
-- the reception keeps no reason (NULL). V1 to V13 stay as they are.
-- =====================================================================

ALTER TABLE appointments
    ADD COLUMN cancellation_reason varchar(30),
    ADD CONSTRAINT ck_appointments_cancellation_reason CHECK (
        cancellation_reason IN ('PHYSIOTHERAPIST_INACTIVE', 'CONSENT_REVOKED', 'PATIENT_BLOCKED')),
    -- Only a cancelled appointment has a reason
    ADD CONSTRAINT ck_appointments_cancellation_reason_status CHECK (
        cancellation_reason IS NULL OR status = 'CANCELLED');

-- "Canceladas por el sistema" of the reception's agenda reads them by week
CREATE INDEX ix_appointments_system_cancelled ON appointments (appointment_date)
    WHERE cancellation_reason IS NOT NULL;
