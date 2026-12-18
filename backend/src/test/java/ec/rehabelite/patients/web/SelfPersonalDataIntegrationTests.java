package ec.rehabelite.patients.web;

import static org.assertj.core.api.Assertions.assertThat;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.put;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import ec.rehabelite.AbstractIntegrationTest;
import ec.rehabelite.RecordingMailSender;
import ec.rehabelite.TestPatients;
import ec.rehabelite.TestStaff;
import ec.rehabelite.TestUnique;
import ec.rehabelite.auth.Role;
import ec.rehabelite.auth.application.JwtTokenService;
import ec.rehabelite.auth.domain.User;
import ec.rehabelite.auth.domain.UserRepository;
import java.time.Instant;
import java.util.List;
import java.util.Map;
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
import org.springframework.security.crypto.password.PasswordEncoder;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.test.web.servlet.ResultActions;

/**
 * MEJ-20 end to end: the patient (portal) and the staff member review and complete their own personal data, with the
 * rules of the reception; the read-only fields never change, a new email needs the current password and follows the
 * change of email of MEJ-02, a blocked patient edits nothing, and the person is always the one of the token.
 */
@AutoConfigureMockMvc
@ExtendWith(OutputCaptureExtension.class)
class SelfPersonalDataIntegrationTests extends AbstractIntegrationTest {

    private static final String PASSWORD = "Clave.Propia2026";
    private static final String PORTAL_DATA = "/api/portal/personal-data";
    private static final String STAFF_DATA = "/api/staff/me/personal-data";
    private static final String PHONE = "0987001122";
    private static final String STREET = "Av. de los Shyris";
    private static final String OCCUPATION_TEXT = "Artesana de tejidos";

    @Autowired
    private MockMvc mockMvc;

    @Autowired
    private UserRepository userRepository;

    @Autowired
    private JwtTokenService tokenService;

    @Autowired
    private PasswordEncoder passwordEncoder;

    @Autowired
    private RecordingMailSender mailSender;

    @Autowired
    private JdbcTemplate jdbc;

    @Test
    void thePatientReviewsAndCompletesItsOwnDataAndTheReadOnlyFieldsNeverChange(CapturedOutput output)
            throws Exception {
        PortalPatient patient = portalPatient();
        Map<String, Object> before = patientRow(patient.patientId());

        call(get(PORTAL_DATA), patient.token())
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.identification").value("Cédula " + before.get("national_id")))
                .andExpect(jsonPath("$.firstName").value("Rosa Elena"))
                .andExpect(jsonPath("$.accountStatus").value("ACTIVE"))
                .andExpect(jsonPath("$.occupation").value("TEACHER"))
                .andExpect(jsonPath("$.reviewedAt").isEmpty())
                .andExpect(jsonPath("$.reviewPending").value(true))
                .andExpect(jsonPath("$.editBlocked").isEmpty());

        // The names, the identification, the birth date and the insurer sent by the client are ignored
        call(put(PORTAL_DATA), patient.token(), patientBody(patient.email(), null, """
                ,"firstName":"Otro Nombre","lastName":"Otro Apellido","birthDate":"2001-01-01",
                 "nationalId":"1710034065","hasHealthInsurance":true,"healthInsurer":"SALUDSA",
                 "portalUserId":1,"role":"OPERATIONS_DIRECTOR\""""))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.phone").value(PHONE))
                .andExpect(jsonPath("$.address.mainStreet").value(STREET))
                .andExpect(jsonPath("$.occupation").value("OTHER"))
                .andExpect(jsonPath("$.occupationOther").value(OCCUPATION_TEXT))
                .andExpect(jsonPath("$.educationLevel").value("Secundaria"))
                .andExpect(jsonPath("$.ethnicSelfIdentification").value("Mestiza"))
                .andExpect(jsonPath("$.religion").isEmpty())
                .andExpect(jsonPath("$.firstName").value("Rosa Elena"))
                .andExpect(jsonPath("$.hasHealthInsurance").value(false))
                .andExpect(jsonPath("$.reviewedAt").isNotEmpty())
                .andExpect(jsonPath("$.reviewPending").value(false));

        Map<String, Object> after = patientRow(patient.patientId());
        for (String readOnly : List.of("national_id", "first_name", "last_name", "birth_date", "sex",
                "has_health_insurance", "health_insurer_code", "portal_user_id", "admission_date")) {
            assertThat(after.get(readOnly)).as(readOnly).isEqualTo(before.get(readOnly));
        }
        assertThat(after).containsEntry("phone", PHONE).containsEntry("occupation_code", "OTHER")
                .containsEntry("updated_by", patient.userId());
        assertThat(userRepository.findById(patient.userId()).orElseThrow().getRole()).isEqualTo(Role.PATIENT);
        assertThat(auditUsers("UPDATE", "Patient", patient.patientId())).containsExactly(patient.userId());
        assertThat(output.getAll()).doesNotContain(PHONE).doesNotContain(OCCUPATION_TEXT).doesNotContain(STREET);
    }

    @Test
    void laterKeepsTheReviewPendingAndConfirmingWithoutChangesOnlyRecordsTheReview() throws Exception {
        PortalPatient patient = portalPatient();

        // "Más tarde" sends nothing: the review is offered again at the next login
        call(get(PORTAL_DATA), patient.token()).andExpect(jsonPath("$.reviewPending").value(true));
        call(get(PORTAL_DATA), patient.token()).andExpect(jsonPath("$.reviewPending").value(true));

        call(put(PORTAL_DATA), patient.token(), unchangedPatientBody(patient.email()))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.reviewPending").value(false));

        assertThat(jdbc.queryForObject("SELECT personal_data_reviewed_at IS NOT NULL FROM patients WHERE id = ?",
                Boolean.class, patient.patientId())).isTrue();
        assertThat(auditUsers("UPDATE", "Patient", patient.patientId())).isEmpty();
        call(get(PORTAL_DATA), patient.token()).andExpect(jsonPath("$.reviewPending").value(false));
    }

    @Test
    void anIncompleteRecordStaysPendingEvenAfterItWasReviewed() throws Exception {
        PortalPatient patient = portalPatient();
        jdbc.update("UPDATE patients SET personal_data_reviewed_at = now(), occupation_code = NULL WHERE id = ?",
                patient.patientId());

        call(get(PORTAL_DATA), patient.token()).andExpect(jsonPath("$.reviewPending").value(true));
    }

    @Test
    void aNewEmailNeedsTheCurrentPasswordAndFollowsTheChangeOfEmail(CapturedOutput output) throws Exception {
        PortalPatient patient = portalPatient();
        String next = uniqueEmail("paciente-nuevo");

        call(put(PORTAL_DATA), patient.token(), patientBody(next, null, ""))
                .andExpect(status().isUnprocessableContent())
                .andExpect(jsonPath("$.detail").value("Escriba su contraseña actual para cambiar el correo."));
        call(put(PORTAL_DATA), patient.token(), patientBody(next, "Clave.Equivocada1", ""))
                .andExpect(status().isUnprocessableContent())
                .andExpect(jsonPath("$.detail").value("La contraseña actual no es correcta."));

        // The wrong password counts as a failed login attempt, even though the request failed; nothing changed
        assertThat(failedAttempts(patient.userId())).isEqualTo(1);
        assertThat(patientRow(patient.patientId())).containsEntry("email", patient.email())
                .containsEntry("personal_data_reviewed_at", null);
        assertThat(auditUsers("EMAIL_CHANGE", "User", patient.userId())).isEmpty();

        call(put(PORTAL_DATA), patient.token(), patientBody(next.toUpperCase(), PASSWORD, ""))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.email").value(next))
                .andExpect(jsonPath("$.emailChangePending").value(true));

        User account = userRepository.findById(patient.userId()).orElseThrow();
        assertThat(account.getEmail()).isEqualTo(patient.email());
        assertThat(account.getPendingEmail()).isEqualTo(next);
        assertThat(RecordingMailSender.subjectOf(mailSender.messagesTo(next).getFirst()))
                .isEqualTo("Confirme su nuevo correo de Rehab Elite");
        assertThat(mailSender.awaitMessagesTo(patient.email(), 1)).hasSize(1);
        assertThat(auditUsers("EMAIL_CHANGE", "User", patient.userId())).containsExactly(patient.userId());
        List<Map<String, Object>> entries = jdbc.queryForList(
                "SELECT * FROM audit_logs WHERE entity_type = 'User' AND entity_id = ?", patient.userId());
        assertThat(entries.toString()).doesNotContain(next).doesNotContain(patient.email());
        assertThat(output.getAll()).doesNotContain(next).doesNotContain(PASSWORD).doesNotContain("Clave.Equivocada1");
    }

    @Test
    void fiveWrongPasswordsLockTheAccountLikeTheLogin() throws Exception {
        PortalPatient patient = portalPatient();
        String next = uniqueEmail("bloqueo");
        for (int attempt = 1; attempt < 5; attempt++) {
            call(put(PORTAL_DATA), patient.token(), patientBody(next, "Clave.Equivocada" + attempt, ""))
                    .andExpect(jsonPath("$.detail").value("La contraseña actual no es correcta."));
        }

        call(put(PORTAL_DATA), patient.token(), patientBody(next, "Clave.Equivocada5", ""))
                .andExpect(status().isUnprocessableContent())
                .andExpect(jsonPath("$.detail").value("Demasiados intentos con una contraseña equivocada: la cuenta "
                        + "quedó bloqueada 15 minutos."));

        assertThat(jdbc.queryForObject("SELECT locked_until > now() FROM users WHERE id = ?", Boolean.class,
                patient.userId())).isTrue();
        mockMvc.perform(post("/api/auth/login").contentType(MediaType.APPLICATION_JSON)
                        .content("{\"email\":\"%s\",\"password\":\"%s\"}".formatted(patient.email(), PASSWORD)))
                .andExpect(status().isUnauthorized());
        // Even the right password is refused while the account is locked
        call(put(PORTAL_DATA), patient.token(), patientBody(next, PASSWORD, ""))
                .andExpect(status().isUnprocessableContent());
    }

    @Test
    void aBlockedPatientEditsNothing() throws Exception {
        PortalPatient patient = portalPatient();
        jdbc.update("UPDATE patients SET blocked_at = now() WHERE id = ?", patient.patientId());

        call(get(PORTAL_DATA), patient.token())
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.editBlocked")
                        .value("Los datos del paciente están bloqueados por una solicitud de eliminación."))
                .andExpect(jsonPath("$.reviewPending").value(false));
        call(put(PORTAL_DATA), patient.token(), patientBody(patient.email(), null, ""))
                .andExpect(status().isUnprocessableContent());

        assertThat(patientRow(patient.patientId())).containsEntry("phone", "0990000000");
    }

    @Test
    void thePersonIsAlwaysTheOneOfTheToken() throws Exception {
        PortalPatient patient = portalPatient();
        PortalPatient other = portalPatient();

        call(put(PORTAL_DATA), patient.token(), patientBody(patient.email(), null, ",\"id\":" + other.patientId()))
                .andExpect(status().isOk());

        assertThat(patientRow(other.patientId())).containsEntry("phone", "0990000000")
                .containsEntry("personal_data_reviewed_at", null);
        assertThat(patientRow(patient.patientId())).containsEntry("phone", PHONE);

        // Each side reaches only its own endpoint
        call(get(STAFF_DATA), patient.token()).andExpect(status().isForbidden());
        Staff staff = staff();
        call(get(PORTAL_DATA), staff.token()).andExpect(status().isForbidden());

        // A portal account without a patient
        User orphan = userRepository.save(User.create(uniqueEmail("sin-paciente"), passwordEncoder.encode(PASSWORD),
                "Cuenta Prueba", Role.PATIENT, null, Instant.now()));
        call(get(PORTAL_DATA), tokenOf(orphan)).andExpect(status().isNotFound())
                .andExpect(jsonPath("$.detail").value("La cuenta no tiene un paciente vinculado."));
    }

    @Test
    void theRulesOfTheReceptionApply() throws Exception {
        PortalPatient patient = portalPatient();

        call(put(PORTAL_DATA), patient.token(), """
                {"phone":"12345","email":"","address":{"provinceCode":"17","cantonCode":"1701",
                 "parishCode":"170156","mainStreet":"Av","crossStreet":"Calle","reference":"Ref"},
                 "occupation":"OTHER","educationLevel":"Superior"}""")
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.errors[?(@.field == 'phone')]").exists())
                .andExpect(jsonPath("$.errors[?(@.field == 'email')]").exists())
                .andExpect(jsonPath("$.errors[?(@.field == 'address.mainStreet')]").exists())
                .andExpect(jsonPath("$.errors[?(@.field == 'occupationOtherConsistent')]").exists());
    }

    @Test
    void aStaffMemberCompletesItsPhoneEmailAndAddressAndNeverItsRole(CapturedOutput output) throws Exception {
        Staff staff = staff();

        call(get(STAFF_DATA), staff.token())
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.firstName").value("Lucía"))
                .andExpect(jsonPath("$.role").value("PHYSIOTHERAPIST"))
                .andExpect(jsonPath("$.accountStatus").value("ACTIVE"))
                .andExpect(jsonPath("$.nationalId").isEmpty())
                .andExpect(jsonPath("$.reviewPending").value(true));

        call(put(STAFF_DATA), staff.token(), staffBody(staff.email(), null, """
                ,"role":"OPERATIONS_DIRECTOR","firstName":"Otro","nationalId":"1710034065",
                 "birthDate":"1990-01-01","active":false"""))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.phone").value(PHONE))
                .andExpect(jsonPath("$.address.mainStreet").value(STREET))
                .andExpect(jsonPath("$.role").value("PHYSIOTHERAPIST"))
                .andExpect(jsonPath("$.firstName").value("Lucía"))
                .andExpect(jsonPath("$.reviewPending").value(false));

        User account = userRepository.findById(staff.userId()).orElseThrow();
        assertThat(account.getRole()).isEqualTo(Role.PHYSIOTHERAPIST);
        assertThat(account.isActive()).isTrue();
        assertThat(jdbc.queryForMap("SELECT national_id, first_name, birth_date, updated_by FROM staff_records "
                + "WHERE id = ?", staff.id()))
                .containsEntry("national_id", null).containsEntry("first_name", "Lucía")
                .containsEntry("birth_date", null).containsEntry("updated_by", staff.userId());
        assertThat(auditUsers("UPDATE", "StaffRecord", staff.id())).containsExactly(staff.userId());

        // Confirming the same data again only records the review
        call(put(STAFF_DATA), staff.token(), staffBody(staff.email(), null, "")).andExpect(status().isOk());
        assertThat(auditUsers("UPDATE", "StaffRecord", staff.id())).hasSize(1);
        assertThat(output.getAll()).doesNotContain(PHONE).doesNotContain(STREET);
    }

    @Test
    void aStaffMemberChangesItsEmailOnlyWithItsCurrentPassword() throws Exception {
        Staff staff = staff();
        String next = uniqueEmail("personal-nuevo");

        call(put(STAFF_DATA), staff.token(), staffBody(next, "Clave.Equivocada1", ""))
                .andExpect(status().isUnprocessableContent())
                .andExpect(jsonPath("$.detail").value("La contraseña actual no es correcta."));
        assertThat(failedAttempts(staff.userId())).isEqualTo(1);
        assertThat(jdbc.queryForObject("SELECT email FROM staff_records WHERE id = ?", String.class, staff.id()))
                .isEqualTo(staff.email());

        call(put(STAFF_DATA), staff.token(), staffBody(next, PASSWORD, ""))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.email").value(next))
                .andExpect(jsonPath("$.emailChangePending").value(true));
        assertThat(userRepository.findById(staff.userId()).orElseThrow().getPendingEmail()).isEqualTo(next);
        assertThat(auditUsers("EMAIL_CHANGE", "User", staff.userId())).containsExactly(staff.userId());
    }

    @Test
    void aStaffAccountWithoutRecordGetsNotFound() throws Exception {
        User user = userRepository.save(User.create(uniqueEmail("sin-registro"), passwordEncoder.encode(PASSWORD),
                "Cuenta Prueba", Role.ADMINISTRATOR, null, Instant.now()));

        call(get(STAFF_DATA), tokenOf(user)).andExpect(status().isNotFound())
                .andExpect(jsonPath("$.detail").value("Su cuenta no tiene un registro del personal."));
    }

    private record PortalPatient(Long patientId, Long userId, String email, String token) {
    }

    private record Staff(Long id, Long userId, String email, String token) {
    }

    /** An activated portal account with a known password, linked to a complete patient that never reviewed its data. */
    private PortalPatient portalPatient() {
        String email = uniqueEmail("paciente");
        User user = userRepository.save(User.create(email, passwordEncoder.encode(PASSWORD), "Rosa Elena Ortiz",
                Role.PATIENT, null, Instant.now()));
        Long patientId = TestPatients.insert(jdbc, "Rosa Elena", "Ortiz " + TestUnique.letters(8));
        jdbc.update("UPDATE patients SET email = ?, portal_user_id = ? WHERE id = ?", email, user.getId(), patientId);
        return new PortalPatient(patientId, user.getId(), email, tokenOf(user));
    }

    /** An activated physiotherapist with a known password and a staff record still to be completed. */
    private Staff staff() {
        String email = uniqueEmail("fisio");
        User user = userRepository.save(User.create(email, passwordEncoder.encode(PASSWORD), "Lucía Mora",
                Role.PHYSIOTHERAPIST, null, Instant.now()));
        Long id = TestStaff.insertRecord(jdbc, user.getId(), "Lucía", "Mora " + TestUnique.letters(8));
        return new Staff(id, user.getId(), email, tokenOf(user));
    }

    private String tokenOf(User user) {
        return tokenService.issue(user, Instant.now()).token();
    }

    private static String patientBody(String email, String currentPassword, String extra) {
        return """
                {"phone":"%s","email":"%s",%s
                 "address":{"provinceCode":"17","cantonCode":"1701","parishCode":"170156","mainStreet":"%s",
                            "streetNumber":"N34-12","crossStreet":"Av. Portugal","reference":"Edificio azul"},
                 "occupation":"OTHER","occupationOther":"  %s ","educationLevel":"Secundaria",
                 "ethnicSelfIdentification":"Mestiza","religion":" "%s}"""
                .formatted(PHONE, email, passwordField(currentPassword), STREET, OCCUPATION_TEXT, extra);
    }

    /** The data of {@link TestPatients#insert}, as it is stored. */
    private static String unchangedPatientBody(String email) {
        return """
                {"phone":"0990000000","email":"%s",
                 "address":{"provinceCode":"17","cantonCode":"1701","parishCode":"170156",
                            "mainStreet":"Calle de prueba","crossStreet":"Calle secundaria de prueba",
                            "reference":"Referencia de prueba"},
                 "occupation":"TEACHER","educationLevel":"Superior"}""".formatted(email);
    }

    private static String staffBody(String email, String currentPassword, String extra) {
        return """
                {"phone":"%s","email":"%s",%s
                 "address":{"provinceCode":"17","cantonCode":"1701","parishCode":"170156","mainStreet":"%s",
                            "crossStreet":"Av. Portugal","reference":"Edificio azul"}%s}"""
                .formatted(PHONE, email, passwordField(currentPassword), STREET, extra);
    }

    private static String passwordField(String currentPassword) {
        return currentPassword == null ? "" : "\"currentPassword\":\"%s\",".formatted(currentPassword);
    }

    private ResultActions call(org.springframework.test.web.servlet.request.MockHttpServletRequestBuilder request,
            String token) throws Exception {
        return mockMvc.perform(request.header(HttpHeaders.AUTHORIZATION, "Bearer " + token));
    }

    private ResultActions call(org.springframework.test.web.servlet.request.MockHttpServletRequestBuilder request,
            String token, String body) throws Exception {
        return call(request.contentType(MediaType.APPLICATION_JSON).content(body), token);
    }

    private Map<String, Object> patientRow(Long patientId) {
        return jdbc.queryForMap("SELECT * FROM patients WHERE id = ?", patientId);
    }

    private int failedAttempts(Long userId) {
        return jdbc.queryForObject("SELECT failed_attempts FROM users WHERE id = ?", Integer.class, userId);
    }

    private List<Long> auditUsers(String action, String entityType, Long entityId) {
        return jdbc.queryForList("""
                SELECT user_id FROM audit_logs WHERE action = ? AND entity_type = ? AND entity_id = ?""", Long.class,
                action, entityType, entityId);
    }

    private static String uniqueEmail(String prefix) {
        return prefix + "-" + UUID.randomUUID() + "@rehabelite.test";
    }

}
