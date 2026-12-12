-- MEJ-14 (RHE-101): validations of the person forms.
--
-- 1. Every email is stored without spaces at the ends and in lower case: users.email, users.pending_email,
--    patients.email and staff_records.email. The application already writes them that way; this normalizes any row
--    written otherwise and the CHECK constraints keep it so, which makes the existing unique constraints
--    (uq_users_email, uq_users_pending_email, uq_staff_records_email) case-insensitive. If two accounts or two staff
--    records would end up with the same email, the migration stops and names only their ids: they are fixed by
--    hand, never merged automatically. Patients may share an email (a child and its mother or father), so their
--    emails are only normalized.
-- 2. The occupation of a patient becomes a code of a closed list (Occupation, grouped by the major groups of
--    ISCO-08) with a short text only for OTHER. The former free text stays in patients.occupation, untouched. A text
--    that matches a label or a common name of the list gets its code; any other text becomes OTHER with that text
--    (or without it if it is longer than 60 characters: the patient then needs completion).
-- Nothing is deleted.

DO $$
DECLARE
    duplicated text;
BEGIN
    SELECT string_agg(entry, ' | ' ORDER BY entry) INTO duplicated
    FROM (SELECT 'users.email: ids ' || string_agg(id::text, ', ' ORDER BY id) AS entry
          FROM users
          GROUP BY lower(btrim(email))
          HAVING count(*) > 1
          UNION ALL
          SELECT 'users.pending_email: ids ' || string_agg(id::text, ', ' ORDER BY id)
          FROM users
          WHERE pending_email IS NOT NULL
          GROUP BY lower(btrim(pending_email))
          HAVING count(*) > 1
          UNION ALL
          SELECT 'staff_records.email: ids ' || string_agg(id::text, ', ' ORDER BY id)
          FROM staff_records
          GROUP BY lower(btrim(email))
          HAVING count(*) > 1) duplicates;
    IF duplicated IS NOT NULL THEN
        RAISE EXCEPTION 'V22 cannot normalize the emails: these rows would share one (%). Fix them by hand and run '
            'the migration again.', duplicated;
    END IF;
END
$$;

UPDATE users SET email = lower(btrim(email)) WHERE email <> lower(btrim(email));
UPDATE users SET pending_email = lower(btrim(pending_email))
WHERE pending_email IS NOT NULL AND pending_email <> lower(btrim(pending_email));
UPDATE patients SET email = lower(btrim(email)) WHERE email IS NOT NULL AND email <> lower(btrim(email));
UPDATE staff_records SET email = lower(btrim(email)) WHERE email <> lower(btrim(email));

ALTER TABLE users
    ADD CONSTRAINT ck_users_email_normalized CHECK (email = lower(btrim(email))),
    ADD CONSTRAINT ck_users_pending_email_normalized CHECK (pending_email = lower(btrim(pending_email)));
ALTER TABLE patients
    ADD CONSTRAINT ck_patients_email_normalized CHECK (email = lower(btrim(email)));
ALTER TABLE staff_records
    ADD CONSTRAINT ck_staff_records_email_normalized CHECK (email = lower(btrim(email)));

-- ---------------------------------------------------------------------
-- Coded occupation
-- ---------------------------------------------------------------------
ALTER TABLE patients
    ADD COLUMN occupation_code  varchar(40),
    ADD COLUMN occupation_other varchar(60),
    ADD CONSTRAINT ck_patients_occupation_other CHECK (occupation_other IS NULL OR occupation_code = 'OTHER');

COMMENT ON COLUMN patients.occupation IS 'Free-text occupation registered before MEJ-14; kept as it was';
COMMENT ON COLUMN patients.occupation_code IS 'Code of the occupation list (Occupation, MEJ-14)';
COMMENT ON COLUMN patients.occupation_other IS 'Short text of the occupation OTHER (MEJ-14)';

-- The terms are compared without accents, in lower case and with single spaces (normalize_text)
WITH terms(term, code) AS (
    VALUES ('fuerzas armadas', 'ARMED_FORCES'), ('militar', 'ARMED_FORCES'),
           ('director o gerente', 'MANAGER'), ('director', 'MANAGER'), ('directora', 'MANAGER'),
           ('gerente', 'MANAGER'),
           ('profesional de la salud', 'HEALTH_PROFESSIONAL'), ('medico', 'HEALTH_PROFESSIONAL'),
           ('medica', 'HEALTH_PROFESSIONAL'), ('doctor', 'HEALTH_PROFESSIONAL'), ('doctora', 'HEALTH_PROFESSIONAL'),
           ('enfermero', 'HEALTH_PROFESSIONAL'), ('enfermera', 'HEALTH_PROFESSIONAL'),
           ('odontologo', 'HEALTH_PROFESSIONAL'), ('odontologa', 'HEALTH_PROFESSIONAL'),
           ('fisioterapeuta', 'HEALTH_PROFESSIONAL'), ('psicologo', 'HEALTH_PROFESSIONAL'),
           ('psicologa', 'HEALTH_PROFESSIONAL'),
           ('docente', 'TEACHER'), ('profesor', 'TEACHER'), ('profesora', 'TEACHER'), ('maestro', 'TEACHER'),
           ('maestra', 'TEACHER'),
           ('ingeniero o arquitecto', 'ENGINEER_OR_ARCHITECT'), ('ingeniero', 'ENGINEER_OR_ARCHITECT'),
           ('ingeniera', 'ENGINEER_OR_ARCHITECT'), ('ingeniero civil', 'ENGINEER_OR_ARCHITECT'),
           ('ingeniera civil', 'ENGINEER_OR_ARCHITECT'), ('arquitecto', 'ENGINEER_OR_ARCHITECT'),
           ('arquitecta', 'ENGINEER_OR_ARCHITECT'),
           ('abogado', 'LAWYER'), ('abogada', 'LAWYER'),
           ('contador o administrador', 'ACCOUNTANT_OR_ADMINISTRATOR'), ('contador', 'ACCOUNTANT_OR_ADMINISTRATOR'),
           ('contadora', 'ACCOUNTANT_OR_ADMINISTRATOR'), ('administrador', 'ACCOUNTANT_OR_ADMINISTRATOR'),
           ('administradora', 'ACCOUNTANT_OR_ADMINISTRATOR'),
           ('profesional de tecnologias de la informacion', 'IT_PROFESSIONAL'), ('programador', 'IT_PROFESSIONAL'),
           ('programadora', 'IT_PROFESSIONAL'), ('ingeniero en sistemas', 'IT_PROFESSIONAL'),
           ('ingeniera en sistemas', 'IT_PROFESSIONAL'),
           ('otro profesional', 'OTHER_PROFESSIONAL'),
           ('tecnico de nivel medio', 'TECHNICIAN'), ('tecnico', 'TECHNICIAN'), ('tecnica', 'TECHNICIAN'),
           ('deportista', 'ATHLETE'), ('atleta', 'ATHLETE'), ('futbolista', 'ATHLETE'),
           ('oficinista o personal administrativo', 'OFFICE_CLERK'), ('oficinista', 'OFFICE_CLERK'),
           ('secretario', 'OFFICE_CLERK'), ('secretaria', 'OFFICE_CLERK'),
           ('asistente administrativo', 'OFFICE_CLERK'), ('asistente administrativa', 'OFFICE_CLERK'),
           ('comerciante o vendedor', 'SALESPERSON'), ('comerciante', 'SALESPERSON'), ('vendedor', 'SALESPERSON'),
           ('vendedora', 'SALESPERSON'),
           ('trabajador de servicios', 'SERVICE_WORKER'), ('mesero', 'SERVICE_WORKER'), ('mesera', 'SERVICE_WORKER'),
           ('cocinero', 'SERVICE_WORKER'), ('cocinera', 'SERVICE_WORKER'), ('peluquero', 'SERVICE_WORKER'),
           ('peluquera', 'SERVICE_WORKER'),
           ('policia o guardia de seguridad', 'POLICE_OR_SECURITY'), ('policia', 'POLICE_OR_SECURITY'),
           ('guardia', 'POLICE_OR_SECURITY'), ('guardia de seguridad', 'POLICE_OR_SECURITY'),
           ('cuidador de personas', 'CAREGIVER'), ('cuidador', 'CAREGIVER'), ('cuidadora', 'CAREGIVER'),
           ('agricultor, ganadero o pescador', 'FARMER_OR_FISHER'), ('agricultor', 'FARMER_OR_FISHER'),
           ('agricultora', 'FARMER_OR_FISHER'), ('ganadero', 'FARMER_OR_FISHER'), ('pescador', 'FARMER_OR_FISHER'),
           ('albanil o trabajador de la construccion', 'CONSTRUCTION_WORKER'), ('albanil', 'CONSTRUCTION_WORKER'),
           ('obrero de la construccion', 'CONSTRUCTION_WORKER'),
           ('mecanico', 'MECHANIC'), ('mecanica', 'MECHANIC'),
           ('artesano u operario', 'CRAFT_WORKER'), ('artesano', 'CRAFT_WORKER'), ('artesana', 'CRAFT_WORKER'),
           ('carpintero', 'CRAFT_WORKER'), ('costurera', 'CRAFT_WORKER'), ('sastre', 'CRAFT_WORKER'),
           ('chofer profesional', 'PROFESSIONAL_DRIVER'), ('chofer', 'PROFESSIONAL_DRIVER'),
           ('conductor', 'PROFESSIONAL_DRIVER'), ('taxista', 'PROFESSIONAL_DRIVER'),
           ('operador de maquinaria', 'MACHINE_OPERATOR'), ('operador', 'MACHINE_OPERATOR'),
           ('operadora', 'MACHINE_OPERATOR'),
           ('trabajador de limpieza o domestico', 'CLEANER_OR_DOMESTIC_WORKER'),
           ('empleada domestica', 'CLEANER_OR_DOMESTIC_WORKER'), ('empleado domestico', 'CLEANER_OR_DOMESTIC_WORKER'),
           ('conserje', 'CLEANER_OR_DOMESTIC_WORKER'),
           ('jornalero o peon', 'LABORER'), ('jornalero', 'LABORER'), ('peon', 'LABORER'),
           ('estudiante', 'STUDENT'), ('estudiante universitario', 'STUDENT'), ('estudiante universitaria', 'STUDENT'),
           ('escolar', 'STUDENT'), ('colegial', 'STUDENT'),
           ('trabajo del hogar no remunerado', 'HOMEMAKER'), ('ama de casa', 'HOMEMAKER'), ('amo de casa', 'HOMEMAKER'),
           ('quehaceres domesticos', 'HOMEMAKER'),
           ('jubilado o pensionista', 'RETIRED'), ('jubilado', 'RETIRED'), ('jubilada', 'RETIRED'),
           ('pensionista', 'RETIRED'),
           ('desempleado', 'UNEMPLOYED'), ('desempleada', 'UNEMPLOYED'),
           ('no aplica (nino o nina)', 'CHILD'), ('nino', 'CHILD'), ('nina', 'CHILD'), ('menor de edad', 'CHILD'))
UPDATE patients p
SET occupation_code = terms.code
FROM terms
WHERE p.occupation IS NOT NULL
  AND normalize_text(regexp_replace(btrim(p.occupation), '\s+', ' ', 'g')) = terms.term;

UPDATE patients
SET occupation_code  = 'OTHER',
    occupation_other = CASE
        WHEN char_length(regexp_replace(btrim(occupation), '\s+', ' ', 'g')) BETWEEN 2 AND 60
            THEN regexp_replace(btrim(occupation), '\s+', ' ', 'g')
        END
WHERE occupation_code IS NULL
  AND occupation IS NOT NULL
  AND btrim(occupation) <> '';
