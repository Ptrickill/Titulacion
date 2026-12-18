package ec.rehabelite.aisummary.web;

import static org.assertj.core.api.Assertions.assertThat;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import com.jayway.jsonpath.JsonPath;
import ec.rehabelite.AbstractIntegrationTest;
import ec.rehabelite.TestClinicalText;
import ec.rehabelite.TestPatients;
import ec.rehabelite.TestSessions;
import ec.rehabelite.TestTreatments;
import ec.rehabelite.TestUnique;
import ec.rehabelite.aisummary.application.RecordingSummaryGenerator;
import ec.rehabelite.auth.Role;
import ec.rehabelite.auth.application.JwtTokenService;
import ec.rehabelite.auth.domain.User;
import ec.rehabelite.auth.domain.UserRepository;
import ec.rehabelite.shared.domain.ClinicCalendar;
import java.time.Clock;
import java.time.Instant;
import java.time.LocalDate;
import java.util.UUID;
import org.junit.jupiter.api.AfterEach;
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
 * HU-16: AI summaries of the sessions of a treatment. What is sent is only coded data (D98) and is exactly what the
 * physiotherapist can read first (D99); a summary waits for review, one per treatment (D100); a failure of the model
 * saves nothing (D102). The Claude API is never called: {@link RecordingSummaryGenerator} answers.
 */
@AutoConfigureMockMvc
class AiSummaryIntegrationTests extends AbstractIntegrationTest {

    private static final String PENDING = "Ya hay un resumen pendiente de revisión para este tratamiento. "
            + "Valídelo o descártelo antes de generar otro.";
    private static final String NO_COMPLETED = "El tratamiento aún no tiene sesiones realizadas para resumir.";
    private static final String UNAVAILABLE =
            "El asistente de IA no está disponible en este momento. Intente más tarde.";
    private static final String CUSTOM_GOAL = "Cargar a su nieta sin dolor";

    @Autowired
    private MockMvc mockMvc;

    @Autowired
    private UserRepository userRepository;

    @Autowired
    private JwtTokenService tokenService;

    @Autowired
    private JdbcTemplate jdbc;

    @Autowired
    private RecordingSummaryGenerator generator;

    private User physio;
    private String lastName;
    private Long patientId;
    private Long treatmentId;
    private LocalDate today;

    @BeforeEach
    void setUp() throws Exception {
        today = ClinicCalendar.today(Clock.systemUTC());
        lastName = "Resumen " + TestUnique.letters(8);
        physio = createUser(Role.PHYSIOTHERAPIST, "Fisio Resumen " + TestUnique.letters(6));
        patientId = TestPatients.insert(jdbc, "Rosaura", lastName);
        treatmentId = TestTreatments.insertFor(jdbc, TestTreatments.insertRecord(jdbc, patientId), "ACTIVE",
                today.minusDays(20), 7, 10);
        TestTreatments.assignResponsible(jdbc, treatmentId, physio.getId());
        Long plan = jdbc.queryForObject("INSERT INTO treatment_plans (treatment_id, frequency_per_week) VALUES (?, 3) "
                + "RETURNING id", Long.class, treatmentId);
        jdbc.update("INSERT INTO treatment_plan_interventions (plan_id, intervention_code) VALUES (?, 'TENS'), "
                + "(?, 'MANUAL_THERAPY')", plan, plan);
        jdbc.update("""
                INSERT INTO treatment_goals (treatment_id, term, template_code, metric, target_value, target_weeks)
                VALUES (?, 'SHORT', 'REDUCE_PAIN', 'PAIN_SCORE', 3, 4)""", treatmentId);
        jdbc.update("""
                INSERT INTO treatment_goals (treatment_id, term, description, metric, target_weeks)
                VALUES (?, 'LONG', ?, 'OTHER', 12)""", treatmentId, TestClinicalText.encrypt(CUSTOM_GOAL));
        // A SOAP session of yesterday through the API, and a session the patient missed before it
        TestSessions.insert(jdbc, treatmentId, physio.getId(), 1, today.minusDays(5), "09:00", 7, "NO_SHOW");
        perform(physio, post("/api/treatments/{id}/therapy-sessions", treatmentId)
                .contentType(MediaType.APPLICATION_JSON).content("""
                        {"sessionDate":"%s","sessionTime":"09:30","sessionType":"Fisioterapia lumbar mecánica",
                         "activitiesPerformed":"Movilización lumbar suave","clinicalObservations":"Nota interna rara",
                         "patientInstructions":"Calor local en casa","painScore":4,"progressStatus":"IMPROVING",
                         "status":"COMPLETED","comparedToPrevious":"BETTER","tolerance":"GOOD",
                         "interventions":[{"intervention":"TENS","durationMinutes":10}],
                         "homeExercises":[{"exercise":"GLUTE_BRIDGE","sets":3,"repetitions":10,"timesPerDay":2}]}"""
                        .formatted(today.minusDays(1))))
                .andExpect(status().isCreated());
    }

    @AfterEach
    void resetGenerator() {
        generator.reset();
    }

    @Test
    void theInputCarriesOnlyCodedDataAndItsReadIsAudited() throws Exception {
        String text = JsonPath.read(perform(physio, get("/api/treatments/{id}/ai-summaries/input", treatmentId))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.sessionsIncluded").value(2))
                .andExpect(jsonPath("$.completedSessions").value(1))
                .andExpect(jsonPath("$.lastSessionSequence").value(2))
                .andReturn().getResponse().getContentAsString(), "$.text");

        assertThat(text)
                .contains("- Diagnóstico CIE-10: M54.5", "- Estado: En curso", "- Gravedad: Moderada",
                        "- EVA inicial: 7/10", "- Sesiones planificadas: 10", "- Frecuencia prevista: 3 por semana",
                        "- Intervenciones previstas: ", "TENS",
                        "- Corto plazo: Reducir el dolor · meta 3 (EVA) · 4 semanas · en curso",
                        "- Largo plazo: Objetivo propio del fisioterapeuta · 12 semanas · en curso",
                        "Sesiones registradas (2)", "Sesión 1 · día 16 del tratamiento · No asistió\n",
                        "Sesión 2 · día 20 del tratamiento · Realizada · EVA 4/10",
                        "  - Comparado con la sesión anterior: ", "  - Tolerancia: ", "  - Intervenciones: ",
                        "(10 min)", "  - Ejercicios para casa: ")
                // Nothing that identifies the patient, no free text the physiotherapist wrote, no dates
                .doesNotContain("Rosaura", lastName, TestPatients.nationalIdOf(jdbc, patientId), physio.getFullName(),
                        CUSTOM_GOAL, "Movilización lumbar suave", "Nota interna rara", "Calor local",
                        "Fisioterapia lumbar mecánica", "Dolor lumbar", "Reducir el dolor\n", "Mejorando",
                        "IMPROVING", today.minusDays(1).toString(), "paciente@rehabelite.test");
        assertThat(audits("READ", "Treatment", treatmentId)).isOne();
    }

    @Test
    void generatingSendsThatInputAndSavesAPendingSummary() throws Exception {
        String input = JsonPath.read(perform(physio, get("/api/treatments/{id}/ai-summaries/input", treatmentId))
                .andReturn().getResponse().getContentAsString(), "$.text");

        String body = perform(physio, post("/api/treatments/{id}/ai-summaries", treatmentId))
                .andExpect(status().isCreated())
                .andExpect(jsonPath("$.status").value("PENDING_REVIEW"))
                .andExpect(jsonPath("$.model").value(RecordingSummaryGenerator.MODEL))
                .andExpect(jsonPath("$.sessionsIncluded").value(2))
                .andExpect(jsonPath("$.lastSessionSequence").value(2))
                .andExpect(jsonPath("$.newerSessions").value(false))
                .andExpect(jsonPath("$.generatedBy.id").value(physio.getId()))
                .andExpect(jsonPath("$.generatedBy.fullName").value(physio.getFullName()))
                .andExpect(jsonPath("$.sections.painEvolution")
                        .value(RecordingSummaryGenerator.SECTIONS.painEvolution()))
                .andExpect(jsonPath("$.sections.pointsToReview")
                        .value(RecordingSummaryGenerator.SECTIONS.pointsToReview()))
                .andReturn().getResponse().getContentAsString();
        Long summaryId = ((Number) JsonPath.read(body, "$.id")).longValue();

        assertThat(generator.inputs().getLast()).isEqualTo(input);
        // The sections are stored as JSON, encrypted (MEJ-06)
        String stored = jdbc.queryForObject("SELECT generated_content FROM ai_summaries WHERE id = ?", String.class,
                summaryId);
        assertThat(stored).startsWith("enc:v1:");
        assertThat(TestClinicalText.decrypt(stored)).contains("\"painEvolution\":");
        assertThat(audits("EXPORT", "Treatment", treatmentId)).isOne();
        assertThat(audits("CREATE", "AiSummary", summaryId)).isOne();

        perform(physio, get("/api/treatments/{id}/ai-summaries", treatmentId))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.available").value(true))
                .andExpect(jsonPath("$.generationBlocked").value(PENDING))
                .andExpect(jsonPath("$.summaries.length()").value(1))
                .andExpect(jsonPath("$.summaries[0].id").value(summaryId))
                .andExpect(jsonPath("$.summaries[0].sections.attendance")
                        .value(RecordingSummaryGenerator.SECTIONS.attendance()));
        assertThat(audits("READ", "AiSummary", summaryId)).isOne();

        // A newer session makes the summary say it does not cover it
        TestSessions.insert(jdbc, treatmentId, physio.getId(), 3, today, "08:00", 3, "COMPLETED");
        perform(physio, get("/api/treatments/{id}/ai-summaries", treatmentId))
                .andExpect(jsonPath("$.summaries[0].newerSessions").value(true));
    }

    @Test
    void aTreatmentHasOnePendingSummaryAtATime() throws Exception {
        perform(physio, post("/api/treatments/{id}/ai-summaries", treatmentId)).andExpect(status().isCreated());
        int sent = generator.inputs().size();

        perform(physio, post("/api/treatments/{id}/ai-summaries", treatmentId))
                .andExpect(status().isUnprocessableContent())
                .andExpect(jsonPath("$.detail").value(PENDING));
        assertThat(generator.inputs()).hasSize(sent);
        assertThat(summaries()).isOne();
        assertThat(audits("EXPORT", "Treatment", treatmentId)).isOne();
    }

    @Test
    void aSummarySavedWhileTheModelWritesWinsAndTheSecondIsNotSaved() throws Exception {
        generator.beforeAnswer(() -> jdbc.update("""
                INSERT INTO ai_summaries (treatment_id, generated_by_id, generated_content, model, sessions_included,
                                          last_session_sequence)
                VALUES (?, ?, ?, 'claude-opus-5-5', 2, 2)""", treatmentId, physio.getId(),
                TestClinicalText.encrypt("{}")));

        perform(physio, post("/api/treatments/{id}/ai-summaries", treatmentId))
                .andExpect(status().isUnprocessableContent())
                .andExpect(jsonPath("$.detail").value(PENDING));
        assertThat(summaries()).isOne();
    }

    @Test
    void withoutACompletedSessionNothingIsSent() throws Exception {
        Long other = TestTreatments.insertFor(jdbc, TestTreatments.insertRecord(jdbc,
                TestPatients.insert(jdbc, "Otra", lastName)), "ACTIVE", today.minusDays(10), 6, 8);
        TestSessions.insert(jdbc, other, physio.getId(), 1, today.minusDays(2), "10:00", 6, "RESCHEDULED");
        int sent = generator.inputs().size();

        perform(physio, get("/api/treatments/{id}/ai-summaries", other))
                .andExpect(jsonPath("$.generationBlocked").value(NO_COMPLETED))
                .andExpect(jsonPath("$.summaries.length()").value(0));
        perform(physio, post("/api/treatments/{id}/ai-summaries", other))
                .andExpect(status().isUnprocessableContent())
                .andExpect(jsonPath("$.detail").value(NO_COMPLETED));
        assertThat(generator.inputs()).hasSize(sent);
        assertThat(audits("EXPORT", "Treatment", other)).isZero();
    }

    @Test
    void aPatientWhoCannotReceiveCareGetsNoSummary() throws Exception {
        jdbc.update("UPDATE patient_consents SET revoked_at = now(), revoked_by = ?, revocation_channel = "
                + "'PHYSICAL_SIGNATURE' WHERE patient_id = ?", physio.getId(), patientId);
        int sent = generator.inputs().size();

        perform(physio, post("/api/treatments/{id}/ai-summaries", treatmentId))
                .andExpect(status().isUnprocessableContent())
                .andExpect(jsonPath("$.detail").value("El paciente no tiene un consentimiento vigente para el "
                        + "tratamiento de sus datos. Debe aceptarlo con el código o el enlace que recibe en su correo."));
        perform(physio, get("/api/treatments/{id}/ai-summaries", treatmentId))
                .andExpect(jsonPath("$.generationBlocked").value("El paciente no tiene un consentimiento vigente "
                        + "para el tratamiento de sus datos. Debe aceptarlo con el código o el enlace que recibe en su correo."));
        assertThat(generator.inputs()).hasSize(sent);
    }

    @Test
    void withoutTheAssistantNoDataLeavesAndNothingIsSaved() throws Exception {
        generator.unavailable();
        int sent = generator.inputs().size();

        perform(physio, get("/api/treatments/{id}/ai-summaries", treatmentId))
                .andExpect(jsonPath("$.available").value(false));
        perform(physio, post("/api/treatments/{id}/ai-summaries", treatmentId))
                .andExpect(status().isServiceUnavailable())
                .andExpect(jsonPath("$.detail").value(UNAVAILABLE));
        assertThat(generator.inputs()).hasSize(sent);
        assertThat(summaries()).isZero();
        assertThat(audits("EXPORT", "Treatment", treatmentId)).isZero();
    }

    @Test
    void aFailureOfTheModelSavesNothing() throws Exception {
        generator.failing();

        perform(physio, post("/api/treatments/{id}/ai-summaries", treatmentId))
                .andExpect(status().isServiceUnavailable())
                .andExpect(jsonPath("$.detail").value(UNAVAILABLE));
        assertThat(summaries()).isZero();
        assertThat(audits("CREATE", "AiSummary", null)).isZero();
        // The data did leave for the processor: the export stays in the audit
        assertThat(audits("EXPORT", "Treatment", treatmentId)).isOne();
    }

    @Test
    void anUnknownTreatmentIsNotFound() throws Exception {
        long unknown = 9_000_000_000L + TestUnique.entityId();
        perform(physio, get("/api/treatments/{id}/ai-summaries", unknown)).andExpect(status().isNotFound())
                .andExpect(jsonPath("$.detail").value("El tratamiento no existe."));
        perform(physio, get("/api/treatments/{id}/ai-summaries/input", unknown)).andExpect(status().isNotFound());
        perform(physio, post("/api/treatments/{id}/ai-summaries", unknown)).andExpect(status().isNotFound());
    }

    private int summaries() {
        return jdbc.queryForObject("SELECT count(*) FROM ai_summaries WHERE treatment_id = ?", Integer.class,
                treatmentId);
    }

    /** Audit entries of the physiotherapist; a null id counts every entry of the entity type. */
    private int audits(String action, String entityType, Long entityId) {
        return entityId == null
                ? jdbc.queryForObject("SELECT count(*) FROM audit_logs WHERE user_id = ? AND action = ? "
                        + "AND entity_type = ?", Integer.class, physio.getId(), action, entityType)
                : jdbc.queryForObject("SELECT count(*) FROM audit_logs WHERE user_id = ? AND action = ? "
                        + "AND entity_type = ? AND entity_id = ?", Integer.class, physio.getId(), action, entityType,
                        entityId);
    }

    private ResultActions perform(User user, MockHttpServletRequestBuilder request) throws Exception {
        return mockMvc.perform(request.header(HttpHeaders.AUTHORIZATION,
                "Bearer " + tokenService.issue(user, Instant.now()).token()));
    }

    private User createUser(Role role, String fullName) {
        return userRepository.save(User.create("resumen-" + UUID.randomUUID() + "@rehabelite.test",
                "not-a-real-hash", fullName, role, null, Instant.now()));
    }

}
