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
import ec.rehabelite.TestPatients;
import ec.rehabelite.auth.Role;
import ec.rehabelite.auth.application.JwtTokenService;
import ec.rehabelite.auth.domain.User;
import ec.rehabelite.auth.domain.UserRepository;
import jakarta.mail.internet.MimeMessage;
import java.time.Instant;
import java.time.LocalDate;
import java.util.ArrayList;
import java.util.List;
import java.util.UUID;
import java.util.concurrent.Callable;
import java.util.concurrent.CountDownLatch;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import java.util.concurrent.Future;
import java.util.concurrent.TimeUnit;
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
 * MEJ-22 (RHE-111, D148–D162): registering a patient sends a single email with the code and the link; from the link
 * the patient accepts its consents and creates its portal password in one transaction, and after the code was used at
 * the desk the link still creates the portal access.
 */
@AutoConfigureMockMvc
class SingleActivationEmailIntegrationTests extends AbstractIntegrationTest {

    private static final String PASSWORD = "Clave.Portal2026";
    private static final String INVALID_LINK = "El enlace no es válido o ya venció. Pida uno nuevo en la recepción de "
            + "la clínica.";
    /** Each test uses its own addresses: the limit of invalid links is per address and shared by the run. */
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
                "not-a-real-hash", "Recepción del correo único", Role.ADMINISTRATOR, null, Instant.now()));
    }

    @Test
    void registeringSendsOneEmailAndItsLinkAcceptsAndCreatesThePortalAccessInOneStep() throws Exception {
        String email = uniqueEmail();
        Long patientId = register(email, adultBirthDate());

        List<MimeMessage> messages = mailSender.messagesTo(email);
        assertThat(messages).hasSize(1);
        assertThat(RecordingMailSender.subjectOf(messages.getFirst()))
                .isEqualTo("Acepte el consentimiento y cree su acceso a Rehab Elite");
        assertThat(RecordingMailSender.plainText(messages.getFirst()))
                .contains("crear la contraseña de su acceso al portal del paciente");
        String token = RecordingMailSender.tokenOf(messages.getFirst());
        String address = uniqueAddress();

        acceptWithLink(token, address, TestPatients.DATA_PROCESSING_VERSION, null, PASSWORD, PASSWORD)
                .andExpect(status().isNoContent());

        Long userId = portalUserOf(patientId);
        assertThat(userId).isNotNull();
        assertThat(jdbc.queryForObject("""
                SELECT role = 'PATIENT' AND active AND email_verified_at IS NOT NULL AND password_hash IS NOT NULL
                FROM users WHERE id = ?""", Boolean.class, userId)).isTrue();
        // No activation email: the single email was enough
        assertThat(mailSender.messagesTo(email)).hasSize(1);
        login(email, PASSWORD).andExpect(status().isOk());
        assertThat(audited("CREATE", "User", userId)).isEqualTo(1);
        assertThat(audited("ACTIVATION", "User", userId)).isEqualTo(1);
        assertThat(audited("UPDATE", "Patient", patientId)).isEqualTo(1);
        consents(patientId).andExpect(jsonPath("$.consents[0].status").value("CURRENT"))
                .andExpect(jsonPath("$.consents[0].channel").value("EMAIL_LINK"))
                .andExpect(jsonPath("$.openRequest").doesNotExist());
        // The password never reaches the database in plain text, and the link is spent
        assertThat(jdbc.queryForObject("SELECT password_hash FROM users WHERE id = ?", String.class, userId))
                .doesNotContain(PASSWORD);
        lookup(token, address).andExpect(status().isBadRequest()).andExpect(jsonPath("$.detail").value(INVALID_LINK));
    }

    @Test
    void theLinkAcceptsWithoutCreatingTheAccess() throws Exception {
        String email = uniqueEmail();
        Long patientId = register(email, adultBirthDate());
        String token = tokenOfLast(email);

        acceptWithLink(token, uniqueAddress(), TestPatients.DATA_PROCESSING_VERSION,
                TestPatients.EMAIL_COMMUNICATIONS_VERSION, null, null).andExpect(status().isNoContent());

        assertThat(portalUserOf(patientId)).isNull();
        consents(patientId).andExpect(jsonPath("$.consents[0].status").value("CURRENT"))
                .andExpect(jsonPath("$.consents[1].status").value("CURRENT"));
    }

    @Test
    void afterTheCodeAtTheDeskTheLinkCreatesTheAccessWithThePasswordAlone() throws Exception {
        String email = uniqueEmail();
        Long patientId = register(email, adultBirthDate());
        MimeMessage message = mailSender.messagesTo(email).getFirst();
        String address = uniqueAddress();

        acceptWithCode(patientId, RecordingMailSender.consentCodeOf(message)).andExpect(status().isOk())
                .andExpect(jsonPath("$.openRequest.codeUsed").value(true));
        String token = RecordingMailSender.tokenOf(message);
        lookup(token, address).andExpect(status().isOk())
                .andExpect(jsonPath("$.dataProcessingCurrent").value(true))
                .andExpect(jsonPath("$.portalAccess").value("CAN_CREATE"));
        // Adjustment 3: the password alone is not "nothing to accept"
        acceptWithLink(token, address, null, null, PASSWORD, PASSWORD).andExpect(status().isNoContent());

        assertThat(portalUserOf(patientId)).isNotNull();
        login(email, PASSWORD).andExpect(status().isOk());
        assertThat(jdbc.queryForObject("""
                SELECT count(*) FROM patient_consents WHERE patient_id = ? AND consent_type = 'DATA_PROCESSING'""",
                Integer.class, patientId)).isEqualTo(1);
    }

    @Test
    void thePasswordAloneNeedsTheConsentToProcessTheData() throws Exception {
        String email = uniqueEmail();
        Long patientId = register(email, adultBirthDate());
        String token = tokenOfLast(email);
        String address = uniqueAddress();

        acceptWithLink(token, address, null, null, PASSWORD, PASSWORD).andExpect(status().isUnprocessableContent())
                .andExpect(jsonPath("$.detail").value("Acepte el consentimiento para el tratamiento de sus datos para "
                        + "crear su acceso al portal."));

        assertThat(portalUserOf(patientId)).isNull();
        lookup(token, address).andExpect(status().isOk());
    }

    @Test
    void aWrongPasswordNeverSpendsTheLink() throws Exception {
        String email = uniqueEmail();
        Long patientId = register(email, adultBirthDate());
        String token = tokenOfLast(email);
        String address = uniqueAddress();
        String version = TestPatients.DATA_PROCESSING_VERSION;

        acceptWithLink(token, address, version, null, PASSWORD, "Clave.Otra2026").andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.detail").value("La confirmación no coincide con la contraseña."));
        acceptWithLink(token, address, version, null, PASSWORD, null).andExpect(status().isBadRequest());
        acceptWithLink(token, address, version, null, "sololetras", "sololetras").andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.errors[0].field").value("password"));
        acceptWithLink(token, address, version, null, "corta1", "corta1").andExpect(status().isBadRequest());

        consents(patientId).andExpect(jsonPath("$.consents[0].status").value("PENDING"));
        acceptWithLink(token, address, version, null, PASSWORD, PASSWORD).andExpect(status().isNoContent());
    }

    @Test
    void twoPatientsWithTheSameEmailGetOneAccessAndTheOtherOneStillAccepts() throws Exception {
        String email = uniqueEmail();
        Long mother = register(email, adultBirthDate());
        String motherToken = tokenOfLast(email);
        Long daughter = register(email, adultBirthDate());
        String daughterToken = tokenOfLast(email);
        String address = uniqueAddress();

        acceptWithLink(motherToken, address, TestPatients.DATA_PROCESSING_VERSION, null, PASSWORD, PASSWORD)
                .andExpect(status().isNoContent());
        lookup(daughterToken, address).andExpect(jsonPath("$.portalAccess").value("EMAIL_TAKEN"));
        acceptWithLink(daughterToken, address, TestPatients.DATA_PROCESSING_VERSION, null, PASSWORD, PASSWORD)
                .andExpect(status().isConflict())
                .andExpect(jsonPath("$.detail").value("Este correo ya tiene acceso al portal con otra cuenta. Acepte "
                        + "sin crear su acceso o pida ayuda en la recepción de la clínica."));
        // Nothing of the failed acceptance was kept
        consents(daughter).andExpect(jsonPath("$.consents[0].status").value("PENDING"));

        acceptWithLink(daughterToken, address, TestPatients.DATA_PROCESSING_VERSION, null, null, null)
                .andExpect(status().isNoContent());
        assertThat(portalUserOf(mother)).isNotNull();
        assertThat(portalUserOf(daughter)).isNull();
    }

    @Test
    void underFifteenTheRepresentativeCreatesTheAccessOfThePatient() throws Exception {
        String email = uniqueEmail();
        Long patientId = register(email, TestPatients.today().minusYears(10).toString());
        String token = tokenOfLast(email);
        String address = uniqueAddress();

        lookup(token, address).andExpect(jsonPath("$.forRepresentative").value(true))
                .andExpect(jsonPath("$.firstName").value("María José"))
                .andExpect(jsonPath("$.patientFirstName").value("Rosa Elena"));
        acceptWithLink(token, address, TestPatients.DATA_PROCESSING_VERSION, null, PASSWORD, PASSWORD)
                .andExpect(status().isNoContent());

        assertThat(jdbc.queryForObject("SELECT full_name FROM users WHERE id = ?", String.class,
                portalUserOf(patientId))).isEqualTo("Rosa Elena Ortiz Vega");
        assertThat(jdbc.queryForObject("""
                SELECT given_by_representative FROM patient_consents WHERE patient_id = ?""", Boolean.class,
                patientId)).isTrue();
    }

    @Test
    void aPendingAccountIsActivatedFromTheLink() throws Exception {
        String email = uniqueEmail();
        Long patientId = register(email, adultBirthDate());
        MimeMessage first = mailSender.messagesTo(email).getFirst();
        acceptWithCode(patientId, RecordingMailSender.consentCodeOf(first)).andExpect(status().isOk());

        // Adjustment 1: "Crear acceso al portal" after the code was used closes the open request
        Long userId = ((Number) JsonPath.read(perform(post("/api/patients/{id}/portal-account", patientId))
                .andExpect(status().isCreated()).andReturn().getResponse().getContentAsString(), "$.userId"))
                .longValue();
        String activation = RecordingMailSender.tokenOf(mailSender.messagesTo(email).getLast());
        lookup(RecordingMailSender.tokenOf(first), uniqueAddress()).andExpect(status().isBadRequest());
        assertThat(jdbc.queryForObject("""
                SELECT count(*) FROM consent_requests WHERE patient_id = ? AND closed_at IS NOT NULL
                AND code_used_at IS NOT NULL""", Integer.class, patientId)).isEqualTo(1);

        // A new code for the email communications: its link activates the pending account
        perform(post("/api/patients/{id}/consents/code", patientId)).andExpect(status().isOk());
        String token = tokenOfLast(email);
        String address = uniqueAddress();
        lookup(token, address).andExpect(jsonPath("$.portalAccess").value("CAN_ACTIVATE"));
        acceptWithLink(token, address, null, TestPatients.EMAIL_COMMUNICATIONS_VERSION, PASSWORD, PASSWORD)
                .andExpect(status().isNoContent());

        assertThat(portalUserOf(patientId)).isEqualTo(userId);
        login(email, PASSWORD).andExpect(status().isOk());
        assertThat(audited("ACTIVATION", "User", userId)).isEqualTo(1);
        // The activation link sent before no longer works
        mockMvc.perform(post("/api/auth/activate").contentType(MediaType.APPLICATION_JSON).content("""
                {"token":"%s","password":"%s","passwordConfirmation":"%s"}""".formatted(activation, PASSWORD,
                PASSWORD))).andExpect(status().isBadRequest());

    }

    @Test
    void anActiveAccountIsNotCreatedAgain() throws Exception {
        String email = uniqueEmail();
        Long patientId = register(email, adultBirthDate());
        acceptWithLink(tokenOfLast(email), uniqueAddress(), TestPatients.DATA_PROCESSING_VERSION, null, PASSWORD,
                PASSWORD).andExpect(status().isNoContent());
        // A new code for the email communications, still pending
        perform(post("/api/patients/{id}/consents/code", patientId)).andExpect(status().isOk());
        String token = tokenOfLast(email);
        String address = uniqueAddress();

        lookup(token, address).andExpect(jsonPath("$.portalAccess").value("ALREADY_ACTIVE"));
        acceptWithLink(token, address, null, TestPatients.EMAIL_COMMUNICATIONS_VERSION, PASSWORD, PASSWORD)
                .andExpect(status().isUnprocessableContent());
        acceptWithLink(token, address, null, TestPatients.EMAIL_COMMUNICATIONS_VERSION, null, null)
                .andExpect(status().isNoContent());
    }

    @Test
    void revokingTheDataConsentClosesTheOpenRequest() throws Exception {
        String email = uniqueEmail();
        Long patientId = register(email, adultBirthDate());
        acceptWithLink(tokenOfLast(email), uniqueAddress(), TestPatients.DATA_PROCESSING_VERSION, null, PASSWORD,
                PASSWORD).andExpect(status().isNoContent());
        perform(post("/api/patients/{id}/consents/code", patientId)).andExpect(status().isOk());
        String token = tokenOfLast(email);

        User patient = userRepository.findById(portalUserOf(patientId)).orElseThrow();
        mockMvc.perform(post("/api/portal/consents/DATA_PROCESSING/revocation").header(HttpHeaders.AUTHORIZATION,
                "Bearer " + tokenService.issue(patient, Instant.now()).token())).andExpect(status().isOk());

        lookup(token, uniqueAddress()).andExpect(status().isBadRequest());
        assertThat(openRequests(patientId)).isZero();
    }

    @Test
    void theRequestClosesAfterItsCodeWasUsed() throws Exception {
        // Adjustment 1: V29 lets a request whose code was used be closed by an email change, a new code and a block
        String email = uniqueEmail();
        Long patientId = register(email, adultBirthDate());
        acceptWithCode(patientId, RecordingMailSender.consentCodeOf(mailSender.messagesTo(email).getFirst()))
                .andExpect(status().isOk());

        perform(post("/api/patients/{id}/consents/code", patientId)).andExpect(status().isOk());
        assertThat(jdbc.queryForObject("""
                SELECT count(*) FROM consent_requests WHERE patient_id = ? AND code_used_at IS NOT NULL
                AND closed_at IS NOT NULL""", Integer.class, patientId)).isEqualTo(1);

        String other = uniqueEmail();
        Long changed = register(other, adultBirthDate());
        acceptWithCode(changed, RecordingMailSender.consentCodeOf(mailSender.messagesTo(other).getFirst()))
                .andExpect(status().isOk());
        perform(put("/api/patients/{id}", changed).contentType(MediaType.APPLICATION_JSON)
                .content(body(null, uniqueEmail(), adultBirthDate()))).andExpect(status().isOk());
        assertThat(openRequests(changed)).isZero();

        String third = uniqueEmail();
        Long blocked = register(third, adultBirthDate());
        acceptWithCode(blocked, RecordingMailSender.consentCodeOf(mailSender.messagesTo(third).getFirst()))
                .andExpect(status().isOk());
        block(blocked);
        assertThat(openRequests(blocked)).isZero();
    }

    @Test
    void theCodeAndTheLinkUsedAtTheSameTimeNeverGiveTheConsentTwice() throws Exception {
        String email = uniqueEmail();
        Long patientId = register(email, adultBirthDate());
        MimeMessage message = mailSender.messagesTo(email).getFirst();
        String code = RecordingMailSender.consentCodeOf(message);
        String token = RecordingMailSender.tokenOf(message);
        String address = uniqueAddress();

        List<Callable<Integer>> requests = List.of(
                () -> acceptWithCode(patientId, code).andReturn().getResponse().getStatus(),
                () -> acceptWithLink(token, address, TestPatients.DATA_PROCESSING_VERSION, null, PASSWORD, PASSWORD)
                        .andReturn().getResponse().getStatus());
        List<Integer> statuses = runTogether(requests);

        // The code and the link lock the patient first: one after the other, never a deadlock or an error
        assertThat(statuses.get(0)).isIn(200, 422);
        assertThat(statuses.get(1)).isEqualTo(204);
        assertThat(jdbc.queryForObject("""
                SELECT count(*) FROM patient_consents WHERE patient_id = ? AND consent_type = 'DATA_PROCESSING'""",
                Integer.class, patientId)).isEqualTo(1);
        assertThat(portalUserOf(patientId)).isNotNull();
        assertThat(openRequests(patientId)).isZero();
    }

    private List<Integer> runTogether(List<Callable<Integer>> requests) throws Exception {
        CountDownLatch start = new CountDownLatch(1);
        ExecutorService pool = Executors.newFixedThreadPool(requests.size());
        try {
            List<Future<Integer>> futures = new ArrayList<>();
            for (Callable<Integer> request : requests) {
                futures.add(pool.submit(() -> {
                    start.await();
                    return request.call();
                }));
            }
            start.countDown();
            List<Integer> statuses = new ArrayList<>();
            for (Future<Integer> future : futures) {
                statuses.add(future.get(30, TimeUnit.SECONDS));
            }
            return statuses;
        } finally {
            pool.shutdownNow();
        }
    }

    private void block(Long patientId) throws Exception {
        String response = perform(post("/api/patients/{id}/data-requests", patientId)
                .contentType(MediaType.APPLICATION_JSON)
                .content("{\"type\":\"ERASURE\",\"receivedOn\":\"%s\"}".formatted(TestPatients.today())))
                .andExpect(status().isCreated()).andReturn().getResponse().getContentAsString();
        Long requestId = ((Number) JsonPath.read(response, "$.id")).longValue();
        User director = userRepository.save(User.create("direccion-" + UUID.randomUUID() + "@rehabelite.test",
                "not-a-real-hash", "Dirección del correo único", Role.OPERATIONS_DIRECTOR, null, Instant.now()));
        String nationalId = jdbc.queryForObject("SELECT national_id FROM patients WHERE id = ?", String.class,
                patientId);
        mockMvc.perform(post("/api/data-requests/erasures/{id}/acceptance", requestId)
                .header(HttpHeaders.AUTHORIZATION, "Bearer " + tokenService.issue(director, Instant.now()).token())
                .contentType(MediaType.APPLICATION_JSON)
                .content("{\"identificationNumber\":\"%s\",\"response\":\"Eliminación aceptada.\"}"
                        .formatted(nationalId)))
                .andExpect(status().isOk());
    }

    private Long register(String email, String birthDate) throws Exception {
        String response = perform(post("/api/patients").contentType(MediaType.APPLICATION_JSON)
                        .content(body(TestPatients.uniqueNationalId(), email, birthDate)))
                .andExpect(status().isCreated())
                .andReturn().getResponse().getContentAsString();
        return ((Number) JsonPath.read(response, "$.id")).longValue();
    }

    /** POST body with the national ID, or PUT body without it when it is null; a representative under 15. */
    private static String body(String nationalId, String email, String birthDate) {
        String identification = nationalId == null ? "" : "\"nationalId\":\"%s\",".formatted(nationalId);
        String representative = TestPatients.today().minusYears(15).isBefore(LocalDate.parse(birthDate))
                ? """
                  ,"legalRepresentative":{"firstName":"María José","lastName":"Ortiz Vega",
                    "identificationType":"NATIONAL_ID","nationalId":"%s","relationship":"MOTHER"}"""
                        .formatted(TestPatients.uniqueNationalId())
                : "";
        return """
                {%s"admissionDate":"%s","firstName":"Rosa Elena","lastName":"Ortiz Vega","birthDate":"%s",
                 "sex":"FEMALE","phone":"0991112233","email":"%s",
                 "address":{"provinceCode":"17","cantonCode":"1701","parishCode":"170156","mainStreet":"Av. Ilaló",
                            "crossStreet":"Río Pita","reference":"Frente al parque"},
                 "occupation":"STUDENT","educationLevel":"Primaria","hasHealthInsurance":true,
                 "healthInsurer":"SALUDSA"%s}"""
                .formatted(identification, TestPatients.today(), birthDate, email, representative);
    }

    private static String adultBirthDate() {
        return "1985-04-12";
    }

    private String tokenOfLast(String email) {
        return RecordingMailSender.tokenOf(mailSender.messagesTo(email).getLast());
    }

    private Long portalUserOf(Long patientId) {
        return jdbc.queryForObject("SELECT portal_user_id FROM patients WHERE id = ?", Long.class, patientId);
    }

    private int openRequests(Long patientId) {
        return jdbc.queryForObject("""
                SELECT count(*) FROM consent_requests WHERE patient_id = ? AND used_at IS NULL AND closed_at IS NULL""",
                Integer.class, patientId);
    }

    private int audited(String action, String entity, Long id) {
        return jdbc.queryForObject("""
                SELECT count(*) FROM audit_logs WHERE action = ? AND entity_type = ? AND entity_id = ?""",
                Integer.class, action, entity, id);
    }

    private ResultActions consents(Long patientId) throws Exception {
        return perform(get("/api/patients/{id}/consents", patientId));
    }

    private ResultActions login(String email, String password) throws Exception {
        return mockMvc.perform(post("/api/auth/login").contentType(MediaType.APPLICATION_JSON)
                .content("{\"email\":\"%s\",\"password\":\"%s\"}".formatted(email, password)));
    }

    private ResultActions acceptWithCode(Long patientId, String code) throws Exception {
        return perform(post("/api/patients/{id}/consents/code-acceptance", patientId)
                .contentType(MediaType.APPLICATION_JSON)
                .content("{\"code\":\"%s\",\"dataProcessingVersion\":\"%s\"}"
                        .formatted(code, TestPatients.DATA_PROCESSING_VERSION)));
    }

    private ResultActions lookup(String token, String address) throws Exception {
        return mockMvc.perform(post("/api/consent-requests/lookup").contentType(MediaType.APPLICATION_JSON)
                .content("{\"token\":\"%s\"}".formatted(token)).with(request -> {
                    request.setRemoteAddr(address);
                    return request;
                }));
    }

    private ResultActions acceptWithLink(String token, String address, String dataVersion, String emailVersion,
            String password, String confirmation) throws Exception {
        return mockMvc.perform(post("/api/consent-requests/acceptance").contentType(MediaType.APPLICATION_JSON)
                .content("""
                        {"token":"%s","dataProcessingVersion":%s,"emailCommunicationsVersion":%s,"password":%s,
                         "passwordConfirmation":%s}""".formatted(token, quoted(dataVersion), quoted(emailVersion),
                        quoted(password), quoted(confirmation)))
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
        return "correo-unico-" + UUID.randomUUID() + "@rehabelite.test";
    }

    /** An address no other test of the run uses (10.22.0.0/16). */
    private static String uniqueAddress() {
        int next = NEXT_ADDRESS.getAndIncrement();
        return "10.22." + (next / 250) + "." + (next % 250 + 1);
    }

}
