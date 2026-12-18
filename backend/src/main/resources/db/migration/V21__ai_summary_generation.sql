-- =====================================================================
-- V21 - HU-16 (Jira RHE-32): AI summaries of the sessions of a treatment
-- A physiotherapist asks the Claude API for a summary of the coded data of a treatment; it waits as PENDING_REVIEW
-- until a physiotherapist approves or discards it (HU-17). Each summary keeps the model that wrote it, how many
-- sessions it read and the sequence number of the last one, so the reviewer knows what it covers. A treatment has at
-- most one pending summary. A discarded summary keeps a coded reason (HU-17), never a free text. generated_content
-- and final_content are already encrypted (MEJ-06, V11). Rows written before V21 keep the new columns empty.
-- V1 to V20 stay as they are; no existing row changes.
-- =====================================================================

ALTER TABLE ai_summaries
    -- The model that answered, e.g. claude-opus-5-5 (it may be a fallback model, not the configured one)
    ADD COLUMN model                 varchar(80),
    ADD COLUMN sessions_included     integer,
    ADD COLUMN last_session_sequence integer,
    ADD COLUMN discard_reason        varchar(30),
    ADD CONSTRAINT ck_ai_summaries_sessions CHECK (sessions_included IS NULL OR sessions_included >= 1),
    ADD CONSTRAINT ck_ai_summaries_last_session CHECK (last_session_sequence IS NULL OR last_session_sequence >= 1),
    ADD CONSTRAINT ck_ai_summaries_discard_reason CHECK (
        discard_reason IS NULL
        OR (status = 'DISCARDED' AND discard_reason IN ('OUTDATED', 'INACCURATE', 'AUTHOR_UNAVAILABLE'))
    );

-- At most one summary waiting for review per treatment
CREATE UNIQUE INDEX uq_ai_summaries_pending ON ai_summaries (treatment_id) WHERE status = 'PENDING_REVIEW';
