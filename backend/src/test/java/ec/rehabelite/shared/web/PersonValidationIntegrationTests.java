package ec.rehabelite.shared.web;

import static org.assertj.core.api.Assertions.assertThat;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.put;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import ec.rehabelite.AbstractIntegrationTest;
import ec.rehabelite.TestPatients;
import ec.rehabelite.TestStaff;
import ec.rehabelite.auth.Role;
import ec.rehabelite.auth.application.JwtTokenService;
import ec.rehabelite.auth.domain.User;
import ec.rehabelite.auth.domain.UserRepository;
import java.time.Instant;
import java.time.LocalDate;
import java.util.LinkedHashMap;
import java.util.Map;
import java.util.UUID;
import java.util.stream.Collectors;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.webmvc.test.autoconfigure.AutoConfigureMockMvc;
import org.springframework.http.HttpHeaders;
import org.springframework.http.MediaType;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.security.crypto.password.PasswordEncoder;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.test.web.servlet.ResultActions;

/**
 * MEJ-14 end to end: the rules of the person forms (names, ages, emails, address, admission date and occupation) on
 * the registration and the edition of patients and staff, each with the message of the rule it breaks, and the emails
 * normalized on the login and the forgotten password.
 */
@AutoConfigureMockMvc
class PersonValidationIntegrationTests extends AbstractIntegrationTest {

    private static final String PASSWORD = "Clave.Segura1";

    @Autowired
    private MockMvc mockMvc;

    @Autowired
    private UserRepository userRepository;

    @Autowired
    private JwtTokenService tokenService;

    @Autowired
    private PasswordEncoder passwordEncoder;

    @Autowired
    private JdbcTemplate jdbc;

    private String receptionToken;
    private String directorToken;

    @BeforeEach
    void setUp() {
        receptionToken = tokenOf(createUser(Role.ADMINISTRATOR, "not-a-real-hash"));
        directorToken = tokenOf(createUser(Role.OPERATIONS_DIRECTOR, "not-a-real-hash"));
    }

    @Test
    void eachRuleOfAPatientAnswersWithItsField() throws Exception {
        LocalDate today = TestPatients.today();
        expectError(Map.of("firstName", "J"), "firstName", "Escriba entre 2 y 50 caracteres.");
        expectError(Map.of("lastName", "Pérez 2"), "lastName", "Use solo letras, espacios, apóstrofo (') o guion (-).");
        expectError(Map.of("lastName", "a".repeat(51)), "lastName", "Escriba entre 2 y 50 caracteres.");
        expectError(Map.of("birthDate", today.minusYears(101).toString()), "birthDate",
                "La edad no puede ser mayor de 100 años. Revise la fecha de nacimiento.");
        expectError(Map.of("email", "rosa@correo"), "email",
                "Ingrese un correo válido, por ejemplo nombre@dominio.com.");
        expectError(Map.of("email", "a@b.e"), "email", "El correo debe tener entre 6 y 100 caracteres.");
        expectError(Map.of("address", address("Av", "N12-34", "Frente al parque")), "address.mainStreet",
                "Escriba entre 3 y 100 caracteres.");
        expectError(Map.of("address", address("Av. Ilaló", "N12#34", "Frente al parque")), "address.streetNumber",
                "Use letras, dígitos, guion o barra (por ejemplo N12-34 o S/N).");
        expectError(Map.of("address", address("Av. Ilaló", "N12-34-56-78-90A", "Frente al parque")),
                "address.streetNumber", "Escriba hasta 15 caracteres.");
        expectError(Map.of("address", address("Av. Ilaló", "S/N", "X")), "address.reference",
                "Escriba entre 2 y 100 caracteres.");
        expectError(Map.of("admissionDate", today.minusDays(6).toString()), "admissionDate",
                "La fecha de ingreso puede ser de hasta 5 días atrás.");
        expectError(Map.of("occupation", "ASTRONAUT"), null, null);
        expectError(Map.of("occupation", "OTHER"), "occupationOtherConsistent",
                "Escriba la ocupación (de 2 a 60 caracteres).");
        expectError(Map.of("occupationOther", "Chef"), "occupationOtherConsistent",
                "Escriba la ocupación (de 2 a 60 caracteres).");
    }

    @Test
    void aPatientIsStoredWithTheEmailInLowerCaseAndItsCodedOccupation() throws Exception {
        String nationalId = TestPatients.uniqueNationalId();
        LocalDate today = TestPatients.today();
        String body = register(patientBody(nationalId, Map.of("email", "  Rosa.Ortiz@Correo.EC ",
                "firstName", "o’brien", "birthDate", today.minusDays(10).toString(), "admissionDate", today.minusDays(5).toString(),
                "occupation", "OTHER", "occupationOther", "  Diseñadora   gráfica ",
                // MEJ-16: a newborn needs its legal representative
                "legalRepresentative", """
                        {"firstName":"Rosa","lastName":"Vega","identificationType":"NATIONAL_ID",\
                        "nationalId":"%s","relationship":"MOTHER"}""".formatted(TestPatients.uniqueNationalId()))))
                .andExpect(status().isCreated())
                .andExpect(jsonPath("$.email").value("rosa.ortiz@correo.ec"))
                .andExpect(jsonPath("$.firstName").value("O'Brien"))
                .andExpect(jsonPath("$.age").value(0))
                .andExpect(jsonPath("$.occupationCode").value("OTHER"))
                .andExpect(jsonPath("$.occupationOther").value("Diseñadora gráfica"))
                .andExpect(jsonPath("$.occupation").value("Diseñadora gráfica"))
                .andExpect(jsonPath("$.needsCompletion").value(false))
                .andReturn().getResponse().getContentAsString();
        assertThat(body).isNotEmpty();
        assertThat(jdbc.queryForMap("SELECT email, occupation_code, occupation_other, occupation FROM patients "
                + "WHERE national_id = ?", nationalId))
                .containsEntry("email", "rosa.ortiz@correo.ec")
                .containsEntry("occupation_code", "OTHER")
                .containsEntry("occupation_other", "Diseñadora gráfica")
                .containsEntry("occupation", null);
    }

    /**
     * A patient registered before MEJ-14 keeps its data, but data that no longer follows the rules (here, the
     * occupation in free text and a one-letter last name) shows "Datos por completar" until it is edited.
     */
    @Test
    void aPatientWithDataBeforeTheRulesNeedsCompletionUntilItIsEdited() throws Exception {
        Long patientId = TestPatients.insert(jdbc, "Rosa Elena", "Ortiz Vega");
        jdbc.update("UPDATE patients SET occupation_code = NULL, occupation = 'Contadora', last_name = 'O' "
                + "WHERE id = ?", patientId);

        mockMvc.perform(get("/api/patients/{id}", patientId).header(HttpHeaders.AUTHORIZATION, bearer(receptionToken)))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.occupation").value("Contadora"))
                .andExpect(jsonPath("$.occupationCode").isEmpty())
                .andExpect(jsonPath("$.needsCompletion").value(true));

        update(patientId, updateBody(Map.of("lastName", "O"))).andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.errors[0].field").value("lastName"));
        update(patientId, updateBody(Map.of())).andExpect(status().isOk())
                .andExpect(jsonPath("$.occupation").value("Contador o administrador"))
                .andExpect(jsonPath("$.needsCompletion").value(false));
        assertThat(jdbc.queryForObject("SELECT occupation FROM patients WHERE id = ?", String.class, patientId))
                .isEqualTo("Contadora");
    }

    /** On edit, a changed admission date stays within the 5 days before the registration day. */
    @Test
    void anEditedAdmissionDateStaysWithinTheFiveDaysBeforeTheRegistration() throws Exception {
        Long patientId = TestPatients.insert(jdbc, "Rosa Elena", "Ortiz Vega");
        LocalDate today = TestPatients.today();

        update(patientId, updateBody(Map.of("admissionDate", today.minusDays(6).toString())))
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.detail")
                        .value("La fecha de ingreso puede ser de hasta 5 días antes del registro del paciente."));
        update(patientId, updateBody(Map.of("admissionDate", today.plusDays(1).toString())))
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.errors[0].message").value("La fecha de ingreso no puede ser futura."));
        update(patientId, updateBody(Map.of("admissionDate", today.minusDays(5).toString())))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.admissionDate").value(today.minusDays(5).toString()));

        // An admission date older than the window, registered before MEJ-14, is kept when it does not change
        jdbc.update("UPDATE patients SET admission_date = DATE '2025-03-10' WHERE id = ?", patientId);
        update(patientId, updateBody(Map.of("admissionDate", "2025-03-10", "phone", "0991234567")))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.admissionDate").value("2025-03-10"));
    }

    @Test
    void aStaffMemberIsAnAdultOfAtMost100Years() throws Exception {
        LocalDate today = TestPatients.today();
        TestStaff.register(mockMvc, directorToken, staffBody(today.minusYears(18).plusDays(1)))
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.errors[0].field").value("birthDate"))
                .andExpect(jsonPath("$.errors[0].message").value("El personal debe tener al menos 18 años."));
        TestStaff.register(mockMvc, directorToken, staffBody(today.minusYears(101)))
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.errors[0].message")
                        .value("La edad no puede ser mayor de 100 años. Revise la fecha de nacimiento."));
        TestStaff.register(mockMvc, directorToken, staffBody(today.minusYears(18)))
                .andExpect(status().isCreated());
    }

    @Test
    void theLoginAndTheForgottenPasswordNormalizeTheEmail() throws Exception {
        User user = createUser(Role.PHYSIOTHERAPIST, passwordEncoder.encode(PASSWORD));
        String typed = "  " + user.getEmail().toUpperCase() + " ";

        mockMvc.perform(post("/api/auth/login").contentType(MediaType.APPLICATION_JSON)
                        .content("{\"email\":\"%s\",\"password\":\"%s\"}".formatted(typed, PASSWORD)))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.user.id").value(user.getId()));
        mockMvc.perform(post("/api/auth/forgot-password").contentType(MediaType.APPLICATION_JSON)
                        .content("{\"email\":\"%s\"}".formatted(typed)))
                .andExpect(status().isAccepted());

        assertThat(jdbc.queryForObject("SELECT count(*) FROM account_tokens WHERE user_id = ? "
                + "AND purpose = 'PASSWORD_RESET'", Integer.class, user.getId())).isEqualTo(1);
    }

    private void expectError(Map<String, String> overrides, String field, String message) throws Exception {
        ResultActions result = register(patientBody(TestPatients.uniqueNationalId(), overrides))
                .andExpect(status().isBadRequest());
        if (field != null) {
            result.andExpect(jsonPath("$.errors.length()").value(1))
                    .andExpect(jsonPath("$.errors[0].field").value(field))
                    .andExpect(jsonPath("$.errors[0].message").value(message));
        }
    }

    private static String address(String mainStreet, String streetNumber, String reference) {
        return """
                {"provinceCode":"17","cantonCode":"1701","parishCode":"170156","mainStreet":"%s",\
                "streetNumber":"%s","crossStreet":"Río Pita","reference":"%s"}""".formatted(mainStreet, streetNumber,
                reference);
    }

    private static String patientBody(String nationalId, Map<String, String> overrides) {
        Map<String, String> fields = new LinkedHashMap<>(Map.ofEntries(
                Map.entry("nationalId", nationalId),
                Map.entry("firstName", "Juan Carlos"),
                Map.entry("lastName", "Pérez Gómez"),
                Map.entry("birthDate", "1996-03-15"),
                Map.entry("sex", "MALE"),
                Map.entry("phone", "0987654321"),
                Map.entry("email", "juan.perez@correo.ec"),
                Map.entry("address", address("Av. Ilaló", "N12-34", "Frente al parque")),
                Map.entry("occupation", "ENGINEER_OR_ARCHITECT"),
                Map.entry("educationLevel", "Superior"),
                Map.entry("hasHealthInsurance", "true"),
                Map.entry("healthInsurer", "SALUDSA")));
        fields.putAll(overrides);
        return json(fields);
    }

    private static String updateBody(Map<String, String> overrides) {
        Map<String, String> fields = new LinkedHashMap<>(Map.ofEntries(
                Map.entry("admissionDate", TestPatients.today().toString()),
                Map.entry("firstName", "Rosa Elena"),
                Map.entry("lastName", "Ortiz Vega"),
                Map.entry("birthDate", "1968-04-12"),
                Map.entry("sex", "FEMALE"),
                Map.entry("phone", "0991112233"),
                Map.entry("email", "rosa@rehabelite.test"),
                Map.entry("address", address("Av. Ilaló", "N12-34", "Frente al parque")),
                Map.entry("occupation", "ACCOUNTANT_OR_ADMINISTRATOR"),
                Map.entry("educationLevel", "Superior"),
                Map.entry("hasHealthInsurance", "true"),
                Map.entry("healthInsurer", "SALUDSA")));
        fields.putAll(overrides);
        return json(fields);
    }

    /** Objects and booleans go as they are; everything else as a JSON string. */
    private static String json(Map<String, String> fields) {
        return fields.entrySet().stream()
                .map(e -> e.getValue().startsWith("{") || e.getValue().equals("true") || e.getValue().equals("false")
                        ? "\"%s\":%s".formatted(e.getKey(), e.getValue())
                        : "\"%s\":\"%s\"".formatted(e.getKey(), e.getValue()))
                .collect(Collectors.joining(",", "{", "}"));
    }

    private static String staffBody(LocalDate birthDate) {
        return TestStaff.json("PHYSIOTHERAPIST", TestPatients.uniqueNationalId(), "Ana", "Paz",
                "personal-" + UUID.randomUUID() + "@rehabelite.test")
                .replace("\"birthDate\":\"1990-06-21\"", "\"birthDate\":\"%s\"".formatted(birthDate));
    }

    private ResultActions register(String body) throws Exception {
        return mockMvc.perform(post("/api/patients").header(HttpHeaders.AUTHORIZATION, bearer(receptionToken))
                .contentType(MediaType.APPLICATION_JSON).content(body));
    }

    private ResultActions update(Long patientId, String body) throws Exception {
        return mockMvc.perform(put("/api/patients/{id}", patientId)
                .header(HttpHeaders.AUTHORIZATION, bearer(receptionToken))
                .contentType(MediaType.APPLICATION_JSON).content(body));
    }

    private static String bearer(String token) {
        return "Bearer " + token;
    }

    private User createUser(Role role, String passwordHash) {
        return userRepository.save(User.create("validaciones-" + UUID.randomUUID() + "@rehabelite.test",
                passwordHash, "Usuario de validaciones", role, null, Instant.now()));
    }

    private String tokenOf(User user) {
        return tokenService.issue(user, Instant.now()).token();
    }

}
