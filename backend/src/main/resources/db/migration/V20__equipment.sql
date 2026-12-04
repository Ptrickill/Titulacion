-- =====================================================================
-- V20 - MEJ-12 (Jira RHE-98): the clinic's equipment and its schedule
-- The operations director keeps the catalog of the equipment units (name, type, a unique code and its status) and
-- plans their maintenance in blocks of a day. A physiotherapist reserves a unit for a window of one of its
-- appointments; two active reservations of a unit never overlap (EXCLUDE with the time_range of V8, as the
-- appointments of V12). A reservation is never deleted: it is released, with the reason. When the patient has a
-- contraindication for the type of the unit, the physiotherapist confirms it and the reservation keeps who and when.
-- A SOAP session (MEJ-10) records the unit used in each intervention. Equipment is not clinical data: these tables have
-- no Envers versions (their changes are in audit_logs); only the column of the session's interventions is versioned,
-- with its table. V1 to V19 stay as they are; no existing row changes.
-- =====================================================================

CREATE TABLE equipment_units (
    id              bigserial   NOT NULL,
    name            varchar(80) NOT NULL,
    equipment_type  varchar(20) NOT NULL,
    -- Short label on the unit, e.g. US-01; upper case, digits and hyphens
    code            varchar(20) NOT NULL,
    status          varchar(20) NOT NULL DEFAULT 'AVAILABLE',
    created_by      bigint,
    created_at      timestamptz NOT NULL DEFAULT now(),
    updated_by      bigint,
    updated_at      timestamptz,
    CONSTRAINT pk_equipment_units PRIMARY KEY (id),
    CONSTRAINT uq_equipment_units_code UNIQUE (code),
    CONSTRAINT ck_equipment_units_type CHECK (equipment_type IN ('ELECTROTHERAPY', 'ULTRASOUND', 'LASER',
                                                                 'MAGNETOTHERAPY', 'THERMOTHERAPY', 'CRYOTHERAPY',
                                                                 'TRACTION')),
    CONSTRAINT ck_equipment_units_code CHECK (code ~ '^[A-Z0-9][A-Z0-9-]{1,19}$'),
    CONSTRAINT ck_equipment_units_status CHECK (status IN ('AVAILABLE', 'MAINTENANCE', 'OUT_OF_SERVICE')),
    CONSTRAINT fk_equipment_units_created_by FOREIGN KEY (created_by) REFERENCES users (id) ON DELETE RESTRICT,
    CONSTRAINT fk_equipment_units_updated_by FOREIGN KEY (updated_by) REFERENCES users (id) ON DELETE RESTRICT
);

-- ---------------------------------------------------------------------
-- Planned maintenance of a unit: a window of one clinic day, with a short operational reason (never clinical data).
-- A block is never deleted: it is cancelled.
-- ---------------------------------------------------------------------
CREATE TABLE equipment_maintenance_blocks (
    id            bigserial    NOT NULL,
    unit_id       bigint       NOT NULL,
    block_date    date         NOT NULL,
    start_time    time         NOT NULL,
    end_time      time         NOT NULL,
    reason        varchar(150) NOT NULL,
    created_by    bigint,
    created_at    timestamptz  NOT NULL DEFAULT now(),
    cancelled_by  bigint,
    cancelled_at  timestamptz,
    CONSTRAINT pk_equipment_maintenance_blocks PRIMARY KEY (id),
    CONSTRAINT ck_equipment_maintenance_blocks_order CHECK (start_time < end_time),
    CONSTRAINT ck_equipment_maintenance_blocks_clinic_hours CHECK (start_time >= TIME '07:00'
                                                                   AND end_time <= TIME '20:00'),
    CONSTRAINT ck_equipment_maintenance_blocks_day CHECK (EXTRACT(ISODOW FROM block_date) BETWEEN 1 AND 6),
    CONSTRAINT ck_equipment_maintenance_blocks_cancellation CHECK ((cancelled_at IS NULL) = (cancelled_by IS NULL)),
    CONSTRAINT fk_equipment_maintenance_blocks_unit FOREIGN KEY (unit_id) REFERENCES equipment_units (id)
        ON DELETE RESTRICT,
    CONSTRAINT fk_equipment_maintenance_blocks_created_by FOREIGN KEY (created_by) REFERENCES users (id)
        ON DELETE RESTRICT,
    CONSTRAINT fk_equipment_maintenance_blocks_cancelled_by FOREIGN KEY (cancelled_by) REFERENCES users (id)
        ON DELETE RESTRICT
);

CREATE INDEX ix_equipment_maintenance_blocks_unit_date ON equipment_maintenance_blocks (unit_id, block_date);

-- ---------------------------------------------------------------------
-- A reservation of a unit for a window of an appointment, by the appointment's physiotherapist (its staff record).
-- Released with its reason: the physiotherapist, the appointment cancelled or rescheduled, a maintenance block or the
-- unit out of use. The confirmation of a contraindication (who and when) stays with the reservation.
-- ---------------------------------------------------------------------
CREATE TABLE equipment_reservations (
    id                            bigserial   NOT NULL,
    unit_id                       bigint      NOT NULL,
    appointment_id                bigint      NOT NULL,
    staff_record_id               bigint      NOT NULL,
    reservation_date              date        NOT NULL,
    start_time                    time        NOT NULL,
    end_time                      time        NOT NULL,
    status                        varchar(20) NOT NULL DEFAULT 'ACTIVE',
    release_reason                varchar(30),
    released_by                   bigint,
    released_at                   timestamptz,
    contraindication_confirmed_by bigint,
    contraindication_confirmed_at timestamptz,
    created_by                    bigint,
    created_at                    timestamptz NOT NULL DEFAULT now(),
    updated_by                    bigint,
    updated_at                    timestamptz,
    CONSTRAINT pk_equipment_reservations PRIMARY KEY (id),
    CONSTRAINT ck_equipment_reservations_status CHECK (status IN ('ACTIVE', 'RELEASED')),
    CONSTRAINT ck_equipment_reservations_release_reason CHECK (release_reason IN ('PHYSIOTHERAPIST',
                                                                                 'APPOINTMENT_CANCELLED',
                                                                                 'APPOINTMENT_RESCHEDULED',
                                                                                 'MAINTENANCE',
                                                                                 'UNIT_UNAVAILABLE')),
    -- An active reservation has no release; a released one has its reason and its date
    CONSTRAINT ck_equipment_reservations_release CHECK (
        (status = 'ACTIVE' AND release_reason IS NULL AND released_at IS NULL AND released_by IS NULL)
        OR (status = 'RELEASED' AND release_reason IS NOT NULL AND released_at IS NOT NULL)),
    CONSTRAINT ck_equipment_reservations_contraindication CHECK (
        (contraindication_confirmed_at IS NULL) = (contraindication_confirmed_by IS NULL)),
    CONSTRAINT ck_equipment_reservations_order CHECK (start_time < end_time),
    CONSTRAINT ck_equipment_reservations_clinic_hours CHECK (start_time >= TIME '07:00' AND end_time <= TIME '20:00'),
    -- Two active reservations of a unit never overlap; half-open ranges [start, end): back-to-back ones are allowed
    CONSTRAINT ex_equipment_reservations_overlap EXCLUDE USING gist (
        unit_id WITH =,
        reservation_date WITH =,
        time_range(start_time, end_time, '[)') WITH &&) WHERE (status = 'ACTIVE'),
    CONSTRAINT fk_equipment_reservations_unit FOREIGN KEY (unit_id) REFERENCES equipment_units (id)
        ON DELETE RESTRICT,
    CONSTRAINT fk_equipment_reservations_appointment FOREIGN KEY (appointment_id) REFERENCES appointments (id)
        ON DELETE RESTRICT,
    CONSTRAINT fk_equipment_reservations_staff_record FOREIGN KEY (staff_record_id) REFERENCES staff_records (id)
        ON DELETE RESTRICT,
    CONSTRAINT fk_equipment_reservations_released_by FOREIGN KEY (released_by) REFERENCES users (id)
        ON DELETE RESTRICT,
    CONSTRAINT fk_equipment_reservations_confirmed_by FOREIGN KEY (contraindication_confirmed_by) REFERENCES users (id)
        ON DELETE RESTRICT,
    CONSTRAINT fk_equipment_reservations_created_by FOREIGN KEY (created_by) REFERENCES users (id) ON DELETE RESTRICT,
    CONSTRAINT fk_equipment_reservations_updated_by FOREIGN KEY (updated_by) REFERENCES users (id) ON DELETE RESTRICT
);

CREATE INDEX ix_equipment_reservations_appointment ON equipment_reservations (appointment_id);
CREATE INDEX ix_equipment_reservations_staff_date ON equipment_reservations (staff_record_id, reservation_date);
CREATE INDEX ix_equipment_reservations_date ON equipment_reservations (reservation_date);

-- ---------------------------------------------------------------------
-- The unit used in an intervention of a SOAP session (MEJ-10), optional; versioned with its table
-- ---------------------------------------------------------------------
ALTER TABLE therapy_session_interventions
    ADD COLUMN equipment_unit_id bigint,
    ADD CONSTRAINT fk_therapy_session_interventions_equipment_unit FOREIGN KEY (equipment_unit_id)
        REFERENCES equipment_units (id) ON DELETE RESTRICT;

ALTER TABLE therapy_session_interventions_aud
    ADD COLUMN equipment_unit_id bigint;
