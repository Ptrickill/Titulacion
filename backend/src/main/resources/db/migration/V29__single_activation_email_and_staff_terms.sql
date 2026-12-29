-- MEJ-22 (RHE-111): one email for the consents and the portal access, and the terms of the staff.
--
-- * consent_requests.code_used_at: the patient accepted with the code at the reception desk. The code no longer works,
--   but the link of the same request keeps working until it expires when the patient can still get its portal access,
--   so it can create its password from home (D152). The request stays open (used_at null): a newer request, an email
--   change, a block, a revocation or "Crear acceso al portal" close it as before, so code_used_at never depends on
--   closed_at.
-- * staff_terms_acceptances: the version of the terms of use and confidentiality each staff account accepted, and
--   when (D159, D160). One row per account and version; never updated nor deleted.
--
-- No data changes.

ALTER TABLE consent_requests ADD COLUMN code_used_at timestamptz;

ALTER TABLE consent_requests ADD CONSTRAINT ck_consent_requests_code_used
    CHECK (code_used_at IS NULL OR code_used_at >= created_at);

CREATE TABLE staff_terms_acceptances (
    id           bigserial   NOT NULL,
    user_id      bigint      NOT NULL,
    version      varchar(30) NOT NULL,
    accepted_at  timestamptz NOT NULL,
    CONSTRAINT pk_staff_terms_acceptances PRIMARY KEY (id),
    CONSTRAINT uq_staff_terms_acceptances_user_version UNIQUE (user_id, version),
    CONSTRAINT fk_staff_terms_acceptances_user FOREIGN KEY (user_id) REFERENCES users (id) ON DELETE RESTRICT
);
