package ec.rehabelite.patients.web;

import static org.assertj.core.api.Assertions.assertThat;
import static org.hamcrest.Matchers.matchesPattern;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.put;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import com.jayway.jsonpath.JsonPath;
import ec.rehabelite.AbstractIntegrationTest;
import ec.rehabelite.TestClinicalRecords;
import ec.rehabelite.TestPatients;
import ec.rehabelite.TestUnique;
import ec.rehabelite.auth.Role;
import ec.rehabelite.auth.application.JwtTokenService;
import ec.rehabelite.auth.domain.User;
import ec.rehabelite.auth.domain.UserRepository;
import java.time.Instant;
import java.time.LocalDate;
import java.util.LinkedHashMap;
import java.util.Locale;
import java.util.Map;
import java.util.UUID;
import java.util.stream.Collectors;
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
 * MEJ-15 end to end: a foreign patient registered with a passport gets an EXT medical record number, the passport is
 * unique among patients, it is found by its number, it may be renewed or replaced once by a national ID, and the
 * screens and exports show "Pasaporte (País) NÚMERO".
 */
@AutoConfigureMockMvc
class PassportPatientIntegrationTests extends AbstractIntegrationTest {

    private static final String ADDRESS = """
            {"provinceCode":"17","cantonCode":"1701","parishCode":"170112","mainStreet":"Av. de Prueba",\
            "streetNumber":"E5-20","crossStreet":"Calle Ficticia","reference":"Departamento de prueba 4B"}""";

    @Autowired
    private MockMvc mockMvc;

    @Autowired
    private UserRepository userRepository;

    @Autowired
    private JwtTokenService tokenService;

    @Autowired
    private JdbcTemplate jdbc;

    private User reception;
    private String passport;

    @BeforeEach
    void setUp() {
        reception = createUser(Role.ADMINISTRATOR);
        passport = uniquePassport();
    }

    @Test
    void aPassportPatientGetsAnExtMedicalRecordNumberAndIsAuditedAsCreated() throws Exception {
        String body = register(passportBody("col", passport.toLowerCase(Locale.ROOT), Map.of()))
                .andExpect(status().isCreated())
                .andExpect(jsonPath("$.identificationType").value("PASSPORT"))
                .andExpect(jsonPath("$.nationalId").doesNotExist())
                .andExpect(jsonPath("$.passportCountry").value("COL"))
                .andExpect(jsonPath("$.passportNumber").value(passport))
                .andExpect(jsonPath("$.identification").value("Pasaporte (Colombia) " + passport))
                .andExpect(jsonPath("$.medicalRecordNumber").value(matchesPattern("EXT\\d{7}")))
                .andReturn().getResponse().getContentAsString();
        Long id = idOf(body);

        Map<String, Object> row = jdbc.queryForMap("""
                SELECT identification_type, national_id, passport_country, passport_number, medical_record_number
                FROM patients WHERE id = ?""", id);
        assertThat(row).containsEntry("identification_type", "PASSPORT").containsEntry("passport_country", "COL")
                .containsEntry("passport_number", passport);
        assertThat(row.get("national_id")).isNull();
        assertThat(row.get("medical_record_number")).asString().doesNotContain(passport);
        assertThat(audits("CREATE", id)).isEqualTo(1);

        // A second foreign patient takes the next number of the sequence
        String other = register(passportBody("PER", uniquePassport(), Map.of())).andExpect(status().isCreated())
                .andReturn().getResponse().getContentAsString();
        assertThat(number(JsonPath.read(other, "$.medicalRecordNumber")))
                .isGreaterThan(number(JsonPath.read(body, "$.medicalRecordNumber")));
    }

    @Test
    void aPassportAlreadyRegisteredAnswers409WithTheExistingPatientButNotThePassport() throws Exception {
        Long existing = idOf(register(passportBody("COL", passport, Map.of())).andExpect(status().isCreated())
                .andReturn().getResponse().getContentAsString());

        String conflict = register(passportBody("COL", " " + passport.toLowerCase(Locale.ROOT) + " ", Map.of()))
                .andExpect(status().isConflict())
                .andExpect(jsonPath("$.detail").value("Ya existe un paciente registrado con este pasaporte."))
                .andExpect(jsonPath("$.existingPatientId").value(existing))
                .andExpect(jsonPath("$.field").value("passportNumber"))
                .andReturn().getResponse().getContentAsString();
        assertThat(conflict).doesNotContain(passport);

        // The same number from another country is another passport
        register(passportBody("VEN", passport, Map.of())).andExpect(status().isCreated());
    }

    @Test
    void theIdentificationIsValidatedWithItsMessages() throws Exception {
        register(passportBody("XXX", passport, Map.of()))
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.errors[0].field").value("passportCountry"))
                .andExpect(jsonPath("$.errors[0].message").value("Elija el país que emitió el pasaporte."));
        register(passportBody("COL", "AB-12", Map.of()))
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.errors[0].field").value("passportNumber"))
                .andExpect(jsonPath("$.errors[0].message")
                        .value("El pasaporte debe tener de 5 a 20 letras o dígitos, sin espacios ni símbolos."));
        register(passportBody("COL", " ", Map.of()))
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.errors[0].field").value("passportNumber"))
                .andExpect(jsonPath("$.errors[0].message").value("Ingrese el número de pasaporte."));
        register(body(Map.of("identificationType", "NATIONAL_ID")))
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.errors[0].field").value("nationalId"))
                .andExpect(jsonPath("$.errors[0].message").value("Ingrese la cédula."));
    }

    @Test
    void thePatientIsFoundByThePassportNumberAndTheMatchesWarnAboutIt() throws Exception {
        Long id = idOf(register(passportBody("COL", passport, Map.of())).andExpect(status().isCreated())
                .andReturn().getResponse().getContentAsString());
        String prefix = passport.substring(0, passport.length() - 1).toLowerCase(Locale.ROOT);

        perform(reception, get("/api/patients").param("q", prefix))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.totalElements").value(1))
                .andExpect(jsonPath("$.content[0].id").value(id))
                .andExpect(jsonPath("$.content[0].identification").value("Pasaporte (Colombia) " + passport));
        perform(reception, get("/api/people").param("q", prefix))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.content[0].id").value(id))
                .andExpect(jsonPath("$.content[0].identification").value("Pasaporte (Colombia) " + passport));
        perform(reception, get("/api/people/matches").param("passportCountry", "col")
                .param("passportNumber", passport.toLowerCase(Locale.ROOT)))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$[0].type").value("PATIENT"))
                .andExpect(jsonPath("$[0].id").value(id))
                .andExpect(jsonPath("$[0].field").value("passportNumber"));
        perform(reception, get("/api/people/matches").param("passportCountry", "PER")
                .param("passportNumber", passport))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.length()").value(0));
    }

    @Test
    void aPassportIsRenewedAndReplacedOnceByANationalIdKeepingTheMedicalRecordNumber() throws Exception {
        String created = register(passportBody("COL", passport, Map.of())).andExpect(status().isCreated())
                .andReturn().getResponse().getContentAsString();
        Long id = idOf(created);
        String recordNumber = JsonPath.read(created, "$.medicalRecordNumber");
        String renewed = uniquePassport();

        update(id, passportBody("COL", renewed, Map.of()))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.passportNumber").value(renewed))
                .andExpect(jsonPath("$.medicalRecordNumber").value(recordNumber));

        // Another patient's passport is a conflict
        String takenByOther = uniquePassport();
        register(passportBody("COL", takenByOther, Map.of())).andExpect(status().isCreated());
        update(id, passportBody("COL", takenByOther, Map.of()))
                .andExpect(status().isConflict())
                .andExpect(jsonPath("$.field").value("passportNumber"));

        String nationalId = TestPatients.uniqueNationalId();
        update(id, body(Map.of("identificationType", "NATIONAL_ID", "nationalId", nationalId)))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.identificationType").value("NATIONAL_ID"))
                .andExpect(jsonPath("$.nationalId").value(nationalId))
                .andExpect(jsonPath("$.passportNumber").doesNotExist())
                .andExpect(jsonPath("$.identification").value("Cédula " + nationalId))
                .andExpect(jsonPath("$.medicalRecordNumber").value(recordNumber));
        assertThat(audits("UPDATE", id)).isEqualTo(2);

        update(id, passportBody("COL", renewed, Map.of()))
                .andExpect(status().isUnprocessableContent())
                .andExpect(jsonPath("$.detail").value("Un paciente registrado con cédula no puede cambiar a pasaporte."));
        update(id, body(Map.of("identificationType", "NATIONAL_ID", "nationalId", TestPatients.uniqueNationalId())))
                .andExpect(status().isUnprocessableContent())
                .andExpect(jsonPath("$.detail").value("La cédula registrada no se puede modificar."));
        // Without the type, the registered identification is kept
        update(id, body(Map.of("phone", "0990000999"))).andExpect(status().isOk())
                .andExpect(jsonPath("$.nationalId").value(nationalId));
        assertThat(audits("UPDATE", id)).isEqualTo(3);
    }

    @Test
    void theExportsAndTheClinicalScreensShowThePassport() throws Exception {
        Long id = idOf(register(passportBody("COL", passport, Map.of())).andExpect(status().isCreated())
                .andReturn().getResponse().getContentAsString());
        // MEJ-16: as if the patient had accepted the code, so it can receive care
        TestPatients.grantConsent(jdbc, id, "DATA_PROCESSING");
        String label = "Pasaporte (Colombia) " + passport;

        perform(reception, get("/api/patients/{id}/data-export.json", id))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.patient.identificationType").value("PASSPORT"))
                .andExpect(jsonPath("$.patient.passportCountry").value("COL"))
                .andExpect(jsonPath("$.patient.passportNumber").value(passport))
                .andExpect(jsonPath("$.patient.identification").value(label));
        byte[] pdf = perform(reception, get("/api/patients/{id}/data-export.pdf", id))
                .andExpect(status().isOk()).andReturn().getResponse().getContentAsByteArray();
        assertThat(textOf(pdf)).contains("Identificación", label);

        User physio = createUser(Role.PHYSIOTHERAPIST);
        perform(physio, post("/api/patients/{id}/clinical-record", id)
                .contentType(MediaType.APPLICATION_JSON).content(TestClinicalRecords.record("Sin hábitos")))
                .andExpect(status().isCreated());
        perform(physio, get("/api/patients/{id}/clinical-record", id))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.patient.identification").value(label));
        perform(physio, get("/api/physio/patients").param("q", passport))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.content[0].identification").value(label));
        perform(physio, get("/api/patients/{id}/clinical-record/export.json", id))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.patient.identification").value(label));
        byte[] clinical = perform(physio, get("/api/patients/{id}/clinical-record/export.pdf", id))
                .andExpect(status().isOk()).andReturn().getResponse().getContentAsByteArray();
        assertThat(textOf(clinical)).contains("Identificación", label);
    }

    @Test
    void theDirectorAcceptsTheErasureOfAPassportPatientWithItsNumber() throws Exception {
        Long id = idOf(register(passportBody("COL", passport, Map.of())).andExpect(status().isCreated())
                .andReturn().getResponse().getContentAsString());
        Long requestId = idOf(perform(reception, post("/api/patients/{id}/data-requests", id)
                .contentType(MediaType.APPLICATION_JSON)
                .content("{\"type\":\"ERASURE\",\"receivedOn\":\"%s\"}".formatted(TestPatients.today())))
                .andExpect(status().isCreated()).andReturn().getResponse().getContentAsString());
        User director = createUser(Role.OPERATIONS_DIRECTOR);

        perform(director, get("/api/data-requests/erasures"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$[?(@.request.id == %d)].identificationType".formatted(requestId))
                        .value("PASSPORT"))
                .andExpect(jsonPath("$[?(@.request.id == %d)].identification".formatted(requestId))
                        .value("Pasaporte (Colombia) " + passport));
        accept(director, requestId, TestPatients.uniqueNationalId())
                .andExpect(status().isUnprocessableContent())
                .andExpect(jsonPath("$.detail")
                        .value("El número de pasaporte ingresado no coincide con el del paciente."));
        accept(director, requestId, passport.toLowerCase(Locale.ROOT)).andExpect(status().isOk());

        Map<String, Object> row = jdbc.queryForMap(
                "SELECT blocked_at, email, passport_number FROM patients WHERE id = ?", id);
        assertThat(row.get("blocked_at")).isNotNull();
        assertThat(row.get("email")).isNull();
        // The identification is kept, as the national ID of a blocked patient
        assertThat(row).containsEntry("passport_number", passport);
    }

    private ResultActions accept(User director, Long requestId, String number) throws Exception {
        return perform(director, post("/api/data-requests/erasures/{id}/acceptance", requestId)
                .contentType(MediaType.APPLICATION_JSON)
                .content("{\"identificationNumber\":\"%s\",\"response\":\"Atendida.\"}".formatted(number)));
    }

    /** Letters and digits never repeated in the run: six letters of {@link TestUnique} and two digits. */
    private static String uniquePassport() {
        return TestUnique.letters(6).toUpperCase(Locale.ROOT) + "47";
    }

    private static String passportBody(String country, String number, Map<String, String> overrides) {
        Map<String, String> fields = new LinkedHashMap<>(Map.of("identificationType", "PASSPORT",
                "passportCountry", country, "passportNumber", number));
        fields.putAll(overrides);
        return body(fields);
    }

    private static String body(Map<String, String> overrides) {
        Map<String, String> fields = new LinkedHashMap<>(Map.ofEntries(
                Map.entry("admissionDate", TestPatients.today().toString()),
                Map.entry("firstName", "Valentina"),
                Map.entry("lastName", "Restrepo Gómez"),
                Map.entry("birthDate", LocalDate.of(1991, 8, 21).toString()),
                Map.entry("sex", "FEMALE"),
                Map.entry("phone", "0990000116"),
                Map.entry("email", "pasaporte-" + UUID.randomUUID() + "@correo.ec"),
                Map.entry("address", ADDRESS),
                Map.entry("occupation", "ENGINEER_OR_ARCHITECT"),
                Map.entry("educationLevel", "Superior"),
                Map.entry("hasHealthInsurance", "false")));
        fields.putAll(overrides);
        // Objects and booleans go as they are; everything else as a JSON string
        return fields.entrySet().stream()
                .map(e -> e.getValue().startsWith("{") || e.getValue().equals("true") || e.getValue().equals("false")
                        ? "\"%s\":%s".formatted(e.getKey(), e.getValue())
                        : "\"%s\":\"%s\"".formatted(e.getKey(), e.getValue()))
                .collect(Collectors.joining(",", "{", "}"));
    }

    private ResultActions register(String body) throws Exception {
        return perform(reception, post("/api/patients").contentType(MediaType.APPLICATION_JSON).content(body));
    }

    private ResultActions update(Long id, String body) throws Exception {
        return perform(reception, put("/api/patients/{id}", id).contentType(MediaType.APPLICATION_JSON).content(body));
    }

    private ResultActions perform(User user, MockHttpServletRequestBuilder request) throws Exception {
        return mockMvc.perform(request.header(HttpHeaders.AUTHORIZATION,
                "Bearer " + tokenService.issue(user, Instant.now()).token()));
    }

    private Integer audits(String action, Long patientId) {
        return jdbc.queryForObject("""
                SELECT count(*) FROM audit_logs WHERE action = ? AND entity_type = 'Patient' AND entity_id = ?""",
                Integer.class, action, patientId);
    }

    private static Long idOf(String json) {
        return ((Number) JsonPath.read(json, "$.id")).longValue();
    }

    private static int number(String medicalRecordNumber) {
        return Integer.parseInt(medicalRecordNumber.substring(3));
    }

    private static String textOf(byte[] pdf) throws Exception {
        try (PDDocument document = Loader.loadPDF(pdf)) {
            return new PDFTextStripper().getText(document).replaceAll("\\s+", " ");
        }
    }

    private User createUser(Role role) {
        return userRepository.save(User.create("pasaporte-" + UUID.randomUUID() + "@rehabelite.test",
                "not-a-real-hash", "Usuario de prueba", role, null, Instant.now()));
    }

}
