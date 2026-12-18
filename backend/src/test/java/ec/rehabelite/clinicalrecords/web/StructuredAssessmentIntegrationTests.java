package ec.rehabelite.clinicalrecords.web;

import static org.assertj.core.api.Assertions.assertThat;
import static org.hamcrest.Matchers.contains;
import static org.hamcrest.Matchers.hasItem;
import static org.hamcrest.Matchers.startsWith;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.put;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.header;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import com.jayway.jsonpath.JsonPath;
import ec.rehabelite.AbstractIntegrationTest;
import ec.rehabelite.TestClinicalRecords;
import ec.rehabelite.TestPatients;
import ec.rehabelite.TestSessions;
import ec.rehabelite.TestStaff;
import ec.rehabelite.TestTreatments;
import ec.rehabelite.TestUnique;
import ec.rehabelite.auth.Role;
import ec.rehabelite.auth.application.JwtTokenService;
import ec.rehabelite.auth.domain.User;
import ec.rehabelite.auth.domain.UserRepository;
import ec.rehabelite.clinicalrecords.Contraindication;
import ec.rehabelite.clinicalrecords.PatientContraindications;
import ec.rehabelite.shared.domain.ClinicCalendar;
import jakarta.persistence.EntityManagerFactory;
import java.time.Clock;
import java.time.DayOfWeek;
import java.time.Instant;
import java.time.LocalDate;
import java.time.temporal.TemporalAdjusters;
import java.util.List;
import java.util.UUID;
import org.hibernate.SessionFactory;
import org.hibernate.stat.Statistics;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.webmvc.test.autoconfigure.AutoConfigureMockMvc;
import org.springframework.http.HttpHeaders;
import org.springframework.http.MediaType;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.test.web.servlet.ResultActions;
import org.springframework.test.web.servlet.request.MockHttpServletRequestBuilder;

/**
 * MEJ-08: the structured physiotherapy assessment. A minimal clinical record, the header and its alerts, each tab
 * (history, anamnesis, flags, physical examination and scales with their calculations, plan, SMART goals and the
 * consent of an invasive procedure), the read-only rules, the permissions, the encryption of the new free text, the
 * versions, the audit, the export and the fixed number of statements of the read.
 */
@AutoConfigureMockMvc
class StructuredAssessmentIntegrationTests extends AbstractIntegrationTest {

    private static final String MINIMAL_RECORD = """
            {"treatment":{"diagnosisCode":"M54.5","chiefComplaint":"Dolor lumbar al levantar peso",
             "referringPhysician":"Dr. Carlos Andrade","severity":"MODERATE","initialPainScore":7,
             "plannedSessions":10}}""";

    private static final String BACKGROUND = """
            {"physicalActivity":"OCCASIONAL","smoking":"NEVER","sleepQuality":"FAIR","workDemand":"HEAVY",
             "hasAllergies":true,"allergyDetails":"Alergia sintética Omega","pacemaker":true,"pregnancy":false,
             "metalImplants":false,"activeCancer":false,"impairedSensation":null,"note":"Nota sintética Kappa",
             "conditions":[{"kind":"PERSONAL","condition":"HYPERTENSION"},
                           {"kind":"FAMILY","condition":"OTHER","otherText":"Condición sintética Zeta"}],
             "surgeries":[{"description":"Cirugía sintética Lambda","year":2015}],
             "medications":[{"name":"Medicamento sintético Sigma","dosage":"1 al día"}]}""";

    @Autowired
    private MockMvc mockMvc;

    @Autowired
    private UserRepository userRepository;

    @Autowired
    private JwtTokenService tokenService;

    @Autowired
    private JdbcTemplate jdbc;

    @Autowired
    private PatientContraindications patientContraindications;

    @Autowired
    private EntityManagerFactory entityManagerFactory;

    private User physio;
    private Long patientId;
    private Long treatmentId;

    @BeforeEach
    void setUp() throws Exception {
        physio = createUser(Role.PHYSIOTHERAPIST, "Fisio Valoración");
        patientId = TestPatients.insert(jdbc, "Rosa", "Valoración " + TestUnique.letters(8));
        perform(physio, post("/api/patients/{id}/clinical-record", patientId).contentType(MediaType.APPLICATION_JSON)
                .content(MINIMAL_RECORD)).andExpect(status().isCreated());
        TestClinicalRecords.assessAsBefore(jdbc, patientId, MINIMAL_RECORD);
        treatmentId = jdbc.queryForObject("""
                SELECT t.id FROM treatments t JOIN clinical_records r ON r.id = t.clinical_record_id
                WHERE r.patient_id = ?""", Long.class, patientId);
    }

    @Test
    void aMinimalRecordOpensAnEmptyAssessmentWithItsHeader() throws Exception {
        perform(physio, get("/api/treatments/{id}/assessment", treatmentId))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.header.patientId").value(patientId))
                .andExpect(jsonPath("$.header.firstName").value("Rosa"))
                .andExpect(jsonPath("$.header.age").isNumber())
                .andExpect(jsonPath("$.header.diagnosisCode").value("M54.5"))
                .andExpect(jsonPath("$.header.chiefComplaint").value("Dolor lumbar al levantar peso"))
                .andExpect(jsonPath("$.header.initialPainScore").value(7))
                .andExpect(jsonPath("$.header.currentPainScore").value(7))
                .andExpect(jsonPath("$.header.responsibleName").value("Fisio Valoración"))
                .andExpect(jsonPath("$.header.alerts.medicalReferralSuggested").value(false))
                .andExpect(jsonPath("$.header.alerts.redFlags.length()").value(0))
                .andExpect(jsonPath("$.editBlocked").doesNotExist())
                .andExpect(jsonPath("$.background").doesNotExist())
                .andExpect(jsonPath("$.anamnesis.chiefComplaint").value("Dolor lumbar al levantar peso"))
                .andExpect(jsonPath("$.initialAssessment").doesNotExist())
                .andExpect(jsonPath("$.plan.plannedSessions").value(10))
                .andExpect(jsonPath("$.legacyNotes.length()").value(0));
        // The legacy free text stays empty (null) in the new record
        assertThat(jdbc.queryForObject("SELECT habits IS NULL AND goal IS NULL FROM clinical_records r "
                + "JOIN treatments t ON t.clinical_record_id = r.id WHERE t.id = ?", Boolean.class, treatmentId))
                .isTrue();
        assertThat(audits("READ", "Treatment", treatmentId)).isEqualTo(1);
    }

    @Test
    void aRecordFromBeforeKeepsItsFreeTextAsNotesOfThePreviousRecord() throws Exception {
        Long legacy = TestTreatments.insertActive(jdbc);
        TestSessions.insert(jdbc, legacy, physio.getId(), 1, LocalDate.now().minusDays(2), "09:00", 4, "COMPLETED");

        perform(physio, get("/api/treatments/{id}/assessment", legacy))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.header.currentPainScore").value(4))
                .andExpect(jsonPath("$.legacyNotes[?(@.label == 'Hábitos')].value").value(contains("No fuma")))
                .andExpect(jsonPath("$.legacyNotes[?(@.label == 'Enfermedad actual')].value")
                        .value(contains("Tres semanas")))
                .andExpect(jsonPath("$.legacyNotes[?(@.label == 'Objetivo')].value")
                        .value(contains("Reducir el dolor")));
    }

    @Test
    void theHistoryIsSavedEncryptedVersionedAndShownInTheAlerts() throws Exception {
        putBackground(BACKGROUND).andExpect(status().isOk())
                .andExpect(jsonPath("$.allergyDetails").value("Alergia sintética Omega"))
                .andExpect(jsonPath("$.conditions.length()").value(2))
                .andExpect(jsonPath("$.surgeries[0].year").value(2015));
        Long backgroundId = jdbc.queryForObject("""
                SELECT b.id FROM clinical_backgrounds b JOIN clinical_records r ON r.id = b.clinical_record_id
                WHERE r.patient_id = ?""", Long.class, patientId);
        assertThat(audits("CREATE", "ClinicalBackground", backgroundId)).isEqualTo(1);
        // The same data changes and audits nothing; a change is an UPDATE with a new version
        putBackground(BACKGROUND).andExpect(status().isOk());
        assertThat(audits("UPDATE", "ClinicalBackground", backgroundId)).isZero();
        putBackground(BACKGROUND.replace("\"FAIR\"", "\"GOOD\"")).andExpect(status().isOk());
        assertThat(audits("UPDATE", "ClinicalBackground", backgroundId)).isEqualTo(1);
        assertThat(jdbc.queryForObject("SELECT count(*) FROM clinical_backgrounds_aud WHERE id = ?", Integer.class,
                backgroundId)).isEqualTo(2);

        // The free text is never stored in plain text, also in the versions
        for (String sql : List.of("SELECT allergy_details FROM clinical_backgrounds WHERE id = ?",
                "SELECT note FROM clinical_backgrounds_aud WHERE id = ? LIMIT 1",
                "SELECT s.description FROM clinical_background_surgeries s WHERE s.background_id = ?",
                "SELECT m.name FROM clinical_background_medications m WHERE m.background_id = ?",
                "SELECT c.other_text FROM clinical_background_conditions c WHERE c.background_id = ? "
                        + "AND c.other_text IS NOT NULL")) {
            assertThat(jdbc.queryForObject(sql, String.class, backgroundId)).startsWith("enc:v1:");
        }

        perform(physio, get("/api/treatments/{id}/assessment", treatmentId))
                .andExpect(jsonPath("$.header.alerts.hasAllergies").value(true))
                .andExpect(jsonPath("$.header.alerts.allergyDetails").value("Alergia sintética Omega"))
                .andExpect(jsonPath("$.header.alerts.contraindications[*].code").value(contains("PACEMAKER")))
                .andExpect(jsonPath("$.background.workDemand").value("HEAVY"));
        assertThat(patientContraindications.of(patientId).orElseThrow().contraindications())
                .containsExactly(Contraindication.PACEMAKER);
    }

    /** MEJ-18 (D48): the three new contraindications, null ("not asked") until answered. */
    @Test
    void theNewContraindicationsAreAnsweredAndWarnedAbout() throws Exception {
        putBackground(BACKGROUND).andExpect(status().isOk())
                .andExpect(jsonPath("$.anticoagulation").doesNotExist())
                .andExpect(jsonPath("$.epilepsy").doesNotExist());
        putBackground(BACKGROUND.replace("\"note\"",
                "\"anticoagulation\":true,\"deepVeinThrombosis\":false,\"epilepsy\":true,\"note\""))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.anticoagulation").value(true))
                .andExpect(jsonPath("$.deepVeinThrombosis").value(false))
                .andExpect(jsonPath("$.epilepsy").value(true));
        Long backgroundId = jdbc.queryForObject("""
                SELECT b.id FROM clinical_backgrounds b JOIN clinical_records r ON r.id = b.clinical_record_id
                WHERE r.patient_id = ?""", Long.class, patientId);
        assertThat(audits("UPDATE", "ClinicalBackground", backgroundId)).isEqualTo(1);
        assertThat(jdbc.queryForObject("SELECT epilepsy FROM clinical_backgrounds_aud WHERE id = ? ORDER BY rev DESC "
                + "LIMIT 1", Boolean.class, backgroundId)).isTrue();

        perform(physio, get("/api/treatments/{id}/assessment", treatmentId))
                .andExpect(jsonPath("$.header.alerts.contraindications[*].code")
                        .value(contains("PACEMAKER", "ANTICOAGULATION", "EPILEPSY")));
        assertThat(patientContraindications.of(patientId).orElseThrow().contraindications())
                .containsExactlyInAnyOrder(Contraindication.PACEMAKER, Contraindication.ANTICOAGULATION,
                        Contraindication.EPILEPSY);
    }

    @Test
    void theHistoryNeedsTheTextOfOtherAndAKnownPatient() throws Exception {
        putBackground("""
                {"conditions":[{"kind":"PERSONAL","condition":"OTHER"}]}""")
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.detail").value("Escriba cuál es la otra condición."));
        putBackground("""
                {"conditions":[{"kind":"PERSONAL","condition":"DIABETES"},{"kind":"PERSONAL","condition":"DIABETES"}]}""")
                .andExpect(status().isBadRequest());
        putBackground("{\"physicalActivity\":\"FLYING\"}").andExpect(status().isBadRequest());
        perform(physio, put("/api/patients/{id}/clinical-record/background", 999_999_999L)
                .contentType(MediaType.APPLICATION_JSON).content("{}"))
                .andExpect(status().isNotFound());
    }

    @Test
    void theAnamnesisAndTheRedFlagsSuggestAMedicalReferral() throws Exception {
        perform(physio, put("/api/treatments/{id}/anamnesis", treatmentId).contentType(MediaType.APPLICATION_JSON)
                .content("""
                        {"chiefComplaint":"Dolor lumbar irradiado","onsetValue":3,"onsetUnit":"WEEKS",
                         "mechanism":"OVERUSE","course":"WORSENING","irritability":"HIGH",
                         "factors":[{"factor":"SITTING"},{"factor":"OTHER_RELIEVING","otherText":"Factor sintético"},
                                    {"factor":"WAKES_AT_NIGHT"}],
                         "expectations":"Expectativa sintética Delta"}"""))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.chiefComplaint").value("Dolor lumbar irradiado"))
                .andExpect(jsonPath("$.factors[*].factor").value(contains("SITTING", "OTHER_RELIEVING",
                        "WAKES_AT_NIGHT")));
        Long anamnesisId = jdbc.queryForObject("SELECT id FROM treatment_anamneses WHERE treatment_id = ?",
                Long.class, treatmentId);
        assertThat(audits("CREATE", "Anamnesis", anamnesisId)).isEqualTo(1);
        assertThat(audits("UPDATE", "Treatment", treatmentId)).isEqualTo(1);
        assertThat(jdbc.queryForObject("SELECT expectations FROM treatment_anamneses WHERE id = ?", String.class,
                anamnesisId)).startsWith("enc:v1:");

        perform(physio, put("/api/treatments/{id}/anamnesis", treatmentId).contentType(MediaType.APPLICATION_JSON)
                .content("{\"chiefComplaint\":\"Dolor\",\"onsetValue\":3}"))
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.detail").value("Indique el tiempo de evolución con su número y su unidad."));

        perform(physio, put("/api/treatments/{id}/flags", treatmentId).contentType(MediaType.APPLICATION_JSON)
                .content("""
                        {"flags":[{"flag":"FEVER","positive":false},{"flag":"SADDLE_ANESTHESIA","positive":true},
                                  {"flag":"FEAR_AVOIDANCE","positive":true}]}"""))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.length()").value(3));
        assertThat(audits("UPDATE", "Anamnesis", anamnesisId)).isEqualTo(1);

        perform(physio, get("/api/treatments/{id}/assessment", treatmentId))
                .andExpect(jsonPath("$.header.alerts.medicalReferralSuggested").value(true))
                .andExpect(jsonPath("$.header.alerts.redFlags[*].label").value(contains("Anestesia en silla de montar")))
                .andExpect(jsonPath("$.flags[?(@.flag == 'FEAR_AVOIDANCE')].group").value(contains("YELLOW")))
                .andExpect(jsonPath("$.anamnesis.onsetUnit").value("WEEKS"));
    }

    @Test
    void theExaminationCalculatesTheRangeAndReadsTheScales() throws Exception {
        String today = ClinicCalendar.today(Clock.systemUTC()).toString();
        putExamination("""
                {"assessedOn":"%s","findings":["TENDERNESS","FORWARD_HEAD","TENDERNESS"],
                 "postureNote":"Postura sintética Theta","palpationNote":null,
                 "rom":[{"movement":"SHOULDER_FLEXION","side":"RIGHT","activeDegrees":150,"passiveDegrees":170},
                        {"movement":"KNEE_EXTENSION","side":"LEFT","activeDegrees":-10},
                        {"movement":"TRUNK_FLEXION","side":"NONE","activeDegrees":30}],
                 "strength":[{"muscleGroup":"KNEE_EXTENSORS","side":"LEFT","grade":4}],
                 "specialTests":[{"test":"LASEGUE","side":"RIGHT","result":"POSITIVE"},
                                 {"test":"PRONE_INSTABILITY","side":"NONE","result":"NOT_PERFORMED"}],
                 "scales":[{"scale":"QUICK_DASH","scoredOn":"%s","score":40},
                           {"scale":"OSWESTRY","scoredOn":"%s","score":32}]}""".formatted(today, today, today))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.findings").value(contains("FORWARD_HEAD", "TENDERNESS")))
                .andExpect(jsonPath("$.rom[0].normalDegrees").value(180))
                .andExpect(jsonPath("$.rom[0].active.percent").value(83))
                .andExpect(jsonPath("$.rom[0].active.grade").value("MILD"))
                .andExpect(jsonPath("$.rom[0].passive.percent").value(94))
                .andExpect(jsonPath("$.rom[0].passive.grade").value("NORMAL"))
                .andExpect(jsonPath("$.rom[1].active.percent").doesNotExist())
                .andExpect(jsonPath("$.rom[1].active.label").value("Déficit de 10°"))
                .andExpect(jsonPath("$.rom[1].passive").doesNotExist())
                .andExpect(jsonPath("$.rom[2].active.grade").value("SEVERE"))
                .andExpect(jsonPath("$.scales[0].scale").value("OSWESTRY"))
                .andExpect(jsonPath("$.scales[0].band.label").value("Discapacidad moderada"))
                .andExpect(jsonPath("$.scales[1].scale").value("QUICK_DASH"))
                .andExpect(jsonPath("$.scales[1].band").doesNotExist())
                .andExpect(jsonPath("$.scales[1].minimalImportantChange").value(8))
                .andExpect(jsonPath("$.scales[1].change").doesNotExist());
        Long assessmentId = jdbc.queryForObject(
                "SELECT id FROM assessments WHERE treatment_id = ? AND kind = 'INITIAL'", Long.class, treatmentId);
        assertThat(audits("CREATE", "Assessment", assessmentId)).isEqualTo(1);
        assertThat(jdbc.queryForObject("SELECT posture_note FROM assessments WHERE id = ?", String.class,
                assessmentId)).startsWith("enc:v1:");
        assertThat(jdbc.queryForObject("SELECT count(*) FROM assessment_rom_measurements_aud a "
                + "WHERE a.assessment_id = ?", Integer.class, assessmentId)).isEqualTo(3);

        // A second save of the initial assessment updates it; there is never a second INITIAL
        putExamination("{\"assessedOn\":\"%s\"}".formatted(today)).andExpect(status().isOk());
        assertThat(jdbc.queryForObject("SELECT count(*) FROM assessments WHERE treatment_id = ?", Integer.class,
                treatmentId)).isEqualTo(1);
        assertThat(audits("UPDATE", "Assessment", assessmentId)).isEqualTo(1);
    }

    @Test
    void theExaminationChecksSidesRangesAndDates() throws Exception {
        String today = ClinicCalendar.today(Clock.systemUTC()).toString();
        putExamination("""
                {"assessedOn":"%s","rom":[{"movement":"SHOULDER_FLEXION","side":"NONE","activeDegrees":90}]}"""
                .formatted(today)).andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.detail").value("Indique el lado (izquierdo o derecho) de Hombro · Flexión."));
        putExamination("""
                {"assessedOn":"%s","rom":[{"movement":"TRUNK_FLEXION","side":"LEFT","activeDegrees":40}]}"""
                .formatted(today)).andExpect(status().isBadRequest());
        putExamination("""
                {"assessedOn":"%s","rom":[{"movement":"KNEE_FLEXION","side":"LEFT"}]}"""
                .formatted(today)).andExpect(status().isBadRequest());
        putExamination("""
                {"assessedOn":"%s","strength":[{"muscleGroup":"GRIP","side":"LEFT","grade":6}]}"""
                .formatted(today)).andExpect(status().isBadRequest());
        putExamination("""
                {"assessedOn":"%s","scales":[{"scale":"NDI","scoredOn":"%s","score":51}]}"""
                .formatted(today, today)).andExpect(status().isBadRequest());
        putExamination("{\"assessedOn\":\"%s\"}".formatted(LocalDate.now().plusDays(3)))
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.detail").value("La fecha no puede ser posterior a hoy."));
        assertThat(jdbc.queryForObject("SELECT count(*) FROM assessments WHERE treatment_id = ?", Integer.class,
                treatmentId)).isZero();
    }

    @Test
    void thePlanGoalsAndProcedureConsentsAreSavedAndAudited() throws Exception {
        perform(physio, put("/api/treatments/{id}/plan", treatmentId).contentType(MediaType.APPLICATION_JSON)
                .content("""
                        {"diagnosisCode":"M54.5","severity":"MODERATE","plannedSessions":15,"frequencyPerWeek":3,
                         "icfItems":["d450","b280"],"icfNote":"Nota CIF sintética","interventions":["TENS","DRY_NEEDLING","TENS"]}"""))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.plannedSessions").value(15))
                .andExpect(jsonPath("$.icfItems").value(contains("b280", "d450")))
                .andExpect(jsonPath("$.interventions").value(contains("TENS", "DRY_NEEDLING")));
        assertThat(jdbc.queryForObject("SELECT planned_sessions FROM treatments WHERE id = ?", Integer.class,
                treatmentId)).isEqualTo(15);
        assertThat(audits("UPDATE", "Treatment", treatmentId)).isEqualTo(1);
        perform(physio, put("/api/treatments/{id}/plan", treatmentId).contentType(MediaType.APPLICATION_JSON)
                .content("{\"diagnosisCode\":\"M54.5\",\"severity\":\"MODERATE\",\"plannedSessions\":15,\"icfItems\":[\"x999\"]}"))
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.detail").value("Un código CIF no está en el catálogo."));

        String goal = perform(physio, post("/api/treatments/{id}/goals", treatmentId)
                .contentType(MediaType.APPLICATION_JSON).content("""
                        {"term":"SHORT","template":"REDUCE_PAIN","targetValue":3,"targetWeeks":4}"""))
                .andExpect(status().isCreated())
                .andExpect(jsonPath("$.metric").value("PAIN_SCORE"))
                .andExpect(jsonPath("$.status").value("IN_PROGRESS"))
                .andReturn().getResponse().getContentAsString();
        Long goalId = ((Number) JsonPath.read(goal, "$.id")).longValue();
        perform(physio, put("/api/treatments/{id}/goals/{goalId}", treatmentId, goalId)
                .contentType(MediaType.APPLICATION_JSON).content("""
                        {"term":"SHORT","template":"REDUCE_PAIN","targetValue":3,"targetWeeks":4,
                         "status":"ACHIEVED"}"""))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.status").value("ACHIEVED"))
                .andExpect(jsonPath("$.achievedOn").value(ClinicCalendar.today(Clock.systemUTC()).toString()));
        assertThat(audits("CREATE", "TreatmentGoal", goalId)).isEqualTo(1);
        assertThat(audits("UPDATE", "TreatmentGoal", goalId)).isEqualTo(1);
        perform(physio, post("/api/treatments/{id}/goals", treatmentId).contentType(MediaType.APPLICATION_JSON)
                .content("{\"term\":\"LONG\",\"metric\":\"SCALE_SCORE\",\"description\":\"Mejorar la función\","
                        + "\"metricReference\":\"LEFS\",\"targetValue\":95,\"targetWeeks\":8}"))
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.detail").value("El puntaje meta debe estar dentro del rango de la escala."));
        perform(physio, post("/api/treatments/{id}/goals", treatmentId).contentType(MediaType.APPLICATION_JSON)
                .content("{\"term\":\"LONG\",\"metric\":\"OTHER\",\"targetWeeks\":8}"))
                .andExpect(status().isBadRequest());

        String today = ClinicCalendar.today(Clock.systemUTC()).toString();
        perform(physio, post("/api/treatments/{id}/procedure-consents", treatmentId)
                .contentType(MediaType.APPLICATION_JSON)
                .content("{\"intervention\":\"DRY_NEEDLING\",\"consentedOn\":\"%s\"}".formatted(today)))
                .andExpect(status().isCreated())
                .andExpect(jsonPath("$.intervention").value("DRY_NEEDLING"));
        perform(physio, post("/api/treatments/{id}/procedure-consents", treatmentId)
                .contentType(MediaType.APPLICATION_JSON)
                .content("{\"intervention\":\"DRY_NEEDLING\",\"consentedOn\":\"%s\"}".formatted(today)))
                .andExpect(status().isUnprocessableContent());
        perform(physio, post("/api/treatments/{id}/procedure-consents", treatmentId)
                .contentType(MediaType.APPLICATION_JSON)
                .content("{\"intervention\":\"MANUAL_THERAPY\",\"consentedOn\":\"%s\"}".formatted(today)))
                .andExpect(status().isBadRequest());

        perform(physio, get("/api/treatments/{id}/assessment", treatmentId))
                .andExpect(jsonPath("$.plan.frequencyPerWeek").value(3))
                .andExpect(jsonPath("$.goals.length()").value(1))
                .andExpect(jsonPath("$.procedureConsents[0].recordedByName").value("Fisio Valoración"));
    }

    @Test
    void anInactiveTreatmentOrAPatientWithoutConsentIsReadOnly() throws Exception {
        jdbc.update("UPDATE treatments SET status = 'COMPLETED' WHERE id = ?", treatmentId);
        perform(physio, get("/api/treatments/{id}/assessment", treatmentId))
                .andExpect(jsonPath("$.editBlocked").value("Solo se edita la valoración de un tratamiento activo o en valoración."));
        perform(physio, put("/api/treatments/{id}/flags", treatmentId).contentType(MediaType.APPLICATION_JSON)
                .content("{\"flags\":[]}"))
                .andExpect(status().isUnprocessableContent())
                .andExpect(jsonPath("$.detail").value("Solo se edita la valoración de un tratamiento activo o en valoración."));

        jdbc.update("UPDATE treatments SET status = 'ACTIVE' WHERE id = ?", treatmentId);
        jdbc.update("UPDATE patient_consents SET revoked_at = now(), revocation_channel = 'PHYSICAL_SIGNATURE' "
                + "WHERE patient_id = ? AND revoked_at IS NULL", patientId);
        perform(physio, get("/api/treatments/{id}/assessment", treatmentId))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.editBlocked").value(startsWith("El paciente no tiene un consentimiento vigente")));
        putBackground("{}").andExpect(status().isUnprocessableContent());
    }

    @Test
    void onlyThePhysiotherapistReachesTheAssessmentAndItsCatalogs() throws Exception {
        for (Role role : List.of(Role.ADMINISTRATOR, Role.OPERATIONS_DIRECTOR, Role.PATIENT)) {
            User user = createUser(role, "Sin Acceso");
            perform(user, get("/api/treatments/{id}/assessment", treatmentId)).andExpect(status().isForbidden());
            perform(user, get("/api/clinical-catalogs")).andExpect(status().isForbidden());
            perform(user, put("/api/patients/{id}/clinical-record/background", patientId)
                    .contentType(MediaType.APPLICATION_JSON).content("{}")).andExpect(status().isForbidden());
            assertThat(jdbc.queryForObject("SELECT count(*) FROM audit_logs WHERE user_id = ? "
                    + "AND action = 'ACCESS_DENIED'", Integer.class, user.getId())).isEqualTo(3);
        }
        perform(physio, get("/api/treatments/{id}/assessment", 999_999_999L)).andExpect(status().isNotFound());
    }

    @Test
    void theCatalogsCarryTheReferenceValuesWithoutTheQuestionnaires() throws Exception {
        perform(physio, get("/api/clinical-catalogs"))
                .andExpect(status().isOk())
                .andExpect(header().string(HttpHeaders.CACHE_CONTROL, startsWith("max-age=3600")))
                .andExpect(jsonPath("$.movements[?(@.code == 'SHOULDER_FLEXION')].normalDegrees").value(contains(180)))
                .andExpect(jsonPath("$.movements[?(@.code == 'TRUNK_FLEXION')].sided").value(contains(false)))
                .andExpect(jsonPath("$.scales[?(@.code == 'QUICK_DASH')].bands[*]").isEmpty())
                .andExpect(jsonPath("$.scales[?(@.code == 'QUICK_DASH')].minimalImportantChange").value(contains(8)))
                .andExpect(jsonPath("$.scales[?(@.code == 'LEFS')].minimalImportantChange").value(contains(9)))
                .andExpect(jsonPath("$.scales[?(@.code == 'OSWESTRY')].bands[0].label")
                        .value(contains("Discapacidad mínima")))
                .andExpect(jsonPath("$.icfItems[*].code").value(hasItem("b280")))
                .andExpect(jsonPath("$.interventions[?(@.code == 'TENS')].equipmentType")
                        .value(contains("ELECTROTHERAPY")))
                .andExpect(jsonPath("$.interventions[?(@.code == 'DRY_NEEDLING')].invasive").value(contains(true)))
                .andExpect(jsonPath("$.flags[?(@.code == 'WORK_CONFLICT')].group").value(contains("YELLOW")));
        assertThat(jdbc.queryForObject("SELECT count(*) FROM audit_logs WHERE user_id = ?", Integer.class,
                physio.getId())).isEqualTo(2);
    }

    @Test
    void theExportOfTheRecordHasTheAssessmentAndMarksTheYellowFlags() throws Exception {
        putBackground(BACKGROUND).andExpect(status().isOk());
        perform(physio, put("/api/treatments/{id}/flags", treatmentId).contentType(MediaType.APPLICATION_JSON)
                .content("{\"flags\":[{\"flag\":\"FEVER\",\"positive\":false},"
                        + "{\"flag\":\"CATASTROPHIZING\",\"positive\":true}]}"))
                .andExpect(status().isOk());

        perform(physio, get("/api/patients/{id}/clinical-record/export.json", patientId))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.clinicalRecord.background[0].title").value("Antecedentes"))
                .andExpect(jsonPath("$.clinicalRecord.background[0].entries[?(@.label == 'Contraindicaciones')].value")
                        .value(contains("Marcapasos: Sí, Embarazo: No, Implantes metálicos: No, Cáncer activo: No")))
                .andExpect(jsonPath("$.clinicalRecord.treatments[0].assessment[?(@.title == 'Banderas amarillas')]"
                        + ".internalUse").value(contains(true)))
                .andExpect(jsonPath("$.clinicalRecord.treatments[0].assessment[?(@.title == 'Banderas rojas')]"
                        + ".internalUse").value(contains(false)));
        perform(physio, get("/api/patients/{id}/clinical-record/export.pdf", patientId)).andExpect(status().isOk());
    }

    @Test
    void myAgendaOpensTheAssessmentOfTheActiveTreatmentWithOneClick() throws Exception {
        Long staffId = TestStaff.insertRecord(jdbc, physio.getId(), "Fisio", "Agenda " + UUID.randomUUID());
        LocalDate monday = ClinicCalendar.today(Clock.systemUTC()).with(TemporalAdjusters.next(DayOfWeek.MONDAY));
        jdbc.update("""
                INSERT INTO appointments (patient_id, staff_record_id, appointment_date, start_time, end_time,
                                          appointment_type, status)
                VALUES (?, ?, ?, TIME '09:00', TIME '09:45', 'FOLLOW_UP', 'SCHEDULED')""", patientId, staffId, monday);

        perform(physio, get("/api/physio/appointments").param("weekStart", monday.toString()))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.appointments[0].activeTreatmentId").value(treatmentId));
        jdbc.update("UPDATE treatments SET status = 'COMPLETED' WHERE id = ?", treatmentId);
        perform(physio, get("/api/physio/appointments").param("weekStart", monday.toString()))
                .andExpect(jsonPath("$.appointments[0].activeTreatmentId").doesNotExist())
                .andExpect(jsonPath("$.appointments[0].hasClinicalRecord").value(true));
    }

    @Test
    void theReadNeedsTheSameNumberOfStatementsWhateverWasRecorded() throws Exception {
        long empty = statementsToRead();
        String today = ClinicCalendar.today(Clock.systemUTC()).toString();
        putBackground(BACKGROUND).andExpect(status().isOk());
        perform(physio, put("/api/treatments/{id}/anamnesis", treatmentId).contentType(MediaType.APPLICATION_JSON)
                .content("{\"chiefComplaint\":\"Dolor\",\"factors\":[{\"factor\":\"SITTING\"},"
                        + "{\"factor\":\"REST\"}]}")).andExpect(status().isOk());
        perform(physio, put("/api/treatments/{id}/flags", treatmentId).contentType(MediaType.APPLICATION_JSON)
                .content("{\"flags\":[{\"flag\":\"FEVER\",\"positive\":false}]}")).andExpect(status().isOk());
        putExamination("""
                {"assessedOn":"%s","findings":["EDEMA"],
                 "rom":[{"movement":"SHOULDER_FLEXION","side":"RIGHT","activeDegrees":150},
                        {"movement":"SHOULDER_FLEXION","side":"LEFT","activeDegrees":170}],
                 "strength":[{"muscleGroup":"GRIP","side":"LEFT","grade":4}],
                 "specialTests":[{"test":"NEER","side":"RIGHT","result":"NEGATIVE"}],
                 "scales":[{"scale":"NDI","scoredOn":"%s","score":12}]}""".formatted(today, today))
                .andExpect(status().isOk());
        perform(physio, put("/api/treatments/{id}/plan", treatmentId).contentType(MediaType.APPLICATION_JSON)
                .content("{\"diagnosisCode\":\"M54.5\",\"severity\":\"MODERATE\",\"plannedSessions\":12,\"icfItems\":[\"b280\"],\"interventions\":[\"TENS\"]}"))
                .andExpect(status().isOk());
        for (int i = 0; i < 3; i++) {
            perform(physio, post("/api/treatments/{id}/goals", treatmentId).contentType(MediaType.APPLICATION_JSON)
                    .content("{\"term\":\"SHORT\",\"template\":\"REDUCE_PAIN\",\"targetValue\":3,\"targetWeeks\":4}"))
                    .andExpect(status().isCreated());
        }
        long full = statementsToRead();
        // A recorded part adds the reads of its collections (12 in all), never one per row
        assertThat(full).isLessThanOrEqualTo(empty + 12).isLessThanOrEqualTo(30);

        // More rows in every collection: the same number of statements
        for (int i = 0; i < 5; i++) {
            perform(physio, post("/api/treatments/{id}/goals", treatmentId).contentType(MediaType.APPLICATION_JSON)
                    .content("{\"term\":\"LONG\",\"template\":\"RETURN_TO_WORK\",\"targetWeeks\":8}"))
                    .andExpect(status().isCreated());
        }
        putExamination("""
                {"assessedOn":"%s","findings":["EDEMA","WARMTH","SCOLIOSIS"],
                 "rom":[{"movement":"SHOULDER_FLEXION","side":"RIGHT","activeDegrees":150},
                        {"movement":"SHOULDER_FLEXION","side":"LEFT","activeDegrees":170},
                        {"movement":"HIP_FLEXION","side":"LEFT","activeDegrees":100},
                        {"movement":"KNEE_FLEXION","side":"LEFT","activeDegrees":120}],
                 "strength":[{"muscleGroup":"GRIP","side":"LEFT","grade":4},
                             {"muscleGroup":"GRIP","side":"RIGHT","grade":5}],
                 "specialTests":[{"test":"NEER","side":"RIGHT","result":"NEGATIVE"},
                                 {"test":"JOBE","side":"RIGHT","result":"POSITIVE"}],
                 "scales":[{"scale":"NDI","scoredOn":"%s","score":12},
                           {"scale":"QUICK_DASH","scoredOn":"%s","score":30}]}""".formatted(today, today, today))
                .andExpect(status().isOk());
        assertThat(statementsToRead()).isEqualTo(full);
    }

    private long statementsToRead() throws Exception {
        Statistics statistics = entityManagerFactory.unwrap(SessionFactory.class).getStatistics();
        statistics.clear();
        perform(physio, get("/api/treatments/{id}/assessment", treatmentId)).andExpect(status().isOk());
        return statistics.getPrepareStatementCount();
    }

    private ResultActions putBackground(String body) throws Exception {
        return perform(physio, put("/api/patients/{id}/clinical-record/background", patientId)
                .contentType(MediaType.APPLICATION_JSON).content(body));
    }

    private ResultActions putExamination(String body) throws Exception {
        return perform(physio, put("/api/treatments/{id}/initial-assessment", treatmentId)
                .contentType(MediaType.APPLICATION_JSON).content(body));
    }

    private int audits(String action, String entity, Long id) {
        return jdbc.queryForObject("""
                SELECT count(*) FROM audit_logs WHERE action = ? AND entity_type = ? AND entity_id = ?""",
                Integer.class, action, entity, id);
    }

    private ResultActions perform(User user, MockHttpServletRequestBuilder request) throws Exception {
        return mockMvc.perform(request.header(HttpHeaders.AUTHORIZATION,
                "Bearer " + tokenService.issue(user, Instant.now()).token()));
    }

    private User createUser(Role role, String fullName) {
        return userRepository.save(User.create("valoracion-" + UUID.randomUUID() + "@rehabelite.test",
                "not-a-real-hash", fullName, role, null, Instant.now()));
    }

}
