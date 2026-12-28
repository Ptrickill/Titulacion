-- =====================================================================
-- V32 - MEJ-24 (Jira RHE-113): facts calculated by the system in an AI summary
-- What the system knows for sure (initial and current EVA, attendance, goals achieved, pending reassessment and alerts)
-- is saved with the summary when it is generated and shown apart from the text of the model. It is clinical data, as
-- JSON encrypted by the application (EncryptedText, MEJ-06), never plain text. The summaries generated before V32 keep
-- it null and their five sections: generated_content and final_content say in their JSON which sections they have.
-- V1 to V31 stay as they are; no existing row changes.
-- =====================================================================

ALTER TABLE ai_summaries
    ADD COLUMN system_facts text;
