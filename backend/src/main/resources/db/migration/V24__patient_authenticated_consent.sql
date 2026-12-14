-- MEJ-16 (RHE-103): the consent is given and revoked by the patient, never recorded by the reception on its behalf.
--
-- * consent_requests: each request sent to the email of a patient, with a one-time code of 6 digits (accepted at the
--   reception desk, few minutes, limited attempts) and a link (accepted from the email, longer). Only their hashes are
--   stored: the code with a salt of its own row, the link like account_tokens. A new request closes the open one, so
--   a patient has at most one open request.
-- * patient_consents: the channels EMAIL_CODE and EMAIL_LINK (with the request that authenticated them), the reason of
--   a signature on paper (only for a patient without email) and of a revocation recorded by the reception, and whether
--   the legal representative gave it for a patient under 15 (LOPDP art. 21 and 24), with a copy of who it was.
-- * patients: the legal representative of a patient under 15 (names, national ID or passport, relationship).
-- * audit_logs: the CONSENT_CODE_SENT action.
--
-- No data changes: the consents already recorded are kept and stay valid.

CREATE TABLE consent_requests (
    id               bigserial   NOT NULL,
    patient_id       bigint      NOT NULL,
    code_hash        char(64)    NOT NULL,
    code_salt        char(32)    NOT NULL,
    link_token_hash  char(64)    NOT NULL,
    code_expires_at  timestamptz NOT NULL,
    link_expires_at  timestamptz NOT NULL,
    failed_attempts  smallint    NOT NULL DEFAULT 0,
    -- Accepted with its code or its link: it is spent
    used_at          timestamptz,
    -- Replaced by a newer request, or the patient's email changed, or the patient was blocked
    closed_at        timestamptz,
    sent_by          bigint,
    created_at       timestamptz NOT NULL DEFAULT now(),
    CONSTRAINT pk_consent_requests PRIMARY KEY (id),
    CONSTRAINT uq_consent_requests_link_token UNIQUE (link_token_hash),
    CONSTRAINT ck_consent_requests_attempts CHECK (failed_attempts >= 0),
    CONSTRAINT ck_consent_requests_expiry
        CHECK (code_expires_at > created_at AND link_expires_at > created_at),
    CONSTRAINT ck_consent_requests_closed_once CHECK (used_at IS NULL OR closed_at IS NULL),
    CONSTRAINT fk_consent_requests_patient FOREIGN KEY (patient_id) REFERENCES patients (id) ON DELETE RESTRICT,
    CONSTRAINT fk_consent_requests_sent_by FOREIGN KEY (sent_by) REFERENCES users (id) ON DELETE RESTRICT
);

-- The requests of a patient in the last hour (at most a few per hour)
CREATE INDEX ix_consent_requests_patient ON consent_requests (patient_id, created_at);
-- At most one open request per patient
CREATE UNIQUE INDEX uq_consent_requests_open ON consent_requests (patient_id)
    WHERE used_at IS NULL AND closed_at IS NULL;

ALTER TABLE patient_consents DROP CONSTRAINT ck_patient_consents_channel;

ALTER TABLE patient_consents
    ADD COLUMN consent_request_id      bigint,
    ADD COLUMN exception_reason        varchar(300),
    ADD COLUMN revocation_reason       varchar(300),
    ADD COLUMN given_by_representative boolean NOT NULL DEFAULT false,
    ADD COLUMN representative_label    varchar(200);

ALTER TABLE patient_consents
    ADD CONSTRAINT ck_patient_consents_channel
        CHECK (channel IN ('PHYSICAL_SIGNATURE', 'PORTAL', 'EMAIL_CODE', 'EMAIL_LINK')),
    -- A consent accepted with a code or a link names its request; any other one does not
    ADD CONSTRAINT ck_patient_consents_request
        CHECK ((channel IN ('EMAIL_CODE', 'EMAIL_LINK')) = (consent_request_id IS NOT NULL)),
    -- Only a signature on paper has a reason (required by the application since MEJ-16; earlier ones have none)
    ADD CONSTRAINT ck_patient_consents_exception_reason
        CHECK (exception_reason IS NULL OR channel = 'PHYSICAL_SIGNATURE'),
    ADD CONSTRAINT ck_patient_consents_revocation_reason
        CHECK (revocation_reason IS NULL OR revocation_channel = 'PHYSICAL_SIGNATURE'),
    ADD CONSTRAINT ck_patient_consents_representative
        CHECK (given_by_representative = (representative_label IS NOT NULL)),
    ADD CONSTRAINT fk_patient_consents_request FOREIGN KEY (consent_request_id) REFERENCES consent_requests (id)
        ON DELETE RESTRICT;

ALTER TABLE patients
    ADD COLUMN representative_first_name          varchar(100),
    ADD COLUMN representative_last_name           varchar(100),
    ADD COLUMN representative_identification_type varchar(15),
    ADD COLUMN representative_national_id         char(10),
    ADD COLUMN representative_passport_country    char(3),
    ADD COLUMN representative_passport_number     varchar(20),
    ADD COLUMN representative_relationship        varchar(20);

ALTER TABLE patients
    ADD CONSTRAINT ck_patients_representative_relationship
        CHECK (representative_relationship IN ('MOTHER', 'FATHER', 'LEGAL_GUARDIAN')),
    -- No representative, or every part of it with exactly one identification
    ADD CONSTRAINT ck_patients_representative CHECK (
        (representative_identification_type IS NULL AND representative_first_name IS NULL
            AND representative_last_name IS NULL AND representative_national_id IS NULL
            AND representative_passport_country IS NULL AND representative_passport_number IS NULL
            AND representative_relationship IS NULL)
        OR (representative_first_name IS NOT NULL AND representative_last_name IS NOT NULL
            AND representative_relationship IS NOT NULL
            AND ((representative_identification_type = 'NATIONAL_ID' AND representative_national_id IS NOT NULL
                    AND representative_passport_country IS NULL AND representative_passport_number IS NULL)
                OR (representative_identification_type = 'PASSPORT' AND representative_national_id IS NULL
                    AND representative_passport_country IS NOT NULL
                    AND representative_passport_number IS NOT NULL)))),
    ADD CONSTRAINT ck_patients_representative_passport_country
        CHECK (representative_passport_country ~ '^[A-Z]{3}$'),
    ADD CONSTRAINT ck_patients_representative_passport_number
        CHECK (representative_passport_number ~ '^[A-Z0-9]{5,20}$');

ALTER TABLE audit_logs DROP CONSTRAINT ck_audit_logs_action;

ALTER TABLE audit_logs
    ADD CONSTRAINT ck_audit_logs_action
        CHECK (action IN ('CREATE', 'READ', 'UPDATE', 'STATUS_CHANGE', 'ACCESS_DENIED', 'LOGIN', 'EXPORT',
                          'INVITATION_SENT', 'INVITATION_RESENT', 'ACTIVATION', 'RESET_REQUEST',
                          'PASSWORD_RESET', 'EMAIL_CHANGE', 'EMAIL_CONFIRMATION', 'ANONYMIZATION',
                          'CONSENT_CODE_SENT'));
