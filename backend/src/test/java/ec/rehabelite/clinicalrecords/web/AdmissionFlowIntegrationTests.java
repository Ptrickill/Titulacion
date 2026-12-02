package ec.rehabelite.clinicalrecords.web;

import static org.assertj.core.api.Assertions.assertThat;
import static org.hamcrest.Matchers.contains;
import static org.hamcrest.Matchers.empty;
import static org.hamcrest.Matchers.nullValue;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.patch;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.put;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import ec.rehabelite.AbstractIntegrationTest;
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
import java.util.Map;
import java.util.UUID;
import org.apache.pdfbox.Loader;
import org.apache.pdfbox.pdmodel.PDDocument;
import org.apache.pdfbox.text.PDFTextStripper;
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
 * MEJ-13 (D81–D88): a new record asks only for the chief complaint and its treatment starts in assessment; the pain
 * map gives the initial EVA and "Diagnóstico y plan" the diagnosis, the severity and the sessions, and with all of them
 * the treatment becomes active. A treatment in assessment has no sessions, the reports and the portal do not count it,
 * and one abandoned during its assessment shows "Sin diagnóstico (valoración no completada)"; reactivating it goes back
 * to the assessment.
 */
@AutoConfigureMockMvc
class AdmissionFlowIntegrationTests extends AbstractIntegrationTest {

    private static final String NO_DIAGNOSIS = "Sin diagnóstico (valoración no completada)";

    @Autowired
    private MockMvc mockMvc;

    @Autowired
    private UserRepository userRepository;

    @Autowired
    private JwtTokenService tokenService;

    @Autowired
    private JdbcTemplate jdbc;

    private User physio;
    private User director;
    private User account;
    private Long patientId;
    private Long treatmentId;
    private LocalDate today;

    @BeforeEach
    void setUp() throws Exception {
        String suffix = TestUnique.letters(8);
        physio = createUser(Role.PHYSIOTHERAPIST, "Fisio Admisión " + suffix);
        director = createUser(Role.OPERATIONS_DIRECTOR, "Dirección Admisión");
        account = createUser(Role.PATIENT, "Paciente Admisión");
        patientId = TestPatients.insert(jdbc, "Rosa", "Admisión " + suffix);
        jdbc.update("UPDATE patients SET portal_user_id = ? WHERE id = ?", account.getId(), patientId);
        perform(physio, post("/api/patients/{id}/clinical-record", patientId).contentType(MediaType.APPLICATION_JSON)
                .content("{\"treatment\":{\"chiefComplaint\":\"Dolor lumbar al levantar peso\"}}"))
                .andExpect(status().isCreated());
        treatmentId = jdbc.queryForObject("""
                SELECT t.id FROM treatments t JOIN clinical_records r ON r.id = t.clinical_record_id
                WHERE r.patient_id = ?""", Long.class, patientId);
        today = ClinicCalendar.today(Clock.systemUTC());
    }

    @Test
    void aTreatmentInAssessmentShowsWhatItNeedsAndHasNoSessions() throws Exception {
        perform(physio, get("/api/treatments/{id}/assessment", treatmentId))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.header.status").value("IN_ASSESSMENT"))
                .andExpect(jsonPath("$.header.active").value(false))
                .andExpect(jsonPath("$.header.diagnosisCode").value(nullValue()))
                .andExpect(jsonPath("$.header.severity").value(nullValue()))
                .andExpect(jsonPath("$.header.initialPainScore").value(nullValue()))
                .andExpect(jsonPath("$.header.currentPainScore").value(nullValue()))
                .andExpect(jsonPath("$.header.plannedSessions").value(nullValue()))
                .andExpect(jsonPath("$.header.missingToStart")
                        .value(contains("DIAGNOSIS", "SEVERITY", "PLAN", "PAIN_MAP")))
                .andExpect(jsonPath("$.editBlocked").value(nullValue()))
                .andExpect(jsonPath("$.reassessment.due").value(false));

        perform(physio, post("/api/treatments/{id}/therapy-sessions", treatmentId)
                .contentType(MediaType.APPLICATION_JSON).content(TestSessions.body(today, 5, "Movilización", "")))
                .andExpect(status().isUnprocessableContent())
                .andExpect(jsonPath("$.detail").value("Complete la valoración (diagnóstico, severidad, plan y mapa "
                        + "del dolor) antes de registrar sesiones."));
        // The timeline does not fail without the initial EVA nor the diagnosis
        perform(physio, get("/api/treatments/{id}/timeline", treatmentId))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.treatment.inAssessment").value(true))
                .andExpect(jsonPath("$.treatment.initialPainScore").value(nullValue()))
                .andExpect(jsonPath("$.treatment.diagnosis").value(nullValue()))
                .andExpect(jsonPath("$.painCurve").value(empty()));
        // It can only be abandoned; it becomes active by itself
        perform(physio, get("/api/treatments/{id}/history", treatmentId))
                .andExpect(jsonPath("$.allowedNextStatuses").value(contains("ABANDONED")));
        changeStatus("ACTIVE", "Listo").andExpect(status().isUnprocessableContent());
        // A reassessment needs an active treatment
        perform(physio, post("/api/treatments/{id}/reassessments", treatmentId).contentType(MediaType.APPLICATION_JSON)
                .content("{\"assessedOn\":\"%s\",\"strength\":[{\"muscleGroup\":\"TRUNK_FLEXORS\",\"side\":\"NONE\","
                        .formatted(today) + "\"grade\":4}]}"))
                .andExpect(status().isUnprocessableContent())
                .andExpect(jsonPath("$.detail").value("Solo se reevalúa un tratamiento activo."));
    }

    @Test
    void thePainMapGivesTheInitialEvaAndThePlanCompletesTheAssessment() throws Exception {
        savePainMap("[{\"zone\":\"LUMBAR_SPINE\",\"intensity\":6},{\"zone\":\"KNEE_FRONT_LEFT\",\"intensity\":8}]");
        assertThat(treatmentRow()).containsEntry("initial_pain_score", 8)
                .containsEntry("status", "IN_ASSESSMENT");
        // "Sin dolor": 0
        savePainMap("[]");
        assertThat(treatmentRow()).containsEntry("initial_pain_score", 0);

        perform(physio, put("/api/treatments/{id}/plan", treatmentId).contentType(MediaType.APPLICATION_JSON)
                .content("{\"diagnosisCode\":\"Z99.9\",\"severity\":\"SEVERE\",\"plannedSessions\":12}"))
                .andExpect(status().isUnprocessableContent())
                .andExpect(jsonPath("$.detail").value("El diagnóstico CIE-10 no existe en el catálogo."));
        perform(physio, put("/api/treatments/{id}/plan", treatmentId).contentType(MediaType.APPLICATION_JSON)
                .content("{\"plannedSessions\":12}"))
                .andExpect(status().isBadRequest());
        perform(physio, put("/api/treatments/{id}/plan", treatmentId).contentType(MediaType.APPLICATION_JSON)
                .content("{\"diagnosisCode\":\" m54.5 \",\"severity\":\"SEVERE\",\"plannedSessions\":12}"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.diagnosisCode").value("M54.5"))
                .andExpect(jsonPath("$.diagnosisDescription").value("Lumbago no especificado"))
                .andExpect(jsonPath("$.severity").value("SEVERE"))
                .andExpect(jsonPath("$.treatmentStatus").value("ACTIVE"));

        assertThat(treatmentRow()).containsEntry("status", "ACTIVE").containsEntry("diagnosis_code", "M54.5")
                .containsEntry("severity", "SEVERE").containsEntry("planned_sessions", 12)
                .containsEntry("initial_pain_score", 0);
        perform(physio, get("/api/treatments/{id}/history", treatmentId))
                .andExpect(jsonPath("$.status").value("ACTIVE"))
                .andExpect(jsonPath("$.statusChanges[0].previousStatus").value("IN_ASSESSMENT"))
                .andExpect(jsonPath("$.statusChanges[0].newStatus").value("ACTIVE"))
                .andExpect(jsonPath("$.statusChanges[0].reason").value("Valoración inicial completada."))
                .andExpect(jsonPath("$.statusChanges[0].changedById").value(physio.getId()));
        perform(physio, get("/api/treatments/{id}/assessment", treatmentId))
                .andExpect(jsonPath("$.header.missingToStart").value(empty()))
                .andExpect(jsonPath("$.header.currentPainScore").value(0));
        // Now the sessions are registered, and the map still sets the initial EVA of an active treatment
        perform(physio, post("/api/treatments/{id}/therapy-sessions", treatmentId)
                .contentType(MediaType.APPLICATION_JSON).content(TestSessions.body(today, 5, "Movilización", "")))
                .andExpect(status().isCreated());
        savePainMap("[{\"zone\":\"LUMBAR_SPINE\",\"intensity\":7}]");
        assertThat(treatmentRow()).containsEntry("initial_pain_score", 7).containsEntry("status", "ACTIVE");
    }

    @Test
    void theReportsAndThePortalSkipATreatmentInAssessmentAndShowOneAbandonedWithoutDiagnosis() throws Exception {
        perform(director, get("/api/reports/summary").param("physiotherapistId", physio.getId().toString()))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.treatments.active").value(0))
                .andExpect(jsonPath("$.treatments.abandoned").value(0))
                .andExpect(jsonPath("$.treatments.inAssessment").doesNotExist());
        perform(director, get("/api/reports/treatments").param("physiotherapistId", physio.getId().toString()))
                .andExpect(jsonPath("$.totalElements").value(0));
        perform(account, get("/api/portal/treatments")).andExpect(status().isOk()).andExpect(jsonPath("$").value(empty()));
        perform(account, get("/api/portal/treatments/{id}/progress", treatmentId)).andExpect(status().isForbidden());

        changeStatus("ABANDONED", "No volvió después de la evaluación").andExpect(status().isOk());

        perform(director, get("/api/reports/summary").param("physiotherapistId", physio.getId().toString()))
                .andExpect(jsonPath("$.treatments.abandoned").value(1));
        perform(director, get("/api/reports/treatments").param("physiotherapistId", physio.getId().toString()))
                .andExpect(jsonPath("$.totalElements").value(1))
                .andExpect(jsonPath("$.content[0].diagnosis").value(nullValue()))
                .andExpect(jsonPath("$.content[0].status").value("ABANDONED"));
        byte[] pdf = perform(director, get("/api/reports/summary.pdf")
                .param("physiotherapistId", physio.getId().toString()))
                .andExpect(status().isOk()).andReturn().getResponse().getContentAsByteArray();
        try (PDDocument document = Loader.loadPDF(pdf)) {
            assertThat(new PDFTextStripper().getText(document).replaceAll("\\s+", " ")).contains(NO_DIAGNOSIS);
        }
        perform(account, get("/api/portal/treatments"))
                .andExpect(jsonPath("$.length()").value(1))
                .andExpect(jsonPath("$[0].diagnosis").value(nullValue()))
                .andExpect(jsonPath("$[0].plannedSessions").value(nullValue()))
                .andExpect(jsonPath("$[0].status").value("ABANDONED"));
        perform(account, get("/api/portal/treatments/{id}/progress", treatmentId))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.initialPainScore").value(nullValue()))
                .andExpect(jsonPath("$.percentage").value(0))
                .andExpect(jsonPath("$.painCurve").value(empty()));
        byte[] export = perform(physio, get("/api/patients/{id}/clinical-record/export.pdf", patientId))
                .andExpect(status().isOk()).andReturn().getResponse().getContentAsByteArray();
        try (PDDocument document = Loader.loadPDF(export)) {
            assertThat(new PDFTextStripper().getText(document).replaceAll("\\s+", " ")).contains(NO_DIAGNOSIS);
        }
    }

    @Test
    void reactivatingATreatmentAbandonedDuringItsAssessmentGoesBackToTheAssessment() throws Exception {
        changeStatus("ABANDONED", "No volvió").andExpect(status().isOk());
        perform(physio, get("/api/treatments/{id}/history", treatmentId))
                .andExpect(jsonPath("$.allowedNextStatuses").value(contains("IN_ASSESSMENT")));

        changeStatus("ACTIVE", "Retoma").andExpect(status().isUnprocessableContent())
                .andExpect(jsonPath("$.detail").value("Transición de estado no permitida."));
        changeStatus("IN_ASSESSMENT", "Retoma la evaluación").andExpect(status().isOk())
                .andExpect(jsonPath("$.status").value("IN_ASSESSMENT"));

        assertThat(treatmentRow()).containsEntry("status", "IN_ASSESSMENT");
        assertThat(jdbc.queryForObject("""
                SELECT count(*) FROM audit_logs WHERE action = 'STATUS_CHANGE' AND entity_type = 'Treatment'
                  AND entity_id = ?""", Integer.class, treatmentId)).isEqualTo(2);
    }

    private void savePainMap(String zones) throws Exception {
        perform(physio, put("/api/treatments/{id}/initial-assessment/pain-map", treatmentId)
                .contentType(MediaType.APPLICATION_JSON).content("{\"zones\":" + zones + "}"))
                .andExpect(status().isOk());
    }

    private ResultActions changeStatus(String status, String reason) throws Exception {
        return perform(physio, patch("/api/treatments/{id}/status", treatmentId).contentType(MediaType.APPLICATION_JSON)
                .content("{\"newStatus\":\"%s\",\"reason\":\"%s\"}".formatted(status, reason)));
    }

    private Map<String, Object> treatmentRow() {
        return jdbc.queryForMap("""
                SELECT status, diagnosis_code, severity, initial_pain_score, planned_sessions FROM treatments
                WHERE id = ?""", treatmentId);
    }

    private ResultActions perform(User user, MockHttpServletRequestBuilder request) throws Exception {
        return mockMvc.perform(request.header(HttpHeaders.AUTHORIZATION,
                "Bearer " + tokenService.issue(user, Instant.now()).token()));
    }

    private User createUser(Role role, String fullName) {
        return userRepository.save(User.create("admision-" + UUID.randomUUID() + "@rehabelite.test",
                "not-a-real-hash", fullName, role, null, Instant.now()));
    }

}
