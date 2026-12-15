-- MEJ-17 (RHE-104): the private insurer of a patient with health insurance.
-- A closed list (HealthInsurer): CONFIAMED, BMI_IGUALAS, ECUASANITAS, INMEDICAL, SALUDSA and OTHER with a short text;
-- only BMI_IGUALAS has a type of plan (INDIVIDUAL or CORPORATE). No public social security nor international insurers.
-- Source and reasons in docs/catalogs/aseguradoras.md.
--
-- No data changes: a patient registered before with has_health_insurance = true keeps it, has no insurer and shows
-- "Datos por completar" until the reception records it (the application requires it when editing). Without insurance,
-- and after an accepted erasure request (has_health_insurance null), the three columns stay null.
--
-- A CHECK accepts a NULL result, so every condition below is written to be TRUE or FALSE, never NULL
-- (IS TRUE, IS NOT NULL, IS [NOT] DISTINCT FROM).

ALTER TABLE patients
    ADD COLUMN health_insurer_code  varchar(20),
    ADD COLUMN health_insurer_other varchar(60),
    ADD COLUMN health_plan_type     varchar(15);

-- An insurer of the list, and only for a patient with health insurance
ALTER TABLE patients
    ADD CONSTRAINT ck_patients_health_insurer CHECK (
        health_insurer_code IS NULL
        OR health_insurer_code IN ('CONFIAMED', 'BMI_IGUALAS', 'ECUASANITAS', 'INMEDICAL', 'SALUDSA', 'OTHER')
           AND has_health_insurance IS TRUE);

-- The text of "Otra (especifique)": required (2 to 60 characters) with OTHER, absent otherwise
ALTER TABLE patients
    ADD CONSTRAINT ck_patients_health_insurer_other CHECK (
        CASE
            WHEN health_insurer_code IS NOT DISTINCT FROM 'OTHER'
                THEN health_insurer_other IS NOT NULL AND char_length(btrim(health_insurer_other)) BETWEEN 2 AND 60
            ELSE health_insurer_other IS NULL
        END);

-- The type of plan: required with BMI Igualas Médicas, absent otherwise
ALTER TABLE patients
    ADD CONSTRAINT ck_patients_health_plan_type CHECK (
        CASE
            WHEN health_insurer_code IS NOT DISTINCT FROM 'BMI_IGUALAS'
                THEN health_plan_type IS NOT NULL AND health_plan_type IN ('INDIVIDUAL', 'CORPORATE')
            ELSE health_plan_type IS NULL
        END);
