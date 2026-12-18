package ec.rehabelite.clinicalrecords.web;

import static org.assertj.core.api.Assertions.assertThat;
import static org.hamcrest.Matchers.contains;
import static org.hamcrest.Matchers.hasItem;
import static org.hamcrest.Matchers.not;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.patch;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.put;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import com.jayway.jsonpath.JsonPath;
import ec.rehabelite.AbstractIntegrationTest;
import ec.rehabelite.TestClinicalRecords;
import ec.rehabelite.TestPatients;
import ec.rehabelite.TestSessions;
import ec.rehabelite.TestUnique;
import ec.rehabelite.auth.Role;
import ec.rehabelite.auth.application.JwtTokenService;
import ec.rehabelite.auth.domain.User;
import ec.rehabelite.auth.domain.UserRepository;
import ec.rehabelite.shared.domain.ClinicCalendar;
import java.time.Clock;
import java.time.Instant;
import java.time.LocalDate;
import java.util.UUID;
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
 * MEJ-10 (D65): the reassessment every N completed sessions. When it is due (the plan's N or the clinic's default),
 * the reassessment with its goniometry, strength and scales, the comparison with the initial assessment, the goals
 * suggested and confirmed as achieved, the audit, and "Inicio" of the physiotherapist with the reassessments due and
 * the patients with red flags.
 */
@AutoConfigureMockMvc
class ReassessmentIntegrationTests extends AbstractIntegrationTest {

    private static final String RECORD = """
            {"treatment":{"diagnosisCode":"M54.5","chiefComplaint":"Dolor de rodilla al subir gradas",
             "referringPhysician":"Dr. Carlos Andrade","severity":"MODERATE","initialPainScore":7,
             "plannedSessions":10}}""";

    @Autowired
    private MockMvc mockMvc;

    @Autowired
    private UserRepository userRepository;

    @Autowired
    private JwtTokenService tokenService;

    @Autowired
    private JdbcTemplate jdbc;

    private User physio;
    private Long patientId;
    private Long treatmentId;
    private LocalDate today;
    private String lastName;

    @BeforeEach
    void setUp() throws Exception {
        today = ClinicCalendar.today(Clock.systemUTC());
        physio = createUser(Role.PHYSIOTHERAPIST, "Fisio Reevaluación");
        lastName = "Reevalúa " + TestUnique.letters(8);
        patientId = TestPatients.insert(jdbc, "Rosa", lastName);
        perform(physio, post("/api/patients/{id}/clinical-record", patientId).contentType(MediaType.APPLICATION_JSON)
                .content(RECORD)).andExpect(status().isCreated());
        TestClinicalRecords.assessAsBefore(jdbc, patientId, RECORD);
        treatmentId = jdbc.queryForObject("""
                SELECT t.id FROM treatments t JOIN clinical_records r ON r.id = t.clinical_record_id
                WHERE r.patient_id = ?""", Long.class, patientId);
        jdbc.update("UPDATE treatments SET start_date = ? WHERE id = ?", today.minusDays(30), treatmentId);
    }

    @Test
    void theReassessmentIsDueEveryNCompletedSessionsSinceTheLastAssessment() throws Exception {
        // The initial assessment keeps the completed sessions when it was made: none
        putInitialAssessment().andExpect(status().isOk());
        assertThat(jdbc.queryForObject("SELECT completed_sessions_at FROM assessments WHERE treatment_id = ?",
                Integer.class, treatmentId)).isZero();
        perform(physio, put("/api/treatments/{id}/plan", treatmentId).contentType(MediaType.APPLICATION_JSON)
                .content("{\"diagnosisCode\":\"M54.5\",\"severity\":\"MODERATE\",\"plannedSessions\":10,\"reassessmentEvery\":2}"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.reassessmentEvery").value(2));

        insertSessions(1, "COMPLETED");
        insertSessions(1, "NO_SHOW");
        assessment().andExpect(jsonPath("$.reassessment.every").value(2))
                .andExpect(jsonPath("$.reassessment.sinceLastAssessment").value(1))
                .andExpect(jsonPath("$.reassessment.due").value(false));
        insertSessions(1, "COMPLETED");
        assessment().andExpect(jsonPath("$.reassessment.sinceLastAssessment").value(2))
                .andExpect(jsonPath("$.reassessment.due").value(true));

        // Without the plan's interval, the clinic's default (6)
        perform(physio, put("/api/treatments/{id}/plan", treatmentId).contentType(MediaType.APPLICATION_JSON)
                .content("{\"diagnosisCode\":\"M54.5\",\"severity\":\"MODERATE\",\"plannedSessions\":10}")).andExpect(status().isOk());
        assessment().andExpect(jsonPath("$.reassessment.every").value(6))
                .andExpect(jsonPath("$.reassessment.due").value(false));
        perform(physio, put("/api/treatments/{id}/plan", treatmentId).contentType(MediaType.APPLICATION_JSON)
                .content("{\"diagnosisCode\":\"M54.5\",\"severity\":\"MODERATE\",\"plannedSessions\":10,\"reassessmentEvery\":31}")).andExpect(status().isBadRequest());
    }

    @Test
    void aReassessmentRestartsTheCountComparesWithTheInitialAndConfirmsTheGoals() throws Exception {
        putInitialAssessment().andExpect(status().isOk());
        perform(physio, put("/api/treatments/{id}/plan", treatmentId).contentType(MediaType.APPLICATION_JSON)
                .content("{\"diagnosisCode\":\"M54.5\",\"severity\":\"MODERATE\",\"plannedSessions\":10,\"reassessmentEvery\":2}")).andExpect(status().isOk());
        Long kneeGoal = goal("{\"term\":\"SHORT\",\"template\":\"IMPROVE_RANGE_OF_MOTION\","
                + "\"metricReference\":\"KNEE_FLEXION\",\"targetValue\":120,\"targetWeeks\":6}");
        Long lefsGoal = goal("{\"term\":\"LONG\",\"template\":\"IMPROVE_FUNCTION\",\"metricReference\":\"LEFS\","
                + "\"targetValue\":70,\"targetWeeks\":12}");
        insertSessions(2, "COMPLETED");

        String reassessment = """
                {"assessedOn":"%s",
                 "rom":[{"movement":"KNEE_FLEXION","side":"LEFT","activeDegrees":125}],
                 "strength":[{"muscleGroup":"KNEE_EXTENSORS","side":"LEFT","grade":4}],
                 "scales":[{"scale":"LEFS","scoredOn":"%s","score":60}],
                 "achievedGoalIds":[%d]}""".formatted(today, today, kneeGoal);
        perform(physio, post("/api/treatments/{id}/reassessments", treatmentId)
                .contentType(MediaType.APPLICATION_JSON).content(reassessment))
                .andExpect(status().isCreated())
                .andExpect(jsonPath("$.assessments[*].kind", contains("INITIAL", "REASSESSMENT")))
                .andExpect(jsonPath("$.assessments[1].completedSessionsAt").value(2))
                .andExpect(jsonPath("$.assessments[1].examination.rom[0].activeDegrees").value(125))
                // LEFS has no bands: its change from the initial score (40 to 60) against its minimal change
                .andExpect(jsonPath("$.assessments[1].examination.scales[0].change").value(20.0))
                .andExpect(jsonPath("$.assessments[1].examination.scales[0].meaningful").value(true))
                .andExpect(jsonPath("$.assessments[0].examination.scales[0].change").doesNotExist())
                .andExpect(jsonPath("$.reassessment.sinceLastAssessment").value(0))
                .andExpect(jsonPath("$.reassessment.due").value(false))
                .andExpect(jsonPath("$.goals[0].goal.status").value("ACHIEVED"))
                .andExpect(jsonPath("$.goals[0].goal.achievedOn").value(today.toString()))
                .andExpect(jsonPath("$.goals[0].currentValue").value(125.0))
                .andExpect(jsonPath("$.goals[0].reached").value(true))
                // The LEFS goal is not reached yet (60 of 70) and stays in progress
                .andExpect(jsonPath("$.goals[1].currentValue").value(60.0))
                .andExpect(jsonPath("$.goals[1].reached").value(false))
                .andExpect(jsonPath("$.goals[1].goal.status").value("IN_PROGRESS"));

        Long reassessmentId = jdbc.queryForObject("""
                SELECT id FROM assessments WHERE treatment_id = ? AND kind = 'REASSESSMENT'""", Long.class,
                treatmentId);
        assertThat(audits("CREATE", "Assessment", reassessmentId)).isEqualTo(1);
        assertThat(audits("UPDATE", "TreatmentGoal", kneeGoal)).isEqualTo(1);
        assertThat(audits("UPDATE", "TreatmentGoal", lefsGoal)).isZero();
        assertThat(jdbc.queryForObject("SELECT count(*) FROM assessments_aud WHERE id = ?", Integer.class,
                reassessmentId)).isEqualTo(1);

        int reads = audits("READ", "Treatment", treatmentId);
        perform(physio, get("/api/treatments/{id}/assessments/comparison", treatmentId))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.assessments.length()").value(2))
                .andExpect(jsonPath("$.currentPainScore").value(5));
        assertThat(audits("READ", "Treatment", treatmentId)).isEqualTo(reads + 1);
        // The clinical export has the reassessment
        perform(physio, get("/api/patients/{id}/clinical-record/export.json", patientId))
                .andExpect(jsonPath("$.clinicalRecord.treatments[0].assessment[*].title",
                        hasItem("Reevaluación del " + today.format(java.time.format.DateTimeFormatter
                                .ofPattern("dd/MM/yyyy")))));
    }

    @Test
    void aReassessmentIsValidated() throws Exception {
        String empty = "{\"assessedOn\":\"" + today + "\"}";
        reassess(empty).andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.detail").value("Registre al menos una medición o una escala en la reevaluación."));
        reassess("{\"assessedOn\":\"" + today.plusDays(1) + "\",\"strength\":[{\"muscleGroup\":\"KNEE_EXTENSORS\","
                + "\"side\":\"LEFT\",\"grade\":4}]}")
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.detail").value("La fecha no puede ser posterior a hoy."));
        String strength = "{\"assessedOn\":\"" + today + "\",\"strength\":[{\"muscleGroup\":\"KNEE_EXTENSORS\","
                + "\"side\":\"LEFT\",\"grade\":4}],\"achievedGoalIds\":[999999999]}";
        reassess(strength).andExpect(status().isNotFound())
                .andExpect(jsonPath("$.detail").value("El objetivo no existe en este tratamiento."));
        perform(physio, get("/api/treatments/{id}/assessments/comparison", 999_999_999L))
                .andExpect(status().isNotFound());

        perform(physio, patch("/api/treatments/{id}/status", treatmentId).contentType(MediaType.APPLICATION_JSON)
                .content("{\"newStatus\":\"COMPLETED\",\"reason\":\"Alta\"}")).andExpect(status().isOk());
        reassess(strength.replace(",\"achievedGoalIds\":[999999999]", ""))
                .andExpect(status().isUnprocessableContent());
        assessment().andExpect(jsonPath("$.reassessment.due").value(false));
        assertThat(jdbc.queryForObject("SELECT count(*) FROM assessments WHERE treatment_id = ? AND kind = "
                + "'REASSESSMENT'", Integer.class, treatmentId)).isZero();
    }

    @Test
    void homeListsTheDueReassessmentsAndTheRedFlagsOfTheOwnActiveTreatments() throws Exception {
        perform(physio, put("/api/treatments/{id}/plan", treatmentId).contentType(MediaType.APPLICATION_JSON)
                .content("{\"diagnosisCode\":\"M54.5\",\"severity\":\"MODERATE\",\"plannedSessions\":10,\"reassessmentEvery\":1}")).andExpect(status().isOk());
        perform(physio, put("/api/treatments/{id}/flags", treatmentId).contentType(MediaType.APPLICATION_JSON)
                .content("{\"flags\":[{\"flag\":\"SADDLE_ANESTHESIA\",\"positive\":true},"
                        + "{\"flag\":\"FEAR_AVOIDANCE\",\"positive\":true}]}")).andExpect(status().isOk());
        insertSessions(1, "COMPLETED");
        int reads = audits("READ", "Treatment", treatmentId);

        String name = "Rosa " + lastName;
        perform(physio, get("/api/physio/home"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.pendingReassessments[*].treatment.patientName", contains(name)))
                .andExpect(jsonPath("$.pendingReassessments[0].treatment.treatmentId").value(treatmentId))
                .andExpect(jsonPath("$.pendingReassessments[0].sinceLastAssessment").value(1))
                .andExpect(jsonPath("$.pendingReassessments[0].every").value(1))
                // Only the red flags: a yellow flag is an internal note, not an alert of the day
                .andExpect(jsonPath("$.redFlags[0].flags[*].code", contains("SADDLE_ANESTHESIA")))
                .andExpect(jsonPath("$.redFlags[0].treatment.diagnosisCode").value("M54.5"));
        // One READ for the treatment, listed twice
        assertThat(audits("READ", "Treatment", treatmentId)).isEqualTo(reads + 1);

        // Another physiotherapist does not see it: it is not the responsible of the treatment
        User other = createUser(Role.PHYSIOTHERAPIST, "Otro Fisio");
        perform(other, get("/api/physio/home"))
                .andExpect(jsonPath("$.pendingReassessments[*].treatment.treatmentId",
                        not(hasItem(treatmentId.intValue()))))
                .andExpect(jsonPath("$.redFlags.length()").value(0));
        for (Role role : new Role[] {Role.ADMINISTRATOR, Role.OPERATIONS_DIRECTOR, Role.PATIENT}) {
            perform(createUser(role, "Sin Acceso"), get("/api/physio/home")).andExpect(status().isForbidden());
        }
    }

    private ResultActions putInitialAssessment() throws Exception {
        return perform(physio, put("/api/treatments/{id}/initial-assessment", treatmentId)
                .contentType(MediaType.APPLICATION_JSON).content("""
                        {"assessedOn":"%s",
                         "rom":[{"movement":"KNEE_FLEXION","side":"LEFT","activeDegrees":90}],
                         "strength":[{"muscleGroup":"KNEE_EXTENSORS","side":"LEFT","grade":3}],
                         "scales":[{"scale":"LEFS","scoredOn":"%s","score":40}]}""".formatted(today, today)));
    }

    private ResultActions assessment() throws Exception {
        return perform(physio, get("/api/treatments/{id}/assessment", treatmentId)).andExpect(status().isOk());
    }

    private ResultActions reassess(String body) throws Exception {
        return perform(physio, post("/api/treatments/{id}/reassessments", treatmentId)
                .contentType(MediaType.APPLICATION_JSON).content(body));
    }

    private Long goal(String body) throws Exception {
        String created = perform(physio, post("/api/treatments/{id}/goals", treatmentId)
                .contentType(MediaType.APPLICATION_JSON).content(body))
                .andExpect(status().isCreated()).andReturn().getResponse().getContentAsString();
        return ((Number) JsonPath.read(created, "$.id")).longValue();
    }

    /** Inserts sessions after the last one, with an EVA of 5. */
    private void insertSessions(int count, String status) {
        int last = jdbc.queryForObject("SELECT coalesce(max(sequence_number), 0) FROM therapy_sessions WHERE "
                + "treatment_id = ?", Integer.class, treatmentId);
        for (int i = 1; i <= count; i++) {
            TestSessions.insert(jdbc, treatmentId, physio.getId(), last + i, today.minusDays(10 - last - i),
                    "09:00", 5, status);
        }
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
        return userRepository.save(User.create("reeval-" + UUID.randomUUID() + "@rehabelite.test",
                "not-a-real-hash", fullName, role, null, Instant.now()));
    }

}
