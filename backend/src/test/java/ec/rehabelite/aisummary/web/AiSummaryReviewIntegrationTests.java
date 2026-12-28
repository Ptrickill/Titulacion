package ec.rehabelite.aisummary.web;

import static org.assertj.core.api.Assertions.assertThat;
import static org.hamcrest.Matchers.contains;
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
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.UUID;
import org.apache.pdfbox.Loader;
import org.apache.pdfbox.pdmodel.PDDocument;
import org.apache.pdfbox.text.PDFTextStripper;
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
 * HU-17: review of an AI summary. Only its author approves it, edited or not (D107, D108), and only then is it part of
 * the clinical record and its export (D110); its author or the current responsible of the treatment may discard it with
 * a coded reason (adjustment A), and a discarded summary is never shown again (D109).
 */
@AutoConfigureMockMvc
class AiSummaryReviewIntegrationTests extends AbstractIntegrationTest {

    private static final String ONLY_AUTHOR_APPROVES = "Solo el fisioterapeuta que generó el resumen puede validarlo.";
    private static final String ONLY_AUTHOR_OR_RESPONSIBLE = "Solo el fisioterapeuta que generó el resumen o el "
            + "responsable del tratamiento puede descartarlo.";
    private static final String NOT_PENDING =
            "El resumen ya fue revisado: solo se valida o se descarta un resumen pendiente.";
    private static final String EDITED_PAIN = "La EVA bajó de 7/10 a 4/10; el fisioterapeuta lo confirma.";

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

    /** The current responsible of the treatment. */
    private User responsible;
    /** Another physiotherapist, who generates the summaries. */
    private User author;
    private Long patientId;
    private Long treatmentId;

    @BeforeEach
    void setUp() {
        LocalDate today = ClinicCalendar.today(Clock.systemUTC());
        responsible = createUser("Fisio Responsable " + TestUnique.letters(6));
        author = createUser("Fisio Autora " + TestUnique.letters(6));
        patientId = TestPatients.insert(jdbc, "Rosaura", "Revisión " + TestUnique.letters(8));
        treatmentId = TestTreatments.insertFor(jdbc, TestTreatments.insertRecord(jdbc, patientId), "ACTIVE",
                today.minusDays(20), 7, 10);
        TestTreatments.assignResponsible(jdbc, treatmentId, responsible.getId());
        TestSessions.insert(jdbc, treatmentId, responsible.getId(), 1, today.minusDays(2), "09:00", 5, "COMPLETED");
    }

    @AfterEach
    void resetGenerator() {
        generator.reset();
    }

    @Test
    void theAuthorApprovesItWithTheTextEditedAndItJoinsTheRecordWithWhoAndWhen() throws Exception {
        Long summaryId = generate(author);
        perform(author, get("/api/treatments/{id}/ai-summaries", treatmentId))
                .andExpect(jsonPath("$.summaries[0].canApprove").value(true))
                .andExpect(jsonPath("$.summaries[0].canDiscard").value(true))
                .andExpect(jsonPath("$.summaries[0].reviewedBy").isEmpty());

        perform(author, approve(summaryId, "  " + EDITED_PAIN + "\n"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.status").value("APPROVED"))
                .andExpect(jsonPath(sectionOf("painEvolution")).value(EDITED_PAIN))
                .andExpect(jsonPath(sectionOf("attendance")).value(RecordingSummaryGenerator.TEXTS.get("attendance")))
                .andExpect(jsonPath("$.reviewedBy.id").value(author.getId()))
                .andExpect(jsonPath("$.reviewedBy.fullName").value(author.getFullName()))
                .andExpect(jsonPath("$.reviewedAt").isNotEmpty())
                .andExpect(jsonPath("$.edited").value(true))
                .andExpect(jsonPath("$.canApprove").value(false))
                .andExpect(jsonPath("$.canDiscard").value(false));

        // The final sections are stored apart from the generated ones, encrypted (MEJ-06)
        String stored = jdbc.queryForObject("SELECT final_content FROM ai_summaries WHERE id = ?", String.class,
                summaryId);
        assertThat(stored).startsWith("enc:v1:");
        assertThat(TestClinicalText.decrypt(stored)).contains(EDITED_PAIN);
        assertThat(TestClinicalText.decrypt(jdbc.queryForObject("SELECT generated_content FROM ai_summaries "
                + "WHERE id = ?", String.class, summaryId))).doesNotContain(EDITED_PAIN);
        assertThat(audits(author, "STATUS_CHANGE", summaryId)).isOne();

        // Anyone reads it as approved, and a new one can be generated
        perform(responsible, get("/api/treatments/{id}/ai-summaries", treatmentId))
                .andExpect(jsonPath("$.generationBlocked").isEmpty())
                .andExpect(jsonPath("$.summaries[0].status").value("APPROVED"))
                .andExpect(jsonPath("$.summaries[0].sections[2].text").value(EDITED_PAIN))
                .andExpect(jsonPath("$.summaries[0].reviewedBy.fullName").value(author.getFullName()))
                .andExpect(jsonPath("$.summaries[0].edited").value(true));

        // The clinical export carries it, with who generated it, who approved it and when
        perform(responsible, get("/api/patients/{id}/clinical-record/export.json", patientId))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.clinicalRecord.treatments[0].aiSummaries.length()").value(1))
                .andExpect(jsonPath("$.clinicalRecord.treatments[0].aiSummaries[0].generatedByName")
                        .value(author.getFullName()))
                .andExpect(jsonPath("$.clinicalRecord.treatments[0].aiSummaries[0].reviewedByName")
                        .value(author.getFullName()))
                .andExpect(jsonPath("$.clinicalRecord.treatments[0].aiSummaries[0].reviewedAt").isNotEmpty())
                .andExpect(jsonPath("$.clinicalRecord.treatments[0].aiSummaries[0].edited").value(true))
                .andExpect(jsonPath("$.clinicalRecord.treatments[0].aiSummaries[0].sections[*].title",
                        contains("Síntesis", "Estado inicial", "Evolución del dolor", "Evolución funcional",
                                "Respuesta al tratamiento", "Intervenciones", "Objetivos", "Asistencia",
                                "Puntos a revisar")))
                .andExpect(jsonPath("$.clinicalRecord.treatments[0].aiSummaries[0].sections[2].text")
                        .value(EDITED_PAIN))
                // MEJ-24: what the system calculated goes apart from the text of the model
                .andExpect(jsonPath("$.clinicalRecord.treatments[0].aiSummaries[0].systemFacts[0].title")
                        .value("EVA inicial y actual"))
                .andExpect(jsonPath("$.clinicalRecord.treatments[0].aiSummaries[0].systemFacts[0].text")
                        .value("7/10 → 5/10"));
        byte[] pdf = perform(responsible, get("/api/patients/{id}/clinical-record/export.pdf", patientId))
                .andExpect(status().isOk()).andReturn().getResponse().getContentAsByteArray();
        try (PDDocument document = Loader.loadPDF(pdf)) {
            assertThat(new PDFTextStripper().getText(document).replaceAll("\\s+", " "))
                    .contains("Resúmenes IA validados (1)", "editado por el fisioterapeuta", "Evolución del dolor",
                            "Calculado por el sistema",
                            "el fisioterapeuta lo confirma");
        }
    }

    @Test
    void approvingTheTextAsItCameIsNotAnEdition() throws Exception {
        Long summaryId = generate(author);

        perform(author, approve(summaryId, RecordingSummaryGenerator.TEXTS.get("painEvolution")))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.edited").value(false));
    }

    @Test
    void onlyTheAuthorApprovesNotEvenTheResponsible() throws Exception {
        Long summaryId = generate(author);
        perform(responsible, get("/api/treatments/{id}/ai-summaries", treatmentId))
                .andExpect(jsonPath("$.summaries[0].canApprove").value(false))
                .andExpect(jsonPath("$.summaries[0].canDiscard").value(true));

        perform(responsible, approve(summaryId, EDITED_PAIN))
                .andExpect(status().isForbidden())
                .andExpect(jsonPath("$.detail").value(ONLY_AUTHOR_APPROVES));

        assertThat(statusOf(summaryId)).isEqualTo("PENDING_REVIEW");
        assertThat(jdbc.queryForObject("SELECT count(*) FROM audit_logs WHERE user_id = ? AND action = "
                + "'ACCESS_DENIED' AND entity_type = 'ai-summaries' AND entity_id = ?", Integer.class,
                responsible.getId(), summaryId)).isOne();
    }

    @Test
    void theResponsibleDiscardsAPendingSummaryOfAnotherAuthorAndItIsNeverShownAgain() throws Exception {
        Long summaryId = generate(author);

        perform(responsible, discard(summaryId, "AUTHOR_UNAVAILABLE")).andExpect(status().isNoContent());

        assertThat(jdbc.queryForMap("SELECT status, discard_reason, reviewed_by_id, final_content FROM ai_summaries "
                + "WHERE id = ?", summaryId))
                .containsEntry("status", "DISCARDED")
                .containsEntry("discard_reason", "AUTHOR_UNAVAILABLE")
                .containsEntry("reviewed_by_id", responsible.getId())
                .containsEntry("final_content", null);
        assertThat(audits(responsible, "STATUS_CHANGE", summaryId)).isOne();
        // Only the audit keeps it: neither the tab nor the export show it, and another one can be generated
        perform(author, get("/api/treatments/{id}/ai-summaries", treatmentId))
                .andExpect(jsonPath("$.summaries.length()").value(0))
                .andExpect(jsonPath("$.generationBlocked").isEmpty());
        perform(author, get("/api/patients/{id}/clinical-record/export.json", patientId))
                .andExpect(jsonPath("$.clinicalRecord.treatments[0].aiSummaries.length()").value(0));
    }

    @Test
    void neitherAPendingNorADiscardedSummaryIsExported() throws Exception {
        Long discarded = generate(author);
        perform(author, discard(discarded, "INACCURATE")).andExpect(status().isNoContent());
        generate(author);

        perform(author, get("/api/patients/{id}/clinical-record/export.json", patientId))
                .andExpect(jsonPath("$.clinicalRecord.treatments[0].aiSummaries.length()").value(0));
    }

    @Test
    void someoneWhoIsNeitherTheAuthorNorTheResponsibleCannotDiscard() throws Exception {
        Long summaryId = generate(author);
        User stranger = createUser("Fisio Ajena " + TestUnique.letters(6));
        perform(stranger, get("/api/treatments/{id}/ai-summaries", treatmentId))
                .andExpect(jsonPath("$.summaries[0].canApprove").value(false))
                .andExpect(jsonPath("$.summaries[0].canDiscard").value(false));

        perform(stranger, discard(summaryId, "INACCURATE"))
                .andExpect(status().isForbidden())
                .andExpect(jsonPath("$.detail").value(ONLY_AUTHOR_OR_RESPONSIBLE));
        assertThat(statusOf(summaryId)).isEqualTo("PENDING_REVIEW");
    }

    @Test
    void aSummaryIsReviewedOnlyOnce() throws Exception {
        Long approved = generate(author);
        perform(author, approve(approved, EDITED_PAIN)).andExpect(status().isOk());
        perform(author, approve(approved, "Otra versión")).andExpect(status().isUnprocessableContent())
                .andExpect(jsonPath("$.detail").value(NOT_PENDING));
        perform(author, discard(approved, "OUTDATED")).andExpect(status().isUnprocessableContent())
                .andExpect(jsonPath("$.detail").value(NOT_PENDING));

        Long discarded = generate(author);
        perform(author, discard(discarded, "OUTDATED")).andExpect(status().isNoContent());
        perform(author, approve(discarded, EDITED_PAIN)).andExpect(status().isUnprocessableContent());
        assertThat(statusOf(approved)).isEqualTo("APPROVED");
        assertThat(statusOf(discarded)).isEqualTo("DISCARDED");
    }

    @Test
    void aPatientWhoCannotReceiveCareGetsNoApprovalButThePendingSummaryCanBeDiscarded() throws Exception {
        Long summaryId = generate(author);
        jdbc.update("UPDATE patient_consents SET revoked_at = now(), revoked_by = ?, revocation_channel = "
                + "'PHYSICAL_SIGNATURE' WHERE patient_id = ?", responsible.getId(), patientId);
        perform(author, get("/api/treatments/{id}/ai-summaries", treatmentId))
                .andExpect(jsonPath("$.summaries[0].canApprove").value(false))
                .andExpect(jsonPath("$.summaries[0].canDiscard").value(true));

        perform(author, approve(summaryId, EDITED_PAIN))
                .andExpect(status().isUnprocessableContent())
                .andExpect(jsonPath("$.detail").value("El paciente no tiene un consentimiento vigente para el "
                        + "tratamiento de sus datos. Debe aceptarlo con el código o el enlace que recibe en su correo."));
        perform(author, discard(summaryId, "OUTDATED")).andExpect(status().isNoContent());
    }

    @Test
    void theSectionsAndTheReasonAreValidated() throws Exception {
        Long summaryId = generate(author);

        perform(author, approve(summaryId, "   ")).andExpect(status().isBadRequest());
        perform(author, approve(summaryId, "x".repeat(4001))).andExpect(status().isBadRequest());
        // MEJ-24: exactly the sections of the summary, each one once
        Map<String, String> missing = new LinkedHashMap<>(RecordingSummaryGenerator.TEXTS);
        missing.remove("goals");
        Map<String, String> unknown = new LinkedHashMap<>(RecordingSummaryGenerator.TEXTS);
        unknown.put("diagnosis", "Otra sección");
        String repeated = RecordingSummaryGenerator.approvalBody(RecordingSummaryGenerator.TEXTS)
                .replace("]}", ",{\"key\":\"goals\",\"text\":\"Otra vez\"}]}");
        for (String body : List.of(RecordingSummaryGenerator.approvalBody(missing),
                RecordingSummaryGenerator.approvalBody(unknown), repeated)) {
            perform(author, approveWith(summaryId, body)).andExpect(status().isBadRequest())
                    .andExpect(jsonPath("$.detail").value(
                            "Envíe cada sección del resumen una sola vez y con su texto."));
        }
        perform(author, approveWith(summaryId, "{\"sections\":[]}")).andExpect(status().isBadRequest());
        perform(author, approveWith(summaryId, "{}")).andExpect(status().isBadRequest());
        perform(author, post("/api/ai-summaries/{id}/discard", summaryId).contentType(MediaType.APPLICATION_JSON)
                .content("{}")).andExpect(status().isBadRequest());
        perform(author, discard(summaryId, "BORING")).andExpect(status().isBadRequest());
        assertThat(statusOf(summaryId)).isEqualTo("PENDING_REVIEW");
    }

    /** MEJ-24 (D179): a summary of HU-16, with its five sections and no facts, is still read, approved and exported. */
    @Test
    void aSummaryOfTheFirstFormatIsReadApprovedAndExportedWithItsFiveSections() throws Exception {
        Long summaryId = jdbc.queryForObject("""
                INSERT INTO ai_summaries (treatment_id, generated_by_id, generated_content, model, sessions_included,
                                          last_session_sequence)
                VALUES (?, ?, ?, 'claude-opus-5-5', 1, 1) RETURNING id""", Long.class, treatmentId, author.getId(),
                TestClinicalText.encrypt(RecordingSummaryGenerator.V1_CONTENT));
        String[] titles = {"Evolución del dolor", "Respuesta al tratamiento", "Intervenciones", "Asistencia",
                "Puntos a revisar"};
        perform(author, get("/api/treatments/{id}/ai-summaries", treatmentId))
                .andExpect(jsonPath("$.summaries[0].format").value(1))
                .andExpect(jsonPath("$.summaries[0].systemFacts").isEmpty())
                .andExpect(jsonPath("$.summaries[0].sections[*].title", contains(titles)))
                .andExpect(jsonPath("$.summaries[0].sections[0].text").value("La EVA bajó de 7/10 a 4/10."));

        // The nine sections are not the ones of this summary
        perform(author, approve(summaryId, EDITED_PAIN)).andExpect(status().isBadRequest());
        Map<String, String> texts = new LinkedHashMap<>();
        texts.put("painEvolution", "La EVA bajó de 7/10 a 4/10.");
        texts.put("treatmentResponse", "La tolerancia fue buena.");
        texts.put("interventions", "Se aplicó terapia manual.");
        texts.put("attendance", "Tres sesiones realizadas de diez.");
        texts.put("pointsToReview", "Revisar el objetivo de corto plazo.");
        perform(author, approveWith(summaryId, RecordingSummaryGenerator.approvalBody(texts)))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.format").value(1))
                .andExpect(jsonPath("$.edited").value(false));

        perform(author, get("/api/patients/{id}/clinical-record/export.json", patientId))
                .andExpect(jsonPath("$.clinicalRecord.treatments[0].aiSummaries[0].sections[*].title",
                        contains(titles)))
                .andExpect(jsonPath("$.clinicalRecord.treatments[0].aiSummaries[0].systemFacts.length()").value(0));
    }

    @Test
    void anUnknownSummaryIsNotFound() throws Exception {
        long unknown = 9_000_000_000L + TestUnique.entityId();
        perform(author, approve(unknown, EDITED_PAIN)).andExpect(status().isNotFound())
                .andExpect(jsonPath("$.detail").value("El resumen no existe."));
        perform(author, discard(unknown, "OUTDATED")).andExpect(status().isNotFound());
    }

    private Long generate(User user) throws Exception {
        String body = perform(user, post("/api/treatments/{id}/ai-summaries", treatmentId))
                .andExpect(status().isCreated()).andReturn().getResponse().getContentAsString();
        return ((Number) JsonPath.read(body, "$.id")).longValue();
    }

    /** Approves with the sections of the model, except the pain evolution. */
    private static MockHttpServletRequestBuilder approve(Long summaryId, String painEvolution) {
        return approveWith(summaryId, RecordingSummaryGenerator.approvalBody("painEvolution", painEvolution));
    }

    private static MockHttpServletRequestBuilder approveWith(Long summaryId, String body) {
        return post("/api/ai-summaries/{id}/approve", summaryId).contentType(MediaType.APPLICATION_JSON)
                .content(body);
    }

    private static String sectionOf(String key) {
        return "$.sections[?(@.key == '" + key + "')].text";
    }

    private static MockHttpServletRequestBuilder discard(Long summaryId, String reason) {
        return post("/api/ai-summaries/{id}/discard", summaryId).contentType(MediaType.APPLICATION_JSON)
                .content("{\"reason\":\"" + reason + "\"}");
    }

    private String statusOf(Long summaryId) {
        return jdbc.queryForObject("SELECT status FROM ai_summaries WHERE id = ?", String.class, summaryId);
    }

    private int audits(User user, String action, Long summaryId) {
        return jdbc.queryForObject("SELECT count(*) FROM audit_logs WHERE user_id = ? AND action = ? "
                + "AND entity_type = 'AiSummary' AND entity_id = ?", Integer.class, user.getId(), action, summaryId);
    }

    private ResultActions perform(User user, MockHttpServletRequestBuilder request) throws Exception {
        return mockMvc.perform(request.header(HttpHeaders.AUTHORIZATION,
                "Bearer " + tokenService.issue(user, Instant.now()).token()));
    }

    private User createUser(String fullName) {
        return userRepository.save(User.create("revision-" + UUID.randomUUID() + "@rehabelite.test",
                "not-a-real-hash", fullName, Role.PHYSIOTHERAPIST, null, Instant.now()));
    }

}
