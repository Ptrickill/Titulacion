-- =====================================================================
-- V13 - MEJ-06 adjustment (Jira RHE-90, delivered with MEJ-07): an accepted erasure request also clears the
-- occupation, the education level and the health insurance of the patient (ethnic self-identification and religion
-- were already optional). The columns become optional; existing rows do not change, and the application still requires
-- them when a patient is registered or edited.
-- =====================================================================

ALTER TABLE patients
    ALTER COLUMN occupation DROP NOT NULL,
    ALTER COLUMN education_level DROP NOT NULL,
    ALTER COLUMN has_health_insurance DROP NOT NULL;
