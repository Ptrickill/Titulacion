package ec.rehabelite.patients.web;

import static org.assertj.core.api.Assertions.assertThat;
import static org.hamcrest.Matchers.hasSize;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.put;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import com.jayway.jsonpath.JsonPath;
import ec.rehabelite.AbstractIntegrationTest;
import ec.rehabelite.TestPatients;
import ec.rehabelite.auth.Role;
import ec.rehabelite.auth.application.JwtTokenService;
import ec.rehabelite.auth.domain.User;
import ec.rehabelite.auth.domain.UserRepository;
import ec.rehabelite.patients.domain.PatientInsurer;
import java.time.Instant;
import java.util.LinkedHashMap;
import java.util.Map;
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

/**
 * MEJ-17 end to end: the private insurer of a patient with health insurance, on the registration and the edition (each
 * rule with its field and its message), the patients registered before it ("Datos por completar"), its audit and its
 * export.
 */
@AutoConfigureMockMvc
class PatientHealthInsurerIntegrationTests extends AbstractIntegrationTest {

    @Autowired
    private MockMvc mockMvc;

    @Autowired
    private UserRepository userRepository;

    @Autowired
    private JwtTokenService tokenService;

    @Autowired
    private JdbcTemplate jdbc;

    private String receptionToken;

    @BeforeEach
    void setUp() {
        User reception = userRepository.save(User.create("recepcion-" + UUID.randomUUID() + "@rehabelite.test",
                "hash", "Recepción", Role.ADMINISTRATOR, null, Instant.now()));
        receptionToken = tokenService.issue(reception, Instant.now()).token();
    }

    @Test
    void registersEachInsurerAndShowsItsName() throws Exception {
        Long saludsa = registered(Map.of("healthInsurer", "SALUDSA"));
        assertThat(columns(saludsa)).isEqualTo("SALUDSA||");
        find(saludsa)
                .andExpect(jsonPath("$.hasHealthInsurance").value(true))
                .andExpect(jsonPath("$.healthInsurer").value("SALUDSA"))
                .andExpect(jsonPath("$.healthInsurerName").value("Saludsa"))
                .andExpect(jsonPath("$.needsCompletion").value(false));

        Long bmi = registered(Map.of("healthInsurer", "BMI_IGUALAS", "healthPlanType", "INDIVIDUAL"));
        assertThat(columns(bmi)).isEqualTo("BMI_IGUALAS||INDIVIDUAL");
        find(bmi)
                .andExpect(jsonPath("$.healthPlanType").value("INDIVIDUAL"))
                .andExpect(jsonPath("$.healthInsurerName").value("BMI Igualas Médicas (Individual)"));

        // The text of "Otra" is stored without extra spaces
        Long other = registered(Map.of("healthInsurer", "OTHER", "healthInsurerOther", "  Seguros   de Prueba "));
        assertThat(columns(other)).isEqualTo("OTHER|Seguros de Prueba|");
        find(other).andExpect(jsonPath("$.healthInsurerName").value("Seguros de Prueba"));

        for (String code : new String[] {"CONFIAMED", "ECUASANITAS", "INMEDICAL"}) {
            assertThat(columns(registered(Map.of("healthInsurer", code)))).isEqualTo(code + "||");
        }

        // Without insurance, none
        Long uninsured = registered(Map.of("hasHealthInsurance", "false"));
        assertThat(columns(uninsured)).isEqualTo("||");
        find(uninsured).andExpect(jsonPath("$.healthInsurerName").isEmpty());
    }

    @Test
    void eachRuleOfTheInsurerAnswersWithItsFieldAndItsMessage() throws Exception {
        expectError(Map.of(), "healthInsurer", PatientInsurer.REQUIRED);
        expectError(Map.of("hasHealthInsurance", "false", "healthInsurer", "SALUDSA"), "healthInsurer",
                PatientInsurer.WITHOUT_INSURANCE);
        expectError(Map.of("hasHealthInsurance", "false", "healthPlanType", "CORPORATE"), "healthInsurer",
                PatientInsurer.WITHOUT_INSURANCE);
        expectError(Map.of("healthInsurer", "OTHER"), "healthInsurerOther", PatientInsurer.OTHER_MESSAGE);
        expectError(Map.of("healthInsurer", "OTHER", "healthInsurerOther", "X"), "healthInsurerOther",
                PatientInsurer.OTHER_MESSAGE);
        expectError(Map.of("healthInsurer", "SALUDSA", "healthInsurerOther", "Seguros de Prueba"),
                "healthInsurerOther", PatientInsurer.OTHER_NOT_ALLOWED);
        expectError(Map.of("healthInsurer", "BMI_IGUALAS"), "healthPlanType", PatientInsurer.PLAN_TYPE_REQUIRED);
        expectError(Map.of("healthInsurer", "SALUDSA", "healthPlanType", "CORPORATE"), "healthPlanType",
                PatientInsurer.PLAN_TYPE_NOT_ALLOWED);
        assertThat(PatientInsurer.REQUIRED).isEqualTo("Elija la aseguradora o la compañía de medicina prepagada.");
        assertThat(PatientInsurer.PLAN_TYPE_REQUIRED)
                .isEqualTo("Elija el tipo de plan de BMI Igualas Médicas: Individual o Corporativo.");

        // A code outside the list (no public social security) is not readable
        register(body(Map.of("healthInsurer", "IESS"))).andExpect(status().isBadRequest());
        register(body(Map.of("healthInsurer", "SALUDSA", "healthPlanType", "GOLD")))
                .andExpect(status().isBadRequest());
    }

    @Test
    void aPatientWithInsuranceRegisteredBeforeHasItsInsurerToCompleteAndTheEditionRequiresIt() throws Exception {
        Long patientId = TestPatients.insert(jdbc, "Rosa Elena", "Ortiz Vega");
        jdbc.update("UPDATE patients SET has_health_insurance = true WHERE id = ?", patientId);

        find(patientId)
                .andExpect(jsonPath("$.hasHealthInsurance").value(true))
                .andExpect(jsonPath("$.healthInsurer").isEmpty())
                .andExpect(jsonPath("$.needsCompletion").value(true));
        mockMvc.perform(get("/api/people").param("q", TestPatients.nationalIdOf(jdbc, patientId))
                        .header(HttpHeaders.AUTHORIZATION, bearer()))
                .andExpect(jsonPath("$.content[0].needsCompletion").value(true));

        update(patientId, editBody(Map.of()))
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.errors", hasSize(1)))
                .andExpect(jsonPath("$.errors[0].field").value("healthInsurer"))
                .andExpect(jsonPath("$.errors[0].message").value(PatientInsurer.REQUIRED));
        assertThat(updates(patientId)).isZero();

        update(patientId, editBody(Map.of("healthInsurer", "BMI_IGUALAS", "healthPlanType", "CORPORATE")))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.healthInsurerName").value("BMI Igualas Médicas (Corporativo)"))
                .andExpect(jsonPath("$.needsCompletion").value(false));
        assertThat(updates(patientId)).isEqualTo(1);

        // The same data again changes and audits nothing; another plan is a change
        update(patientId, editBody(Map.of("healthInsurer", "BMI_IGUALAS", "healthPlanType", "CORPORATE")))
                .andExpect(status().isOk());
        assertThat(updates(patientId)).isEqualTo(1);
        update(patientId, editBody(Map.of("healthInsurer", "BMI_IGUALAS", "healthPlanType", "INDIVIDUAL")))
                .andExpect(status().isOk());
        assertThat(updates(patientId)).isEqualTo(2);

        // Answering "No" clears the insurer and its plan
        update(patientId, editBody(Map.of("hasHealthInsurance", "false")))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.healthInsurer").isEmpty())
                .andExpect(jsonPath("$.healthPlanType").isEmpty());
        assertThat(columns(patientId)).isEqualTo("||");
        assertThat(updates(patientId)).isEqualTo(3);
    }

    @Test
    void theExportOfThePersonalDataCarriesTheInsurer() throws Exception {
        Long patientId = registered(Map.of("healthInsurer", "OTHER", "healthInsurerOther", "Aseguradora de Prueba"));

        mockMvc.perform(get("/api/patients/{id}/data-export.json", patientId)
                        .header(HttpHeaders.AUTHORIZATION, bearer()))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.patient.hasHealthInsurance").value(true))
                .andExpect(jsonPath("$.patient.healthInsurer").value("Aseguradora de Prueba"));
    }

    private Long registered(Map<String, String> overrides) throws Exception {
        String response = register(body(overrides)).andExpect(status().isCreated())
                .andReturn().getResponse().getContentAsString();
        return ((Number) JsonPath.read(response, "$.id")).longValue();
    }

    private void expectError(Map<String, String> overrides, String field, String message) throws Exception {
        register(body(overrides))
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.errors", hasSize(1)))
                .andExpect(jsonPath("$.errors[0].field").value(field))
                .andExpect(jsonPath("$.errors[0].message").value(message));
    }

    /** "code|other|plan" of the stored columns, empty for null. */
    private String columns(Long patientId) {
        return jdbc.queryForObject("""
                SELECT coalesce(health_insurer_code, '') || '|' || coalesce(health_insurer_other, '') || '|'
                       || coalesce(health_plan_type, '')
                FROM patients WHERE id = ?""", String.class, patientId);
    }

    private int updates(Long patientId) {
        return jdbc.queryForObject("""
                SELECT count(*) FROM audit_logs
                WHERE action = 'UPDATE' AND entity_type = 'Patient' AND entity_id = ?""", Integer.class, patientId);
    }

    private String bearer() {
        return "Bearer " + receptionToken;
    }

    private ResultActions register(String body) throws Exception {
        return mockMvc.perform(post("/api/patients").header(HttpHeaders.AUTHORIZATION, bearer())
                .contentType(MediaType.APPLICATION_JSON).content(body));
    }

    private ResultActions update(Long patientId, String body) throws Exception {
        return mockMvc.perform(put("/api/patients/{id}", patientId).header(HttpHeaders.AUTHORIZATION, bearer())
                .contentType(MediaType.APPLICATION_JSON).content(body));
    }

    private ResultActions find(Long patientId) throws Exception {
        return mockMvc.perform(get("/api/patients/{id}", patientId).header(HttpHeaders.AUTHORIZATION, bearer()))
                .andExpect(status().isOk());
    }

    /** A valid registration without an insurer yet; {@code overrides} replace or add fields. */
    private static String body(Map<String, String> overrides) {
        Map<String, String> fields = new LinkedHashMap<>();
        fields.put("nationalId", TestPatients.uniqueNationalId());
        fields.put("firstName", "Juan Carlos");
        fields.put("lastName", "Pérez Gómez");
        fields.put("birthDate", "1996-03-15");
        fields.put("sex", "MALE");
        fields.put("phone", "0987654321");
        fields.put("email", "juan.perez-" + UUID.randomUUID() + "@correo.ec");
        fields.put("address", PatientRegistrationIntegrationTests.ADDRESS);
        fields.put("occupation", "ENGINEER_OR_ARCHITECT");
        fields.put("educationLevel", "Superior");
        fields.put("hasHealthInsurance", "true");
        fields.putAll(overrides);
        return json(fields);
    }

    /** The data {@link TestPatients#insert} stored, with health insurance; {@code overrides} replace or add fields. */
    private static String editBody(Map<String, String> overrides) {
        Map<String, String> fields = new LinkedHashMap<>();
        fields.put("admissionDate", TestPatients.today().toString());
        fields.put("firstName", "Rosa Elena");
        fields.put("lastName", "Ortiz Vega");
        fields.put("birthDate", "1985-04-12");
        fields.put("sex", "FEMALE");
        fields.put("phone", "0990000000");
        fields.put("email", "paciente@rehabelite.test");
        fields.put("address", """
                {"provinceCode":"17","cantonCode":"1701","parishCode":"170156","mainStreet":"Calle de prueba",\
                "crossStreet":"Calle secundaria de prueba","reference":"Referencia de prueba"}""");
        fields.put("occupation", "TEACHER");
        fields.put("educationLevel", "Superior");
        fields.put("hasHealthInsurance", "true");
        fields.putAll(overrides);
        return json(fields);
    }

    private static String json(Map<String, String> fields) {
        StringBuilder json = new StringBuilder("{");
        fields.forEach((key, value) -> {
            if (json.length() > 1) {
                json.append(',');
            }
            boolean raw = value.startsWith("{") || value.equals("true") || value.equals("false");
            json.append('"').append(key).append("\":").append(raw ? value : '"' + value + '"');
        });
        return json.append('}').toString();
    }

}
