package ec.rehabelite.patients.web;

import static org.assertj.core.api.Assertions.assertThat;
import static org.hamcrest.Matchers.containsString;
import static org.hamcrest.Matchers.not;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.put;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.content;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import com.jayway.jsonpath.JsonPath;
import ec.rehabelite.AbstractIntegrationTest;
import ec.rehabelite.RecordingMailSender;
import ec.rehabelite.TestPatients;
import ec.rehabelite.auth.Role;
import ec.rehabelite.auth.application.JwtTokenService;
import ec.rehabelite.auth.domain.User;
import ec.rehabelite.auth.domain.UserRepository;
import jakarta.mail.internet.MimeMessage;
import java.time.Instant;
import java.util.UUID;
import java.util.concurrent.atomic.AtomicInteger;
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
 * MEJ-16 (D17–D21, D25–D27, D30): registering a patient with an email sends it a one-time code and a link; the
 * patient accepts with the code at the desk or from the link, and until then its consent stays pending.
 */
@AutoConfigureMockMvc
class PatientAuthenticatedConsentIntegrationTests extends AbstractIntegrationTest {

    private static final String SUBJECT = "Acepte el consentimiento y cree su acceso a Rehab Elite";
    private static final String CODE_NOT_VALID = "El código venció o ya no es válido. Envíe uno nuevo.";
    private static final String INVALID_LINK = "El enlace no es válido o ya venció. Pida uno nuevo en la recepción de "
            + "la clínica.";
    /** Each test tries links from its own address: the limit of invalid links is per address and shared by the run. */
    private static final AtomicInteger NEXT_ADDRESS = new AtomicInteger(1);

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

    @BeforeEach
    void setUp() {
        reception = userRepository.save(User.create("recepcion-" + UUID.randomUUID() + "@rehabelite.test",
                "not-a-real-hash", "Recepción de consentimientos", Role.ADMINISTRATOR, null, Instant.now()));
    }

    @Test
    void registeringWithEmailSendsTheCodeAndThePatientAcceptsItAtTheDesk() throws Exception {
        String email = uniqueEmail();
        Long patientId = register(email, "1985-04-12", "");

        perform(get("/api/patients/{id}", patientId))
                .andExpect(jsonPath("$.consentPending").value(true))
                .andExpect(jsonPath("$.consentPendingSince").value(TestPatients.today().toString()))
                .andExpect(jsonPath("$.consentPendingDays").value(0));
        MimeMessage message = mailSender.messagesTo(email).getFirst();
        assertThat(RecordingMailSender.subjectOf(message)).isEqualTo(SUBJECT);
        assertThat(RecordingMailSender.plainText(message)).contains("Hola, Rosa Elena Ortiz Vega:")
                .contains("/consentimiento?token=");
        Long requestId = jdbc.queryForObject("SELECT id FROM consent_requests WHERE patient_id = ?", Long.class,
                patientId);
        // D30: audited as sent, and only the hashes are stored
        assertThat(jdbc.queryForObject("""
                SELECT count(*) FROM audit_logs WHERE action = 'CONSENT_CODE_SENT' AND entity_type = 'ConsentRequest'
                AND entity_id = ? AND user_id = ?""", Integer.class, requestId, reception.getId())).isEqualTo(1);
        String code = RecordingMailSender.consentCodeOf(message);
        assertThat(jdbc.queryForObject("SELECT code_hash FROM consent_requests WHERE id = ?", String.class, requestId))
                .doesNotContain(code).hasSize(64);
        consents(patientId).andExpect(jsonPath("$.openRequest.attemptsLeft").value(5))
                .andExpect(jsonPath("$.history.length()").value(0));

        // The patient accepts only the data processing consent
        acceptWithCode(patientId, code, TestPatients.DATA_PROCESSING_VERSION, null)
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.consents[0].status").value("CURRENT"))
                .andExpect(jsonPath("$.consents[0].channel").value("EMAIL_CODE"))
                .andExpect(jsonPath("$.consents[1].status").value("PENDING"))
                // MEJ-22 (D152): only the code is spent; the link still creates the portal access
                .andExpect(jsonPath("$.openRequest.codeUsed").value(true));
        assertThat(jdbc.queryForList("""
                SELECT a.user_id FROM audit_logs a JOIN patient_consents c ON c.id = a.entity_id
                WHERE a.action = 'CREATE' AND a.entity_type = 'PatientConsent' AND c.patient_id = ?
                AND c.consent_request_id = ?""", Long.class, patientId, requestId))
                .containsExactly(reception.getId());
        perform(get("/api/patients/{id}", patientId)).andExpect(jsonPath("$.consentPending").value(false));
        // The code is spent: the email communications need a new one
        acceptWithCode(patientId, code, null, TestPatients.EMAIL_COMMUNICATIONS_VERSION)
                .andExpect(status().isUnprocessableContent()).andExpect(jsonPath("$.detail").value(CODE_NOT_VALID));
    }

    @Test
    void ifTheCodeCannotBeSentThePatientIsNotRegistered() throws Exception {
        String email = uniqueEmail();
        String nationalId = TestPatients.uniqueNationalId();
        mailSender.failFor(email);
        try {
            perform(post("/api/patients").contentType(MediaType.APPLICATION_JSON)
                    .content(body(nationalId, email, "1985-04-12", "")))
                    .andExpect(status().isServiceUnavailable())
                    .andExpect(jsonPath("$.detail").value("No se pudo enviar el código de consentimiento. Intente "
                            + "nuevamente en unos minutos."));
        } finally {
            mailSender.stopFailingFor(email);
        }
        assertThat(jdbc.queryForObject("SELECT count(*) FROM patients WHERE national_id = ?", Integer.class,
                nationalId)).isZero();
    }

    @Test
    void aWrongCodeSpendsAnAttemptEvenThoughTheAnswerIsAnError() throws Exception {
        String email = uniqueEmail();
        Long patientId = register(email, "1985-04-12", "");
        String code = RecordingMailSender.consentCodeOf(mailSender.messagesTo(email).getFirst());
        String wrong = code.equals("000000") ? "111111" : "000000";

        acceptWithCode(patientId, wrong, TestPatients.DATA_PROCESSING_VERSION, null)
                .andExpect(status().isUnprocessableContent())
                .andExpect(jsonPath("$.detail").value("El código no es correcto. Le quedan 4 intentos."));
        assertThat(jdbc.queryForObject("SELECT failed_attempts FROM consent_requests WHERE patient_id = ?",
                Integer.class, patientId)).isEqualTo(1);
        // A choice that is not valid is checked before the code and never spends an attempt
        acceptWithCode(patientId, wrong, null, null).andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.detail").value("Elija al menos un consentimiento para aceptar."));
        acceptWithCode(patientId, "abc", TestPatients.DATA_PROCESSING_VERSION, null)
                .andExpect(jsonPath("$.detail").value("El código no es correcto. Le quedan 3 intentos."));
        acceptWithCode(patientId, wrong, TestPatients.DATA_PROCESSING_VERSION, null);
        acceptWithCode(patientId, wrong, TestPatients.DATA_PROCESSING_VERSION, null)
                .andExpect(jsonPath("$.detail").value("El código no es correcto. Le queda 1 intento."));
        acceptWithCode(patientId, wrong, TestPatients.DATA_PROCESSING_VERSION, null)
                .andExpect(jsonPath("$.detail").value("El código no es correcto y ya no quedan intentos. Envíe uno "
                        + "nuevo."));

        acceptWithCode(patientId, code, TestPatients.DATA_PROCESSING_VERSION, null)
                .andExpect(status().isUnprocessableContent()).andExpect(jsonPath("$.detail").value(CODE_NOT_VALID));
        consents(patientId).andExpect(jsonPath("$.consents[0].status").value("PENDING"));
    }

    @Test
    void anExpiredCodeNoLongerWorksButItsLinkStillDoes() throws Exception {
        String email = uniqueEmail();
        Long patientId = register(email, "1985-04-12", "");
        MimeMessage message = mailSender.messagesTo(email).getFirst();
        jdbc.update("""
                UPDATE consent_requests SET created_at = now() - interval '20 minutes',
                code_expires_at = now() - interval '10 minutes' WHERE patient_id = ?""", patientId);

        acceptWithCode(patientId, RecordingMailSender.consentCodeOf(message), TestPatients.DATA_PROCESSING_VERSION,
                null).andExpect(status().isUnprocessableContent())
                .andExpect(jsonPath("$.detail").value(CODE_NOT_VALID));
        acceptWithLink(RecordingMailSender.tokenOf(message), uniqueAddress()).andExpect(status().isNoContent());
    }

    @Test
    void atMostThreeCodesPerHourAndEachNewOneReplacesThePreviousOne() throws Exception {
        String email = uniqueEmail();
        Long patientId = register(email, "1985-04-12", "");
        String first = RecordingMailSender.consentCodeOf(mailSender.messagesTo(email).getFirst());

        perform(post("/api/patients/{id}/consents/code", patientId)).andExpect(status().isOk())
                .andExpect(jsonPath("$.openRequest.attemptsLeft").value(5));
        perform(post("/api/patients/{id}/consents/code", patientId)).andExpect(status().isOk());
        perform(post("/api/patients/{id}/consents/code", patientId)).andExpect(status().isUnprocessableContent())
                .andExpect(jsonPath("$.detail").value("Ya se enviaron 3 códigos en la última hora. Espere unos "
                        + "minutos antes de pedir otro."));
        assertThat(mailSender.messagesTo(email)).hasSize(3);

        String last = RecordingMailSender.consentCodeOf(mailSender.messagesTo(email).getLast());
        if (!first.equals(last)) {
            acceptWithCode(patientId, first, TestPatients.DATA_PROCESSING_VERSION, null)
                    .andExpect(status().isUnprocessableContent());
        }
        acceptWithCode(patientId, last, TestPatients.DATA_PROCESSING_VERSION, null).andExpect(status().isOk());
        // MEJ-22 (D152): the code is spent, the request stays open for the portal
        assertThat(jdbc.queryForObject("""
                SELECT count(*) FROM consent_requests WHERE patient_id = ? AND used_at IS NULL AND closed_at IS NULL
                AND code_used_at IS NOT NULL""", Integer.class, patientId)).isEqualTo(1);
        perform(post("/api/patients/{id}/consents/code", patientId)).andExpect(status().isUnprocessableContent());
    }

    @Test
    void theLinkShowsOnlyTheNamesAndTheTextsAndAcceptsOnce() throws Exception {
        String email = uniqueEmail();
        Long patientId = register(email, "1985-04-12", "");
        String token = RecordingMailSender.tokenOf(mailSender.messagesTo(email).getFirst());
        String address = uniqueAddress();

        // Public: no session
        lookup(token, address).andExpect(status().isOk())
                .andExpect(jsonPath("$.firstName").value("Rosa Elena"))
                .andExpect(jsonPath("$.patientFirstName").value("Rosa Elena"))
                .andExpect(jsonPath("$.forRepresentative").value(false))
                .andExpect(jsonPath("$.portalAccess").value("CAN_CREATE"))
                .andExpect(jsonPath("$.dataProcessingCurrent").value(false))
                .andExpect(jsonPath("$.texts[0].version").value(TestPatients.DATA_PROCESSING_VERSION))
                .andExpect(jsonPath("$.email").doesNotExist())
                .andExpect(content().string(not(containsString(email))));
        mockMvc.perform(get("/api/legal/consents")).andExpect(status().isOk());

        acceptWithLink(token, address).andExpect(status().isNoContent());
        consents(patientId).andExpect(jsonPath("$.consents[0].status").value("CURRENT"))
                .andExpect(jsonPath("$.consents[0].channel").value("EMAIL_LINK"));
        // Accepted without a user, audited with the address
        assertThat(jdbc.queryForObject("""
                SELECT count(*) FROM audit_logs a JOIN patient_consents c ON c.id = a.entity_id
                WHERE a.action = 'CREATE' AND a.entity_type = 'PatientConsent' AND c.patient_id = ?
                AND a.user_id IS NULL AND c.granted_by IS NULL AND a.ip_address = ?""", Integer.class, patientId,
                address)).isEqualTo(1);

        lookup(token, address).andExpect(status().isBadRequest()).andExpect(jsonPath("$.detail").value(INVALID_LINK));
        acceptWithLink(token, address).andExpect(status().isBadRequest());
    }

    @Test
    void tooManyInvalidLinksFromAnAddressGetTheSameGenericAnswer() throws Exception {
        String email = uniqueEmail();
        register(email, "1985-04-12", "");
        String token = RecordingMailSender.tokenOf(mailSender.messagesTo(email).getFirst());
        String address = uniqueAddress();

        for (int i = 0; i < 10; i++) {
            lookup("x".repeat(43), address).andExpect(status().isBadRequest())
                    .andExpect(jsonPath("$.detail").value(INVALID_LINK));
        }
        lookup(token, address).andExpect(status().isBadRequest()).andExpect(jsonPath("$.detail").value(INVALID_LINK));
        acceptWithLink(token, address).andExpect(status().isBadRequest());
        lookup(token, uniqueAddress()).andExpect(status().isOk());
    }

    @Test
    void changingTheEmailClosesTheRequestSentBefore() throws Exception {
        String email = uniqueEmail();
        Long patientId = register(email, "1985-04-12", "");
        MimeMessage message = mailSender.messagesTo(email).getFirst();

        perform(put("/api/patients/{id}", patientId).contentType(MediaType.APPLICATION_JSON)
                .content(body(null, uniqueEmail(), "1985-04-12", "")))
                .andExpect(status().isOk());

        acceptWithCode(patientId, RecordingMailSender.consentCodeOf(message), TestPatients.DATA_PROCESSING_VERSION,
                null).andExpect(status().isUnprocessableContent())
                .andExpect(jsonPath("$.detail").value(CODE_NOT_VALID));
        lookup(RecordingMailSender.tokenOf(message), uniqueAddress()).andExpect(status().isBadRequest());
        consents(patientId).andExpect(jsonPath("$.openRequest").doesNotExist());
    }

    @Test
    void underFifteenTheLegalRepresentativeReceivesTheCodeAndGivesTheConsent() throws Exception {
        String birthDate = TestPatients.today().minusYears(10).toString();
        String email = uniqueEmail();
        perform(post("/api/patients").contentType(MediaType.APPLICATION_JSON)
                .content(body(TestPatients.uniqueNationalId(), email, birthDate, "")))
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.detail").value("Registre al representante legal: el paciente tiene menos de "
                        + "15 años."));
        perform(post("/api/patients").contentType(MediaType.APPLICATION_JSON)
                .content(body(TestPatients.uniqueNationalId(), email, birthDate,
                        representative("1234567890"))))
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.errors[0].field").value("legalRepresentative.nationalId"));

        // Adjustment 1: the representative's national ID is only checked in format; it may be a patient's
        String patientsNationalId = TestPatients.nationalIdOf(jdbc, TestPatients.insert(jdbc, "Mamá", "Paciente"));
        Long patientId = register(email, birthDate, representative(patientsNationalId));
        perform(get("/api/patients/{id}", patientId))
                .andExpect(jsonPath("$.needsRepresentative").value(true))
                .andExpect(jsonPath("$.legalRepresentative.firstName").value("María José"))
                .andExpect(jsonPath("$.legalRepresentative.relationship").value("MOTHER"))
                .andExpect(jsonPath("$.legalRepresentative.identification").value("Cédula " + patientsNationalId));

        MimeMessage message = mailSender.messagesTo(email).getFirst();
        assertThat(RecordingMailSender.plainText(message)).contains("Hola, María José Ortiz Vega:")
                .contains("Como representante legal de Rosa Elena");
        lookup(RecordingMailSender.tokenOf(message), uniqueAddress())
                .andExpect(jsonPath("$.firstName").value("María José"))
                .andExpect(jsonPath("$.patientFirstName").value("Rosa Elena"))
                .andExpect(jsonPath("$.forRepresentative").value(true));
        acceptWithCode(patientId, RecordingMailSender.consentCodeOf(message), TestPatients.DATA_PROCESSING_VERSION,
                null)
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.history[0].givenByRepresentative").value(true))
                .andExpect(jsonPath("$.history[0].representativeLabel")
                        .value("María José Ortiz Vega, Cédula " + patientsNationalId + ", Madre"));
    }

    private Long register(String email, String birthDate, String representative) throws Exception {
        String response = perform(post("/api/patients").contentType(MediaType.APPLICATION_JSON)
                        .content(body(TestPatients.uniqueNationalId(), email, birthDate, representative)))
                .andExpect(status().isCreated())
                .andReturn().getResponse().getContentAsString();
        return ((Number) JsonPath.read(response, "$.id")).longValue();
    }

    /** POST body with the national ID, or PUT body without it when it is null. */
    private static String body(String nationalId, String email, String birthDate, String representative) {
        String identification = nationalId == null ? "" : "\"nationalId\":\"%s\",".formatted(nationalId);
        return """
                {%s"admissionDate":"%s","firstName":"Rosa Elena","lastName":"Ortiz Vega","birthDate":"%s",
                 "sex":"FEMALE","phone":"0991112233","email":"%s",
                 "address":{"provinceCode":"17","cantonCode":"1701","parishCode":"170156","mainStreet":"Av. Ilaló",
                            "crossStreet":"Río Pita","reference":"Frente al parque"},
                 "occupation":"STUDENT","educationLevel":"Primaria","hasHealthInsurance":true,
                 "healthInsurer":"SALUDSA"%s}"""
                .formatted(identification, TestPatients.today(), birthDate, email, representative);
    }

    private static String representative(String nationalId) {
        return """
                ,"legalRepresentative":{"firstName":"MARÍA josé","lastName":"Ortiz Vega",
                  "identificationType":"NATIONAL_ID","nationalId":"%s","relationship":"MOTHER"}"""
                .formatted(nationalId);
    }

    private ResultActions consents(Long patientId) throws Exception {
        return perform(get("/api/patients/{id}/consents", patientId));
    }

    private ResultActions acceptWithCode(Long patientId, String code, String dataVersion, String emailVersion)
            throws Exception {
        return perform(post("/api/patients/{id}/consents/code-acceptance", patientId)
                .contentType(MediaType.APPLICATION_JSON)
                .content("{\"code\":\"%s\",\"dataProcessingVersion\":%s,\"emailCommunicationsVersion\":%s}"
                        .formatted(code, quoted(dataVersion), quoted(emailVersion))));
    }

    private ResultActions lookup(String token, String address) throws Exception {
        return mockMvc.perform(post("/api/consent-requests/lookup").contentType(MediaType.APPLICATION_JSON)
                .content("{\"token\":\"%s\"}".formatted(token)).with(request -> {
                    request.setRemoteAddr(address);
                    return request;
                }));
    }

    private ResultActions acceptWithLink(String token, String address) throws Exception {
        return mockMvc.perform(post("/api/consent-requests/acceptance").contentType(MediaType.APPLICATION_JSON)
                .content("{\"token\":\"%s\",\"dataProcessingVersion\":\"%s\"}"
                        .formatted(token, TestPatients.DATA_PROCESSING_VERSION))
                .with(request -> {
                    request.setRemoteAddr(address);
                    return request;
                }));
    }

    private ResultActions perform(MockHttpServletRequestBuilder request) throws Exception {
        return mockMvc.perform(request.header(HttpHeaders.AUTHORIZATION,
                "Bearer " + tokenService.issue(reception, Instant.now()).token()));
    }

    private static String quoted(String value) {
        return value == null ? "null" : "\"" + value + "\"";
    }

    private static String uniqueEmail() {
        return "consentimiento-" + UUID.randomUUID() + "@rehabelite.test";
    }

    /** An address no other test of the run uses (10.16.0.0/16). */
    private static String uniqueAddress() {
        int next = NEXT_ADDRESS.getAndIncrement();
        return "10.16." + (next / 250) + "." + (next % 250 + 1);
    }

}
