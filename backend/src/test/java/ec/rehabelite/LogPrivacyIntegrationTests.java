package ec.rehabelite;

import static org.assertj.core.api.Assertions.assertThat;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.multipart;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.patch;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.put;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import com.jayway.jsonpath.JsonPath;
import ec.rehabelite.auth.Role;
import ec.rehabelite.auth.application.JwtTokenService;
import ec.rehabelite.auth.domain.User;
import ec.rehabelite.auth.domain.UserRepository;
import jakarta.mail.internet.MimeMessage;
import java.time.DayOfWeek;
import java.time.Instant;
import java.time.LocalDate;
import java.time.temporal.TemporalAdjusters;
import java.util.List;
import java.util.Locale;
import java.util.UUID;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.system.CapturedOutput;
import org.springframework.boot.test.system.OutputCaptureExtension;
import org.springframework.boot.webmvc.test.autoconfigure.AutoConfigureMockMvc;
import org.springframework.http.HttpHeaders;
import org.springframework.http.MediaType;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.mock.web.MockMultipartFile;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.test.web.servlet.ResultActions;
import org.springframework.test.web.servlet.request.AbstractMockHttpServletRequestBuilder;

/**
 * MEJ-06 (B5, D25): the main flows never write a name, a national ID, an email, a phone or clinical text to the logs:
 * registration and edition of a patient, consents, portal access, login and password reset, clinical record, treatment
 * status, sessions, requests of the data subject, erasure and both exports, and (TEC-17) the appointments cancelled
 * by the system when a physiotherapist is deactivated and when the erasure is accepted. The output of the whole run is captured
 * and searched for each synthetic value.
 */
@AutoConfigureMockMvc
@ExtendWith(OutputCaptureExtension.class)
class LogPrivacyIntegrationTests extends AbstractIntegrationTest {

    private static final String FIRST_NAME = "Zoraida Ximena";
    private static final String LAST_NAME = "Quintanilla Ubidia";
    private static final String PHONE = "0987123456";
    private static final String NEW_PHONE = "0987654123";
    private static final String HABITS = "Hábito privado Zeta Omega";
    private static final String OBSERVATION = "Observación clínica privada Kappa";
    private static final String ASSESSMENT_TEXT = "Valoración privada Ypsilon";
    /** MEJ-17: the text of "Otra (especifique)" never goes to the logs. */
    private static final String INSURER_TEXT = "Aseguradora privada Sigma";
    /** MEJ-20: what the patient and the staff member complete by themselves. */
    private static final String SELF_PHONE = "0987321654";
    private static final String SELF_OCCUPATION = "Ocupación privada Lambda";
    private static final String SELF_STREET = "Calle privada Omicron";

    @Autowired
    private MockMvc mockMvc;

    @Autowired
    private UserRepository userRepository;

    @Autowired
    private JwtTokenService tokenService;

    @Autowired
    private RecordingMailSender mailSender;

    @Autowired
    private JdbcTemplate jdbc;

    @Test
    void theMainFlowsLogOnlyIdsAndCodes(CapturedOutput output) throws Exception {
        User reception = createUser(Role.ADMINISTRATOR);
        User physio = createUser(Role.PHYSIOTHERAPIST);
        User director = createUser(Role.OPERATIONS_DIRECTOR);
        String nationalId = TestPatients.uniqueNationalId();
        String email = "zoraida.privacidad-" + UUID.randomUUID() + "@correo.ec";
        String newEmail = "zoraida.nueva-" + UUID.randomUUID() + "@correo.ec";

        // Registration, its consent code (MEJ-16: a wrong one, then the right one), edition and portal access
        String patient = perform(reception, post("/api/patients").contentType(MediaType.APPLICATION_JSON)
                .content(patientBody(nationalId, email, PHONE)))
                .andExpect(status().isCreated()).andReturn().getResponse().getContentAsString();
        Long patientId = ((Number) JsonPath.read(patient, "$.id")).longValue();
        MimeMessage consentMail = mailSender.messagesTo(email).getFirst();
        String consentCode = RecordingMailSender.consentCodeOf(consentMail);
        String consentToken = RecordingMailSender.tokenOf(consentMail);
        mockMvc.perform(post("/api/consent-requests/lookup").contentType(MediaType.APPLICATION_JSON)
                .content("{\"token\":\"%s\"}".formatted(consentToken))).andExpect(status().isOk());
        perform(reception, post("/api/patients/{id}/consents/code-acceptance", patientId)
                .contentType(MediaType.APPLICATION_JSON)
                .content("{\"code\":\"%s\",\"dataProcessingVersion\":\"%s\"}".formatted(
                        "000000".equals(consentCode) ? "111111" : "000000", TestPatients.DATA_PROCESSING_VERSION)))
                .andExpect(status().isUnprocessableContent());
        perform(reception, post("/api/patients/{id}/consents/code-acceptance", patientId)
                .contentType(MediaType.APPLICATION_JSON)
                .content("{\"code\":\"%s\",\"dataProcessingVersion\":\"%s\",\"emailCommunicationsVersion\":\"%s\"}"
                        .formatted(consentCode, TestPatients.DATA_PROCESSING_VERSION,
                                TestPatients.EMAIL_COMMUNICATIONS_VERSION)))
                .andExpect(status().isOk());
        perform(reception, put("/api/patients/{id}", patientId).contentType(MediaType.APPLICATION_JSON)
                .content(patientBody(null, email, NEW_PHONE))).andExpect(status().isOk());
        String account = perform(reception, post("/api/patients/{id}/portal-account", patientId))
                .andExpect(status().isCreated()).andReturn().getResponse().getContentAsString();
        Long userId = ((Number) JsonPath.read(account, "$.userId")).longValue();
        // The consent code went first: the activation link is the latest message
        String activation = RecordingMailSender.tokenOf(mailSender.messagesTo(email).getLast());
        mockMvc.perform(post("/api/auth/activate").contentType(MediaType.APPLICATION_JSON).content("""
                {"token":"%s","password":"Clave.Privada2026","passwordConfirmation":"Clave.Privada2026"}"""
                .formatted(activation))).andExpect(status().isNoContent());
        mockMvc.perform(post("/api/auth/login").contentType(MediaType.APPLICATION_JSON)
                .content("{\"email\":\"%s\",\"password\":\"Clave.Privada2026\"}".formatted(email)))
                .andExpect(status().isOk());
        mockMvc.perform(post("/api/auth/login").contentType(MediaType.APPLICATION_JSON)
                .content("{\"email\":\"%s\",\"password\":\"incorrecta1\"}".formatted(email)))
                .andExpect(status().isUnauthorized());
        mockMvc.perform(post("/api/auth/forgot-password").contentType(MediaType.APPLICATION_JSON)
                .content("{\"email\":\"%s\"}".formatted(email))).andExpect(status().isAccepted());
        // Change of email of the activated account: confirmation link and notice to the previous address
        perform(reception, put("/api/patients/{id}", patientId).contentType(MediaType.APPLICATION_JSON)
                .content(patientBody(null, newEmail, NEW_PHONE))).andExpect(status().isOk());

        // Clinical record, session, correction and status change
        perform(physio, post("/api/patients/{id}/clinical-record", patientId).contentType(MediaType.APPLICATION_JSON)
                .content(TestClinicalRecords.record(HABITS))).andExpect(status().isCreated());
        TestClinicalRecords.assessAsBefore(jdbc, patientId, TestClinicalRecords.TREATMENT);
        Long treatmentId = jdbc.queryForObject("""
                SELECT t.id FROM treatments t JOIN clinical_records r ON r.id = t.clinical_record_id
                WHERE r.patient_id = ?""", Long.class, patientId);
        // The treatment started a month ago, so a session of yesterday is inside it
        jdbc.update("UPDATE treatments SET start_date = start_date - 30 WHERE id = ?", treatmentId);
        String session = perform(physio, post("/api/treatments/{id}/therapy-sessions", treatmentId)
                .contentType(MediaType.APPLICATION_JSON)
                .content(TestSessions.body(LocalDate.now().minusDays(1), 5, OBSERVATION,
                        "\"painMap\":[{\"zone\":\"LUMBAR_SPINE\",\"intensity\":5,\"types\":[\"SHARP\"]}],")))
                .andExpect(status().isCreated()).andReturn().getResponse().getContentAsString();
        Long sessionId = ((Number) JsonPath.read(session, "$.id")).longValue();
        perform(physio, put("/api/therapy-sessions/{id}", sessionId).contentType(MediaType.APPLICATION_JSON)
                .content(TestSessions.body(LocalDate.now().minusDays(1), 4, OBSERVATION + " corregida", "")))
                .andExpect(status().isOk());
        // MEJ-09: the pain map of the initial assessment and the evolution of the body chart
        perform(physio, put("/api/treatments/{id}/initial-assessment/pain-map", treatmentId)
                .contentType(MediaType.APPLICATION_JSON)
                .content("{\"zones\":[{\"zone\":\"KNEE_FRONT_LEFT\",\"intensity\":6,\"radiatesTo\":\"CALF_LEFT\"}]}"))
                .andExpect(status().isOk());
        perform(physio, get("/api/treatments/{id}/body-chart", treatmentId)).andExpect(status().isOk());
        // MEJ-10: a SOAP session, a reassessment, its comparison and "Inicio"
        perform(physio, post("/api/treatments/{id}/therapy-sessions", treatmentId)
                .contentType(MediaType.APPLICATION_JSON)
                .content(TestSessions.body(LocalDate.now().minusDays(1), 3, OBSERVATION, """
                        "comparedToPrevious":"BETTER","tolerance":"GOOD",
                        "measurements":[{"kind":"ROM","code":"KNEE_FLEXION","side":"LEFT","value":110}],
                        "interventions":[{"intervention":"MANUAL_THERAPY","durationMinutes":15}],
                        "homeExercises":[{"exercise":"GLUTE_BRIDGE","sets":3,"repetitions":10,"timesPerDay":2}],
                        """)))
                .andExpect(status().isCreated());
        perform(physio, post("/api/treatments/{id}/reassessments", treatmentId)
                .contentType(MediaType.APPLICATION_JSON)
                .content("{\"assessedOn\":\"" + LocalDate.now().minusDays(1) + "\",\"strength\":[{\"muscleGroup\":"
                        + "\"TRUNK_FLEXORS\",\"side\":\"NONE\",\"grade\":4}]}"))
                .andExpect(status().isCreated());
        perform(physio, get("/api/treatments/{id}/assessments/comparison", treatmentId)).andExpect(status().isOk());
        perform(physio, get("/api/physio/home")).andExpect(status().isOk());
        // HU-16: the data an AI summary sends, the summary and the list
        perform(physio, get("/api/treatments/{id}/ai-summaries/input", treatmentId)).andExpect(status().isOk());
        String summary = perform(physio, post("/api/treatments/{id}/ai-summaries", treatmentId))
                .andExpect(status().isCreated()).andReturn().getResponse().getContentAsString();
        perform(physio, get("/api/treatments/{id}/ai-summaries", treatmentId)).andExpect(status().isOk());
        // HU-17: the summary approved with a section the physiotherapist edited
        perform(physio, post("/api/ai-summaries/{id}/approve", ((Number) JsonPath.read(summary, "$.id")).longValue())
                .contentType(MediaType.APPLICATION_JSON)
                .content(("{\"painEvolution\":\"%s\",\"treatmentResponse\":\"Buena\",\"interventions\":\"TENS\","
                        + "\"attendance\":\"Una\",\"pointsToReview\":\"Ninguno\"}").formatted(OBSERVATION)))
                .andExpect(status().isOk());
        // MEJ-11: an exam with private findings and a file whose name carries the patient's name and metadata
        String exams = "/api/patients/" + patientId + "/clinical-record/exams";
        String exam = perform(physio, post(exams).contentType(MediaType.APPLICATION_JSON)
                .content("{\"type\":\"MRI\",\"examDate\":\"%s\",\"findings\":\"%s\"}"
                        .formatted(LocalDate.now().minusDays(1), ASSESSMENT_TEXT)))
                .andExpect(status().isCreated()).andReturn().getResponse().getContentAsString();
        Long examId = ((Number) JsonPath.read(exam, "$.id")).longValue();
        String file = perform(physio, multipart(exams + "/{id}/files", examId).file(new MockMultipartFile("file",
                        "Zoraida Quintanilla.jpg", "image/jpeg", TestExamFiles.jpegWithMetadata(40, 30, 6))))
                .andExpect(status().isCreated()).andReturn().getResponse().getContentAsString();
        Long fileId = ((Number) JsonPath.read(file, "$.id")).longValue();
        perform(physio, multipart(exams + "/{id}/files", examId).file(new MockMultipartFile("file",
                        "Zoraida Quintanilla.pdf", "application/pdf", TestExamFiles.encryptedPdf())))
                .andExpect(status().isUnprocessableContent());
        perform(physio, get(exams)).andExpect(status().isOk());
        perform(physio, get(exams + "/{e}/files/{f}", examId, fileId).param("disposition", "attachment"))
                .andExpect(status().isOk());
        perform(physio, get("/api/patients/{id}/clinical-record/export.pdf", patientId)).andExpect(status().isOk());
        perform(physio, patch("/api/treatments/{id}/status", treatmentId).contentType(MediaType.APPLICATION_JSON)
                .content("{\"newStatus\":\"ABANDONED\",\"reason\":\"%s\"}".formatted(OBSERVATION)))
                .andExpect(status().isOk());

        // TEC-17: appointments of the patient and of a physiotherapist, cancelled by the system below
        User agendaPhysio = createUser(Role.PHYSIOTHERAPIST);
        Long staffId = TestStaff.insertRecord(jdbc, agendaPhysio.getId(), "Fisio", "Logs " + UUID.randomUUID());
        TestStaff.insertSlots(jdbc, staffId, "1 08:00 12:00");
        LocalDate monday = LocalDate.now().with(TemporalAdjusters.next(DayOfWeek.MONDAY)).plusWeeks(1);
        Long otherStaff = TestStaff.insertPhysiotherapist(jdbc);
        TestStaff.insertSlots(jdbc, otherStaff, "1 08:00 12:00");
        Long patientAppointment = book(reception, patientId, otherStaff, monday, "08:00");
        Long physioAppointment = book(reception, TestPatients.insert(jdbc, "Otra", "Paciente Logs"), staffId, monday,
                "09:30");
        perform(director, get("/api/appointments/cancellation-preview").param("staffId", staffId.toString()))
                .andExpect(status().isOk());
        perform(director, patch("/api/users/{id}/status", agendaPhysio.getId()).contentType(MediaType.APPLICATION_JSON)
                .content("{\"active\":false}")).andExpect(status().isOk());

        // MEJ-08: the structured assessment, with synthetic free text in each tab
        perform(physio, put("/api/patients/{id}/clinical-record/background", patientId)
                .contentType(MediaType.APPLICATION_JSON).content("""
                        {"hasAllergies":true,"allergyDetails":"%s","note":"%s","pacemaker":true,
                         "surgeries":[{"description":"%s","year":2019}]}""".formatted(ASSESSMENT_TEXT, ASSESSMENT_TEXT,
                        ASSESSMENT_TEXT))).andExpect(status().isOk());
        perform(physio, put("/api/treatments/{id}/anamnesis", treatmentId).contentType(MediaType.APPLICATION_JSON)
                .content("{\"chiefComplaint\":\"%s\",\"expectations\":\"%s\"}".formatted(ASSESSMENT_TEXT,
                        ASSESSMENT_TEXT))).andExpect(status().isUnprocessableContent());
        perform(physio, get("/api/treatments/{id}/assessment", treatmentId)).andExpect(status().isOk());

        // MEJ-20: the patient reviews its own data in the portal (a wrong password, then a new email) and a staff
        // member its own
        String selfEmail = "zoraida.propia-" + UUID.randomUUID() + "@correo.ec";
        User portalUser = userRepository.findById(userId).orElseThrow();
        perform(portalUser, get("/api/portal/personal-data")).andExpect(status().isOk());
        perform(portalUser, put("/api/portal/personal-data").contentType(MediaType.APPLICATION_JSON)
                .content(ownPatientBody(selfEmail, "Clave.Equivocada2026"))).andExpect(status().isUnprocessableContent());
        perform(portalUser, put("/api/portal/personal-data").contentType(MediaType.APPLICATION_JSON)
                .content(ownPatientBody(selfEmail, "Clave.Privada2026"))).andExpect(status().isOk());
        User selfStaff = createUser(Role.ADMINISTRATOR);
        TestStaff.insertRecord(jdbc, selfStaff.getId(), "Recepción", "Logs " + UUID.randomUUID());
        perform(selfStaff, put("/api/staff/me/personal-data").contentType(MediaType.APPLICATION_JSON).content("""
                {"phone":"%s","email":"%s","address":{"provinceCode":"17","cantonCode":"1701","parishCode":"170156",
                 "mainStreet":"%s","crossStreet":"Río Pita","reference":"Frente al parque"}}"""
                .formatted(SELF_PHONE, selfStaff.getEmail(), SELF_STREET))).andExpect(status().isOk());

        // Consents, requests, export and erasure
        // MEJ-16: the patient revokes in its portal
        perform(userRepository.findById(userId).orElseThrow(),
                post("/api/portal/consents/EMAIL_COMMUNICATIONS/revocation")).andExpect(status().isOk());
        perform(reception, get("/api/patients/{id}/data-export.json", patientId)).andExpect(status().isOk());
        String request = perform(reception, post("/api/patients/{id}/data-requests", patientId)
                .contentType(MediaType.APPLICATION_JSON)
                .content("{\"type\":\"ERASURE\",\"receivedOn\":\"%s\"}".formatted(LocalDate.now().minusDays(1))))
                .andExpect(status().isCreated()).andReturn().getResponse().getContentAsString();
        Long requestId = ((Number) JsonPath.read(request, "$.id")).longValue();
        perform(director, post("/api/data-requests/erasures/{id}/acceptance", requestId)
                .contentType(MediaType.APPLICATION_JSON)
                .content("{\"identificationNumber\":\"%s\",\"response\":\"Aceptada\"}".formatted(nationalId)))
                .andExpect(status().isOk());

        // MEJ-15: a foreign patient with a passport, its duplicate, its search, its renewal and its matches
        String passport = TestUnique.letters(6).toUpperCase(Locale.ROOT) + "93";
        String renewedPassport = TestUnique.letters(6).toUpperCase(Locale.ROOT) + "94";
        String foreignEmail = "zoraida.pasaporte-" + UUID.randomUUID() + "@correo.ec";
        String foreign = perform(reception, post("/api/patients").contentType(MediaType.APPLICATION_JSON)
                .content(passportBody(passport, foreignEmail)))
                .andExpect(status().isCreated()).andReturn().getResponse().getContentAsString();
        Long foreignId = ((Number) JsonPath.read(foreign, "$.id")).longValue();
        perform(reception, post("/api/patients").contentType(MediaType.APPLICATION_JSON)
                .content(passportBody(passport, foreignEmail))).andExpect(status().isConflict());
        perform(reception, get("/api/patients").param("q", passport)).andExpect(status().isOk());
        perform(reception, get("/api/people/matches").param("passportCountry", "COL").param("passportNumber", passport))
                .andExpect(status().isOk());
        perform(reception, put("/api/patients/{id}", foreignId).contentType(MediaType.APPLICATION_JSON)
                .content(passportBody(renewedPassport, foreignEmail))).andExpect(status().isOk());
        perform(reception, get("/api/patients/{id}/data-export.pdf", foreignId)).andExpect(status().isOk());
        // MEJ-22: the single email's link accepts and creates the portal password
        String foreignToken = RecordingMailSender.tokenOf(mailSender.messagesTo(foreignEmail).getFirst());
        mockMvc.perform(post("/api/consent-requests/acceptance").contentType(MediaType.APPLICATION_JSON).content("""
                {"token":"%s","dataProcessingVersion":"%s","password":"Clave.Enlace2026",
                 "passwordConfirmation":"Clave.Enlace2026"}""".formatted(foreignToken,
                TestPatients.DATA_PROCESSING_VERSION))).andExpect(status().isNoContent());

        assertThat(userRepository.findById(userId).orElseThrow().isActive()).isFalse();
        assertThat(jdbc.queryForList("SELECT cancellation_reason FROM appointments WHERE id IN (?, ?) ORDER BY id",
                String.class, patientAppointment, physioAppointment))
                .containsExactly("PATIENT_BLOCKED", "PHYSIOTHERAPIST_INACTIVE");
        String logs = output.getAll();
        assertThat(logs).as("the flows did log something").contains("patientId=" + patientId);
        for (String value : List.of(FIRST_NAME, LAST_NAME, "Zoraida", "Quintanilla", nationalId, email, newEmail,
                "zoraida.", PHONE, NEW_PHONE, HABITS, OBSERVATION, ASSESSMENT_TEXT, "Dolor lumbar al levantar peso",
                "Clave.Privada2026", TestExamFiles.SECRET, INSURER_TEXT, passport, renewedPassport, foreignEmail,
                consentToken, "código: " + consentCode, "code=" + consentCode, SELF_PHONE, SELF_OCCUPATION,
                SELF_STREET, selfEmail, "Clave.Equivocada2026", foreignToken, "Clave.Enlace2026")) {
            assertThat(logs).as("logs must not contain %s", value).doesNotContain(value);
        }
    }

    private Long book(User reception, Long patientId, Long staffId, LocalDate date, String start) throws Exception {
        String body = perform(reception, post("/api/appointments").contentType(MediaType.APPLICATION_JSON).content("""
                {"patientId":%d,"staffId":%d,"date":"%s","start":"%s","type":"FOLLOW_UP"}"""
                .formatted(patientId, staffId, date, start)))
                .andExpect(status().isCreated()).andReturn().getResponse().getContentAsString();
        return ((Number) JsonPath.read(body, "$.id")).longValue();
    }

    private ResultActions perform(User user, AbstractMockHttpServletRequestBuilder<?> request) throws Exception {
        return mockMvc.perform(request.header(HttpHeaders.AUTHORIZATION,
                "Bearer " + tokenService.issue(user, Instant.now()).token()));
    }

    private User createUser(Role role) {
        return userRepository.save(User.create("logs-" + UUID.randomUUID() + "@rehabelite.test", "not-a-real-hash",
                "Usuario de logs", role, null, Instant.now()));
    }

    /** MEJ-20: body of PUT /api/portal/personal-data, with a new email and the current password. */
    private static String ownPatientBody(String email, String currentPassword) {
        return """
                {"phone":"%s","email":"%s","currentPassword":"%s",
                 "address":{"provinceCode":"17","cantonCode":"1701","parishCode":"170156","mainStreet":"%s",
                            "crossStreet":"Río Pita","reference":"Frente al parque"},
                 "occupation":"OTHER","occupationOther":"%s","educationLevel":"Superior"}"""
                .formatted(SELF_PHONE, email, currentPassword, SELF_STREET, SELF_OCCUPATION);
    }

    /** POST or PUT body of a patient with a passport. */
    private static String passportBody(String passport, String email) {
        return "{\"identificationType\":\"PASSPORT\",\"passportCountry\":\"COL\",\"passportNumber\":\"" + passport
                + "\"," + patientBody(null, email, PHONE).substring(1);
    }

    /** POST (with the national ID) or PUT (without it) body of the patient. */
    private static String patientBody(String nationalId, String email, String phone) {
        String identification = nationalId == null ? "" : "\"nationalId\":\"" + nationalId + "\",";
        return """
                {%s"admissionDate":"%s","firstName":"%s","lastName":"%s","birthDate":"1985-04-12",
                 "sex":"FEMALE","phone":"%s","email":"%s",
                 "address":{"provinceCode":"17","cantonCode":"1701","parishCode":"170156","mainStreet":"Av. Ilaló",
                            "crossStreet":"Río Pita","reference":"Frente al parque"},
                 "occupation":"ACCOUNTANT_OR_ADMINISTRATOR","educationLevel":"Superior","hasHealthInsurance":true,
                 "healthInsurer":"OTHER","healthInsurerOther":"%s"}"""
                .formatted(identification, TestPatients.today(), FIRST_NAME, LAST_NAME, phone, email, INSURER_TEXT);
    }

}
