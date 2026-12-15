-- MEJ-18 (RHE-105): the equipment, interventions and material the clinic asked for.
--
-- 1. Six new types of equipment, reservable in the agenda of MEJ-12 without other changes: PERCUSSION, MASSAGER,
--    VIRTUAL_REALITY, ROCHER_CAGE, TREADMILL and STATIONARY_BIKE (no code is longer than the 20 characters of the column).
-- 2. The material used in an intervention of a SOAP session (weights, bosu, Bobath ball, elastic band): not reservable,
--    not a unit of the agenda, never shown to the portal. Its codes, separated by commas in the order of the catalog
--    (PlanCatalog.Material), as the pain types of V16; validated by the application, the CHECK only keeps the format.
--    Versioned with its table, in the same migration.
-- 3. Three new contraindications in the medical history of MEJ-08 (anticoagulation, deep vein thrombosis, epilepsy),
--    Yes/No and optional, also in the Envers table.
--
-- No data changes: the units keep their type, the interventions recorded before have no material (null) and the
-- histories recorded before keep the three new answers null, "not asked".

ALTER TABLE equipment_units
    DROP CONSTRAINT ck_equipment_units_type;

ALTER TABLE equipment_units
    ADD CONSTRAINT ck_equipment_units_type CHECK (equipment_type IN ('ELECTROTHERAPY', 'ULTRASOUND', 'LASER',
                                                                     'MAGNETOTHERAPY', 'THERMOTHERAPY', 'CRYOTHERAPY',
                                                                     'TRACTION', 'PERCUSSION', 'MASSAGER',
                                                                     'VIRTUAL_REALITY', 'ROCHER_CAGE', 'TREADMILL',
                                                                     'STATIONARY_BIKE'));

ALTER TABLE therapy_session_interventions
    ADD COLUMN materials varchar(80),
    ADD CONSTRAINT ck_therapy_session_interventions_materials CHECK (materials ~ '^[A-Z_]+(,[A-Z_]+)*$');

ALTER TABLE therapy_session_interventions_aud
    ADD COLUMN materials varchar(80);

ALTER TABLE clinical_backgrounds
    ADD COLUMN anticoagulation      boolean,
    ADD COLUMN deep_vein_thrombosis boolean,
    ADD COLUMN epilepsy             boolean;

ALTER TABLE clinical_backgrounds_aud
    ADD COLUMN anticoagulation      boolean,
    ADD COLUMN deep_vein_thrombosis boolean,
    ADD COLUMN epilepsy             boolean;
