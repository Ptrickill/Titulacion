package ec.rehabelite.patients.web;

import static org.assertj.core.api.Assertions.assertThat;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.put;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import com.jayway.jsonpath.JsonPath;
import ec.rehabelite.AbstractIntegrationTest;
import ec.rehabelite.RecordingMailSender;
import ec.rehabelite.TestClinicalRecords;
import ec.rehabelite.TestPatients;
import ec.rehabelite.TestSessions;
import ec.rehabelite.auth.Role;
import ec.rehabelite.auth.application.JwtTokenService;
import ec.rehabelite.auth.domain.User;
import ec.rehabelite.auth.domain.UserRepository;
import java.time.Instant;
import java.util.List;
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
 * MEJ-06 and MEJ-16: the consent to process the data is required for new care and portal access; since MEJ-16 the
 * reception never gives nor revokes it on the patient's behalf, except for a patient without email, whose paper
 * signature and revocation it records with a reason. Revoking it blocks new care while what was recorded stays
 * readable. The account emails do not depend on the consent to email communications (D14). The code and the link are
 * tested in {@link PatientAuthenticatedConsentIntegrationTests}.
 */
@AutoConfigureMockMvc
class PatientConsentIntegrationTests extends AbstractIntegrationTest {

    static final String NO_CONSENT = "El paciente no tiene un consentimiento vigente para el tratamiento de sus datos. "
            + "Debe aceptarlo con el código o el enlace que recibe en su correo.";
    static final String REASON = "Paciente adulto mayor sin correo electrónico.";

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

    private User reception;
    private User physio;

    @BeforeEach
    void setUp() {
        reception = createUser(Role.ADMINISTRATOR);
        physio = createUser(Role.PHYSIOTHERAPIST);
    }

    @Test
    void theReceptionNoLongerSignsNorRevokesForAPatientWithEmail() throws Exception {
        Long patientId = TestPatients.insertWithoutConsent(jdbc, "Rosa", "Ortiz");

        // D16: the endpoint of MEJ-06 is gone
        perform(reception, post("/api/patients/{id}/consents", patientId).contentType(MediaType.APPLICATION_JSON)
                .content("{\"type\":\"DATA_PROCESSING\",\"version\":\"%s\"}"
                        .formatted(TestPatients.DATA_PROCESSING_VERSION)))
                .andExpect(status().isMethodNotAllowed());
        paperSignature(patientId, REASON).andExpect(status().isUnprocessableContent())
                .andExpect(jsonPath("$.detail").value("El paciente tiene correo: acepta el consentimiento con el "
                        + "código que se le envía."));

        TestPatients.grantConsent(jdbc, patientId, "DATA_PROCESSING");
        revocation(patientId, "DATA_PROCESSING", REASON).andExpect(status().isUnprocessableContent())
                .andExpect(jsonPath("$.detail").value("El paciente tiene correo: revoca el consentimiento desde su "
                        + "portal."));
        consents(patientId).andExpect(jsonPath("$.consents[0].status").value("CURRENT"));
    }

    @Test
    void withoutEmailTheReceptionRecordsThePaperSignatureAndTheRevocationWithTheirReasons() throws Exception {
        Long patientId = registerWithoutEmail();

        perform(reception, get("/api/patients/{id}", patientId))
                .andExpect(jsonPath("$.email").doesNotExist())
                .andExpect(jsonPath("$.consentPending").value(true))
                .andExpect(jsonPath("$.consentPendingDays").value(0));
        perform(reception, post("/api/patients/{id}/consents/code", patientId))
                .andExpect(status().isUnprocessableContent())
                .andExpect(jsonPath("$.detail").value("El paciente no tiene correo: registre la firma física del "
                        + "consentimiento con su motivo."));
        createRecord(patientId).andExpect(status().isUnprocessableContent())
                .andExpect(jsonPath("$.detail").value(NO_CONSENT));

        paperSignature(patientId, "Corto").andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.errors[0].field").value("reason"))
                .andExpect(jsonPath("$.errors[0].message").value("El motivo debe tener entre 10 y 300 caracteres."));
        paperSignature(patientId, REASON).andExpect(status().isOk())
                .andExpect(jsonPath("$.consents[0].status").value("CURRENT"))
                .andExpect(jsonPath("$.consents[0].channel").value("PHYSICAL_SIGNATURE"))
                .andExpect(jsonPath("$.history[0].exceptionReason").value(REASON))
                .andExpect(jsonPath("$.history[0].givenByRepresentative").value(false))
                .andExpect(jsonPath("$.openRequest").doesNotExist());
        assertThat(jdbc.queryForList("""
                SELECT a.user_id FROM audit_logs a JOIN patient_consents c ON c.id = a.entity_id
                WHERE a.action = 'CREATE' AND a.entity_type = 'PatientConsent' AND c.patient_id = ?""",
                Long.class, patientId)).containsExactly(reception.getId());
        createRecord(patientId).andExpect(status().isCreated());
        // A patient without email has no portal
        perform(reception, post("/api/patients/{id}/portal-account", patientId))
                .andExpect(status().isUnprocessableContent())
                .andExpect(jsonPath("$.detail").value("El paciente no tiene correo: regístrelo en su ficha antes de "
                        + "crear su acceso al portal."));

        revocation(patientId, "DATA_PROCESSING", "El paciente lo pidió por escrito en recepción.")
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.consents[0].status").value("REVOKED"))
                .andExpect(jsonPath("$.history[0].revocationReason")
                        .value("El paciente lo pidió por escrito en recepción."));
        perform(reception, get("/api/patients/{id}", patientId))
                .andExpect(jsonPath("$.consentPending").value(false))
                .andExpect(jsonPath("$.consentRevoked").value(true));
        revocation(patientId, "DATA_PROCESSING", REASON).andExpect(status().isUnprocessableContent())
                .andExpect(jsonPath("$.detail").value("El paciente no tiene vigente ese consentimiento."));
    }

    @Test
    void aBlockedPatientReceivesNoCodeNorPaperSignature() throws Exception {
        // Adjustment 3: an accepted erasure blocks the patient and clears its email
        Long withEmail = TestPatients.insertWithoutConsent(jdbc, "Marta", "Bloqueada");
        Long withoutEmail = TestPatients.insertWithoutConsent(jdbc, "Pedro", "Bloqueado");
        jdbc.update("UPDATE patients SET blocked_at = now() WHERE id = ?", withEmail);
        jdbc.update("UPDATE patients SET blocked_at = now(), email = NULL, phone = NULL WHERE id = ?", withoutEmail);
        String blocked = "Los datos del paciente están bloqueados por una solicitud de eliminación.";

        perform(reception, post("/api/patients/{id}/consents/code", withEmail))
                .andExpect(status().isUnprocessableContent()).andExpect(jsonPath("$.detail").value(blocked));
        paperSignature(withoutEmail, REASON)
                .andExpect(status().isUnprocessableContent()).andExpect(jsonPath("$.detail").value(blocked));
        assertThat(jdbc.queryForObject("SELECT count(*) FROM consent_requests WHERE patient_id IN (?, ?)",
                Integer.class, withEmail, withoutEmail)).isZero();
        assertThat(jdbc.queryForObject("SELECT count(*) FROM patient_consents WHERE patient_id IN (?, ?)",
                Integer.class, withEmail, withoutEmail)).isZero();
    }

    @Test
    void portalAccessNeedsOnlyTheDataConsentAndItsAccountEmailsAlwaysLeave() throws Exception {
        // D14: without EMAIL_COMMUNICATIONS the activation link still goes, it is an account email
        String email = "consentimiento-" + UUID.randomUUID() + "@rehabelite.test";
        Long patientId = TestPatients.insert(jdbc, "Rosa", "Ortiz");
        jdbc.update("UPDATE patients SET email = ? WHERE id = ?", email, patientId);

        perform(reception, post("/api/patients/{id}/portal-account", patientId)).andExpect(status().isCreated());

        assertThat(mailSender.messagesTo(email)).singleElement().satisfies(message ->
                assertThat(RecordingMailSender.subjectOf(message)).isEqualTo("Active su cuenta de Rehab Elite"));
        consents(patientId).andExpect(jsonPath("$.consents[1].status").value("PENDING"));
    }

    @Test
    void aPatientWithPortalCannotRemoveItsEmail() throws Exception {
        Long patientId = TestPatients.insert(jdbc, "Lucía", "Portal");
        jdbc.update("UPDATE patients SET email = ? WHERE id = ?",
                "portal-" + UUID.randomUUID() + "@rehabelite.test", patientId);
        perform(reception, post("/api/patients/{id}/portal-account", patientId)).andExpect(status().isCreated());

        perform(reception, put("/api/patients/{id}", patientId).contentType(MediaType.APPLICATION_JSON)
                .content(updateBodyWithoutEmail()))
                .andExpect(status().isUnprocessableContent())
                .andExpect(jsonPath("$.detail").value("El paciente tiene acceso al portal: su correo no se puede "
                        + "quitar."));
    }

    @Test
    void revokingTheDataConsentBlocksNewCareButKeepsTheRecordReadable() throws Exception {
        Long patientId = TestPatients.insert(jdbc, "Luis", "Quishpe");
        createRecord(patientId).andExpect(status().isCreated());
        Long recordId = jdbc.queryForObject("SELECT id FROM clinical_records WHERE patient_id = ?", Long.class,
                patientId);
        Long treatmentId = jdbc.queryForObject("SELECT id FROM treatments WHERE clinical_record_id = ?", Long.class,
                recordId);
        jdbc.update("UPDATE patients SET email = NULL WHERE id = ?", patientId);

        revocation(patientId, "DATA_PROCESSING", REASON).andExpect(status().isOk())
                .andExpect(jsonPath("$.consents[0].status").value("REVOKED"))
                .andExpect(jsonPath("$.consents[0].revocationChannel").value("PHYSICAL_SIGNATURE"));

        perform(physio, post("/api/treatments/{id}/therapy-sessions", treatmentId)
                .contentType(MediaType.APPLICATION_JSON).content(TestSessions.body(5)))
                .andExpect(status().isUnprocessableContent())
                .andExpect(jsonPath("$.detail").value(NO_CONSENT));
        perform(physio, post("/api/clinical-records/{id}/treatments", recordId)
                .contentType(MediaType.APPLICATION_JSON).content(TestClinicalRecords.TREATMENT))
                .andExpect(status().isUnprocessableContent());
        // What was recorded stays readable (conservation of the clinical record)
        perform(physio, get("/api/patients/{id}/clinical-record", patientId)).andExpect(status().isOk());
        assertThat(jdbc.queryForObject("""
                SELECT count(*) FROM audit_logs WHERE action = 'STATUS_CHANGE' AND entity_type = 'PatientConsent'
                AND user_id = ? AND entity_id IN (SELECT id FROM patient_consents WHERE patient_id = ?)""",
                Integer.class, reception.getId(), patientId)).isEqualTo(1);
    }

    @Test
    void aConsentOfAnEarlierVersionStaysValid() throws Exception {
        // D28: the consents already recorded are kept and stay valid
        Long patientId = TestPatients.insertWithoutConsent(jdbc, "Jorge", "Salazar");
        jdbc.update("""
                INSERT INTO patient_consents (patient_id, consent_type, text_version, channel, granted_at)
                VALUES (?, 'DATA_PROCESSING', '0.0-anterior', 'PHYSICAL_SIGNATURE', now() - interval '30 days')""",
                patientId);

        consents(patientId).andExpect(jsonPath("$.consents[0].status").value("PREVIOUS_VERSION"))
                .andExpect(jsonPath("$.consents[0].textVersion").value("0.0-anterior"))
                .andExpect(jsonPath("$.consents[0].currentTextVersion").value(TestPatients.DATA_PROCESSING_VERSION));
        perform(reception, get("/api/patients/{id}", patientId))
                .andExpect(jsonPath("$.consentPending").value(false))
                .andExpect(jsonPath("$.consentPendingDays").doesNotExist());
        createRecord(patientId).andExpect(status().isCreated());
    }

    @Test
    void onlyTheReceptionManagesTheConsentsOfAPatient() throws Exception {
        Long patientId = TestPatients.insert(jdbc, "Ana", "Mendoza");
        for (Role role : List.of(Role.PHYSIOTHERAPIST, Role.OPERATIONS_DIRECTOR, Role.PATIENT)) {
            User user = createUser(role);
            perform(user, get("/api/patients/{id}/consents", patientId)).andExpect(status().isForbidden());
            perform(user, post("/api/patients/{id}/consents/code", patientId)).andExpect(status().isForbidden());
            perform(user, post("/api/patients/{id}/consents/EMAIL_COMMUNICATIONS/revocation", patientId)
                    .contentType(MediaType.APPLICATION_JSON).content("{\"reason\":\"%s\"}".formatted(REASON)))
                    .andExpect(status().isForbidden());
        }
        consents(999_999_999L).andExpect(status().isNotFound());
    }

    private Long registerWithoutEmail() throws Exception {
        String body = """
                {"nationalId":"%s","firstName":"Carmen","lastName":"Sin Correo","birthDate":"1950-04-12",
                 "sex":"FEMALE","phone":"0991112233",
                 "address":{"provinceCode":"17","cantonCode":"1701","parishCode":"170156","mainStreet":"Av. Ilaló",
                            "crossStreet":"Río Pita","reference":"Frente al parque"},
                 "occupation":"RETIRED","educationLevel":"Primaria","hasHealthInsurance":true,
                 "healthInsurer":"SALUDSA"}"""
                .formatted(TestPatients.uniqueNationalId());
        String response = perform(reception, post("/api/patients").contentType(MediaType.APPLICATION_JSON)
                        .content(body))
                .andExpect(status().isCreated()).andReturn().getResponse().getContentAsString();
        return ((Number) JsonPath.read(response, "$.id")).longValue();
    }

    private static String updateBodyWithoutEmail() {
        return """
                {"admissionDate":"%s","firstName":"Lucía","lastName":"Portal","birthDate":"1985-04-12",
                 "sex":"FEMALE","phone":"0990000000",
                 "address":{"provinceCode":"17","cantonCode":"1701","parishCode":"170156",
                            "mainStreet":"Calle de prueba","crossStreet":"Calle secundaria de prueba",
                            "reference":"Referencia de prueba"},
                 "occupation":"TEACHER","educationLevel":"Superior","hasHealthInsurance":false}"""
                .formatted(TestPatients.today());
    }

    private ResultActions consents(Long patientId) throws Exception {
        return perform(reception, get("/api/patients/{id}/consents", patientId));
    }

    private ResultActions paperSignature(Long patientId, String reason) throws Exception {
        return perform(reception, post("/api/patients/{id}/consents/physical-signature", patientId)
                .contentType(MediaType.APPLICATION_JSON)
                .content("{\"version\":\"%s\",\"reason\":\"%s\"}".formatted(TestPatients.DATA_PROCESSING_VERSION,
                        reason)));
    }

    private ResultActions revocation(Long patientId, String type, String reason) throws Exception {
        return perform(reception, post("/api/patients/{id}/consents/{type}/revocation", patientId, type)
                .contentType(MediaType.APPLICATION_JSON).content("{\"reason\":\"%s\"}".formatted(reason)));
    }

    private ResultActions createRecord(Long patientId) throws Exception {
        ResultActions result = perform(physio, post("/api/patients/{id}/clinical-record", patientId)
                .contentType(MediaType.APPLICATION_JSON).content(TestClinicalRecords.record("No fuma")));
        TestClinicalRecords.assessAsBefore(jdbc, patientId, TestClinicalRecords.TREATMENT);
        return result;
    }

    private ResultActions perform(User user, MockHttpServletRequestBuilder request) throws Exception {
        return mockMvc.perform(request.header(HttpHeaders.AUTHORIZATION,
                "Bearer " + tokenService.issue(user, Instant.now()).token()));
    }

    private User createUser(Role role) {
        return userRepository.save(User.create("consentimientos-" + UUID.randomUUID() + "@rehabelite.test",
                "not-a-real-hash", "Usuario de consentimientos", role, null, Instant.now()));
    }

}
