package ec.rehabelite;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import ec.rehabelite.audit.AuditAction;
import ec.rehabelite.shared.crypto.ClinicalTextEncryptor;
import ec.rehabelite.shared.crypto.EncryptClinicalTextMigration;
import java.util.Arrays;
import java.util.LinkedHashMap;
import java.util.Map;
import java.util.List;
import java.util.UUID;
import javax.sql.DataSource;
import org.flywaydb.core.Flyway;
import org.flywaydb.core.api.MigrationInfo;
import org.flywaydb.core.api.configuration.FluentConfiguration;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.jdbc.datasource.DriverManagerDataSource;

/**
 * Checks the Flyway migrations against PostgreSQL 16 (Testcontainers).
 */
class FlywayMigrationTests extends AbstractIntegrationTest {

    private final Flyway flyway;
    private final JdbcTemplate jdbc;
    private final EncryptClinicalTextMigration encryptClinicalText;
    private final ClinicalTextEncryptor encryptor;

    @Autowired
    FlywayMigrationTests(Flyway flyway, JdbcTemplate jdbc, EncryptClinicalTextMigration encryptClinicalText,
            ClinicalTextEncryptor encryptor) {
        this.flyway = flyway;
        this.jdbc = jdbc;
        this.encryptClinicalText = encryptClinicalText;
        this.encryptor = encryptor;
    }

    /** Flyway on another database with the SQL migrations and V11, the Java one (MEJ-06), as the application has. */
    private FluentConfiguration configure(DataSource dataSource) {
        return Flyway.configure().dataSource(dataSource).locations("classpath:db/migration")
                .javaMigrations(encryptClinicalText);
    }

    @Test
    void runsOnPostgres16() {
        String version = jdbc.queryForObject("SHOW server_version", String.class);
        assertThat(version).startsWith("16.");
    }

    @Test
    void appliesV1ToV32() {
        assertThat(Arrays.stream(flyway.info().applied()).map(MigrationInfo::getVersion).map(Object::toString))
                .containsExactly("1", "2", "3", "4", "5", "6", "7", "8", "9", "10", "11", "12", "13", "14", "15", "16",
                        "17", "18", "19", "20", "21", "22", "23", "24", "25", "26", "27", "28",
                        "29", "30", "31", "32");
        assertThat(flyway.info().applied()).allMatch(migration -> migration.getState().isApplied());
        assertThat(flyway.info().pending()).isEmpty();
    }

    /** HU-18: Envers tables of V3 (the context starting at all proves they match the mapping, ddl-auto=validate). */
    @Test
    void v3CreatesTheEnversTables() {
        assertThat(jdbc.queryForList("""
                SELECT table_name FROM information_schema.tables
                WHERE table_schema = 'public' AND table_name IN ('revinfo', 'treatments_aud', 'therapy_sessions_aud')
                ORDER BY table_name""", String.class))
                .containsExactly("revinfo", "therapy_sessions_aud", "treatments_aud");
        assertThat(jdbc.queryForObject("""
                SELECT is_nullable FROM information_schema.columns
                WHERE table_name = 'revinfo' AND column_name = 'user_id'""", String.class)).isEqualTo("YES");
    }

    /**
     * Each _aud table mirrors its table column by column, with the same type and length (HU-10 maps TherapySession
     * with @Audited on therapy_sessions_aud as created in V3). A change to either table must change both.
     */
    @Test
    void theVersionTablesHaveTheSameColumnsAsTheirTables() {
        String columns = """
                SELECT column_name || ':' || data_type || ':' || coalesce(character_maximum_length::text, '-')
                FROM information_schema.columns
                WHERE table_name = ? AND column_name NOT IN ('rev', 'revtype') ORDER BY column_name""";
        assertThat(jdbc.queryForList(columns, String.class, "therapy_sessions_aud"))
                .isEqualTo(jdbc.queryForList(columns, String.class, "therapy_sessions"));
        assertThat(jdbc.queryForList(columns, String.class, "treatments_aud"))
                .isEqualTo(jdbc.queryForList(columns, String.class, "treatments"));
        // MEJ-08 (V15): every table of the structured assessment is versioned
        for (String table : List.of("clinical_backgrounds", "clinical_background_conditions",
                "clinical_background_surgeries", "clinical_background_medications", "treatment_anamneses",
                "treatment_anamnesis_factors", "treatment_anamnesis_flags", "assessments", "assessment_findings",
                "assessment_rom_measurements", "assessment_strength_grades", "assessment_special_tests",
                "assessment_scale_scores", "treatment_plans", "treatment_plan_icf_items",
                "treatment_plan_interventions", "treatment_goals", "procedure_consents",
                // MEJ-09 (V16): the zones of the pain maps
                "assessment_pain_zones", "therapy_session_pain_zones",
                // MEJ-10 (V17): the SOAP details of the sessions
                "therapy_session_measurements", "therapy_session_interventions", "therapy_session_home_exercises",
                // MEJ-11 (V19): the exams (their files never change, so they have no versions)
                "exams")) {
            assertThat(jdbc.queryForList(columns, String.class, table + "_aud")).as(table)
                    .isEqualTo(jdbc.queryForList(columns, String.class, table));
        }
    }

    @Test
    void icd10CatalogHasRows() {
        Integer total = jdbc.queryForObject("SELECT count(*) FROM icd10_diagnoses", Integer.class);
        assertThat(total).isGreaterThan(0);
    }

    /**
     * MEJ-19: V25 on a database at V24 with a treatment. The catalog grows from the 34 codes of V2 to 152, the eight V2
     * descriptions that differed from the PAHO text are corrected, and the treatment keeps its diagnosis code.
     */
    @Test
    void v25ExtendsTheIcd10CatalogAndCorrectsTheV2Descriptions() {
        String database = "mej19_" + UUID.randomUUID().toString().replace("-", "");
        jdbc.execute("CREATE DATABASE " + database);
        try {
            String url = POSTGRES.getJdbcUrl().replaceFirst("/[^/?]+(\\?|$)", "/" + database + "$1");
            DriverManagerDataSource dataSource = new DriverManagerDataSource(url, POSTGRES.getUsername(),
                    POSTGRES.getPassword());
            JdbcTemplate other = new JdbcTemplate(dataSource);
            configure(dataSource).target("24").load().migrate();
            assertThat(other.queryForObject("SELECT count(*) FROM icd10_diagnoses", Integer.class)).isEqualTo(34);
            Long patient = other.queryForObject("""
                    INSERT INTO patients (national_id, medical_record_number, first_name, last_name, birth_date, sex)
                    VALUES ('1710034065', '1710034065', 'Rosa', 'Ortiz', DATE '1968-04-12', 'FEMALE')
                    RETURNING id""", Long.class);
            Long record = other.queryForObject(
                    "INSERT INTO clinical_records (patient_id) VALUES (?) RETURNING id", Long.class, patient);
            other.update("""
                    INSERT INTO treatments (clinical_record_id, chief_complaint, status, start_date, diagnosis_code)
                    VALUES (?, 'x', 'IN_ASSESSMENT', DATE '2026-12-01', 'S72.0')""", record);

            configure(dataSource).target("25").load().migrate();

            assertThat(other.queryForObject("SELECT count(*) FROM icd10_diagnoses", Integer.class)).isEqualTo(152);
            assertThat(other.queryForList("""
                    SELECT code || ' ' || description FROM icd10_diagnoses
                    WHERE code IN ('S72.0', 'Z96.6', 'I69.4', 'G82.4', 'Z50.1') ORDER BY code""", String.class))
                    .containsExactly(
                            "G82.4 Cuadriplejía espástica",
                            "I69.4 Secuelas de accidente vascular encefálico, no especificado como hemorrágico o "
                                    + "isquémico",
                            "S72.0 Fractura del cuello de fémur",
                            "Z50.1 Otras terapias físicas",
                            "Z96.6 Presencia de implante ortopédico articular");
            assertThat(other.queryForObject("SELECT diagnosis_code FROM treatments", String.class))
                    .isEqualTo("S72.0");
        } finally {
            jdbc.execute("DROP DATABASE IF EXISTS " + database + " WITH (FORCE)");
        }
    }

    /**
     * MEJ-17: V26 on a database at V25 with a patient with health insurance, one without it and one blocked by an
     * erasure (null). No data changes: none of them gets an insurer (the insured one is "Datos por completar"), and the
     * new checks keep the insurer only with insurance, the text only with OTHER and the plan only with BMI.
     */
    @Test
    void v26AddsTheInsurerWithoutInventingOneForThePatientsRegisteredBefore() {
        String database = "mej17_" + UUID.randomUUID().toString().replace("-", "");
        jdbc.execute("CREATE DATABASE " + database);
        try {
            String url = POSTGRES.getJdbcUrl().replaceFirst("/[^/?]+(\\?|$)", "/" + database + "$1");
            DriverManagerDataSource dataSource = new DriverManagerDataSource(url, POSTGRES.getUsername(),
                    POSTGRES.getPassword());
            JdbcTemplate other = new JdbcTemplate(dataSource);
            configure(dataSource).target("25").load().migrate();
            String insert = """
                    INSERT INTO patients (national_id, medical_record_number, first_name, last_name, birth_date, sex,
                                          has_health_insurance)
                    VALUES (?, ?, 'Rosa', 'Ortiz', DATE '1968-04-12', 'FEMALE', ?) RETURNING id""";
            String[] ids = {TestPatients.uniqueNationalId(), TestPatients.uniqueNationalId(),
                    TestPatients.uniqueNationalId()};
            Long insured = other.queryForObject(insert, Long.class, ids[0], ids[0], true);
            Long uninsured = other.queryForObject(insert, Long.class, ids[1], ids[1], false);
            Long blocked = other.queryForObject(insert, Long.class, ids[2], ids[2], null);

            configure(dataSource).load().migrate();

            assertThat(other.queryForList("""
                    SELECT id || ':' || coalesce(has_health_insurance::text, '-') || ':'
                           || coalesce(health_insurer_code, '-') || ':' || coalesce(health_insurer_other, '-') || ':'
                           || coalesce(health_plan_type, '-')
                    FROM patients ORDER BY id""", String.class))
                    .containsExactly(insured + ":true:-:-:-", uninsured + ":false:-:-:-", blocked + ":-:-:-:-");
            // The reception records the insurer of the insured patient later
            other.update("UPDATE patients SET health_insurer_code = 'BMI_IGUALAS', health_plan_type = 'CORPORATE' "
                    + "WHERE id = ?", insured);
            other.update("UPDATE patients SET health_insurer_code = 'OTHER', health_plan_type = NULL, "
                    + "health_insurer_other = 'Aseguradora de Prueba' WHERE id = ?", insured);
            // Without insurance (or blocked) no insurer; no plan without BMI, no text without OTHER, no IESS
            for (String invalid : List.of(
                    "UPDATE patients SET health_insurer_code = 'SALUDSA' WHERE id = " + uninsured,
                    "UPDATE patients SET health_insurer_code = 'SALUDSA' WHERE id = " + blocked,
                    "UPDATE patients SET health_insurer_other = NULL WHERE id = " + insured,
                    "UPDATE patients SET health_plan_type = 'INDIVIDUAL' WHERE id = " + insured,
                    "UPDATE patients SET health_insurer_code = 'SALUDSA' WHERE id = " + insured,
                    "UPDATE patients SET health_insurer_code = 'BMI_IGUALAS', health_insurer_other = NULL WHERE id = "
                            + insured,
                    "UPDATE patients SET health_insurer_code = 'IESS', health_insurer_other = NULL WHERE id = "
                            + insured)) {
                assertThatThrownBy(() -> other.update(invalid)).as(invalid)
                        .rootCause().hasMessageContaining("ck_patients_health_");
            }
        } finally {
            jdbc.execute("DROP DATABASE IF EXISTS " + database + " WITH (FORCE)");
        }
    }

    /**
     * MEJ-18: V27 on a database at V26 with a unit, a history and a session with an intervention. No data changes: the
     * unit keeps its type, the intervention has no material and the history keeps the three new answers null ("not
     * asked"). The new types are accepted, the material keeps its format and the Envers tables follow.
     */
    @Test
    void v27AddsTheNewTypesTheMaterialAndTheContraindicationsWithoutChangingAnyData() {
        String database = "mej18_" + UUID.randomUUID().toString().replace("-", "");
        jdbc.execute("CREATE DATABASE " + database);
        try {
            String url = POSTGRES.getJdbcUrl().replaceFirst("/[^/?]+(\\?|$)", "/" + database + "$1");
            DriverManagerDataSource dataSource = new DriverManagerDataSource(url, POSTGRES.getUsername(),
                    POSTGRES.getPassword());
            JdbcTemplate other = new JdbcTemplate(dataSource);
            configure(dataSource).target("26").load().migrate();
            String unit = "INSERT INTO equipment_units (name, equipment_type, code) VALUES (?, ?, ?) RETURNING id";
            Long tens = other.queryForObject(unit, Long.class, "TENS", "ELECTROTHERAPY", "TENS-01");
            assertThatThrownBy(() -> other.queryForObject(unit, Long.class, "Caminadora", "TREADMILL", "CAM-01"))
                    .rootCause().hasMessageContaining("ck_equipment_units_type");
            Long physio = other.queryForObject("""
                    INSERT INTO users (email, password_hash, full_name, role, email_verified_at)
                    VALUES ('fisio@rehabelite.test', '$2a$10$hash', 'Fisio Uno', 'PHYSIOTHERAPIST', now())
                    RETURNING id""", Long.class);
            Long patient = other.queryForObject("""
                    INSERT INTO patients (national_id, medical_record_number, first_name, last_name, birth_date, sex)
                    VALUES ('1710034065', '1710034065', 'Rosa', 'Ortiz', DATE '1968-04-12', 'FEMALE')
                    RETURNING id""", Long.class);
            Long record = other.queryForObject("INSERT INTO clinical_records (patient_id) VALUES (?) RETURNING id",
                    Long.class, patient);
            other.update("INSERT INTO clinical_backgrounds (clinical_record_id, pacemaker) VALUES (?, true)", record);
            Long treatment = other.queryForObject("""
                    INSERT INTO treatments (clinical_record_id, chief_complaint, start_date, status)
                    VALUES (?, 'enc:v1:m', DATE '2026-11-01', 'IN_ASSESSMENT') RETURNING id""", Long.class, record);
            Long session = other.queryForObject("""
                    INSERT INTO therapy_sessions (treatment_id, sequence_number, session_date, session_time,
                                                  session_type, clinical_observations, pain_score, progress_status,
                                                  status, responsible_id)
                    VALUES (?, 1, DATE '2026-11-30', TIME '08:00', 'Control', 'enc:v1:o', 4, 'STABLE', 'COMPLETED', ?)
                    RETURNING id""", Long.class, treatment, physio);
            other.update("""
                    INSERT INTO therapy_session_interventions (therapy_session_id, intervention_code, duration_minutes,
                                                               equipment_unit_id)
                    VALUES (?, 'TENS', 10, ?)""", session, tens);

            configure(dataSource).load().migrate();

            assertThat(other.queryForObject("SELECT equipment_type FROM equipment_units WHERE id = ?", String.class,
                    tens)).isEqualTo("ELECTROTHERAPY");
            assertThat(other.queryForObject("""
                    SELECT count(*) FROM therapy_session_interventions
                    WHERE materials IS NULL AND equipment_unit_id = ?""", Integer.class, tens)).isEqualTo(1);
            assertThat(other.queryForMap("""
                    SELECT pacemaker, anticoagulation, deep_vein_thrombosis, epilepsy FROM clinical_backgrounds"""))
                    .containsEntry("pacemaker", true).containsEntry("anticoagulation", null)
                    .containsEntry("deep_vein_thrombosis", null).containsEntry("epilepsy", null);
            for (String[] type : List.of(new String[] {"PERCUSSION", "PERC-01"}, new String[] {"MASSAGER", "MASJ-01"},
                    new String[] {"VIRTUAL_REALITY", "RV-01"}, new String[] {"ROCHER_CAGE", "ROCH-01"},
                    new String[] {"TREADMILL", "CAM-01"}, new String[] {"STATIONARY_BIKE", "BICI-01"})) {
                assertThat(other.queryForObject(unit, Long.class, type[0], type[0], type[1])).isNotNull();
            }
            assertThatThrownBy(() -> other.queryForObject(unit, Long.class, "Ondas de choque", "SHOCK_WAVE", "OC-01"))
                    .rootCause().hasMessageContaining("ck_equipment_units_type");
            other.update("UPDATE therapy_session_interventions SET materials = 'WEIGHTS,ELASTIC_BAND'");
            for (String invalid : List.of("weights", "WEIGHTS,", ",BOSU", "WEIGHTS, BOSU", "")) {
                assertThatThrownBy(() -> other.update("UPDATE therapy_session_interventions SET materials = ?",
                        invalid)).as(invalid).rootCause()
                        .hasMessageContaining("ck_therapy_session_interventions_materials");
            }
            assertThat(other.queryForList("""
                    SELECT table_name || '.' || column_name FROM information_schema.columns
                    WHERE table_name IN ('therapy_session_interventions_aud', 'clinical_backgrounds_aud')
                      AND column_name IN ('materials', 'anticoagulation', 'deep_vein_thrombosis', 'epilepsy')
                    ORDER BY 1""", String.class)).containsExactly("clinical_backgrounds_aud.anticoagulation",
                    "clinical_backgrounds_aud.deep_vein_thrombosis", "clinical_backgrounds_aud.epilepsy",
                    "therapy_session_interventions_aud.materials");
        } finally {
            jdbc.execute("DROP DATABASE IF EXISTS " + database + " WITH (FORCE)");
        }
    }

    /**
     * MEJ-20: V28 on a database at V27 with a patient and a staff record. No data changes: both get the review date
     * null, so the first login after the migration offers the review once.
     */
    @Test
    void v28AddsTheReviewDateWithoutChangingAnyData() {
        String database = "mej20_" + UUID.randomUUID().toString().replace("-", "");
        jdbc.execute("CREATE DATABASE " + database);
        try {
            String url = POSTGRES.getJdbcUrl().replaceFirst("/[^/?]+(\\?|$)", "/" + database + "$1");
            DriverManagerDataSource dataSource = new DriverManagerDataSource(url, POSTGRES.getUsername(),
                    POSTGRES.getPassword());
            JdbcTemplate other = new JdbcTemplate(dataSource);
            configure(dataSource).target("27").load().migrate();
            Long user = other.queryForObject("""
                    INSERT INTO users (email, password_hash, full_name, role, email_verified_at)
                    VALUES ('fisio@rehabelite.test', '$2a$10$hash', 'Fisio Uno', 'PHYSIOTHERAPIST', now())
                    RETURNING id""", Long.class);
            other.update("""
                    INSERT INTO staff_records (user_id, first_name, last_name, email, phone)
                    VALUES (?, 'Fisio', 'Uno', 'fisio@rehabelite.test', '0987654321')""", user);
            other.update("""
                    INSERT INTO patients (national_id, medical_record_number, first_name, last_name, birth_date, sex,
                                          phone)
                    VALUES ('1710034065', '1710034065', 'Rosa', 'Ortiz', DATE '1968-04-12', 'FEMALE', '0990000000')""");

            configure(dataSource).load().migrate();

            assertThat(other.queryForMap("SELECT phone, personal_data_reviewed_at FROM patients"))
                    .containsEntry("phone", "0990000000").containsEntry("personal_data_reviewed_at", null);
            assertThat(other.queryForMap("SELECT phone, personal_data_reviewed_at FROM staff_records"))
                    .containsEntry("phone", "0987654321").containsEntry("personal_data_reviewed_at", null);
            assertThat(other.queryForList("""
                    SELECT table_name FROM information_schema.columns
                    WHERE column_name = 'personal_data_reviewed_at' AND data_type = 'timestamp with time zone'
                    ORDER BY 1""", String.class)).containsExactly("patients", "staff_records");
        } finally {
            jdbc.execute("DROP DATABASE IF EXISTS " + database + " WITH (FORCE)");
        }
    }

    /**
     * MEJ-22: V29 on a database at V28 with an open consent request and a used one. No data changes: both keep their
     * state and get code_used_at null; a request whose code was used can still be closed (adjustment 1), and an
     * account accepts each version of the staff terms once.
     */
    @Test
    void v29AddsTheUsedCodeAndTheStaffTermsWithoutChangingAnyData() {
        String database = "mej22_" + UUID.randomUUID().toString().replace("-", "");
        jdbc.execute("CREATE DATABASE " + database);
        try {
            String url = POSTGRES.getJdbcUrl().replaceFirst("/[^/?]+(\\?|$)", "/" + database + "$1");
            DriverManagerDataSource dataSource = new DriverManagerDataSource(url, POSTGRES.getUsername(),
                    POSTGRES.getPassword());
            JdbcTemplate other = new JdbcTemplate(dataSource);
            configure(dataSource).target("28").load().migrate();
            Long user = other.queryForObject("""
                    INSERT INTO users (email, password_hash, full_name, role, email_verified_at)
                    VALUES ('fisio@rehabelite.test', '$2a$10$hash', 'Fisio Uno', 'PHYSIOTHERAPIST', now())
                    RETURNING id""", Long.class);
            Long patient = other.queryForObject("""
                    INSERT INTO patients (national_id, medical_record_number, first_name, last_name, birth_date, sex,
                                          email)
                    VALUES ('1710034065', '1710034065', 'Rosa', 'Ortiz', DATE '1968-04-12', 'FEMALE',
                            'rosa@rehabelite.test')
                    RETURNING id""", Long.class);
            String request = """
                    INSERT INTO consent_requests (patient_id, code_hash, code_salt, link_token_hash, code_expires_at,
                                                  link_expires_at, used_at, created_at)
                    VALUES (?, repeat('a', 64), repeat('b', 32), ?, now() + interval '10 minutes',
                            now() + interval '2 days', %s, now() - interval '1 minute')""";
            other.update(request.formatted("now()"), patient, "c".repeat(64));
            other.update(request.formatted("NULL"), patient, "d".repeat(64));

            configure(dataSource).load().migrate();

            assertThat(other.queryForList("""
                    SELECT used_at IS NOT NULL FROM consent_requests WHERE code_used_at IS NULL ORDER BY id""",
                    Boolean.class)).containsExactly(true, false);
            other.update("UPDATE consent_requests SET code_used_at = now() WHERE used_at IS NULL");
            other.update("UPDATE consent_requests SET closed_at = now() WHERE used_at IS NULL");
            assertThat(other.queryForObject("""
                    SELECT count(*) FROM consent_requests WHERE code_used_at IS NOT NULL AND closed_at IS NOT NULL""",
                    Integer.class)).isEqualTo(1);
            assertThatThrownBy(() -> other.update("""
                    UPDATE consent_requests SET code_used_at = created_at - interval '1 second'"""))
                    .hasMessageContaining("ck_consent_requests_code_used");

            other.update("INSERT INTO staff_terms_acceptances (user_id, version, accepted_at) VALUES (?, '1.0', now())",
                    user);
            assertThatThrownBy(() -> other.update("""
                    INSERT INTO staff_terms_acceptances (user_id, version, accepted_at) VALUES (?, '1.0', now())""",
                    user)).hasMessageContaining("uq_staff_terms_acceptances_user_version");
        } finally {
            jdbc.execute("DROP DATABASE IF EXISTS " + database + " WITH (FORCE)");
        }
    }

    /**
     * MEJ-23: V30 and V31 on a database at V29 with a treatment (abandoned, so a record can have several) for each of
     * the 152 codes loaded by V2 and V25. The catalog becomes the full DEIS list; every treatment keeps its code, which
     * stays principal, selectable and frequent; five descriptions take the DEIS text, the frequent ones are those 152
     * and three more, and the new checks keep the kind, the selection and the category consistent.
     */
    @Test
    void v30AndV31LoadTheFullIcd10ListKeepingTheCodesOfTheTreatments() {
        String database = "mej23_" + UUID.randomUUID().toString().replace("-", "");
        jdbc.execute("CREATE DATABASE " + database);
        try {
            String url = POSTGRES.getJdbcUrl().replaceFirst("/[^/?]+(\\?|$)", "/" + database + "$1");
            DriverManagerDataSource dataSource = new DriverManagerDataSource(url, POSTGRES.getUsername(),
                    POSTGRES.getPassword());
            JdbcTemplate other = new JdbcTemplate(dataSource);
            configure(dataSource).target("29").load().migrate();
            Long patient = other.queryForObject("""
                    INSERT INTO patients (national_id, medical_record_number, first_name, last_name, birth_date, sex)
                    VALUES ('1710034065', '1710034065', 'Rosa', 'Ortiz', DATE '1968-04-12', 'FEMALE')
                    RETURNING id""", Long.class);
            Long record = other.queryForObject(
                    "INSERT INTO clinical_records (patient_id) VALUES (?) RETURNING id", Long.class, patient);
            other.update("""
                    INSERT INTO treatments (clinical_record_id, chief_complaint, status, start_date, diagnosis_code)
                    SELECT ?, 'x', 'ABANDONED', DATE '2026-12-01', code FROM icd10_diagnoses""", record);
            assertThat(other.queryForObject("SELECT count(*) FROM treatments", Integer.class)).isEqualTo(152);

            configure(dataSource).load().migrate();

            assertThat(other.queryForObject("SELECT count(*) FROM icd10_diagnoses", Integer.class))
                    .isEqualTo(12_548);
            assertThat(other.queryForObject("""
                    SELECT count(*) FROM treatments t JOIN icd10_diagnoses d ON d.code = t.diagnosis_code
                    WHERE d.code_kind = 'PRINCIPAL' AND d.selectable AND d.frequent""", Integer.class))
                    .isEqualTo(152);
            assertThat(other.queryForList("""
                    SELECT code FROM icd10_diagnoses d WHERE frequent
                    AND NOT EXISTS (SELECT 1 FROM treatments t WHERE t.diagnosis_code = d.code) ORDER BY code""",
                    String.class)).containsExactly("G21.4", "M79.7", "R29.6");
            assertThat(other.queryForList("""
                    SELECT code || ' ' || description FROM icd10_diagnoses
                    WHERE code IN ('G80.0', 'G80.1', 'G80.9', 'S46.0', 'S83.6', 'G20', 'M54.5') ORDER BY code""",
                    String.class))
                    .containsExactly(
                            "G20 Enfermedad de Parkinson",
                            "G80.0 Parálisis cerebral espástica cuadripléjica",
                            "G80.1 Parálisis cerebral espástica dipléjica",
                            "G80.9 Parálisis cerebral, sin otra especificación",
                            "M54.5 Lumbago no especificado",
                            "S46.0 Traumatismo del músculo(s) y tendón(es) del manguito rotatorio del hombro",
                            "S83.6 Esguinces y torceduras de otras partes y de las no especificadas de la rodilla");
            assertThat(other.queryForMap("""
                    SELECT parent_code, code_kind, selectable FROM icd10_diagnoses WHERE code = 'G99.0'"""))
                    .containsEntry("parent_code", "G99").containsEntry("code_kind", "COMPLEMENTARY")
                    .containsEntry("selectable", false);
            // Defaults dropped: a new code states its kind and whether it can be chosen
            assertThatThrownBy(() -> other.update(
                    "INSERT INTO icd10_diagnoses (code, description) VALUES ('Z99.7', 'x')"))
                    .hasMessageContaining("code_kind");
            assertThatThrownBy(() -> other.update("""
                    INSERT INTO icd10_diagnoses (code, description, parent_code, code_kind, selectable)
                    VALUES ('Y99.7', 'x', 'Y99', 'EXTERNAL_CAUSE', true)"""))
                    .hasMessageContaining("ck_icd10_diagnoses_selectable");
            assertThatThrownBy(() -> other.update("""
                    INSERT INTO icd10_diagnoses (code, description, parent_code, code_kind, selectable)
                    VALUES ('Z99.7', 'x', 'Z98', 'PRINCIPAL', true)"""))
                    .hasMessageContaining("ck_icd10_diagnoses_parent_code");
            assertThatThrownBy(() -> other.update("""
                    INSERT INTO icd10_diagnoses (code, description, parent_code, code_kind, selectable)
                    VALUES ('Z97.9', 'x', 'Z97', 'OTHER', false)"""))
                    .hasMessageContaining("ck_icd10_diagnoses_code_kind");
        } finally {
            jdbc.execute("DROP DATABASE IF EXISTS " + database + " WITH (FORCE)");
        }
    }

    @Test
    void normalizeTextIgnoresAccentsAndCase() {
        String normalized = jdbc.queryForObject("SELECT normalize_text('ÁLVAREZ Peña')", String.class);
        assertThat(normalized).isEqualTo("alvarez pena");
    }

    /**
     * MEJ-01: V5 on a database that already has accounts (a fresh database in the same container, migrated to V4,
     * then to V5). The existing accounts keep their password and count as verified since their creation.
     */
    @Test
    void v5KeepsTheExistingAccountsActivated() {
        String database = "mej01_" + UUID.randomUUID().toString().replace("-", "");
        jdbc.execute("CREATE DATABASE " + database);
        try {
            String url = POSTGRES.getJdbcUrl().replaceFirst("/[^/?]+(\\?|$)", "/" + database + "$1");
            DriverManagerDataSource dataSource = new DriverManagerDataSource(url, POSTGRES.getUsername(),
                    POSTGRES.getPassword());
            JdbcTemplate other = new JdbcTemplate(dataSource);
            configure(dataSource).target("4").load().migrate();
            other.update("""
                    INSERT INTO users (email, password_hash, full_name, role, created_at)
                    VALUES ('existente@rehabelite.test', '$2a$10$hash', 'Cuenta Existente', 'PHYSIOTHERAPIST',
                            '2026-09-01T10:00:00Z')""");

            configure(dataSource).load().migrate();

            Map<String, Object> account = other.queryForMap("""
                    SELECT password_hash, email_verified_at = created_at AS verified_since_creation, session_version
                    FROM users WHERE email = 'existente@rehabelite.test'""");
            assertThat(account).containsEntry("password_hash", "$2a$10$hash")
                    .containsEntry("verified_since_creation", true)
                    .containsEntry("session_version", 0);
            assertThat(other.queryForObject("SELECT count(*) FROM account_tokens", Integer.class)).isZero();
        } finally {
            jdbc.execute("DROP DATABASE IF EXISTS " + database + " WITH (FORCE)");
        }
    }

    /**
     * MEJ-03: V6 on a database that already has patients (a fresh database in the same container, migrated to V5,
     * then to V6). "Ninguno", in any case and with spaces, becomes no insurance and any other value yes; the former
     * free-text address is kept as the reference of an incomplete address.
     */
    @Test
    void v6ConvertsTheInsuranceAndKeepsTheFormerAddressAsTheReference() {
        String database = "mej03_" + UUID.randomUUID().toString().replace("-", "");
        jdbc.execute("CREATE DATABASE " + database);
        try {
            String url = POSTGRES.getJdbcUrl().replaceFirst("/[^/?]+(\\?|$)", "/" + database + "$1");
            DriverManagerDataSource dataSource = new DriverManagerDataSource(url, POSTGRES.getUsername(),
                    POSTGRES.getPassword());
            JdbcTemplate other = new JdbcTemplate(dataSource);
            configure(dataSource).target("5").load().migrate();
            String insert = """
                    INSERT INTO patients (national_id, medical_record_number, first_name, last_name, birth_date, sex,
                                          phone, email, address, occupation, education_level, health_insurance)
                    VALUES (?, ?, 'Nombre', 'Apellido', DATE '1980-01-01', 'FEMALE', '+593 99 111 2233',
                            'p@rehabelite.test', ?, 'Ocupación', 'Superior', ?)""";
            other.update(insert, "1710034065", "1710034065", "Av. Ilaló y Río Pita, Valle de los Chillos", "IESS");
            other.update(insert, "0102030400", "0102030400", "Calle Larga 8-40, Cuenca", "Ninguno");
            other.update(insert, "0912345675", "0912345675", "Mz 3 V 12, Guayaquil", "  ninguno ");
            other.update(insert, "1802345671", "1802345671", "Av. Cevallos, Ambato", "Seguro privado");

            // Up to V6 only: V13 (MEJ-07) makes the insurance optional again, for an accepted erasure
            configure(dataSource).target("6").load().migrate();

            assertThat(other.queryForList("""
                    SELECT national_id || ':' || has_health_insurance || ':' || address_reference || ':'
                           || (province_code IS NULL AND parish_code IS NULL AND main_street IS NULL)
                    FROM patients ORDER BY national_id""", String.class)).containsExactly(
                    "0102030400:false:Calle Larga 8-40, Cuenca:true",
                    "0912345675:false:Mz 3 V 12, Guayaquil:true",
                    "1710034065:true:Av. Ilaló y Río Pita, Valle de los Chillos:true",
                    "1802345671:true:Av. Cevallos, Ambato:true");
            assertThat(other.queryForList("""
                    SELECT column_name FROM information_schema.columns
                    WHERE table_name = 'patients' AND column_name IN ('address', 'health_insurance')""", String.class))
                    .isEmpty();
            assertThat(other.queryForObject(
                    "SELECT is_nullable FROM information_schema.columns WHERE table_name = 'patients' "
                            + "AND column_name = 'has_health_insurance'", String.class)).isEqualTo("NO");
        } finally {
            jdbc.execute("DROP DATABASE IF EXISTS " + database + " WITH (FORCE)");
        }
    }

    /** MEJ-03: an address has all its parts or none, and the codes are nested. */
    @Test
    void v6RejectsAPartialOrInconsistentAddress() {
        String base = """
                INSERT INTO patients (national_id, medical_record_number, first_name, last_name, birth_date, sex,
                                      phone, email, province_code, canton_code, parish_code, main_street,
                                      cross_street, occupation, education_level, has_health_insurance)
                VALUES (?, ?, 'N', 'A', DATE '1980-01-01', 'MALE', '0991234567', 'p@rehabelite.test', ?, ?, ?, ?, ?,
                        'O', 'Superior', true)""";
        String partialId = TestPatients.uniqueNationalId();
        assertThatThrownBy(() -> jdbc.update(base, partialId, partialId, "17", "1701", "170156", "Calle", null))
                .rootCause().hasMessageContaining("ck_patients_address_parts");
        String crossedId = TestPatients.uniqueNationalId();
        assertThatThrownBy(() -> jdbc.update(base, crossedId, crossedId, "09", "1701", "170156", "Calle", "Otra"))
                .rootCause().hasMessageContaining("ck_patients_address_codes");
    }

    /**
     * MEJ-02: V7 on a database with V6 data (a fresh database in the same container, migrated to V6, then to V7).
     * Every staff account gets its record with its email and its names split from full_name, and the rest empty; a
     * patient account is left alone, but its name becomes its patient's names.
     */
    @Test
    void v7GivesEveryStaffAccountItsRecordWithTheDataTheAccountHas() {
        String database = "mej02_" + UUID.randomUUID().toString().replace("-", "");
        jdbc.execute("CREATE DATABASE " + database);
        try {
            String url = POSTGRES.getJdbcUrl().replaceFirst("/[^/?]+(\\?|$)", "/" + database + "$1");
            DriverManagerDataSource dataSource = new DriverManagerDataSource(url, POSTGRES.getUsername(),
                    POSTGRES.getPassword());
            JdbcTemplate other = new JdbcTemplate(dataSource);
            configure(dataSource).target("6").load().migrate();
            String account = """
                    INSERT INTO users (email, password_hash, full_name, role, email_verified_at)
                    VALUES (?, '$2a$10$hash', ?, ?, now()) RETURNING id""";
            other.queryForObject(account, Long.class, "uno@rehabelite.test", "Administrador", "ADMINISTRATOR");
            other.queryForObject(account, Long.class, "dos@rehabelite.test", "Lucía  Mora", "PHYSIOTHERAPIST");
            other.queryForObject(account, Long.class, "tres@rehabelite.test", "Paula Herrera Vásconez",
                    "OPERATIONS_DIRECTOR");
            other.queryForObject(account, Long.class, "cuatro@rehabelite.test", "María José Pérez López",
                    "PHYSIOTHERAPIST");
            Long patientAccount = other.queryForObject(account, Long.class, "paciente@rehabelite.test",
                    "Nombre Escrito A Mano", "PATIENT");
            other.update("""
                    INSERT INTO patients (national_id, medical_record_number, first_name, last_name, birth_date, sex,
                                          phone, email, occupation, education_level, has_health_insurance,
                                          portal_user_id)
                    VALUES ('1710034065', '1710034065', 'Rosa Elena', 'Ortiz Vega', DATE '1968-04-12', 'FEMALE',
                            '0990000101', 'rosa@rehabelite.test', 'Contadora', 'Superior', true, ?)""",
                    patientAccount);

            configure(dataSource).load().migrate();

            assertThat(other.queryForList("""
                    SELECT u.email || '|' || s.first_name || '|' || s.last_name || '|' || s.email || '|' || u.full_name
                           || '|' || (s.national_id IS NULL AND s.birth_date IS NULL AND s.sex IS NULL
                                      AND s.phone IS NULL AND s.parish_code IS NULL AND s.main_street IS NULL)
                    FROM staff_records s JOIN users u ON u.id = s.user_id ORDER BY u.email""", String.class))
                    .containsExactly(
                            "cuatro@rehabelite.test|María José|Pérez López|cuatro@rehabelite.test"
                                    + "|María José Pérez López|true",
                            "dos@rehabelite.test|Lucía|Mora|dos@rehabelite.test|Lucía Mora|true",
                            "tres@rehabelite.test|Paula|Herrera Vásconez|tres@rehabelite.test"
                                    + "|Paula Herrera Vásconez|true",
                            "uno@rehabelite.test|Administrador||uno@rehabelite.test|Administrador|true");
            assertThat(other.queryForObject("SELECT count(*) FROM staff_records WHERE user_id = ?", Integer.class,
                    patientAccount)).isZero();
            assertThat(other.queryForObject("SELECT full_name FROM users WHERE id = ?", String.class, patientAccount))
                    .isEqualTo("Rosa Elena Ortiz Vega");
            assertThat(other.queryForObject("SELECT count(*) FROM users WHERE pending_email IS NOT NULL",
                    Integer.class)).isZero();
        } finally {
            jdbc.execute("DROP DATABASE IF EXISTS " + database + " WITH (FORCE)");
        }
    }

    /** MEJ-02: one record per account, unique national ID and email, and the address rules of V6. */
    @Test
    void v7KeepsOneStaffRecordPerAccountWithUniqueNationalIdAndEmail() {
        Long first = insertAccount("PHYSIOTHERAPIST");
        Long second = insertAccount("PHYSIOTHERAPIST");
        String nationalId = TestPatients.uniqueNationalId();
        String email = "registro-" + UUID.randomUUID() + "@rehabelite.test";
        String insert = "INSERT INTO staff_records (user_id, national_id, first_name, last_name, email) "
                + "VALUES (?, ?, 'N', 'A', ?)";
        jdbc.update(insert, first, nationalId, email);

        assertThatThrownBy(() -> jdbc.update(insert, first, null, "otro-" + email))
                .rootCause().hasMessageContaining("uq_staff_records_user_id");
        assertThatThrownBy(() -> jdbc.update(insert, second, nationalId, "otro-" + email))
                .rootCause().hasMessageContaining("uq_staff_records_national_id");
        assertThatThrownBy(() -> jdbc.update(insert, second, null, email))
                .rootCause().hasMessageContaining("uq_staff_records_email");
        assertThatThrownBy(() -> jdbc.update("""
                INSERT INTO staff_records (user_id, first_name, last_name, email, province_code, canton_code,
                                           parish_code, main_street)
                VALUES (?, 'N', 'A', ?, '17', '1701', '170156', 'Calle')""", second, "x-" + email))
                .rootCause().hasMessageContaining("ck_staff_records_address_parts");
    }

    /** MEJ-02: no two accounts share a pending new email, and links can now confirm an email. */
    @Test
    void v7AddsTheUniquePendingEmailAndTheEmailChangeLink() {
        Long first = insertAccount("ADMINISTRATOR");
        Long second = insertAccount("ADMINISTRATOR");
        String pending = "nuevo-" + UUID.randomUUID() + "@rehabelite.test";
        jdbc.update("UPDATE users SET pending_email = ? WHERE id = ?", pending, first);

        assertThatThrownBy(() -> jdbc.update("UPDATE users SET pending_email = ? WHERE id = ?", pending, second))
                .rootCause().hasMessageContaining("uq_users_pending_email");
        jdbc.update("""
                INSERT INTO account_tokens (user_id, purpose, token_hash, expires_at)
                VALUES (?, 'EMAIL_CHANGE', ?, now() + interval '48 hours')""", first,
                UUID.randomUUID().toString().replace("-", "").repeat(2));
    }

    /**
     * MEJ-04: V8 on a database with V7 data (a fresh database in the same container, migrated to V7, then to V8). The
     * existing records keep their data and start without slots; btree_gist and the time range make the EXCLUDE
     * constraint work there too.
     */
    @Test
    void v8AddsTheScheduleSlotsToADatabaseWithStaffRecords() {
        String database = "mej04_" + UUID.randomUUID().toString().replace("-", "");
        jdbc.execute("CREATE DATABASE " + database);
        try {
            String url = POSTGRES.getJdbcUrl().replaceFirst("/[^/?]+(\\?|$)", "/" + database + "$1");
            DriverManagerDataSource dataSource = new DriverManagerDataSource(url, POSTGRES.getUsername(),
                    POSTGRES.getPassword());
            JdbcTemplate other = new JdbcTemplate(dataSource);
            configure(dataSource).target("7").load().migrate();
            Long userId = other.queryForObject("""
                    INSERT INTO users (email, password_hash, full_name, role, email_verified_at)
                    VALUES ('fisio@rehabelite.test', '$2a$10$hash', 'Lucía Mora', 'PHYSIOTHERAPIST', now())
                    RETURNING id""", Long.class);
            Long staffId = other.queryForObject("""
                    INSERT INTO staff_records (user_id, first_name, last_name, email)
                    VALUES (?, 'Lucía', 'Mora', 'fisio@rehabelite.test') RETURNING id""", Long.class, userId);

            configure(dataSource).load().migrate();

            assertThat(other.queryForObject("SELECT first_name || ' ' || last_name FROM staff_records WHERE id = ?",
                    String.class, staffId)).isEqualTo("Lucía Mora");
            assertThat(other.queryForObject("SELECT count(*) FROM staff_schedule_slots", Integer.class)).isZero();
            assertThat(other.queryForObject("SELECT count(*) FROM pg_extension WHERE extname = 'btree_gist'",
                    Integer.class)).isEqualTo(1);
            String slot = "INSERT INTO staff_schedule_slots (staff_record_id, day_of_week, start_time, end_time) "
                    + "VALUES (?, 1, CAST(? AS time), CAST(? AS time))";
            other.update(slot, staffId, "08:00", "12:00");
            other.update(slot, staffId, "12:00", "14:00");
            assertThatThrownBy(() -> other.update(slot, staffId, "13:00", "15:00"))
                    .rootCause().hasMessageContaining("ex_staff_schedule_slots_overlap");
        } finally {
            jdbc.execute("DROP DATABASE IF EXISTS " + database + " WITH (FORCE)");
        }
    }

    /**
     * MEJ-05: V9 on a database with V8 data. No account changes (the administrators become the reception with the
     * same access), and from then on the trigger keeps at least one active operations director: the last one is never
     * deactivated, demoted or left unverified, while a database without directors can still be updated.
     */
    @Test
    void v9KeepsAnActiveOperationsDirectorOnADatabaseWithV8Data() {
        String database = "mej05_" + UUID.randomUUID().toString().replace("-", "");
        jdbc.execute("CREATE DATABASE " + database);
        try {
            String url = POSTGRES.getJdbcUrl().replaceFirst("/[^/?]+(\\?|$)", "/" + database + "$1");
            DriverManagerDataSource dataSource = new DriverManagerDataSource(url, POSTGRES.getUsername(),
                    POSTGRES.getPassword());
            JdbcTemplate other = new JdbcTemplate(dataSource);
            configure(dataSource).target("8").load().migrate();
            String account = """
                    INSERT INTO users (email, password_hash, full_name, role, email_verified_at)
                    VALUES (?, '$2a$10$hash', 'Cuenta', ?, now()) RETURNING id""";
            Long admin = other.queryForObject(account, Long.class, "recepcion@rehabelite.test", "ADMINISTRATOR");
            Long physio = other.queryForObject(account, Long.class, "fisio@rehabelite.test", "PHYSIOTHERAPIST");

            configure(dataSource).load().migrate();

            assertThat(other.queryForList("SELECT role || ':' || active FROM users ORDER BY id", String.class))
                    .containsExactly("ADMINISTRATOR:true", "PHYSIOTHERAPIST:true");
            // Without any director, the other accounts still change
            other.update("UPDATE users SET active = false WHERE id = ?", physio);
            other.update("UPDATE users SET active = true WHERE id = ?", physio);

            Long first = other.queryForObject(account, Long.class, "direccion1@rehabelite.test",
                    "OPERATIONS_DIRECTOR");
            Long second = other.queryForObject(account, Long.class, "direccion2@rehabelite.test",
                    "OPERATIONS_DIRECTOR");
            other.update("UPDATE users SET active = false WHERE id = ?", second);
            for (String change : new String[] {"active = false", "role = 'ADMINISTRATOR'",
                    "email_verified_at = NULL"}) {
                assertThatThrownBy(() -> other.update("UPDATE users SET " + change + " WHERE id = ?", first))
                        .rootCause().hasMessageContaining("At least one active operations director must remain");
            }
            // A pending director does not count; once the second one is active again, the first one may leave
            other.update("UPDATE users SET active = true WHERE id = ?", second);
            other.update("UPDATE users SET active = false WHERE id = ?", first);
            assertThat(other.queryForObject("""
                    SELECT count(*) FROM users
                    WHERE role = 'OPERATIONS_DIRECTOR' AND active AND email_verified_at IS NOT NULL""",
                    Integer.class)).isEqualTo(1);
            assertThat(other.queryForObject("SELECT active FROM users WHERE id = ?", Boolean.class, admin)).isTrue();
        } finally {
            jdbc.execute("DROP DATABASE IF EXISTS " + database + " WITH (FORCE)");
        }
    }

    /**
     * MEJ-06: V10 and V11 on a database at V9 with plain clinical text in every encrypted table, the Envers ones and
     * ai_summaries included. V11 encrypts every value (they decrypt to the original), running the encryption again
     * changes nothing, and V10 leaves the existing patients without consents ("Consentimiento pendiente").
     */
    @Test
    void v11EncryptsTheExistingClinicalTextOfADatabaseAtV9() throws Exception {
        String database = "mej06_" + UUID.randomUUID().toString().replace("-", "");
        jdbc.execute("CREATE DATABASE " + database);
        try {
            String url = POSTGRES.getJdbcUrl().replaceFirst("/[^/?]+(\\?|$)", "/" + database + "$1");
            DriverManagerDataSource dataSource = new DriverManagerDataSource(url, POSTGRES.getUsername(),
                    POSTGRES.getPassword());
            JdbcTemplate other = new JdbcTemplate(dataSource);
            configure(dataSource).target("9").load().migrate();
            Long physio = other.queryForObject("""
                    INSERT INTO users (email, password_hash, full_name, role, email_verified_at)
                    VALUES ('fisio@rehabelite.test', '$2a$10$hash', 'Fisio', 'PHYSIOTHERAPIST', now())
                    RETURNING id""", Long.class);
            Long patient = other.queryForObject("""
                    INSERT INTO patients (national_id, medical_record_number, first_name, last_name, birth_date, sex,
                                          phone, email, occupation, education_level, has_health_insurance,
                                          address_reference)
                    VALUES ('1710034065', '1710034065', 'Rosa', 'Ortiz', DATE '1968-04-12', 'FEMALE', '0990000101',
                            'rosa@rehabelite.test', 'Contadora', 'Superior', true, 'Texto anterior')
                    RETURNING id""", Long.class);
            Long record = other.queryForObject("""
                    INSERT INTO clinical_records (patient_id, habits, physical_activity, allergies, current_medication,
                                                  personal_history, surgical_history, family_history)
                    VALUES (?, 'No fuma', 'Camina', 'Penicilina', 'Ninguna', 'Hipertensión', 'Ninguno', 'Ninguno')
                    RETURNING id""", Long.class, patient);
            Long treatment = other.queryForObject("""
                    INSERT INTO treatments (clinical_record_id, diagnosis_code, chief_complaint, current_illness,
                                            referring_physician, complementary_tests, severity, pain_type,
                                            pain_location, initial_pain_score, pain_frequency, session_frequency,
                                            goal, planned_sessions)
                    VALUES (?, 'M54.5', 'Dolor lumbar', 'Tres semanas', 'Dr. Andrade', 'Radiografía', 'MODERATE',
                            'Punzante', 'Lumbar', 6, 'Intermitente', '3 por semana', 'Reducir el dolor', 10)
                    RETURNING id""", Long.class, record);
            Long rev = other.queryForObject("INSERT INTO revinfo (revision_timestamp) VALUES (now()) RETURNING rev",
                    Long.class);
            other.update("""
                    INSERT INTO treatments_aud (id, rev, revtype, chief_complaint, current_illness, complementary_tests,
                                                goal)
                    VALUES (?, ?, 0, 'Dolor lumbar', 'Tres semanas', 'Radiografía', 'Reducir el dolor')""",
                    treatment, rev);
            other.update("""
                    INSERT INTO treatment_status_changes (treatment_id, user_id, previous_status, new_status, reason)
                    VALUES (?, ?, 'ACTIVE', 'ABANDONED', 'No asiste')""", treatment, physio);
            Long session = other.queryForObject("""
                    INSERT INTO therapy_sessions (treatment_id, responsible_id, sequence_number, session_date,
                                                  session_time, session_type, activities_performed,
                                                  clinical_observations, patient_instructions, pain_score,
                                                  progress_status, status)
                    VALUES (?, ?, 1, DATE '2026-10-01', TIME '09:00', 'Fisioterapia', 'TENS', 'Buena tolerancia',
                            NULL, 5, 'IMPROVING', 'COMPLETED')
                    RETURNING id""", Long.class, treatment, physio);
            other.update("""
                    INSERT INTO therapy_sessions_aud (id, rev, revtype, activities_performed, clinical_observations,
                                                      patient_instructions)
                    VALUES (?, ?, 0, 'TENS', 'Buena tolerancia', 'Calor local')""", session, rev);
            other.update("""
                    INSERT INTO ai_summaries (treatment_id, generated_by_id, generated_content)
                    VALUES (?, ?, 'Resumen generado')""", treatment, physio);

            configure(dataSource).load().migrate();

            Map<String, String> expected = new LinkedHashMap<>();
            expected.put("SELECT allergies FROM clinical_records", "Penicilina");
            expected.put("SELECT chief_complaint FROM treatments", "Dolor lumbar");
            expected.put("SELECT goal FROM treatments_aud", "Reducir el dolor");
            expected.put("SELECT reason FROM treatment_status_changes", "No asiste");
            expected.put("SELECT clinical_observations FROM therapy_sessions", "Buena tolerancia");
            expected.put("SELECT patient_instructions FROM therapy_sessions_aud", "Calor local");
            expected.put("SELECT generated_content FROM ai_summaries", "Resumen generado");
            for (Map.Entry<String, String> entry : expected.entrySet()) {
                String stored = other.queryForObject(entry.getKey(), String.class);
                assertThat(stored).as(entry.getKey()).startsWith("enc:v1:");
                assertThat(TestClinicalText.decrypt(stored)).as(entry.getKey()).isEqualTo(entry.getValue());
            }
            assertThat(other.queryForObject("SELECT patient_instructions FROM therapy_sessions", String.class))
                    .isNull();
            assertThat(other.queryForObject("SELECT final_content FROM ai_summaries", String.class)).isNull();
            assertThat(other.queryForObject("""
                    SELECT count(*) FROM clinical_records
                    WHERE habits LIKE 'enc:v1:%' AND physical_activity LIKE 'enc:v1:%'
                      AND family_history LIKE 'enc:v1:%'""", Integer.class)).isEqualTo(1);

            String before = other.queryForObject("SELECT habits FROM clinical_records", String.class);
            try (var connection = dataSource.getConnection()) {
                assertThat(encryptor.encryptPlainText(connection)).isZero();
            }
            assertThat(other.queryForObject("SELECT habits FROM clinical_records", String.class)).isEqualTo(before);

            // V10: the existing patient has no consent yet, its email may become null, and the new tables exist
            assertThat(other.queryForObject("SELECT count(*) FROM patient_consents", Integer.class)).isZero();
            assertThat(other.queryForObject("SELECT count(*) FROM data_subject_requests", Integer.class)).isZero();
            other.update("UPDATE patients SET email = NULL, phone = NULL, blocked_at = now() WHERE id = ?", patient);
            assertThatThrownBy(() -> other.update("""
                    INSERT INTO patient_consents (patient_id, consent_type, text_version, channel)
                    VALUES (?, 'DATA_PROCESSING', '1', 'ERASURE')""", patient))
                    .rootCause().hasMessageContaining("ck_patient_consents_channel");
        } finally {
            jdbc.execute("DROP DATABASE IF EXISTS " + database + " WITH (FORCE)");
        }
    }

    /**
     * MEJ-07: V12 and V13 on a database at V11 with a patient and a physiotherapist. V12 adds the empty agenda, whose
     * constraints keep appointments inside the clinic hours, from Monday to Saturday and without overlaps (only
     * scheduled and attended ones hold their time; back-to-back ones are allowed). V13 keeps the admission data of the
     * existing patient and lets an erasure clear it.
     */
    @Test
    void v12AndV13RunOnADatabaseAtV11() {
        String database = "mej07_" + UUID.randomUUID().toString().replace("-", "");
        jdbc.execute("CREATE DATABASE " + database);
        try {
            String url = POSTGRES.getJdbcUrl().replaceFirst("/[^/?]+(\\?|$)", "/" + database + "$1");
            DriverManagerDataSource dataSource = new DriverManagerDataSource(url, POSTGRES.getUsername(),
                    POSTGRES.getPassword());
            JdbcTemplate other = new JdbcTemplate(dataSource);
            configure(dataSource).target("11").load().migrate();
            Long physio = other.queryForObject("""
                    INSERT INTO users (email, password_hash, full_name, role, email_verified_at)
                    VALUES ('fisio@rehabelite.test', '$2a$10$hash', 'Fisio Uno', 'PHYSIOTHERAPIST', now())
                    RETURNING id""", Long.class);
            Long staff = other.queryForObject("""
                    INSERT INTO staff_records (user_id, first_name, last_name, email)
                    VALUES (?, 'Fisio', 'Uno', 'fisio@rehabelite.test') RETURNING id""", Long.class, physio);
            String patientInsert = """
                    INSERT INTO patients (national_id, medical_record_number, first_name, last_name, birth_date, sex,
                                          occupation, education_level, has_health_insurance)
                    VALUES (?, ?, ?, 'Ortiz', DATE '1968-04-12', 'FEMALE', 'Contadora', 'Superior', true)
                    RETURNING id""";
            Long patient = other.queryForObject(patientInsert, Long.class, "1710034065", "1710034065", "Rosa");
            Long another = other.queryForObject(patientInsert, Long.class, "0926687856", "0926687856", "Ana");

            configure(dataSource).load().migrate();

            assertThat(other.queryForObject("SELECT count(*) FROM appointments", Integer.class)).isZero();
            String insert = """
                    INSERT INTO appointments (patient_id, staff_record_id, appointment_date, start_time, end_time,
                                              appointment_type, status)
                    VALUES (?, ?, CAST(? AS date), CAST(? AS time), CAST(? AS time), 'FOLLOW_UP', ?)""";
            // 2026-11-30 is a Monday
            other.update(insert, patient, staff, "2026-11-30", "08:00", "08:45", "SCHEDULED");
            assertThat(other.queryForObject("SELECT status FROM appointments", String.class)).isEqualTo("SCHEDULED");
            // Back-to-back with the same physiotherapist: allowed
            other.update(insert, another, staff, "2026-11-30", "08:45", "09:30", "SCHEDULED");
            assertThatThrownBy(() -> other.update(insert, another, staff, "2026-11-30", "08:30", "09:15", "ATTENDED"))
                    .rootCause().hasMessageContaining("ex_appointments_staff_overlap");
            // A cancelled appointment frees its time
            other.update(insert, another, staff, "2026-11-30", "08:30", "09:15", "CANCELLED");
            assertThatThrownBy(() -> other.update(insert, patient, staff, "2026-12-05", "07:00", "07:45", "BOOKED"))
                    .rootCause().hasMessageContaining("ck_appointments_status");
            assertThatThrownBy(() -> other.update(insert, patient, staff, "2026-12-06", "08:00", "08:45", "SCHEDULED"))
                    .rootCause().hasMessageContaining("ck_appointments_day");
            assertThatThrownBy(() -> other.update(insert, patient, staff, "2026-12-01", "19:30", "20:15", "SCHEDULED"))
                    .rootCause().hasMessageContaining("ck_appointments_clinic_hours");
            assertThatThrownBy(() -> other.update(insert, patient, staff, "2026-12-01", "10:00", "09:00", "SCHEDULED"))
                    .rootCause().hasMessageContaining("ck_appointments_order");

            // V13: the existing admission data stays, and an accepted erasure may clear it
            assertThat(other.queryForObject("SELECT occupation FROM patients WHERE id = ?", String.class, patient))
                    .isEqualTo("Contadora");
            other.update("""
                    UPDATE patients SET occupation = NULL, education_level = NULL, has_health_insurance = NULL,
                                        blocked_at = now()
                    WHERE id = ?""", patient);
            assertThat(other.queryForObject("SELECT has_health_insurance IS NULL FROM patients WHERE id = ?",
                    Boolean.class, patient)).isTrue();
        } finally {
            jdbc.execute("DROP DATABASE IF EXISTS " + database + " WITH (FORCE)");
        }
    }

    /**
     * MEJ-08: V15 on a database at V14 with a clinical record and a treatment. Their free text is kept as it was (the
     * "Notas del registro anterior"), it becomes optional for the new records, and the new tables keep their rules:
     * one initial assessment per treatment, Daniels from 0 to 5, an achieved goal with its day.
     */
    @Test
    void v15KeepsTheFreeTextOfTheExistingRecordsAndAddsTheStructuredAssessment() {
        String database = "mej08_" + UUID.randomUUID().toString().replace("-", "");
        jdbc.execute("CREATE DATABASE " + database);
        try {
            String url = POSTGRES.getJdbcUrl().replaceFirst("/[^/?]+(\\?|$)", "/" + database + "$1");
            DriverManagerDataSource dataSource = new DriverManagerDataSource(url, POSTGRES.getUsername(),
                    POSTGRES.getPassword());
            JdbcTemplate other = new JdbcTemplate(dataSource);
            configure(dataSource).target("14").load().migrate();
            Long patient = other.queryForObject("""
                    INSERT INTO patients (national_id, medical_record_number, first_name, last_name, birth_date, sex,
                                          occupation, education_level, has_health_insurance)
                    VALUES ('1710034065', '1710034065', 'Rosa', 'Ortiz', DATE '1968-04-12', 'FEMALE', 'Contadora',
                            'Superior', true)
                    RETURNING id""", Long.class);
            Long record = other.queryForObject("""
                    INSERT INTO clinical_records (patient_id, habits, physical_activity, allergies, current_medication,
                                                  personal_history, surgical_history, family_history)
                    VALUES (?, 'enc:v1:h', 'enc:v1:p', 'enc:v1:a', 'enc:v1:m', 'enc:v1:ph', 'enc:v1:sh', 'enc:v1:fh')
                    RETURNING id""", Long.class, patient);
            String treatment = """
                    INSERT INTO treatments (clinical_record_id, diagnosis_code, chief_complaint, current_illness,
                                            referring_physician, complementary_tests, severity, pain_type, pain_location,
                                            initial_pain_score, pain_frequency, session_frequency, goal, planned_sessions,
                                            status, start_date)
                    VALUES (?, 'M54.5', 'enc:v1:c', %s, 'Dr. Andrade', %s, 'MODERATE', %s, %s, 6, %s, %s, %s, 10,
                            'ACTIVE', DATE '2026-11-02') RETURNING id""";
            Long existing = other.queryForObject(treatment.formatted("'enc:v1:ci'", "'enc:v1:ct'", "'Punzante'",
                    "'Lumbar'", "'Intermitente'", "'3 por semana'", "'enc:v1:g'"), Long.class, record);

            configure(dataSource).load().migrate();

            assertThat(other.queryForObject("SELECT habits || pain_location || goal FROM clinical_records r "
                    + "JOIN treatments t ON t.clinical_record_id = r.id WHERE t.id = ?", String.class, existing))
                    .isEqualTo("enc:v1:hLumbarenc:v1:g");
            // A new treatment no longer needs the free text the structured assessment replaces
            other.update("UPDATE treatments SET status = 'COMPLETED' WHERE id = ?", existing);
            other.queryForObject(treatment.formatted("NULL", "NULL", "NULL", "NULL", "NULL", "NULL", "NULL"),
                    Long.class, record);
            other.update("INSERT INTO clinical_records (patient_id) VALUES (?)",
                    other.queryForObject("""
                            INSERT INTO patients (national_id, medical_record_number, first_name, last_name, birth_date,
                                                  sex)
                            VALUES ('0926687856', '0926687856', 'Ana', 'Mena', DATE '1990-01-01', 'FEMALE')
                            RETURNING id""", Long.class));

            String assessment = "INSERT INTO assessments (treatment_id, kind, assessed_on) VALUES (?, ?, "
                    + "DATE '2026-11-03') RETURNING id";
            Long initial = other.queryForObject(assessment, Long.class, existing, "INITIAL");
            assertThatThrownBy(() -> other.queryForObject(assessment, Long.class, existing, "INITIAL"))
                    .rootCause().hasMessageContaining("uq_assessments_initial");
            other.queryForObject(assessment, Long.class, existing, "REASSESSMENT");
            assertThatThrownBy(() -> other.update("""
                    INSERT INTO assessment_strength_grades (assessment_id, muscle_group_code, side, grade)
                    VALUES (?, 'GRIP', 'LEFT', 6)""", initial))
                    .rootCause().hasMessageContaining("ck_assessment_strength_grades_grade");
            assertThatThrownBy(() -> other.update("""
                    INSERT INTO treatment_goals (treatment_id, term, template_code, metric, target_weeks, status)
                    VALUES (?, 'SHORT', 'REDUCE_PAIN', 'PAIN_SCORE', 4, 'ACHIEVED')""", existing))
                    .rootCause().hasMessageContaining("ck_treatment_goals_achieved");
            assertThatThrownBy(() -> other.update("""
                    INSERT INTO treatment_anamneses (treatment_id, onset_value) VALUES (?, 3)""", existing))
                    .rootCause().hasMessageContaining("ck_treatment_anamneses_onset_both");
        } finally {
            jdbc.execute("DROP DATABASE IF EXISTS " + database + " WITH (FORCE)");
        }
    }

    /**
     * MEJ-09: V16 on a database at V15 with an assessment and a session. Neither had a pain map, so both stay as not
     * recorded, and the zones keep their rules: intensity from 0 to 10, the kinds of pain as codes separated by commas,
     * and a zone that never radiates to itself.
     */
    @Test
    void v16AddsThePainMapsWithoutChangingTheExistingRows() {
        String database = "mej09_" + UUID.randomUUID().toString().replace("-", "");
        jdbc.execute("CREATE DATABASE " + database);
        try {
            String url = POSTGRES.getJdbcUrl().replaceFirst("/[^/?]+(\\?|$)", "/" + database + "$1");
            DriverManagerDataSource dataSource = new DriverManagerDataSource(url, POSTGRES.getUsername(),
                    POSTGRES.getPassword());
            JdbcTemplate other = new JdbcTemplate(dataSource);
            configure(dataSource).target("15").load().migrate();
            Long physio = other.queryForObject("""
                    INSERT INTO users (email, password_hash, full_name, role, email_verified_at)
                    VALUES ('fisio@rehabelite.test', '$2a$10$hash', 'Fisio Uno', 'PHYSIOTHERAPIST', now())
                    RETURNING id""", Long.class);
            Long patient = other.queryForObject("""
                    INSERT INTO patients (national_id, medical_record_number, first_name, last_name, birth_date, sex)
                    VALUES ('1710034065', '1710034065', 'Rosa', 'Ortiz', DATE '1968-04-12', 'FEMALE')
                    RETURNING id""", Long.class);
            Long record = other.queryForObject("INSERT INTO clinical_records (patient_id) VALUES (?) RETURNING id",
                    Long.class, patient);
            Long treatment = other.queryForObject("""
                    INSERT INTO treatments (clinical_record_id, diagnosis_code, chief_complaint, referring_physician,
                                            severity, initial_pain_score, planned_sessions, status, start_date)
                    VALUES (?, 'M54.5', 'enc:v1:c', 'Dr. Andrade', 'MODERATE', 6, 10, 'ACTIVE', DATE '2026-11-02')
                    RETURNING id""", Long.class, record);
            Long assessment = other.queryForObject("""
                    INSERT INTO assessments (treatment_id, kind, assessed_on) VALUES (?, 'INITIAL', DATE '2026-11-03')
                    RETURNING id""", Long.class, treatment);
            Long session = other.queryForObject("""
                    INSERT INTO therapy_sessions (treatment_id, responsible_id, sequence_number, session_date,
                                                  session_time, session_type, activities_performed,
                                                  clinical_observations, pain_score, progress_status, status)
                    VALUES (?, ?, 1, DATE '2026-11-04', TIME '09:00', 'Fisioterapia', 'enc:v1:a', 'enc:v1:o', 5,
                            'STABLE', 'COMPLETED') RETURNING id""", Long.class, treatment, physio);

            configure(dataSource).load().migrate();

            assertThat(other.queryForObject("SELECT pain_map_recorded FROM assessments WHERE id = ?", Boolean.class,
                    assessment)).isFalse();
            assertThat(other.queryForObject("SELECT pain_map_recorded FROM therapy_sessions WHERE id = ?",
                    Boolean.class, session)).isFalse();
            other.update("""
                    INSERT INTO therapy_session_pain_zones (therapy_session_id, zone_code, intensity, pain_types,
                                                            pattern, depth, radiates_to)
                    VALUES (?, 'LUMBAR_SPINE', 7, 'DULL,SHARP', 'CONSTANT', 'DEEP', 'BUTTOCK_LEFT')""", session);
            String zone = "INSERT INTO assessment_pain_zones (assessment_id, zone_code, intensity, pain_types, "
                    + "radiates_to) VALUES (?, ?, ?, ?, ?)";
            assertThatThrownBy(() -> other.update(zone, assessment, "KNEE_FRONT_LEFT", 11, null, null))
                    .rootCause().hasMessageContaining("ck_assessment_pain_zones_intensity");
            assertThatThrownBy(() -> other.update(zone, assessment, "KNEE_FRONT_LEFT", 5, "SHARP;DULL", null))
                    .rootCause().hasMessageContaining("ck_assessment_pain_zones_types");
            assertThatThrownBy(() -> other.update(zone, assessment, "KNEE_FRONT_LEFT", 5, null, "KNEE_FRONT_LEFT"))
                    .rootCause().hasMessageContaining("ck_assessment_pain_zones_radiation");
        } finally {
            jdbc.execute("DROP DATABASE IF EXISTS " + database + " WITH (FORCE)");
        }
    }

    /**
     * MEJ-10: V17 on a database at V16 with a session and an assessment. Every existing row stays as it was: the session
     * keeps its activities and has no appointment, comparison or tolerance, the assessment has no count of sessions and
     * the plan no interval of its own. The activities become optional, an appointment has at most one session, and the
     * SOAP details keep their ranges.
     */
    @Test
    void v17AddsTheSoapDetailsWithoutChangingTheExistingRows() {
        String database = "mej10_" + UUID.randomUUID().toString().replace("-", "");
        jdbc.execute("CREATE DATABASE " + database);
        try {
            String url = POSTGRES.getJdbcUrl().replaceFirst("/[^/?]+(\\?|$)", "/" + database + "$1");
            DriverManagerDataSource dataSource = new DriverManagerDataSource(url, POSTGRES.getUsername(),
                    POSTGRES.getPassword());
            JdbcTemplate other = new JdbcTemplate(dataSource);
            configure(dataSource).target("16").load().migrate();
            Long physio = other.queryForObject("""
                    INSERT INTO users (email, password_hash, full_name, role, email_verified_at)
                    VALUES ('fisio@rehabelite.test', '$2a$10$hash', 'Fisio Uno', 'PHYSIOTHERAPIST', now())
                    RETURNING id""", Long.class);
            Long patient = other.queryForObject("""
                    INSERT INTO patients (national_id, medical_record_number, first_name, last_name, birth_date, sex)
                    VALUES ('1710034065', '1710034065', 'Rosa', 'Ortiz', DATE '1968-04-12', 'FEMALE')
                    RETURNING id""", Long.class);
            Long record = other.queryForObject("INSERT INTO clinical_records (patient_id) VALUES (?) RETURNING id",
                    Long.class, patient);
            Long treatment = other.queryForObject("""
                    INSERT INTO treatments (clinical_record_id, diagnosis_code, chief_complaint, referring_physician,
                                            severity, initial_pain_score, planned_sessions, status, start_date)
                    VALUES (?, 'M54.5', 'enc:v1:c', 'Dr. Andrade', 'MODERATE', 6, 10, 'ACTIVE', DATE '2026-11-02')
                    RETURNING id""", Long.class, record);
            Long assessment = other.queryForObject("""
                    INSERT INTO assessments (treatment_id, kind, assessed_on) VALUES (?, 'INITIAL', DATE '2026-11-03')
                    RETURNING id""", Long.class, treatment);
            other.update("INSERT INTO treatment_plans (treatment_id, frequency_per_week) VALUES (?, 2)", treatment);
            Long session = other.queryForObject("""
                    INSERT INTO therapy_sessions (treatment_id, responsible_id, sequence_number, session_date,
                                                  session_time, session_type, activities_performed,
                                                  clinical_observations, pain_score, progress_status, status)
                    VALUES (?, ?, 1, DATE '2026-11-04', TIME '09:00', 'Fisioterapia', 'enc:v1:a', 'enc:v1:o', 5,
                            'STABLE', 'COMPLETED') RETURNING id""", Long.class, treatment, physio);

            configure(dataSource).load().migrate();

            assertThat(other.queryForMap("""
                    SELECT activities_performed, appointment_id, compared_to_previous, tolerance FROM therapy_sessions
                    WHERE id = ?""", session)).containsEntry("activities_performed", "enc:v1:a")
                    .containsEntry("appointment_id", null).containsEntry("compared_to_previous", null)
                    .containsEntry("tolerance", null);
            assertThat(other.queryForObject("SELECT completed_sessions_at FROM assessments WHERE id = ?",
                    Integer.class, assessment)).isNull();
            assertThat(other.queryForObject("SELECT reassessment_every FROM treatment_plans WHERE treatment_id = ?",
                    Integer.class, treatment)).isNull();
            other.update("UPDATE therapy_sessions SET activities_performed = NULL WHERE id = ?", session);
            other.update("""
                    INSERT INTO therapy_session_interventions (therapy_session_id, intervention_code, duration_minutes)
                    VALUES (?, 'MANUAL_THERAPY', 15)""", session);
            other.update("""
                    INSERT INTO therapy_session_home_exercises (therapy_session_id, exercise_code, sets, repetitions,
                                                                times_per_day)
                    VALUES (?, 'GLUTE_BRIDGE', 3, 10, 2)""", session);
            String measurement = "INSERT INTO therapy_session_measurements (therapy_session_id, kind, code, side, "
                    + "measured_value) VALUES (?, ?, ?, ?, ?)";
            other.update(measurement, session, "ROM", "KNEE_FLEXION", "LEFT", 110);
            assertThatThrownBy(() -> other.update(measurement, session, "STRENGTH", "KNEE_EXTENSORS", "LEFT", 6))
                    .rootCause().hasMessageContaining("ck_therapy_session_measurements_value");
            assertThatThrownBy(() -> other.update("""
                    INSERT INTO therapy_session_interventions (therapy_session_id, intervention_code, duration_minutes)
                    VALUES (?, 'TENS', 121)""", session))
                    .rootCause().hasMessageContaining("ck_therapy_session_interventions_duration");
            assertThatThrownBy(() -> other.update("UPDATE therapy_sessions SET tolerance = 'EXCELLENT' WHERE id = ?",
                    session)).rootCause().hasMessageContaining("ck_therapy_sessions_tolerance");
            assertThatThrownBy(() -> other.update("UPDATE treatment_plans SET reassessment_every = 31"))
                    .rootCause().hasMessageContaining("ck_treatment_plans_reassessment_every");
        } finally {
            jdbc.execute("DROP DATABASE IF EXISTS " + database + " WITH (FORCE)");
        }
    }

    /**
     * MEJ-13: V18 on a database at V17. Nothing of the existing treatments changes; the assessment values accept nulls
     * only out of ACTIVE and COMPLETED (ck_treatments_assessed), and a patient without an active treatment and with a
     * scheduled or attended initial assessment since its last treatment gets its physiotherapist as the assigned
     * specialist.
     */
    @Test
    void v18AddsTheAssessmentStatusAndAssignsTheSpecialistsOfTheInitialAssessments() {
        String database = "mej13_" + UUID.randomUUID().toString().replace("-", "");
        jdbc.execute("CREATE DATABASE " + database);
        try {
            String url = POSTGRES.getJdbcUrl().replaceFirst("/[^/?]+(\\?|$)", "/" + database + "$1");
            DriverManagerDataSource dataSource = new DriverManagerDataSource(url, POSTGRES.getUsername(),
                    POSTGRES.getPassword());
            JdbcTemplate other = new JdbcTemplate(dataSource);
            configure(dataSource).target("17").load().migrate();
            Long physio = other.queryForObject("""
                    INSERT INTO users (email, password_hash, full_name, role, email_verified_at)
                    VALUES ('fisio@rehabelite.test', '$2a$10$hash', 'Fisio Uno', 'PHYSIOTHERAPIST', now())
                    RETURNING id""", Long.class);
            Long staff = other.queryForObject("""
                    INSERT INTO staff_records (user_id, first_name, last_name, email)
                    VALUES (?, 'Fisio', 'Uno', 'fisio@rehabelite.test') RETURNING id""", Long.class, physio);
            String patientInsert = """
                    INSERT INTO patients (national_id, medical_record_number, first_name, last_name, birth_date, sex)
                    VALUES (?, ?, 'Rosa', 'Ortiz', DATE '1968-04-12', 'FEMALE') RETURNING id""";
            Long newPatient = other.queryForObject(patientInsert, Long.class, "1710034065", "1710034065");
            Long treated = other.queryForObject(patientInsert, Long.class, "0912345675", "0912345675");
            Long cancelledOnly = other.queryForObject(patientInsert, Long.class, "0926687856", "0926687856");
            Long record = other.queryForObject("INSERT INTO clinical_records (patient_id) VALUES (?) RETURNING id",
                    Long.class, treated);
            Long treatment = other.queryForObject("""
                    INSERT INTO treatments (clinical_record_id, diagnosis_code, chief_complaint, referring_physician,
                                            severity, initial_pain_score, planned_sessions, status, start_date)
                    VALUES (?, 'M54.5', 'enc:v1:c', 'Dr. Andrade', 'MODERATE', 6, 10, 'ACTIVE', DATE '2026-11-02')
                    RETURNING id""", Long.class, record);
            String appointment = """
                    INSERT INTO appointments (patient_id, staff_record_id, appointment_date, start_time, end_time,
                                              appointment_type, status)
                    VALUES (?, ?, CAST(? AS date), CAST(? AS time), CAST(? AS time), 'INITIAL_ASSESSMENT', ?)
                    RETURNING id""";
            // 2026-11-30 is a Monday
            Long assessment = other.queryForObject(appointment, Long.class, newPatient, staff, "2026-11-30", "08:00",
                    "08:45", "SCHEDULED");
            other.queryForObject(appointment, Long.class, treated, staff, "2026-11-30", "09:00", "09:45", "ATTENDED");
            other.queryForObject(appointment, Long.class, cancelledOnly, staff, "2026-11-30", "10:00", "10:45",
                    "CANCELLED");

            configure(dataSource).load().migrate();

            assertThat(other.queryForList("SELECT patient_id, staff_record_id, physiotherapist_id, appointment_id "
                    + "FROM assigned_specialists")).singleElement().satisfies(row -> assertThat(row)
                            .containsEntry("patient_id", newPatient).containsEntry("staff_record_id", staff)
                            .containsEntry("physiotherapist_id", physio).containsEntry("appointment_id", assessment));
            assertThat(other.queryForMap("""
                    SELECT diagnosis_code, severity, initial_pain_score, planned_sessions, status FROM treatments
                    WHERE id = ?""", treatment)).containsEntry("diagnosis_code", "M54.5")
                    .containsEntry("severity", "MODERATE").containsEntry("initial_pain_score", 6)
                    .containsEntry("planned_sessions", 10).containsEntry("status", "ACTIVE");
            String unassessed = """
                    INSERT INTO treatments (clinical_record_id, chief_complaint, status, start_date)
                    VALUES (?, 'enc:v1:c', ?, DATE '2026-11-30')""";
            other.update("UPDATE treatments SET status = 'COMPLETED' WHERE id = ?", treatment);
            other.update(unassessed, record, "IN_ASSESSMENT");
            other.update("DELETE FROM treatments WHERE status = 'IN_ASSESSMENT'");
            other.update(unassessed, record, "ABANDONED");
            assertThatThrownBy(() -> other.update(unassessed, record, "ACTIVE"))
                    .rootCause().hasMessageContaining("ck_treatments_assessed");
            assertThatThrownBy(() -> other.update(unassessed, record, "COMPLETED"))
                    .rootCause().hasMessageContaining("ck_treatments_assessed");
            other.update("""
                    INSERT INTO treatment_status_changes (treatment_id, previous_status, new_status, reason, user_id,
                                                          changed_at)
                    VALUES (?, 'IN_ASSESSMENT', 'ACTIVE', 'enc:v1:r', ?, now())""", treatment, physio);
        } finally {
            jdbc.execute("DROP DATABASE IF EXISTS " + database + " WITH (FORCE)");
        }
    }

    /**
     * MEJ-11: V19 on a database at V18 with a clinical record. Nothing existing changes; an exam belongs to a record
     * and has one of the eight types, and a file is a PDF, a JPEG or a PNG with a positive size and an orientation from
     * 1 to 8.
     */
    @Test
    void v19AddsTheExamsAndTheirFilesWithoutChangingTheExistingRows() {
        String database = "mej11_" + UUID.randomUUID().toString().replace("-", "");
        jdbc.execute("CREATE DATABASE " + database);
        try {
            String url = POSTGRES.getJdbcUrl().replaceFirst("/[^/?]+(\\?|$)", "/" + database + "$1");
            DriverManagerDataSource dataSource = new DriverManagerDataSource(url, POSTGRES.getUsername(),
                    POSTGRES.getPassword());
            JdbcTemplate other = new JdbcTemplate(dataSource);
            configure(dataSource).target("18").load().migrate();
            Long patient = other.queryForObject("""
                    INSERT INTO patients (national_id, medical_record_number, first_name, last_name, birth_date, sex)
                    VALUES ('1710034065', '1710034065', 'Rosa', 'Ortiz', DATE '1968-04-12', 'FEMALE')
                    RETURNING id""", Long.class);
            Long record = other.queryForObject("INSERT INTO clinical_records (patient_id) VALUES (?) RETURNING id",
                    Long.class, patient);

            configure(dataSource).load().migrate();

            assertThat(other.queryForObject("SELECT count(*) FROM clinical_records WHERE id = ?", Long.class, record))
                    .isEqualTo(1L);
            String exam = """
                    INSERT INTO exams (clinical_record_id, exam_type, exam_date, zone_code, findings)
                    VALUES (?, ?, DATE '2026-11-30', 'KNEE_FRONT_LEFT', 'enc:v1:h') RETURNING id""";
            Long examId = other.queryForObject(exam, Long.class, record, "MRI");
            assertThatThrownBy(() -> other.queryForObject(exam, Long.class, record, "DICOM"))
                    .rootCause().hasMessageContaining("ck_exams_type");
            String file = """
                    INSERT INTO exam_files (exam_id, original_name, content_type, size_bytes, exif_orientation,
                                            content)
                    VALUES (?, 'enc:v1:n', ?, ?, ?, decode('656e6331', 'hex'))""";
            other.update(file, examId, "image/jpeg", 10, 6);
            assertThatThrownBy(() -> other.update(file, examId, "image/gif", 10, 1))
                    .rootCause().hasMessageContaining("ck_exam_files_content_type");
            assertThatThrownBy(() -> other.update(file, examId, "application/pdf", 0, 1))
                    .rootCause().hasMessageContaining("ck_exam_files_size");
            assertThatThrownBy(() -> other.update(file, examId, "image/png", 10, 9))
                    .rootCause().hasMessageContaining("ck_exam_files_orientation");
        } finally {
            jdbc.execute("DROP DATABASE IF EXISTS " + database + " WITH (FORCE)");
        }
    }

    /**
     * MEJ-12: V20 on a database at V19 with an appointment and a SOAP session. Nothing existing changes (the session's
     * intervention keeps no unit); a code is unique and in upper case, a maintenance block falls on a clinic day within
     * its hours, a released reservation has its reason, and two active reservations of a unit never overlap, while a
     * released one frees its time and back-to-back ones are allowed.
     */
    @Test
    void v20AddsTheEquipmentWithoutChangingTheExistingRows() {
        String database = "mej12_" + UUID.randomUUID().toString().replace("-", "");
        jdbc.execute("CREATE DATABASE " + database);
        try {
            String url = POSTGRES.getJdbcUrl().replaceFirst("/[^/?]+(\\?|$)", "/" + database + "$1");
            DriverManagerDataSource dataSource = new DriverManagerDataSource(url, POSTGRES.getUsername(),
                    POSTGRES.getPassword());
            JdbcTemplate other = new JdbcTemplate(dataSource);
            configure(dataSource).target("19").load().migrate();
            Long physio = other.queryForObject("""
                    INSERT INTO users (email, password_hash, full_name, role, email_verified_at)
                    VALUES ('fisio@rehabelite.test', '$2a$10$hash', 'Fisio Uno', 'PHYSIOTHERAPIST', now())
                    RETURNING id""", Long.class);
            Long staff = other.queryForObject("""
                    INSERT INTO staff_records (user_id, first_name, last_name, email)
                    VALUES (?, 'Fisio', 'Uno', 'fisio@rehabelite.test') RETURNING id""", Long.class, physio);
            Long patient = other.queryForObject("""
                    INSERT INTO patients (national_id, medical_record_number, first_name, last_name, birth_date, sex)
                    VALUES ('1710034065', '1710034065', 'Rosa', 'Ortiz', DATE '1968-04-12', 'FEMALE')
                    RETURNING id""", Long.class);
            // 2026-11-30 is a Monday
            Long appointment = other.queryForObject("""
                    INSERT INTO appointments (patient_id, staff_record_id, appointment_date, start_time, end_time,
                                              appointment_type, status)
                    VALUES (?, ?, DATE '2026-11-30', TIME '08:00', TIME '08:45', 'FOLLOW_UP', 'ATTENDED')
                    RETURNING id""", Long.class, patient, staff);
            Long record = other.queryForObject("INSERT INTO clinical_records (patient_id) VALUES (?) RETURNING id",
                    Long.class, patient);
            Long treatment = other.queryForObject("""
                    INSERT INTO treatments (clinical_record_id, chief_complaint, start_date, status)
                    VALUES (?, 'enc:v1:m', DATE '2026-11-01', 'IN_ASSESSMENT') RETURNING id""", Long.class, record);
            Long session = other.queryForObject("""
                    INSERT INTO therapy_sessions (treatment_id, sequence_number, session_date, session_time,
                                                  session_type, clinical_observations, pain_score, progress_status,
                                                  status, responsible_id)
                    VALUES (?, 1, DATE '2026-11-30', TIME '08:00', 'Control', 'enc:v1:o', 4, 'STABLE', 'COMPLETED', ?)
                    RETURNING id""", Long.class, treatment, physio);
            other.update("""
                    INSERT INTO therapy_session_interventions (therapy_session_id, intervention_code, duration_minutes)
                    VALUES (?, 'TENS', 10)""", session);

            configure(dataSource).load().migrate();

            assertThat(other.queryForObject("""
                    SELECT count(*) FROM therapy_session_interventions WHERE equipment_unit_id IS NULL""",
                    Integer.class)).isEqualTo(1);
            String unit = "INSERT INTO equipment_units (name, equipment_type, code) VALUES (?, ?, ?) RETURNING id";
            Long tens = other.queryForObject(unit, Long.class, "TENS", "ELECTROTHERAPY", "TENS-01");
            assertThatThrownBy(() -> other.queryForObject(unit, Long.class, "Otro TENS", "ELECTROTHERAPY",
                    "TENS-01")).rootCause().hasMessageContaining("uq_equipment_units_code");
            assertThatThrownBy(() -> other.queryForObject(unit, Long.class, "Láser", "LASER", "las-01"))
                    .rootCause().hasMessageContaining("ck_equipment_units_code");
            assertThatThrownBy(() -> other.queryForObject(unit, Long.class, "Rayos X", "XRAY", "RX-01"))
                    .rootCause().hasMessageContaining("ck_equipment_units_type");
            other.update("UPDATE therapy_session_interventions SET equipment_unit_id = ?", tens);

            String block = """
                    INSERT INTO equipment_maintenance_blocks (unit_id, block_date, start_time, end_time, reason)
                    VALUES (?, CAST(? AS date), CAST(? AS time), CAST(? AS time), 'Calibración')""";
            other.update(block, tens, "2026-12-05", "13:00", "15:00");
            // 2026-12-06 is a Sunday
            assertThatThrownBy(() -> other.update(block, tens, "2026-12-06", "13:00", "15:00"))
                    .rootCause().hasMessageContaining("ck_equipment_maintenance_blocks_day");
            assertThatThrownBy(() -> other.update(block, tens, "2026-12-05", "19:00", "20:30"))
                    .rootCause().hasMessageContaining("ck_equipment_maintenance_blocks_clinic_hours");

            String reservation = """
                    INSERT INTO equipment_reservations (unit_id, appointment_id, staff_record_id, reservation_date,
                                                        start_time, end_time, status, release_reason, released_at)
                    VALUES (?, ?, ?, DATE '2026-11-30', CAST(? AS time), CAST(? AS time), ?, ?, ?)""";
            other.update(reservation, tens, appointment, staff, "08:00", "08:20", "ACTIVE", null, null);
            other.update(reservation, tens, appointment, staff, "08:20", "08:40", "ACTIVE", null, null);
            assertThatThrownBy(() -> other.update(reservation, tens, appointment, staff, "08:10", "08:30", "ACTIVE",
                    null, null)).rootCause().hasMessageContaining("ex_equipment_reservations_overlap");
            other.update(reservation, tens, appointment, staff, "08:10", "08:30", "RELEASED", "MAINTENANCE",
                    java.sql.Timestamp.from(java.time.Instant.now()));
            assertThatThrownBy(() -> other.update(reservation, tens, appointment, staff, "08:40", "08:45",
                    "RELEASED", null, null)).rootCause().hasMessageContaining("ck_equipment_reservations_release");
        } finally {
            jdbc.execute("DROP DATABASE IF EXISTS " + database + " WITH (FORCE)");
        }
    }

    /**
     * HU-16: V21 on a database at V20 with a summary written before it. The existing summary keeps the new columns
     * empty; a treatment has at most one pending summary (an approved one does not count), the sessions are at least
     * one, and only a discarded summary has a reason, one of the three codes.
     */
    @Test
    void v21AddsWhatASummaryCoversAndOnePendingSummaryPerTreatment() {
        String database = "hu16_" + UUID.randomUUID().toString().replace("-", "");
        jdbc.execute("CREATE DATABASE " + database);
        try {
            String url = POSTGRES.getJdbcUrl().replaceFirst("/[^/?]+(\\?|$)", "/" + database + "$1");
            DriverManagerDataSource dataSource = new DriverManagerDataSource(url, POSTGRES.getUsername(),
                    POSTGRES.getPassword());
            JdbcTemplate other = new JdbcTemplate(dataSource);
            configure(dataSource).target("20").load().migrate();
            Long physio = other.queryForObject("""
                    INSERT INTO users (email, password_hash, full_name, role, email_verified_at)
                    VALUES ('fisio@rehabelite.test', '$2a$10$hash', 'Fisio Uno', 'PHYSIOTHERAPIST', now())
                    RETURNING id""", Long.class);
            Long patient = other.queryForObject("""
                    INSERT INTO patients (national_id, medical_record_number, first_name, last_name, birth_date, sex)
                    VALUES ('1710034065', '1710034065', 'Rosa', 'Ortiz', DATE '1968-04-12', 'FEMALE')
                    RETURNING id""", Long.class);
            Long record = other.queryForObject("INSERT INTO clinical_records (patient_id) VALUES (?) RETURNING id",
                    Long.class, patient);
            Long treatment = other.queryForObject("""
                    INSERT INTO treatments (clinical_record_id, chief_complaint, start_date, status)
                    VALUES (?, 'enc:v1:m', DATE '2026-11-01', 'IN_ASSESSMENT') RETURNING id""", Long.class, record);
            other.update("""
                    INSERT INTO ai_summaries (treatment_id, generated_by_id, generated_content, status, reviewed_by_id,
                                              reviewed_at)
                    VALUES (?, ?, 'enc:v1:a', 'APPROVED', ?, now())""", treatment, physio, physio);

            configure(dataSource).load().migrate();

            assertThat(other.queryForObject("""
                    SELECT count(*) FROM ai_summaries
                    WHERE model IS NULL AND sessions_included IS NULL AND last_session_sequence IS NULL
                      AND discard_reason IS NULL""", Integer.class)).isEqualTo(1);
            String pending = """
                    INSERT INTO ai_summaries (treatment_id, generated_by_id, generated_content, model,
                                              sessions_included, last_session_sequence)
                    VALUES (?, ?, 'enc:v1:b', 'claude-opus-5-5', ?, 3)""";
            other.update(pending, treatment, physio, 3);
            assertThatThrownBy(() -> other.update(pending, treatment, physio, 3))
                    .rootCause().hasMessageContaining("uq_ai_summaries_pending");
            other.update("UPDATE ai_summaries SET status = 'DISCARDED', reviewed_by_id = ?, reviewed_at = now(), "
                    + "discard_reason = 'OUTDATED' WHERE status = 'PENDING_REVIEW'", physio);
            assertThatThrownBy(() -> other.update(pending, treatment, physio, 0))
                    .rootCause().hasMessageContaining("ck_ai_summaries_sessions");
            other.update(pending, treatment, physio, 3);
            assertThatThrownBy(() -> other.update("UPDATE ai_summaries SET discard_reason = 'INACCURATE' "
                    + "WHERE status = 'PENDING_REVIEW'")).rootCause()
                    .hasMessageContaining("ck_ai_summaries_discard_reason");
            assertThatThrownBy(() -> other.update("UPDATE ai_summaries SET discard_reason = 'OTHER' "
                    + "WHERE status = 'DISCARDED'")).rootCause()
                    .hasMessageContaining("ck_ai_summaries_discard_reason");
        } finally {
            jdbc.execute("DROP DATABASE IF EXISTS " + database + " WITH (FORCE)");
        }
    }

    /**
     * MEJ-24: V32 on a database at V31 with an approved summary of HU-16. The summary keeps its five sections and no
     * facts, and a new one can save them.
     */
    @Test
    void v32AddsTheFactsOfTheSystemWithoutChangingTheSummariesOfBefore() {
        String database = "v32_" + UUID.randomUUID().toString().replace("-", "");
        jdbc.execute("CREATE DATABASE " + database);
        try {
            String url = POSTGRES.getJdbcUrl().replaceFirst("/[^/?]+(\\?|$)", "/" + database + "$1");
            DriverManagerDataSource dataSource = new DriverManagerDataSource(url, POSTGRES.getUsername(),
                    POSTGRES.getPassword());
            JdbcTemplate other = new JdbcTemplate(dataSource);
            configure(dataSource).target("31").load().migrate();
            Long physio = other.queryForObject("""
                    INSERT INTO users (email, password_hash, full_name, role, email_verified_at)
                    VALUES ('fisio@rehabelite.test', '$2a$10$hash', 'Fisio Uno', 'PHYSIOTHERAPIST', now())
                    RETURNING id""", Long.class);
            Long patient = other.queryForObject("""
                    INSERT INTO patients (national_id, medical_record_number, first_name, last_name, birth_date, sex)
                    VALUES ('1710034065', '1710034065', 'Rosa', 'Ortiz', DATE '1968-04-12', 'FEMALE')
                    RETURNING id""", Long.class);
            Long record = other.queryForObject("INSERT INTO clinical_records (patient_id) VALUES (?) RETURNING id",
                    Long.class, patient);
            Long treatment = other.queryForObject("""
                    INSERT INTO treatments (clinical_record_id, chief_complaint, start_date, status)
                    VALUES (?, 'enc:v1:m', DATE '2026-11-01', 'IN_ASSESSMENT') RETURNING id""", Long.class, record);
            other.update("""
                    INSERT INTO ai_summaries (treatment_id, generated_by_id, generated_content, final_content, status,
                                              reviewed_by_id, reviewed_at, model, sessions_included,
                                              last_session_sequence)
                    VALUES (?, ?, 'enc:v1:a', 'enc:v1:b', 'APPROVED', ?, now(), 'claude-opus-5-5', 3, 3)""",
                    treatment, physio, physio);
            Map<String, Object> before = other.queryForMap("SELECT * FROM ai_summaries");

            configure(dataSource).load().migrate();

            Map<String, Object> after = other.queryForMap("SELECT * FROM ai_summaries");
            assertThat(after).containsAllEntriesOf(before).containsEntry("system_facts", null)
                    .hasSize(before.size() + 1);
            other.update("""
                    INSERT INTO ai_summaries (treatment_id, generated_by_id, generated_content, system_facts)
                    VALUES (?, ?, 'enc:v1:c', 'enc:v1:d')""", treatment, physio);
        } finally {
            jdbc.execute("DROP DATABASE IF EXISTS " + database + " WITH (FORCE)");
        }
    }

    /**
     * MEJ-14: V22 on a database at V21. Every email is trimmed and in lower case (and stays so), the occupation of a
     * patient gets the code of its label or common name, any other text becomes OTHER with that text, a text longer
     * than 60 characters becomes OTHER without it, and the former text is kept.
     */
    @Test
    void v22NormalizesTheEmailsAndCodesTheOccupation() {
        String database = "mej14_" + UUID.randomUUID().toString().replace("-", "");
        jdbc.execute("CREATE DATABASE " + database);
        try {
            String url = POSTGRES.getJdbcUrl().replaceFirst("/[^/?]+(\\?|$)", "/" + database + "$1");
            DriverManagerDataSource dataSource = new DriverManagerDataSource(url, POSTGRES.getUsername(),
                    POSTGRES.getPassword());
            JdbcTemplate other = new JdbcTemplate(dataSource);
            configure(dataSource).target("21").load().migrate();
            Long user = other.queryForObject("""
                    INSERT INTO users (email, pending_email, password_hash, full_name, role, email_verified_at)
                    VALUES ('  Fisio.Uno@RehabElite.test ', 'Nuevo@RehabElite.TEST', '$2a$10$hash', 'Fisio Uno',
                            'PHYSIOTHERAPIST', now())
                    RETURNING id""", Long.class);
            other.update("""
                    INSERT INTO staff_records (user_id, first_name, last_name, email)
                    VALUES (?, 'Fisio', 'Uno', ' Fisio.Uno@RehabElite.test')""", user);
            String patient = """
                    INSERT INTO patients (national_id, medical_record_number, first_name, last_name, birth_date, sex,
                                          email, occupation)
                    VALUES (?, ?, 'Rosa', 'Ortiz', DATE '1968-04-12', 'FEMALE', ?, ?)""";
            other.update(patient, "1710034065", "1710034065", "Rosa.Ortiz@Correo.EC ", "  Médica ");
            other.update(patient, "0926687856", "0926687856", null, "AMA  DE CASA");
            other.update(patient, "1713175071", "1713175071", null, "Diseñadora   gráfica");
            other.update(patient, "0102030400", "0102030400", null, "x".repeat(61));
            other.update(patient, "1104680135", "1104680135", null, null);

            configure(dataSource).load().migrate();

            assertThat(other.queryForMap("SELECT email, pending_email FROM users WHERE id = ?", user))
                    .containsEntry("email", "fisio.uno@rehabelite.test")
                    .containsEntry("pending_email", "nuevo@rehabelite.test");
            assertThat(other.queryForObject("SELECT email FROM staff_records WHERE user_id = ?", String.class, user))
                    .isEqualTo("fisio.uno@rehabelite.test");
            assertThat(other.queryForObject("SELECT email FROM patients WHERE national_id = '1710034065'",
                    String.class)).isEqualTo("rosa.ortiz@correo.ec");
            assertThat(other.queryForList("""
                    SELECT national_id || ':' || coalesce(occupation_code, '-') || ':' || coalesce(occupation_other, '-')
                           || ':' || coalesce(occupation, '-')
                    FROM patients ORDER BY national_id""", String.class))
                    .containsExactly("0102030400:OTHER:-:" + "x".repeat(61),
                            "0926687856:HOMEMAKER:-:AMA  DE CASA",
                            "1104680135:-:-:-",
                            "1710034065:HEALTH_PROFESSIONAL:-:  Médica ",
                            "1713175071:OTHER:Diseñadora gráfica:Diseñadora   gráfica");

            assertThatThrownBy(() -> other.update("UPDATE users SET email = 'Otro@rehabelite.test' WHERE id = ?",
                    user)).rootCause().hasMessageContaining("ck_users_email_normalized");
            assertThatThrownBy(() -> other.update("UPDATE patients SET email = ' a@b.ec' "
                    + "WHERE national_id = '1710034065'")).rootCause()
                    .hasMessageContaining("ck_patients_email_normalized");
            assertThatThrownBy(() -> other.update("UPDATE patients SET occupation_other = 'Chef' "
                    + "WHERE national_id = '0926687856'")).rootCause()
                    .hasMessageContaining("ck_patients_occupation_other");
        } finally {
            jdbc.execute("DROP DATABASE IF EXISTS " + database + " WITH (FORCE)");
        }
    }

    /**
     * MEJ-14: V22 stops on a database where two accounts would share an email once normalized. Nothing is merged or
     * changed, and the message names only the ids of the rows, never the emails.
     */
    @Test
    void v22StopsWhenTwoAccountsWouldShareAnEmailAndNamesOnlyTheirIds() {
        String database = "mej14_" + UUID.randomUUID().toString().replace("-", "");
        jdbc.execute("CREATE DATABASE " + database);
        try {
            String url = POSTGRES.getJdbcUrl().replaceFirst("/[^/?]+(\\?|$)", "/" + database + "$1");
            DriverManagerDataSource dataSource = new DriverManagerDataSource(url, POSTGRES.getUsername(),
                    POSTGRES.getPassword());
            JdbcTemplate other = new JdbcTemplate(dataSource);
            configure(dataSource).target("21").load().migrate();
            String account = """
                    INSERT INTO users (email, password_hash, full_name, role, email_verified_at)
                    VALUES (?, '$2a$10$hash', 'Cuenta Duplicada', 'PHYSIOTHERAPIST', now())
                    RETURNING id""";
            Long first = other.queryForObject(account, Long.class, "duplicada@rehabelite.test");
            Long second = other.queryForObject(account, Long.class, " Duplicada@RehabElite.test");

            assertThatThrownBy(() -> configure(dataSource).load().migrate())
                    .hasMessageContaining("V22 cannot normalize the emails")
                    .hasMessageContaining("users.email: ids " + first + ", " + second)
                    .satisfies(error -> assertThat(error.getMessage()).doesNotContainIgnoringCase("duplicada@"));

            assertThat(other.queryForObject("SELECT count(*) FROM flyway_schema_history WHERE version = '22'",
                    Integer.class)).isZero();
            assertThat(other.queryForList("SELECT email FROM users ORDER BY id", String.class))
                    .containsExactly("duplicada@rehabelite.test", " Duplicada@RehabElite.test");
        } finally {
            jdbc.execute("DROP DATABASE IF EXISTS " + database + " WITH (FORCE)");
        }
    }

    /**
     * MEJ-15: V23 on a database at V22. The existing patients keep their national ID and become NATIONAL_ID; a
     * patient has exactly one identification consistent with its type, the passport is unique per country and
     * number, and the sequence of the foreign medical record numbers starts at 1.
     */
    @Test
    void v23AddsThePassportAndKeepsTheExistingPatientsWithTheirNationalId() {
        String database = "mej15_" + UUID.randomUUID().toString().replace("-", "");
        jdbc.execute("CREATE DATABASE " + database);
        try {
            String url = POSTGRES.getJdbcUrl().replaceFirst("/[^/?]+(\\?|$)", "/" + database + "$1");
            DriverManagerDataSource dataSource = new DriverManagerDataSource(url, POSTGRES.getUsername(),
                    POSTGRES.getPassword());
            JdbcTemplate other = new JdbcTemplate(dataSource);
            configure(dataSource).target("22").load().migrate();
            other.update("""
                    INSERT INTO patients (national_id, medical_record_number, first_name, last_name, birth_date, sex)
                    VALUES ('1710034065', '1710034065', 'Rosa', 'Ortiz', DATE '1968-04-12', 'FEMALE')""");

            configure(dataSource).load().migrate();

            assertThat(other.queryForMap("""
                    SELECT identification_type, national_id, passport_country, passport_number, medical_record_number
                    FROM patients"""))
                    .containsEntry("identification_type", "NATIONAL_ID").containsEntry("national_id", "1710034065")
                    .containsEntry("passport_country", null).containsEntry("passport_number", null)
                    .containsEntry("medical_record_number", "1710034065");
            assertThat(other.queryForObject("SELECT nextval('patient_foreign_record_number_seq')", Long.class))
                    .isEqualTo(1L);

            String passport = """
                    INSERT INTO patients (identification_type, national_id, passport_country, passport_number,
                                          medical_record_number, first_name, last_name, birth_date, sex)
                    VALUES (?, ?, ?, ?, ?, 'Valentina', 'Restrepo', DATE '1991-08-21', 'FEMALE')""";
            other.update(passport, "PASSPORT", null, "COL", "AB123456", "EXT0000001");
            assertThatThrownBy(() -> other.update(passport, "PASSPORT", null, "COL", "AB123456", "EXT0000002"))
                    .rootCause().hasMessageContaining("uq_patients_passport");
            other.update(passport, "PASSPORT", null, "VEN", "AB123456", "EXT0000003");
            assertThatThrownBy(() -> other.update(passport, "PASSPORT", "0926687856", "PER", "CD123456",
                    "EXT0000004")).rootCause().hasMessageContaining("ck_patients_identification");
            assertThatThrownBy(() -> other.update(passport, "NATIONAL_ID", null, null, null, "EXT0000005"))
                    .rootCause().hasMessageContaining("ck_patients_identification");
            assertThatThrownBy(() -> other.update(passport, "PASSPORT", null, "col", "CD123456", "EXT0000006"))
                    .rootCause().hasMessageContaining("ck_patients_passport_country");
            assertThatThrownBy(() -> other.update(passport, "PASSPORT", null, "PER", "cd-1234", "EXT0000007"))
                    .rootCause().hasMessageContaining("ck_patients_passport_number");
            // PostgreSQL checks the constraints by name, so an unknown type already breaks ck_patients_identification
            assertThatThrownBy(() -> other.update(passport, "VISA", null, "PER", "CD123456", "EXT0000008"))
                    .rootCause().hasMessageContaining("ck_patients_identification");
            assertThat(other.queryForObject("""
                    SELECT pg_get_constraintdef(oid) FROM pg_constraint WHERE conname = 'ck_patients_identification_type'
                    """, String.class)).contains("NATIONAL_ID", "PASSPORT");
        } finally {
            jdbc.execute("DROP DATABASE IF EXISTS " + database + " WITH (FORCE)");
        }
    }

    /**
     * MEJ-16: V24 on a database at V23 with consents. The consents already recorded are kept as they were (D28); a
     * consent of the new channels names its request, only a paper signature has a reason, a patient has at most one
     * open request and its legal representative has every part with exactly one identification.
     */
    @Test
    void v24KeepsTheRecordedConsentsAndAddsTheRequestsAndTheRepresentative() {
        String database = "mej16_" + UUID.randomUUID().toString().replace("-", "");
        jdbc.execute("CREATE DATABASE " + database);
        try {
            String url = POSTGRES.getJdbcUrl().replaceFirst("/[^/?]+(\\?|$)", "/" + database + "$1");
            DriverManagerDataSource dataSource = new DriverManagerDataSource(url, POSTGRES.getUsername(),
                    POSTGRES.getPassword());
            JdbcTemplate other = new JdbcTemplate(dataSource);
            configure(dataSource).target("23").load().migrate();
            Long patient = other.queryForObject("""
                    INSERT INTO patients (national_id, medical_record_number, first_name, last_name, birth_date, sex)
                    VALUES ('1710034065', '1710034065', 'Rosa', 'Ortiz', DATE '1968-04-12', 'FEMALE')
                    RETURNING id""", Long.class);
            other.update("""
                    INSERT INTO patient_consents (patient_id, consent_type, text_version, channel, revoked_at,
                                                  revocation_channel)
                    VALUES (?, 'EMAIL_COMMUNICATIONS', '0.1-borrador', 'PORTAL', now(), 'PHYSICAL_SIGNATURE')""",
                    patient);
            other.update("""
                    INSERT INTO patient_consents (patient_id, consent_type, text_version, channel)
                    VALUES (?, 'DATA_PROCESSING', '0.1-borrador', 'PHYSICAL_SIGNATURE')""", patient);

            configure(dataSource).load().migrate();

            assertThat(other.queryForList("""
                    SELECT channel || ':' || given_by_representative || ':' || coalesce(exception_reason, '-')
                    FROM patient_consents ORDER BY id""", String.class))
                    .containsExactly("PORTAL:false:-", "PHYSICAL_SIGNATURE:false:-");

            String request = """
                    INSERT INTO consent_requests (patient_id, code_hash, code_salt, link_token_hash, code_expires_at,
                                                  link_expires_at)
                    VALUES (?, repeat('a', 64), repeat('b', 32), ?, now() + interval '10 minutes',
                            now() + interval '2 days') RETURNING id""";
            Long requestId = other.queryForObject(request, Long.class, patient, "c".repeat(64));
            assertThatThrownBy(() -> other.queryForObject(request, Long.class, patient, "d".repeat(64)))
                    .rootCause().hasMessageContaining("uq_consent_requests_open");
            other.update("UPDATE consent_requests SET closed_at = now() WHERE id = ?", requestId);
            other.queryForObject(request, Long.class, patient, "d".repeat(64));

            String consent = """
                    INSERT INTO patient_consents (patient_id, consent_type, text_version, channel, consent_request_id,
                                                  exception_reason)
                    VALUES (?, 'EMAIL_COMMUNICATIONS', '0.2', ?, ?, ?)""";
            assertThatThrownBy(() -> other.update(consent, patient, "EMAIL_CODE", null, null))
                    .rootCause().hasMessageContaining("ck_patient_consents_request");
            assertThatThrownBy(() -> other.update(consent, patient, "EMAIL_LINK", requestId, "Sin correo"))
                    .rootCause().hasMessageContaining("ck_patient_consents_exception_reason");
            assertThatThrownBy(() -> other.update(consent, patient, "SMS", requestId, null))
                    .rootCause().hasMessageContaining("ck_patient_consents_channel");

            assertThatThrownBy(() -> other.update("""
                    UPDATE patients SET representative_first_name = 'María', representative_last_name = 'Ortiz',
                    representative_relationship = 'MOTHER' WHERE id = ?""", patient))
                    .rootCause().hasMessageContaining("ck_patients_representative");
            other.update("""
                    UPDATE patients SET representative_first_name = 'María', representative_last_name = 'Ortiz',
                    representative_identification_type = 'NATIONAL_ID', representative_national_id = '0926687856',
                    representative_relationship = 'MOTHER' WHERE id = ?""", patient);
            assertThatThrownBy(() -> other.update(
                    "UPDATE patients SET representative_relationship = 'AUNT' WHERE id = ?", patient))
                    .rootCause().hasMessageContaining("ck_patients_representative_relationship");
            assertThat(other.queryForObject("""
                    SELECT pg_get_constraintdef(oid) FROM pg_constraint WHERE conname = 'ck_audit_logs_action'""",
                    String.class)).contains("CONSENT_CODE_SENT");
        } finally {
            jdbc.execute("DROP DATABASE IF EXISTS " + database + " WITH (FORCE)");
        }
    }

    /**
     * TEC-17: V14 on a database at V13 with appointments. The existing ones keep no reason (a cancellation of the
     * reception), and only a cancelled appointment can have one of the three reasons of the system.
     */
    @Test
    void v14AddsTheCancellationReasonToADatabaseWithAppointments() {
        String database = "tec17_" + UUID.randomUUID().toString().replace("-", "");
        jdbc.execute("CREATE DATABASE " + database);
        try {
            String url = POSTGRES.getJdbcUrl().replaceFirst("/[^/?]+(\\?|$)", "/" + database + "$1");
            DriverManagerDataSource dataSource = new DriverManagerDataSource(url, POSTGRES.getUsername(),
                    POSTGRES.getPassword());
            JdbcTemplate other = new JdbcTemplate(dataSource);
            configure(dataSource).target("13").load().migrate();
            Long physio = other.queryForObject("""
                    INSERT INTO users (email, password_hash, full_name, role, email_verified_at)
                    VALUES ('fisio@rehabelite.test', '$2a$10$hash', 'Fisio Uno', 'PHYSIOTHERAPIST', now())
                    RETURNING id""", Long.class);
            Long staff = other.queryForObject("""
                    INSERT INTO staff_records (user_id, first_name, last_name, email)
                    VALUES (?, 'Fisio', 'Uno', 'fisio@rehabelite.test') RETURNING id""", Long.class, physio);
            Long patient = other.queryForObject("""
                    INSERT INTO patients (national_id, medical_record_number, first_name, last_name, birth_date, sex,
                                          occupation, education_level, has_health_insurance)
                    VALUES ('1710034065', '1710034065', 'Rosa', 'Ortiz', DATE '1968-04-12', 'FEMALE', 'Contadora',
                            'Superior', true)
                    RETURNING id""", Long.class);
            String insert = """
                    INSERT INTO appointments (patient_id, staff_record_id, appointment_date, start_time, end_time,
                                              appointment_type, status)
                    VALUES (?, ?, CAST(? AS date), CAST(? AS time), CAST(? AS time), 'FOLLOW_UP', ?) RETURNING id""";
            // 2026-11-30 is a Monday
            Long cancelled = other.queryForObject(insert, Long.class, patient, staff, "2026-11-30", "08:00", "08:45",
                    "CANCELLED");
            Long scheduled = other.queryForObject(insert, Long.class, patient, staff, "2026-11-30", "09:00", "09:45",
                    "SCHEDULED");

            configure(dataSource).load().migrate();

            assertThat(other.queryForObject("SELECT count(*) FROM appointments WHERE cancellation_reason IS NULL",
                    Integer.class)).isEqualTo(2);
            other.update("UPDATE appointments SET cancellation_reason = 'PATIENT_BLOCKED' WHERE id = ?", cancelled);
            assertThatThrownBy(() -> other.update(
                    "UPDATE appointments SET cancellation_reason = 'CONSENT_REVOKED' WHERE id = ?", scheduled))
                    .rootCause().hasMessageContaining("ck_appointments_cancellation_reason_status");
            assertThatThrownBy(() -> other.update(
                    "UPDATE appointments SET cancellation_reason = 'RECEPTION' WHERE id = ?", cancelled))
                    .rootCause().hasMessageContaining("ck_appointments_cancellation_reason");
        } finally {
            jdbc.execute("DROP DATABASE IF EXISTS " + database + " WITH (FORCE)");
        }
    }

    /** MEJ-07: the patient's overlap constraint holds across physiotherapists. */
    @Test
    void v12NeverOverlapsTwoAppointmentsOfAPatient() {
        Long patient = TestPatients.insert(jdbc, "Paciente", "De Agenda");
        Long first = TestStaff.insertPhysiotherapist(jdbc);
        Long second = TestStaff.insertPhysiotherapist(jdbc);
        String insert = """
                INSERT INTO appointments (patient_id, staff_record_id, appointment_date, start_time, end_time,
                                          appointment_type)
                VALUES (?, ?, DATE '2027-01-04', CAST(? AS time), CAST(? AS time), 'FOLLOW_UP')""";
        jdbc.update(insert, patient, first, "10:00", "10:45");
        assertThatThrownBy(() -> jdbc.update(insert, patient, second, "10:30", "11:15"))
                .rootCause().hasMessageContaining("ex_appointments_patient_overlap");
    }

    /** MEJ-06: one open consent per patient and type; a closed request has its response and its closing date. */
    @Test
    void v10KeepsOneOpenConsentPerTypeAndClosesRequestsWithAResponse() {
        Long patient = TestPatients.insertWithoutConsent(jdbc, "Paciente", "De Restricciones");
        String consent = """
                INSERT INTO patient_consents (patient_id, consent_type, text_version, channel)
                VALUES (?, 'EMAIL_COMMUNICATIONS', '1', 'PORTAL')""";
        jdbc.update(consent, patient);
        assertThatThrownBy(() -> jdbc.update(consent, patient))
                .rootCause().hasMessageContaining("uq_patient_consents_current");
        jdbc.update("UPDATE patient_consents SET revoked_at = now(), revocation_channel = 'PORTAL' "
                + "WHERE patient_id = ?", patient);
        jdbc.update(consent, patient);

        assertThatThrownBy(() -> jdbc.update("""
                INSERT INTO data_subject_requests (patient_id, request_type, received_on, status)
                VALUES (?, 'ACCESS', CURRENT_DATE, 'RESOLVED')""", patient))
                .rootCause().hasMessageContaining("ck_data_subject_requests_closing");
        assertThatThrownBy(() -> jdbc.update("""
                INSERT INTO data_subject_requests (patient_id, request_type, received_on)
                VALUES (?, 'DELETE', CURRENT_DATE)""", patient))
                .rootCause().hasMessageContaining("ck_data_subject_requests_type");
    }

    private Long insertAccount(String role) {
        return jdbc.queryForObject("INSERT INTO users (email, full_name, role) VALUES (?, 'Cuenta', ?) RETURNING id",
                Long.class, "cuenta-" + UUID.randomUUID() + "@rehabelite.test", role);
    }

    /** MEJ-01: a pending account has no password; a token stores only its 64-character hash, once. */
    @Test
    void v5AllowsAccountsWithoutPasswordAndStoresTokenHashesOnce() {
        Long userId = jdbc.queryForObject("""
                INSERT INTO users (email, full_name, role) VALUES (?, 'Pendiente', 'PATIENT') RETURNING id""",
                Long.class, "pendiente-" + UUID.randomUUID() + "@rehabelite.test");
        String hash = "a".repeat(63) + "b";
        jdbc.update("""
                INSERT INTO account_tokens (user_id, purpose, token_hash, expires_at)
                VALUES (?, 'ACTIVATION', ?, now() + interval '48 hours')""", userId, hash);

        assertThatThrownBy(() -> jdbc.update("""
                INSERT INTO account_tokens (user_id, purpose, token_hash, expires_at)
                VALUES (?, 'PASSWORD_RESET', ?, now())""", userId, hash))
                .rootCause().hasMessageContaining("uq_account_tokens_token_hash");
        assertThatThrownBy(() -> jdbc.update("""
                INSERT INTO account_tokens (user_id, purpose, token_hash, expires_at)
                VALUES (?, 'LOGIN', ?, now())""", userId, "c".repeat(64)))
                .rootCause().hasMessageContaining("ck_account_tokens_purpose");
    }

    /** HU-15: V4 adds EXPORT; the constraint allows exactly the values of AuditAction, and nothing else. */
    @Test
    void v4AllowsTheExportActionAndTheConstraintMatchesTheEnum() {
        jdbc.update("INSERT INTO audit_logs (action, entity_type) VALUES ('EXPORT', 'Report')");

        assertThatThrownBy(() -> jdbc.update("INSERT INTO audit_logs (action, entity_type) VALUES ('PRINT', 'Report')"))
                .rootCause().hasMessageContaining("ck_audit_logs_action");
        String constraint = jdbc.queryForObject("""
                SELECT pg_get_constraintdef(oid) FROM pg_constraint WHERE conname = 'ck_audit_logs_action'""",
                String.class);
        for (AuditAction action : AuditAction.values()) {
            assertThat(constraint).contains("'" + action.name() + "'");
        }
        assertThat(constraint.split("'::character varying").length - 1).isEqualTo(AuditAction.values().length);
    }

    @Test
    void auditLogsAreAppendOnly() {
        jdbc.update("INSERT INTO audit_logs (action, entity_type) VALUES ('LOGIN', 'users')");

        assertThatThrownBy(() -> jdbc.update("UPDATE audit_logs SET entity_type = 'other'"))
                .rootCause().hasMessageContaining("append-only");
        assertThatThrownBy(() -> jdbc.update("DELETE FROM audit_logs"))
                .rootCause().hasMessageContaining("append-only");
    }

}
