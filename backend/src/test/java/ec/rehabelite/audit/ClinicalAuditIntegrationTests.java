package ec.rehabelite.audit;

import static org.assertj.core.api.Assertions.assertThat;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.multipart;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.patch;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.put;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import com.jayway.jsonpath.JsonPath;
import ec.rehabelite.AbstractIntegrationTest;
import ec.rehabelite.TestClinicalRecords;
import ec.rehabelite.TestExamFiles;
import ec.rehabelite.TestPatients;
import ec.rehabelite.TestSessions;
import ec.rehabelite.TestStaff;
import ec.rehabelite.TestTreatments;
import ec.rehabelite.TestUnique;
import ec.rehabelite.auth.Role;
import ec.rehabelite.auth.application.JwtTokenService;
import ec.rehabelite.auth.domain.User;
import ec.rehabelite.auth.domain.UserRepository;
import ec.rehabelite.shared.domain.ClinicCalendar;
import java.sql.Timestamp;
import java.time.Clock;
import java.time.DayOfWeek;
import java.time.Duration;
import java.time.Instant;
import java.time.LocalDate;
import java.time.temporal.TemporalAdjusters;
import java.util.List;
import java.util.Map;
import java.util.UUID;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.webmvc.test.autoconfigure.AutoConfigureMockMvc;
import org.springframework.http.HttpHeaders;
import org.springframework.http.MediaType;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.mock.web.MockMultipartFile;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.test.web.servlet.ResultActions;
import org.springframework.test.web.servlet.request.AbstractMockHttpServletRequestBuilder;

/**
 * HU-18: every operation on clinical data of the patients, clinicalrecords, sessions, portal and reports endpoints
 * leaves one audit entry with the user, the action, the entity and its id, the date and the client IP. Personal data reads are not audited, and
 * neither are rejected requests.
 */
@AutoConfigureMockMvc
class ClinicalAuditIntegrationTests extends AbstractIntegrationTest {

    private static final String LOCAL_IP = "127.0.0.1";

    @Autowired
    private MockMvc mockMvc;

    @Autowired
    private UserRepository userRepository;

    @Autowired
    private JwtTokenService tokenService;

    @Autowired
    private JdbcTemplate jdbc;

    private User admin;
    private User physio;
    private Instant start;

    @BeforeEach
    void setUp() {
        admin = createUser(Role.ADMINISTRATOR);
        physio = createUser(Role.PHYSIOTHERAPIST);
        start = Instant.now().minusSeconds(1);
    }

    // ----- patients: personal data -----

    @Test
    void registeringAPatientIsAuditedAsCreate() throws Exception {
        String nationalId = TestPatients.uniqueNationalId();
        perform(admin, post("/api/patients").contentType(MediaType.APPLICATION_JSON)
                .content(patientBody("\"nationalId\":\"%s\",".formatted(nationalId))))
                .andExpect(status().isCreated());

        Long patientId = jdbc.queryForObject("SELECT id FROM patients WHERE national_id = ?", Long.class,
                nationalId);
        assertSingleEntry(admin, "CREATE", "Patient", patientId);
    }

    @Test
    void updatingAPatientIsAuditedAsUpdate() throws Exception {
        Long patientId = TestPatients.insert(jdbc, "Rosa Elena", "Ortiz Vega");

        perform(admin, put("/api/patients/{id}", patientId).contentType(MediaType.APPLICATION_JSON)
                .content(patientBody("\"admissionDate\":\"%s\",".formatted(TestPatients.today()))))
                .andExpect(status().isOk());

        assertSingleEntry(admin, "UPDATE", "Patient", patientId);
    }

    @Test
    void linkingAPortalAccountIsAuditedAsAnUpdateOfThePatient() throws Exception {
        Long patientId = TestPatients.insert(jdbc, "Luis Alberto", "Quishpe Tipán");

        jdbc.update("UPDATE patients SET email = ? WHERE id = ?",
                "portal-" + UUID.randomUUID() + "@rehabelite.test", patientId);

        // MEJ-02: the account is created from the patient's record, without typing its email or name
        perform(admin, post("/api/patients/{id}/portal-account", patientId)).andExpect(status().isCreated());

        assertSingleEntry(admin, "UPDATE", "Patient", patientId);
    }

    @Test
    void readingPersonalDataIsNotAudited() throws Exception {
        Long patientId = TestPatients.insert(jdbc, "Ana Lucía", "Mora Ruiz");

        perform(physio, get("/api/patients/{id}", patientId)).andExpect(status().isOk());
        perform(physio, get("/api/patients").param("q", "mora")).andExpect(status().isOk());
        // MEJ-02: the people registry and its lookup are personal data too
        perform(admin, get("/api/people").param("q", "mora")).andExpect(status().isOk());
        perform(admin, get("/api/people/matches").param("nationalId", TestPatients.nationalIdOf(jdbc, patientId)))
                .andExpect(status().isOk());

        assertThat(entriesOf(physio)).isEmpty();
        assertThat(entriesOf(admin)).isEmpty();
    }

    // ----- clinicalrecords: clinical data -----

    @Test
    void creatingTheClinicalRecordIsAuditedForTheRecordAndItsFirstTreatment() throws Exception {
        ClinicalData data = createRecord();

        assertSingleEntry(physio, "CREATE", "ClinicalRecord", data.recordId());
        assertSingleEntry(physio, "CREATE", "Treatment", data.treatmentId());
    }

    /** MEJ-08: reading the assessment is a READ of the treatment; saving each tab, CREATE then UPDATE of its part. */
    @Test
    void theStructuredAssessmentIsAuditedByPart() throws Exception {
        ClinicalData data = createRecord();
        User reader = createUser(Role.PHYSIOTHERAPIST);
        perform(reader, get("/api/treatments/{id}/assessment", data.treatmentId())).andExpect(status().isOk());
        assertSingleEntry(reader, "READ", "Treatment", data.treatmentId());

        User writer = createUser(Role.PHYSIOTHERAPIST);
        perform(writer, put("/api/patients/{id}/clinical-record/background", data.patientId())
                .contentType(MediaType.APPLICATION_JSON).content("{\"smoking\":\"NEVER\"}"))
                .andExpect(status().isOk());
        perform(writer, put("/api/treatments/{id}/flags", data.treatmentId())
                .contentType(MediaType.APPLICATION_JSON).content("{\"flags\":[{\"flag\":\"FEVER\",\"positive\":false}]}"))
                .andExpect(status().isOk());
        perform(writer, put("/api/treatments/{id}/plan", data.treatmentId()).contentType(MediaType.APPLICATION_JSON)
                .content("{\"diagnosisCode\":\"M54.5\",\"severity\":\"MODERATE\",\"plannedSessions\":10,"
                        + "\"interventions\":[\"TENS\"]}")).andExpect(status().isOk());
        assertThat(entriesOf(writer)).extracting(entry -> entry.get("action") + " " + entry.get("entity_type"))
                .containsExactlyInAnyOrder("CREATE ClinicalBackground", "CREATE Anamnesis", "CREATE TreatmentPlan");
        // Catalogs are reference values: not audited
        perform(writer, get("/api/clinical-catalogs")).andExpect(status().isOk());
        assertThat(entriesOf(writer)).hasSize(3);
    }

    /**
     * MEJ-13: in a treatment in assessment, the pain map sets the initial EVA (UPDATE Treatment), "Diagnóstico y plan"
     * the diagnosis, the severity and the sessions (UPDATE Treatment), and completing it is a STATUS_CHANGE.
     */
    @Test
    void completingTheAssessmentIsAuditedAsUpdatesAndAStatusChangeOfTheTreatment() throws Exception {
        Long patientId = TestPatients.insert(jdbc, "Juan Carlos", "Pérez Gómez");
        perform(physio, post("/api/patients/{id}/clinical-record", patientId).contentType(MediaType.APPLICATION_JSON)
                .content("{\"treatment\":{\"chiefComplaint\":\"Dolor lumbar\"}}")).andExpect(status().isCreated());
        Long treatmentId = jdbc.queryForObject("""
                SELECT t.id FROM treatments t JOIN clinical_records r ON r.id = t.clinical_record_id
                WHERE r.patient_id = ?""", Long.class, patientId);
        User writer = createUser(Role.PHYSIOTHERAPIST);

        perform(writer, put("/api/treatments/{id}/initial-assessment/pain-map", treatmentId)
                .contentType(MediaType.APPLICATION_JSON)
                .content("{\"zones\":[{\"zone\":\"LUMBAR_SPINE\",\"intensity\":6}]}")).andExpect(status().isOk());
        perform(writer, put("/api/treatments/{id}/plan", treatmentId).contentType(MediaType.APPLICATION_JSON)
                .content("{\"diagnosisCode\":\"M54.5\",\"severity\":\"MODERATE\",\"plannedSessions\":10}"))
                .andExpect(status().isOk());

        assertThat(entriesOf(writer)).extracting(entry -> entry.get("action") + " " + entry.get("entity_type"))
                .containsExactlyInAnyOrder("CREATE Assessment", "UPDATE Treatment", "UPDATE Treatment",
                        "CREATE TreatmentPlan", "STATUS_CHANGE Treatment");
    }

    /** MEJ-09: the pain map is part of the assessment; reading the body chart is a READ of the treatment. */
    @Test
    void theBodyChartIsAuditedAsPartOfTheAssessmentAndAsARead() throws Exception {
        ClinicalData data = createRecord();
        User writer = createUser(Role.PHYSIOTHERAPIST);
        String map = "{\"zones\":[{\"zone\":\"LUMBAR_SPINE\",\"intensity\":6}]}";
        perform(writer, put("/api/treatments/{id}/initial-assessment/pain-map", data.treatmentId())
                .contentType(MediaType.APPLICATION_JSON).content(map)).andExpect(status().isOk());
        perform(writer, put("/api/treatments/{id}/initial-assessment/pain-map", data.treatmentId())
                .contentType(MediaType.APPLICATION_JSON).content(map)).andExpect(status().isOk());
        assertThat(entriesOf(writer)).extracting(entry -> entry.get("action") + " " + entry.get("entity_type"))
                .containsExactly("CREATE Assessment");

        User reader = createUser(Role.PHYSIOTHERAPIST);
        perform(reader, get("/api/treatments/{id}/body-chart", data.treatmentId())).andExpect(status().isOk());
        assertSingleEntry(reader, "READ", "Treatment", data.treatmentId());
    }

    /**
     * MEJ-10: a reassessment is audited as CREATE Assessment, its comparison as READ Treatment, and "Inicio" as READ
     * Treatment of each listed treatment (none here: the reader is not the responsible of any).
     */
    @Test
    void theReassessmentIsAuditedAsAnAssessmentAndItsComparisonAsARead() throws Exception {
        ClinicalData data = createRecord();
        User writer = createUser(Role.PHYSIOTHERAPIST);
        String today = ClinicCalendar.today(Clock.systemUTC()).toString();
        perform(writer, post("/api/treatments/{id}/reassessments", data.treatmentId())
                .contentType(MediaType.APPLICATION_JSON)
                .content("{\"assessedOn\":\"" + today + "\",\"strength\":[{\"muscleGroup\":\"TRUNK_FLEXORS\","
                        + "\"side\":\"NONE\",\"grade\":4}]}"))
                .andExpect(status().isCreated());
        assertThat(entriesOf(writer)).extracting(entry -> entry.get("action") + " " + entry.get("entity_type"))
                .containsExactly("CREATE Assessment");

        User reader = createUser(Role.PHYSIOTHERAPIST);
        perform(reader, get("/api/treatments/{id}/assessments/comparison", data.treatmentId()))
                .andExpect(status().isOk());
        assertSingleEntry(reader, "READ", "Treatment", data.treatmentId());

        User home = createUser(Role.PHYSIOTHERAPIST);
        perform(home, get("/api/physio/home")).andExpect(status().isOk());
        assertThat(entriesOf(home)).isEmpty();
    }

    @Test
    void readingTheClinicalRecordIsAuditedAsRead() throws Exception {
        ClinicalData data = createRecord();
        User reader = createUser(Role.PHYSIOTHERAPIST);

        perform(reader, get("/api/patients/{id}/clinical-record", data.patientId())).andExpect(status().isOk());

        assertSingleEntry(reader, "READ", "ClinicalRecord", data.recordId());
    }

    /** MEJ-06: each export of the clinical record (PDF or JSON) is audited as EXPORT of the record, nothing else. */
    @Test
    void exportingTheClinicalRecordIsAuditedAsExport() throws Exception {
        ClinicalData data = createRecord();
        User pdfReader = createUser(Role.PHYSIOTHERAPIST);
        User jsonReader = createUser(Role.PHYSIOTHERAPIST);

        perform(pdfReader, get("/api/patients/{id}/clinical-record/export.pdf", data.patientId()))
                .andExpect(status().isOk());
        perform(jsonReader, get("/api/patients/{id}/clinical-record/export.json", data.patientId()))
                .andExpect(status().isOk());

        assertSingleEntry(pdfReader, "EXPORT", "ClinicalRecord", data.recordId());
        assertSingleEntry(jsonReader, "EXPORT", "ClinicalRecord", data.recordId());
        assertThat(entriesOf(pdfReader)).hasSize(1);
    }

    /**
     * MEJ-21: the blank reimbursement form carries no data of the patient, but it reveals the insurer: EXPORT of the
     * patient, nothing else. Without a form (404) nothing is audited.
     */
    @Test
    void printingTheReimbursementFormIsAuditedAsExportOfThePatient() throws Exception {
        Long patientId = TestPatients.insert(jdbc, "Marta Lucía", "Reembolso Andrade");
        jdbc.update("UPDATE patients SET has_health_insurance = true, health_insurer_code = 'CONFIAMED' WHERE id = ?",
                patientId);
        User printer = createUser(Role.PHYSIOTHERAPIST);

        perform(printer, get("/api/patients/{id}/clinical-record/reimbursement-form", patientId))
                .andExpect(status().isOk());

        assertSingleEntry(printer, "EXPORT", "Patient", patientId);
        assertThat(entriesOf(printer)).hasSize(1);

        jdbc.update("UPDATE patients SET health_insurer_code = 'SALUDSA' WHERE id = ?", patientId);
        perform(printer, get("/api/patients/{id}/clinical-record/reimbursement-form", patientId))
                .andExpect(status().isNotFound());
        assertThat(entriesOf(printer)).hasSize(1);
    }

    @Test
    void editingTheHistoryIsAuditedAsUpdate() throws Exception {
        ClinicalData data = createRecord();
        User editor = createUser(Role.PHYSIOTHERAPIST);

        perform(editor, put("/api/patients/{id}/clinical-record", data.patientId())
                .contentType(MediaType.APPLICATION_JSON).content(historyBody("Fuma 2 cigarrillos al día")))
                .andExpect(status().isOk());

        assertSingleEntry(editor, "UPDATE", "ClinicalRecord", data.recordId());
    }

    @Test
    void openingATreatmentIsAuditedAsCreate() throws Exception {
        ClinicalData data = createRecord();
        jdbc.update("UPDATE treatments SET status = 'COMPLETED' WHERE id = ?", data.treatmentId());
        User other = createUser(Role.PHYSIOTHERAPIST);

        perform(other, post("/api/clinical-records/{id}/treatments", data.recordId())
                .contentType(MediaType.APPLICATION_JSON).content(treatmentBody()))
                .andExpect(status().isCreated());

        Long opened = jdbc.queryForObject(
                "SELECT id FROM treatments WHERE clinical_record_id = ? AND status = 'IN_ASSESSMENT'", Long.class,
                data.recordId());
        assertSingleEntry(other, "CREATE", "Treatment", opened);
    }

    @Test
    void readingATreatmentIsAuditedAsRead() throws Exception {
        ClinicalData data = createRecord();
        User reader = createUser(Role.PHYSIOTHERAPIST);

        perform(reader, get("/api/treatments/{id}", data.treatmentId())).andExpect(status().isOk());

        assertSingleEntry(reader, "READ", "Treatment", data.treatmentId());
    }

    @Test
    void readingTheTreatmentHistoryIsAuditedAsRead() throws Exception {
        ClinicalData data = createRecord();
        User reader = createUser(Role.PHYSIOTHERAPIST);

        perform(reader, get("/api/treatments/{id}/history", data.treatmentId())).andExpect(status().isOk());

        assertSingleEntry(reader, "READ", "Treatment", data.treatmentId());
    }

    @Test
    void changingTheResponsibleIsAuditedAsUpdate() throws Exception {
        ClinicalData data = createRecord();
        User other = createUser(Role.PHYSIOTHERAPIST);

        perform(other, put("/api/treatments/{id}/responsible", data.treatmentId())
                .contentType(MediaType.APPLICATION_JSON)
                .content("{\"physiotherapistId\":%d}".formatted(other.getId())))
                .andExpect(status().isOk());

        assertSingleEntry(other, "UPDATE", "Treatment", data.treatmentId());
    }

    @Test
    void changingTheStatusIsAuditedAsStatusChange() throws Exception {
        ClinicalData data = createRecord();
        User other = createUser(Role.PHYSIOTHERAPIST);

        perform(other, patch("/api/treatments/{id}/status", data.treatmentId())
                .contentType(MediaType.APPLICATION_JSON)
                .content("{\"newStatus\":\"COMPLETED\",\"reason\":\"Alta por mejoría\"}"))
                .andExpect(status().isOk());

        assertSingleEntry(other, "STATUS_CHANGE", "Treatment", data.treatmentId());
    }

    @Test
    void theClinicalSummaryOfThePatientListIsAuditedAsReadOfEachRecordShown() throws Exception {
        String surname = randomSurname();
        Long withRecord = TestPatients.insert(jdbc, "Ana", surname + " Uno");
        // Also listed, but without a record there is no clinical data to audit
        TestPatients.insert(jdbc, "Beatriz", surname + " Dos");
        ClinicalData data = createRecordFor(withRecord);
        User reader = createUser(Role.PHYSIOTHERAPIST);

        perform(reader, get("/api/physio/patients").param("q", surname)).andExpect(status().isOk());

        assertSingleEntry(reader, "READ", "ClinicalRecord", data.recordId());
        assertThat(entriesOf(reader)).hasSize(1);
    }

    @Test
    void rejectedOperationsAreNotAudited() throws Exception {
        ClinicalData data = createRecord();
        User other = createUser(Role.PHYSIOTHERAPIST);

        perform(other, get("/api/treatments/{id}", 999_999_999L)).andExpect(status().isNotFound());
        perform(other, get("/api/patients/{id}/clinical-record", 999_999_999L)).andExpect(status().isNotFound());
        perform(other, patch("/api/treatments/{id}/status", data.treatmentId())
                .contentType(MediaType.APPLICATION_JSON).content("{\"newStatus\":\"ACTIVE\",\"reason\":\"x\"}"))
                .andExpect(status().isUnprocessableContent());
        perform(other, put("/api/patients/{id}/clinical-record", data.patientId())
                .contentType(MediaType.APPLICATION_JSON).content("{}"))
                .andExpect(status().isBadRequest());

        assertThat(entriesOf(other)).isEmpty();
    }

    @Test
    void behindTheProxyTheClientIpComesFromXForwardedFor() throws Exception {
        ClinicalData data = createRecord();
        User reader = createUser(Role.PHYSIOTHERAPIST);

        perform(reader, get("/api/treatments/{id}", data.treatmentId())
                .header("X-Forwarded-For", "203.0.113.7, 10.0.0.12"))
                .andExpect(status().isOk());

        assertThat(entriesOf(reader)).singleElement()
                .satisfies(entry -> assertThat(entry).containsEntry("ip_address", "203.0.113.7"));
    }

    @Test
    void theClientCannotForgeItsIp() throws Exception {
        ClinicalData data = createRecord();
        User reader = createUser(Role.PHYSIOTHERAPIST);

        // The proxies append the real address (198.51.100.20) after the one the client wrote (203.0.113.99)
        perform(reader, get("/api/treatments/{id}", data.treatmentId())
                .header("Forwarded", "for=203.0.113.99")
                .header("X-Forwarded-For", "203.0.113.99, 198.51.100.20, 172.71.10.5, 10.0.0.12"))
                .andExpect(status().isOk());

        assertThat(entriesOf(reader)).singleElement()
                .satisfies(entry -> assertThat(entry).containsEntry("ip_address", "198.51.100.20"));
    }

    // ----- sessions: clinical data (HU-10) -----

    @Test
    void registeringASessionIsAuditedAsCreate() throws Exception {
        Long sessionId = registerSession(TestTreatments.insertActive(jdbc));

        assertSingleEntry(physio, "CREATE", "TherapySession", sessionId);
    }

    @Test
    void listingTheSessionsIsAuditedAsReadOfTheTreatment() throws Exception {
        Long treatmentId = TestTreatments.insertActive(jdbc);
        registerSession(treatmentId);
        User reader = createUser(Role.PHYSIOTHERAPIST);

        perform(reader, get("/api/treatments/{id}/therapy-sessions", treatmentId)).andExpect(status().isOk());

        assertSingleEntry(reader, "READ", "Treatment", treatmentId);
        assertThat(entriesOf(reader)).hasSize(1);
    }

    @Test
    void readingTheTimelineIsAuditedAsReadOfTheTreatment() throws Exception {
        Long treatmentId = TestTreatments.insertActive(jdbc);
        registerSession(treatmentId);
        User reader = createUser(Role.PHYSIOTHERAPIST);

        perform(reader, get("/api/treatments/{id}/timeline", treatmentId)).andExpect(status().isOk());

        assertSingleEntry(reader, "READ", "Treatment", treatmentId);
        assertThat(entriesOf(reader)).hasSize(1);
    }

    @Test
    void readingASessionAndItsVersionsIsAuditedAsRead() throws Exception {
        Long sessionId = registerSession(TestTreatments.insertActive(jdbc));
        User reader = createUser(Role.PHYSIOTHERAPIST);
        User versionsReader = createUser(Role.PHYSIOTHERAPIST);

        perform(reader, get("/api/therapy-sessions/{id}", sessionId)).andExpect(status().isOk());
        perform(versionsReader, get("/api/therapy-sessions/{id}/versions", sessionId)).andExpect(status().isOk());

        assertSingleEntry(reader, "READ", "TherapySession", sessionId);
        assertSingleEntry(versionsReader, "READ", "TherapySession", sessionId);
    }

    @Test
    void correctingASessionIsAuditedAsUpdate() throws Exception {
        Long sessionId = registerSession(TestTreatments.insertActive(jdbc));

        perform(physio, put("/api/therapy-sessions/{id}", sessionId).contentType(MediaType.APPLICATION_JSON)
                        .content(TestSessions.body(2)))
                .andExpect(status().isOk());

        assertSingleEntry(physio, "UPDATE", "TherapySession", sessionId);
    }

    @Test
    void rejectedSessionOperationsAreNotAudited() throws Exception {
        User other = createUser(Role.PHYSIOTHERAPIST);
        Long treatmentId = TestTreatments.insertActive(jdbc);
        Long closed = TestTreatments.insert(jdbc, "COMPLETED", LocalDate.now().minusDays(30));

        perform(other, post("/api/treatments/{id}/therapy-sessions", treatmentId)
                        .contentType(MediaType.APPLICATION_JSON).content(TestSessions.body(11)))
                .andExpect(status().isBadRequest());
        perform(other, post("/api/treatments/{id}/therapy-sessions", closed)
                        .contentType(MediaType.APPLICATION_JSON).content(TestSessions.body(4)))
                .andExpect(status().isUnprocessableContent());
        perform(other, get("/api/treatments/{id}/therapy-sessions", 999_999_999L)).andExpect(status().isNotFound());
        perform(other, get("/api/therapy-sessions/{id}/versions", 999_999_999L)).andExpect(status().isNotFound());
        perform(other, get("/api/treatments/{id}/timeline", 999_999_999L)).andExpect(status().isNotFound());
        perform(other, get("/api/treatments/{id}/timeline", treatmentId).param("from", "2026-10-09")
                        .param("to", "2026-10-08"))
                .andExpect(status().isBadRequest());

        assertThat(entriesOf(other)).isEmpty();
    }

    // ----- patient portal: the patient reads the own treatment (HU-12) -----

    @Test
    void listingTheTreatmentsInThePortalIsAuditedAsReadOfEachTreatment() throws Exception {
        User patient = createUser(Role.PATIENT);
        Long recordId = TestTreatments.insertRecord(jdbc, linkedPatientOf(patient));
        Long finished = TestTreatments.insertFor(jdbc, recordId, "COMPLETED", LocalDate.now().minusDays(90), 8, 10);
        Long active = TestTreatments.insertFor(jdbc, recordId, "ACTIVE", LocalDate.now().minusDays(30), 7, 12);

        perform(patient, get("/api/portal/treatments")).andExpect(status().isOk());

        assertSingleEntry(patient, "READ", "Treatment", finished);
        assertSingleEntry(patient, "READ", "Treatment", active);
        assertThat(entriesOf(patient)).hasSize(2);
    }

    @Test
    void readingTheProgressInThePortalIsAuditedAsReadOfTheTreatment() throws Exception {
        User patient = createUser(Role.PATIENT);
        Long treatmentId = TestTreatments.insertFor(jdbc, TestTreatments.insertRecord(jdbc, linkedPatientOf(patient)),
                "ACTIVE", LocalDate.now().minusDays(30), 7, 12);

        perform(patient, get("/api/portal/treatments/{id}/progress", treatmentId)).andExpect(status().isOk());

        assertSingleEntry(patient, "READ", "Treatment", treatmentId);
        assertThat(entriesOf(patient)).hasSize(1);
    }

    @Test
    void readingTheSessionsAndTheInstructionsInThePortalIsAuditedAsReadOfTheTreatment() throws Exception {
        User sessionsReader = createUser(Role.PATIENT);
        Long withSessions = TestTreatments.insertFor(jdbc,
                TestTreatments.insertRecord(jdbc, linkedPatientOf(sessionsReader)), "ACTIVE",
                LocalDate.now().minusDays(30), 7, 12);
        TestSessions.insert(jdbc, withSessions, physio.getId(), 1, LocalDate.now().minusDays(5), "09:00", 5,
                "COMPLETED");
        // A treatment without sessions has no instructions: the read is audited all the same
        User instructionsReader = createUser(Role.PATIENT);
        Long withoutSessions = TestTreatments.insertFor(jdbc,
                TestTreatments.insertRecord(jdbc, linkedPatientOf(instructionsReader)), "ACTIVE",
                LocalDate.now().minusDays(30), 7, 12);

        perform(sessionsReader, get("/api/portal/treatments/{id}/sessions", withSessions))
                .andExpect(status().isOk());
        perform(instructionsReader, get("/api/portal/treatments/{id}/instructions", withoutSessions))
                .andExpect(status().isOk());

        assertSingleEntry(sessionsReader, "READ", "Treatment", withSessions);
        assertThat(entriesOf(sessionsReader)).hasSize(1);
        assertSingleEntry(instructionsReader, "READ", "Treatment", withoutSessions);
        assertThat(entriesOf(instructionsReader)).hasSize(1);
    }

    @Test
    void theSessionsAndInstructionsOfAnotherPatientInThePortalAreAuditedAsAccessDenied() throws Exception {
        User sessionsReader = createUser(Role.PATIENT);
        linkedPatientOf(sessionsReader);
        User instructionsReader = createUser(Role.PATIENT);
        linkedPatientOf(instructionsReader);
        Long foreign = TestTreatments.insertActive(jdbc);

        perform(sessionsReader, get("/api/portal/treatments/{id}/sessions", foreign))
                .andExpect(status().isForbidden());
        perform(instructionsReader, get("/api/portal/treatments/{id}/instructions", foreign))
                .andExpect(status().isForbidden());

        assertSingleEntry(sessionsReader, "ACCESS_DENIED", "portal/treatments", foreign);
        assertThat(entriesOf(sessionsReader)).hasSize(1);
        assertSingleEntry(instructionsReader, "ACCESS_DENIED", "portal/treatments", foreign);
        assertThat(entriesOf(instructionsReader)).hasSize(1);
    }

    @Test
    void aTreatmentOfAnotherPatientInThePortalIsAuditedAsAccessDeniedAndNeverAsRead() throws Exception {
        User patient = createUser(Role.PATIENT);
        linkedPatientOf(patient);
        Long foreign = TestTreatments.insertActive(jdbc);

        perform(patient, get("/api/portal/treatments/{id}/progress", foreign)).andExpect(status().isForbidden());
        perform(patient, get("/api/portal/treatments/{id}/progress", 999_999_999L)).andExpect(status().isForbidden());

        assertSingleEntry(patient, "ACCESS_DENIED", "portal/treatments", foreign);
        assertSingleEntry(patient, "ACCESS_DENIED", "portal/treatments", 999_999_999L);
        assertThat(entriesOf(patient)).hasSize(2);
    }

    @Test
    void aPortalAccountWithoutPatientOrWithoutTreatmentsAuditsNothing() throws Exception {
        User unlinked = createUser(Role.PATIENT);
        User withoutTreatments = createUser(Role.PATIENT);
        linkedPatientOf(withoutTreatments);

        perform(unlinked, get("/api/portal/treatments")).andExpect(status().isNotFound());
        perform(unlinked, get("/api/portal/treatments/{id}/progress", 1L)).andExpect(status().isNotFound());
        perform(withoutTreatments, get("/api/portal/treatments")).andExpect(status().isOk());

        assertThat(entriesOf(unlinked)).isEmpty();
        assertThat(entriesOf(withoutTreatments)).isEmpty();
    }

    // ----- operations reports (HU-14) -----

    @Test
    void readingTheReportSummaryIsAuditedAsReadOfTheReportWithoutId() throws Exception {
        User director = createUser(Role.OPERATIONS_DIRECTOR);

        perform(director, get("/api/reports/summary")).andExpect(status().isOk());

        assertThat(entriesOf(director)).singleElement().satisfies(entry -> assertThat(entry)
                .containsEntry("action", "READ")
                .containsEntry("entity_type", "Report")
                .containsEntry("entity_id", null)
                .containsEntry("ip_address", LOCAL_IP));
    }

    @Test
    void listingTheTreatmentsOfTheReportIsAuditedAsReadOfEachTreatment() throws Exception {
        User director = createUser(Role.OPERATIONS_DIRECTOR);
        Long active = TestTreatments.insertActive(jdbc);
        Long finished = TestTreatments.insert(jdbc, "COMPLETED", LocalDate.now().minusDays(90));
        TestTreatments.assignResponsible(jdbc, active, physio.getId());
        TestTreatments.assignResponsible(jdbc, finished, physio.getId());

        perform(director, get("/api/reports/treatments").param("physiotherapistId", physio.getId().toString()))
                .andExpect(status().isOk());

        assertSingleEntry(director, "READ", "Treatment", active);
        assertSingleEntry(director, "READ", "Treatment", finished);
        assertThat(entriesOf(director)).hasSize(2);
    }

    @Test
    void exportingTheReportIsAuditedAsExportOfTheReportAndReadOfEachTreatmentOfThePdf() throws Exception {
        User director = createUser(Role.OPERATIONS_DIRECTOR);
        Long active = TestTreatments.insertActive(jdbc);
        Long finished = TestTreatments.insert(jdbc, "COMPLETED", LocalDate.now().minusDays(90));
        TestTreatments.assignResponsible(jdbc, active, physio.getId());
        TestTreatments.assignResponsible(jdbc, finished, physio.getId());

        perform(director, get("/api/reports/summary.pdf").param("physiotherapistId", physio.getId().toString()))
                .andExpect(status().isOk());

        assertThat(entriesOf(director)).filteredOn(entry -> "EXPORT".equals(entry.get("action")))
                .singleElement().satisfies(entry -> assertThat(entry)
                        .containsEntry("entity_type", "Report")
                        .containsEntry("entity_id", null)
                        .containsEntry("ip_address", LOCAL_IP));
        assertSingleEntry(director, "READ", "Treatment", active);
        assertSingleEntry(director, "READ", "Treatment", finished);
        assertThat(entriesOf(director)).hasSize(3);
    }

    @Test
    void anInvalidRangeOfThePdfIsNotAudited() throws Exception {
        User director = createUser(Role.OPERATIONS_DIRECTOR);

        perform(director, get("/api/reports/summary.pdf").param("from", "2026-10-31").param("to", "2026-10-01"))
                .andExpect(status().isBadRequest());

        assertThat(entriesOf(director)).isEmpty();
    }

    @Test
    void theFilterOptionsOfTheReportAreNotAudited() throws Exception {
        User director = createUser(Role.OPERATIONS_DIRECTOR);

        perform(director, get("/api/reports/physiotherapists")).andExpect(status().isOk());

        assertThat(entriesOf(director)).isEmpty();
    }

    @Test
    void theAdministratorAsksForTheReportAndIsAuditedAsAccessDenied() throws Exception {
        perform(admin, get("/api/reports/summary")).andExpect(status().isForbidden());

        assertThat(entriesOf(admin)).singleElement().satisfies(entry -> assertThat(entry)
                .containsEntry("action", "ACCESS_DENIED")
                .containsEntry("entity_type", "reports")
                .containsEntry("entity_id", null));
    }

    // ----- schedules and assignments (MEJ-04) -----

    @Test
    void theDirectorsTreatmentListIsAuditedAsReadOfEachTreatmentAndTheReassignmentAsUpdate() throws Exception {
        User director = createUser(Role.OPERATIONS_DIRECTOR);
        User other = createUser(Role.PHYSIOTHERAPIST);
        // Starts years ahead, so it is on the first page of a list ordered by the most recent start
        Long treatmentId = TestTreatments.insert(jdbc, "ACTIVE", LocalDate.now().plusYears(5));
        TestTreatments.assignResponsible(jdbc, treatmentId, physio.getId());

        String body = perform(director, get("/api/operations/treatments").param("size", "50"))
                .andExpect(status().isOk())
                .andReturn().getResponse().getContentAsString();
        int listed = JsonPath.<List<?>>read(body, "$.content").size();
        assertSingleEntry(director, "READ", "Treatment", treatmentId);
        assertThat(entriesOf(director)).hasSize(listed);

        perform(director, put("/api/operations/treatments/{id}/responsible", treatmentId)
                .contentType(MediaType.APPLICATION_JSON)
                .content("{\"physiotherapistId\":%d}".formatted(other.getId())))
                .andExpect(status().isOk());
        assertSingleEntry(director, "UPDATE", "Treatment", treatmentId);
        assertThat(entriesOf(director)).hasSize(listed + 1);
    }

    @Test
    void schedulesBoardAndAvailabilityHoldNoClinicalDataAndAreNotAudited() throws Exception {
        User director = createUser(Role.OPERATIONS_DIRECTOR);

        perform(director, get("/api/operations/schedules")).andExpect(status().isOk());
        perform(director, get("/api/operations/availability").param("day", "MONDAY").param("from", "08:00")
                .param("to", "09:00")).andExpect(status().isOk());
        perform(physio, get("/api/physio/schedule")).andExpect(status().isNotFound());

        assertThat(entriesOf(director)).isEmpty();
        assertThat(entriesOf(physio)).isEmpty();
    }

    /** MEJ-11: an exam and its files; the storage indicator of the director holds only totals. */
    @Test
    void examsAreAuditedByExamAndTheirFilesAsReadToViewAndExportToDownload() throws Exception {
        ClinicalData data = createRecord();
        String exams = "/api/patients/" + data.patientId() + "/clinical-record/exams";
        String created = perform(physio, post(exams).contentType(MediaType.APPLICATION_JSON)
                .content("{\"type\":\"XRAY\",\"examDate\":\"%s\",\"findings\":\"Sin fracturas\"}"
                        .formatted(ClinicCalendar.today(Clock.systemUTC()))))
                .andExpect(status().isCreated())
                .andReturn().getResponse().getContentAsString();
        Long examId = ((Number) JsonPath.read(created, "$.id")).longValue();
        assertSingleEntry(physio, "CREATE", "Exam", examId);

        String uploaded = perform(physio, multipart(exams + "/{id}/files", examId).file(new MockMultipartFile("file",
                        "placa.png", "image/png", TestExamFiles.image(16, 16, "png"))))
                .andExpect(status().isCreated())
                .andReturn().getResponse().getContentAsString();
        Long fileId = ((Number) JsonPath.read(uploaded, "$.id")).longValue();
        assertSingleEntry(physio, "CREATE", "ExamFile", fileId);

        perform(physio, get(exams)).andExpect(status().isOk());
        assertSingleEntry(physio, "READ", "Exam", examId);
        perform(physio, get(exams + "/{e}/files/{f}", examId, fileId)).andExpect(status().isOk());
        assertSingleEntry(physio, "READ", "ExamFile", fileId);
        perform(physio, get(exams + "/{e}/files/{f}", examId, fileId).param("disposition", "attachment"))
                .andExpect(status().isOk());
        assertSingleEntry(physio, "EXPORT", "ExamFile", fileId);

        User director = createUser(Role.OPERATIONS_DIRECTOR);
        perform(director, get("/api/operations/exam-storage")).andExpect(status().isOk());
        assertThat(entriesOf(director)).isEmpty();
    }

    /**
     * MEJ-12: the options of a reservation read the patient's contraindications and its plan, so they are audited as
     * READ of the clinical record; a reservation and its release are audited by reservation, and the occupancy holds no
     * patient and is not audited.
     */
    @Test
    void theEquipmentOptionsAreAuditedAsReadOfTheClinicalRecordAndTheReservationByReservation() throws Exception {
        ClinicalData data = createRecord();
        Long staffId = TestStaff.insertRecord(jdbc, physio.getId(), "Fisio", "Auditoría "
                + TestUnique.letters(8));
        LocalDate monday = ClinicCalendar.today(Clock.systemUTC())
                .with(TemporalAdjusters.next(DayOfWeek.MONDAY)).plusWeeks(1);
        Long appointment = jdbc.queryForObject("""
                INSERT INTO appointments (patient_id, staff_record_id, appointment_date, start_time, end_time,
                                          appointment_type, status)
                VALUES (?, ?, ?, TIME '08:00', TIME '08:45', 'FOLLOW_UP', 'SCHEDULED') RETURNING id""", Long.class,
                data.patientId(), staffId, monday);
        Long unit = jdbc.queryForObject("""
                INSERT INTO equipment_units (name, equipment_type, code) VALUES ('Compresero', 'THERMOTHERAPY', ?)
                RETURNING id""", Long.class, "TER-" + TestUnique.letters(8).toUpperCase());

        perform(physio, get("/api/physio/appointments/{id}/equipment-options", appointment))
                .andExpect(status().isOk());
        assertSingleEntry(physio, "READ", "ClinicalRecord", data.recordId());
        String created = perform(physio, post("/api/physio/appointments/{id}/equipment-reservations", appointment)
                .contentType(MediaType.APPLICATION_JSON)
                .content("{\"unitId\":%d,\"start\":\"08:00\",\"end\":\"08:20\"}".formatted(unit)))
                .andExpect(status().isCreated())
                .andReturn().getResponse().getContentAsString();
        Long reservation = ((Number) JsonPath.read(created, "$.id")).longValue();
        assertSingleEntry(physio, "CREATE", "EquipmentReservation", reservation);
        perform(physio, post("/api/physio/equipment-reservations/{id}/release", reservation))
                .andExpect(status().isOk());
        assertSingleEntry(physio, "STATUS_CHANGE", "EquipmentReservation", reservation);

        User director = createUser(Role.OPERATIONS_DIRECTOR);
        perform(director, get("/api/equipment/occupancy")).andExpect(status().isOk());
        perform(director, get("/api/equipment/usage")).andExpect(status().isOk());
        assertThat(entriesOf(director)).isEmpty();
    }

    // ----- AI summaries (HU-16) -----

    @Test
    void anAiSummaryIsAuditedAsExportOfTheTreatmentAndCreateAndItsReadsAsRead() throws Exception {
        Long treatmentId = TestTreatments.insertActive(jdbc);
        registerSession(treatmentId);
        User reader = createUser(Role.PHYSIOTHERAPIST);

        perform(reader, get("/api/treatments/{id}/ai-summaries/input", treatmentId)).andExpect(status().isOk());
        assertSingleEntry(reader, "READ", "Treatment", treatmentId);

        String body = perform(reader, post("/api/treatments/{id}/ai-summaries", treatmentId))
                .andExpect(status().isCreated()).andReturn().getResponse().getContentAsString();
        Long summaryId = ((Number) JsonPath.read(body, "$.id")).longValue();
        // The data leaves for the processor (EXPORT) and the summary is saved (CREATE)
        assertSingleEntry(reader, "EXPORT", "Treatment", treatmentId);
        assertSingleEntry(reader, "CREATE", "AiSummary", summaryId);

        User other = createUser(Role.PHYSIOTHERAPIST);
        perform(other, get("/api/treatments/{id}/ai-summaries", treatmentId)).andExpect(status().isOk());
        assertSingleEntry(other, "READ", "AiSummary", summaryId);
        assertThat(entriesOf(other)).hasSize(1);

        // A rejected generation (a summary already pending) audits nothing
        perform(other, post("/api/treatments/{id}/ai-summaries", treatmentId))
                .andExpect(status().isUnprocessableContent());
        assertThat(entriesOf(other)).hasSize(1);
    }

    @Test
    void reviewingAnAiSummaryIsAuditedAsAStatusChangeAndAStrangerAsAccessDenied() throws Exception {
        Long treatmentId = TestTreatments.insertActive(jdbc);
        registerSession(treatmentId);
        User author = createUser(Role.PHYSIOTHERAPIST);
        Long approved = generateSummary(author, treatmentId);

        // Someone who neither wrote it nor is responsible of the treatment: 403, audited
        User stranger = createUser(Role.PHYSIOTHERAPIST);
        perform(stranger, post("/api/ai-summaries/{id}/discard", approved)
                .contentType(MediaType.APPLICATION_JSON).content("{\"reason\":\"INACCURATE\"}"))
                .andExpect(status().isForbidden());
        assertSingleEntry(stranger, "ACCESS_DENIED", "ai-summaries", approved);

        perform(author, post("/api/ai-summaries/{id}/approve", approved).contentType(MediaType.APPLICATION_JSON)
                .content(APPROVED_SECTIONS)).andExpect(status().isOk());
        assertSingleEntry(author, "STATUS_CHANGE", "AiSummary", approved);

        Long discarded = generateSummary(author, treatmentId);
        perform(author, post("/api/ai-summaries/{id}/discard", discarded)
                .contentType(MediaType.APPLICATION_JSON).content("{\"reason\":\"OUTDATED\"}"))
                .andExpect(status().isNoContent());
        assertSingleEntry(author, "STATUS_CHANGE", "AiSummary", discarded);

        // A rejected review (already reviewed) audits nothing
        int before = entriesOf(author).size();
        perform(author, post("/api/ai-summaries/{id}/discard", approved)
                .contentType(MediaType.APPLICATION_JSON).content("{\"reason\":\"OUTDATED\"}"))
                .andExpect(status().isUnprocessableContent());
        assertThat(entriesOf(author)).hasSize(before);
    }

    private static final String APPROVED_SECTIONS = """
            {"painEvolution":"La EVA bajó.","treatmentResponse":"Buena tolerancia.","interventions":"TENS.",
             "attendance":"Una sesión.","pointsToReview":"Ninguno."}""";

    private Long generateSummary(User author, Long treatmentId) throws Exception {
        String body = perform(author, post("/api/treatments/{id}/ai-summaries", treatmentId))
                .andExpect(status().isCreated()).andReturn().getResponse().getContentAsString();
        return ((Number) JsonPath.read(body, "$.id")).longValue();
    }

    // ----- helpers -----

    /** A new patient linked to the portal account; returns the patient id. */
    private Long linkedPatientOf(User account) {
        Long patientId = TestPatients.insert(jdbc, "Paciente", "Del Portal");
        jdbc.update("UPDATE patients SET portal_user_id = ? WHERE id = ?", account.getId(), patientId);
        return patientId;
    }


    private Long registerSession(Long treatmentId) throws Exception {
        String body = perform(physio, post("/api/treatments/{id}/therapy-sessions", treatmentId)
                        .contentType(MediaType.APPLICATION_JSON).content(TestSessions.body(5)))
                .andExpect(status().isCreated())
                .andReturn().getResponse().getContentAsString();
        return ((Number) JsonPath.read(body, "$.id")).longValue();
    }

    private record ClinicalData(Long patientId, Long recordId, Long treatmentId) {
    }

    private ClinicalData createRecord() throws Exception {
        return createRecordFor(TestPatients.insert(jdbc, "Juan Carlos", "Pérez Gómez"));
    }

    private ClinicalData createRecordFor(Long patientId) throws Exception {
        perform(physio, post("/api/patients/{id}/clinical-record", patientId)
                .contentType(MediaType.APPLICATION_JSON)
                .content(historyBody("No fuma").replace("}", ",\"treatment\":" + treatmentBody() + "}")))
                .andExpect(status().isCreated());
        TestClinicalRecords.assessAsBefore(jdbc, patientId, treatmentBody());
        Long recordId = jdbc.queryForObject("SELECT id FROM clinical_records WHERE patient_id = ?", Long.class,
                patientId);
        Long treatmentId = jdbc.queryForObject("SELECT id FROM treatments WHERE clinical_record_id = ?", Long.class,
                recordId);
        return new ClinicalData(patientId, recordId, treatmentId);
    }

    /** Exactly one entry of the user for the action and entity, recent, with the local client IP. */
    private void assertSingleEntry(User user, String action, String entityType, Long entityId) {
        List<Map<String, Object>> entries = jdbc.queryForList("""
                SELECT occurred_at, ip_address FROM audit_logs
                WHERE user_id = ? AND action = ? AND entity_type = ? AND entity_id = ?""",
                user.getId(), action, entityType, entityId);
        assertThat(entries).as("%s %s %d by user %d", action, entityType, entityId, user.getId()).singleElement()
                .satisfies(entry -> {
                    assertThat(entry).containsEntry("ip_address", LOCAL_IP);
                    Instant occurredAt = ((Timestamp) entry.get("occurred_at")).toInstant();
                    assertThat(occurredAt).isBetween(start, Instant.now().plus(Duration.ofSeconds(1)));
                });
    }

    private List<Map<String, Object>> entriesOf(User user) {
        return jdbc.queryForList("SELECT action, entity_type, entity_id, ip_address FROM audit_logs WHERE user_id = ?",
                user.getId());
    }

    private ResultActions perform(User user,
            AbstractMockHttpServletRequestBuilder<?> request) throws Exception {
        return mockMvc.perform(request.header(HttpHeaders.AUTHORIZATION,
                "Bearer " + tokenService.issue(user, Instant.now()).token()));
    }

    private User createUser(Role role) {
        return userRepository.save(User.create("auditoria-" + UUID.randomUUID() + "@rehabelite.test",
                "not-a-real-hash", "Usuario de auditoría", role, null, Instant.now()));
    }

    /** A surname no other test uses, so the search returns only this test's patients. */
    private static String randomSurname() {
        return "Audit" + TestUnique.letters(8);
    }

    private static String patientBody(String extraFields) {
        return """
                {%s"firstName":"Rosa Elena","lastName":"Ortiz Vega","birthDate":"1985-04-12","sex":"FEMALE",
                 "phone":"0991112233","email":"rosa.ortiz@correo.ec",
                 "address":{"provinceCode":"17","cantonCode":"1701","parishCode":"170112",
                            "mainStreet":"Av. 6 de Diciembre","streetNumber":"N34-12","crossStreet":"Av. Portugal",
                            "reference":"Edificio azul"},
                 "occupation":"ACCOUNTANT_OR_ADMINISTRATOR","educationLevel":"Superior","hasHealthInsurance":true,
                 "healthInsurer":"SALUDSA"}"""
                .formatted(extraFields);
    }

    private static String historyBody(String habits) {
        return """
                {"habits":"%s","physicalActivity":"Camina 30 minutos","allergies":"Ninguna conocida",
                 "currentMedication":"Ibuprofeno 400 mg","personalHistory":"Hipertensión controlada",
                 "surgicalHistory":"Apendicectomía (2010)","familyHistory":"Madre con artrosis"}"""
                .formatted(habits);
    }

    private static String treatmentBody() {
        return """
                {"diagnosisCode":"M54.5","chiefComplaint":"Dolor lumbar al levantar peso",
                 "currentIllness":"Tres semanas de evolución","referringPhysician":"Dr. Carlos Andrade",
                 "complementaryTests":"Radiografía lumbar","severity":"MODERATE","painType":"Punzante",
                 "painLocation":"Región lumbar","initialPainScore":6,"painFrequency":"Intermitente",
                 "sessionFrequency":"3 veces por semana","goal":"Reducir el dolor","plannedSessions":10}""";
    }

}
