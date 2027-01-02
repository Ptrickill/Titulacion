package ec.rehabelite.shared.web;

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
import ec.rehabelite.TestSessions;
import ec.rehabelite.TestStaff;
import ec.rehabelite.TestTreatments;
import ec.rehabelite.TestUnique;
import ec.rehabelite.auth.Role;
import ec.rehabelite.auth.application.JwtTokenService;
import ec.rehabelite.auth.domain.User;
import ec.rehabelite.auth.domain.UserRepository;
import java.nio.charset.StandardCharsets;
import java.time.Duration;
import java.time.Instant;
import java.util.List;
import java.util.Locale;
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
 * PRU-04 (RHE-64): what a client writes is always data, never a part of a query nor the name of a file. Each test backs
 * the decision about the alerts of OWASP ZAP that frontend/zap/verdicts.json lists with its name: that file fails to
 * load if a test is renamed or removed.
 */
@AutoConfigureMockMvc
class InputIsDataIntegrationTests extends AbstractIntegrationTest {

    /** What a query that ran the text would wait, and the longest answer that proves that it did not. */
    private static final int SLEEP_SECONDS = 20;
    private static final Duration LONGEST_ANSWER = Duration.ofSeconds(10);

    private record Search(Role role, String path, String known) {
    }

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

    private User physio;
    private User reception;
    private User director;
    private User portal;
    private Long patientId;
    private List<Search> searches;

    @BeforeEach
    void setUp() {
        physio = createUser(Role.PHYSIOTHERAPIST);
        reception = createUser(Role.ADMINISTRATOR);
        director = createUser(Role.OPERATIONS_DIRECTOR);
        portal = createUser(Role.PATIENT);
        String lastName = "Dato" + TestUnique.letters(8);
        patientId = TestPatients.insert(jdbc, "Rosa", lastName);
        jdbc.update("UPDATE patients SET email = ?, portal_user_id = ? WHERE id = ?", portal.getEmail(),
                portal.getId(), patientId);
        for (User user : List.of(physio, reception, director)) {
            TestStaff.insertRecord(jdbc, user.getId(), "Lucía", lastName);
        }
        searches = List.of(
                new Search(Role.ADMINISTRATOR, "/api/patients", lastName),
                new Search(Role.PHYSIOTHERAPIST, "/api/patients", lastName),
                new Search(Role.ADMINISTRATOR, "/api/people", lastName),
                new Search(Role.PHYSIOTHERAPIST, "/api/physio/patients", lastName),
                new Search(Role.OPERATIONS_DIRECTOR, "/api/staff", lastName),
                new Search(Role.PHYSIOTHERAPIST, "/api/icd10-diagnoses", "lumbago"));
    }

    @Test
    void aSearchReadsWildcardsAndSqlAsText() throws Exception {
        for (Search search : searches) {
            String found = search(search, search.known());
            String nothing = search(search, "Qxz" + TestUnique.letters(8));

            assertThat(found).as(search.path()).isNotEqualTo(nothing);
            // A wildcard adds nothing: with a text it finds the same, and alone it is an empty search
            assertThat(search(search, search.known() + "%")).as(search.path()).isEqualTo(found);
            assertThat(search(search, "%")).as(search.path()).isEqualTo(search(search, ""));
            // A condition that is always true finds nothing, and one that is always false is part of the text
            for (String sql : List.of("' OR '1'='1", "' OR '1'='1' -- ", search.known() + "' OR '1'='1",
                    search.known() + "' AND '1'='1", search.known() + "' UNION SELECT 1 -- ")) {
                assertThat(search(search, sql)).as("%s %s", search.path(), sql).isEqualTo(nothing);
            }
        }
    }

    @Test
    void aSearchNeverRunsTheSqlOfItsText() throws Exception {
        for (Search search : searches) {
            for (String sql : List.of("' OR pg_sleep(%d) IS NOT NULL -- ", "'; SELECT pg_sleep(%d); -- ",
                    "' || (SELECT pg_sleep(%d)) || '")) {
                Instant start = Instant.now();

                search(search, search.known() + sql.formatted(SLEEP_SECONDS));

                assertThat(Duration.between(start, Instant.now())).as("%s %s", search.path(), sql)
                        .isLessThan(LONGEST_ANSWER);
            }
        }
    }

    @Test
    void theStreetNumberIsStoredAndReturnedAsText() throws Exception {
        for (String number : List.of("N10-20 ASC --", "personal-data", "2")) {
            for (User user : List.of(physio, reception, director)) {
                write(user, put("/api/staff/me/personal-data"), personalData(user.getEmail(), number))
                        .andExpect(status().isOk())
                        .andExpect(jsonPath("$.address.streetNumber").value(number));
                assertThat(jdbc.queryForObject("SELECT street_number FROM staff_records WHERE user_id = ?",
                        String.class, user.getId())).isEqualTo(number);
            }
            write(portal, put("/api/portal/personal-data"), personalData(portal.getEmail(), number))
                    .andExpect(status().isOk())
                    .andExpect(jsonPath("$.address.streetNumber").value(number));
            assertThat(storedNumber(patientId)).isEqualTo(number);

            Long registered = id(write(reception, post("/api/patients"), patient(true, uniqueEmail(), number))
                    .andExpect(status().isCreated())
                    .andExpect(jsonPath("$.address.streetNumber").value(number)));
            assertThat(storedNumber(registered)).isEqualTo(number);
            write(reception, put("/api/patients/{id}", registered), patient(false, uniqueEmail(), number + "1"))
                    .andExpect(status().isOk())
                    .andExpect(jsonPath("$.address.streetNumber").value(number + "1"));
            assertThat(storedNumber(registered)).isEqualTo(number + "1");

            String staff = TestStaff.json("PHYSIOTHERAPIST", TestPatients.uniqueNationalId(), "Ana", "Dato Prueba",
                    uniqueEmail()).replace("N12-34", number);
            Long staffId = id(write(director, post("/api/staff"), staff).andExpect(status().isCreated())
                    .andExpect(jsonPath("$.address.streetNumber").value(number)));
            write(director, put("/api/staff/{id}", staffId), staff.replace("\"role\":\"PHYSIOTHERAPIST\",", "")
                    .replace("\"" + number + "\"", "\"" + number + "1\""))
                    .andExpect(status().isOk())
                    .andExpect(jsonPath("$.address.streetNumber").value(number + "1"));
        }
        // What a query would need is refused before the database
        for (String number : List.of("1' OR '1'='1", "1; SELECT 1", "../etc/passwd")) {
            write(portal, put("/api/portal/personal-data"), personalData(portal.getEmail(), number))
                    .andExpect(status().isBadRequest());
        }
    }

    /** The two answers that ZAP compared differ only in the attempts left. */
    @Test
    void aConsentCodeWithSqlIsJustAWrongCode() throws Exception {
        String email = uniqueEmail();
        Long registered = id(write(reception, post("/api/patients"), patient(true, email, "N1"))
                .andExpect(status().isCreated()));
        String code = RecordingMailSender.consentCodeOf(mailSender.messagesTo(email).getFirst());

        int left = 4;
        for (String wrong : List.of(code + "%' -- ", code + "XYZ' -- ", "' OR '1'='1")) {
            acceptance(registered, wrong).andExpect(status().isUnprocessableContent())
                    .andExpect(jsonPath("$.detail")
                            .value(left == 1 ? "El código no es correcto. Le queda 1 intento."
                                    : "El código no es correcto. Le quedan %d intentos.".formatted(left)));
            left--;
        }
        assertThat(jdbc.queryForObject("SELECT count(*) FROM patient_consents WHERE patient_id = ?", Integer.class,
                registered)).isZero();
        acceptance(registered, code).andExpect(status().isOk());
    }

    @Test
    void anIdentifierOrANumberIsNeverAPath() throws Exception {
        for (User user : List.of(reception, director)) {
            for (String value : List.of("matches", "../matches")) {
                mockMvc.perform(authenticated(user, get("/api/people/matches").param("nationalId", value)))
                        .andExpect(status().isOk())
                        .andExpect(jsonPath("$.length()").value(0));
            }
        }
        String code = "UNITS-" + TestUnique.letters(6).toUpperCase(Locale.ROOT);
        write(director, post("/api/equipment/units"), unit(code)).andExpect(status().isCreated())
                .andExpect(jsonPath("$.code").value(code));
        write(director, post("/api/equipment/units"), unit("../" + code)).andExpect(status().isBadRequest());

        // The identifiers of the path and the numbers of the body are numbers
        mockMvc.perform(authenticated(physio, get("/api/patients/1/clinical-record/exams/1/files/passwd")))
                .andExpect(status().isBadRequest());
        write(physio, put("/api/treatments/1/goals/passwd"), "{}").andExpect(status().isBadRequest());
        write(physio, put("/api/patients/1/clinical-record/exams/1"),
                "{\"type\":\"XRAY\",\"examDate\":\"2026-10-01\",\"treatmentId\":\"passwd\"}")
                .andExpect(status().isBadRequest());
        for (String field : List.of("targetValue", "targetWeeks")) {
            write(physio, put("/api/treatments/1/goals/1"), "{\"term\":\"SHORT\",\"%s\":\"passwd\"}".formatted(field))
                    .andExpect(status().isBadRequest());
        }

        Long treatment = TestTreatments.insertActive(jdbc);
        Long session = id(write(physio, post("/api/treatments/{id}/therapy-sessions", treatment), session(3))
                .andExpect(status().isCreated()));
        write(physio, put("/api/therapy-sessions/{id}", session), session(2)).andExpect(status().isOk())
                .andExpect(jsonPath("$.painScore").value(2))
                .andExpect(jsonPath("$.painMap[0].intensity").value(2))
                .andExpect(jsonPath("$.soap.interventions[0].durationMinutes").value(2))
                .andExpect(jsonPath("$.soap.measurements[0].value").value(2))
                .andExpect(jsonPath("$.soap.homeExercises[0].sets").value(2))
                .andExpect(jsonPath("$.soap.homeExercises[0].repetitions").value(2))
                .andExpect(jsonPath("$.soap.homeExercises[0].timesPerDay").value(2));
        for (String field : List.of("painScore", "intensity", "durationMinutes", "value", "sets", "repetitions",
                "timesPerDay")) {
            String notANumber = session(2).replace("\"%s\":2".formatted(field), "\"%s\":\"passwd\"".formatted(field));
            assertThat(notANumber).contains("passwd");
            write(physio, put("/api/therapy-sessions/{id}", session), notANumber).andExpect(status().isBadRequest());
        }
    }

    private String search(Search search, String text) throws Exception {
        User user = switch (search.role()) {
            case ADMINISTRATOR -> reception;
            case OPERATIONS_DIRECTOR -> director;
            default -> physio;
        };
        return mockMvc.perform(authenticated(user, get(search.path()).param("q", text))).andExpect(status().isOk())
                .andReturn().getResponse().getContentAsString(StandardCharsets.UTF_8);
    }

    private String storedNumber(Long patient) {
        return jdbc.queryForObject("SELECT street_number FROM patients WHERE id = ?", String.class, patient);
    }

    private ResultActions acceptance(Long patient, String code) throws Exception {
        return write(reception, post("/api/patients/{id}/consents/code-acceptance", patient),
                "{\"code\":\"%s\",\"dataProcessingVersion\":\"%s\"}".formatted(code,
                        TestPatients.DATA_PROCESSING_VERSION));
    }

    private static String address(String streetNumber) {
        return """
                "address":{"provinceCode":"17","cantonCode":"1701","parishCode":"170156","mainStreet":"Av. Ilaló",
                           "streetNumber":"%s","crossStreet":"Río Pita","reference":"Frente al parque"}"""
                .formatted(streetNumber);
    }

    /** The own data of a staff member or of a patient, which also needs its occupation and education. */
    private static String personalData(String email, String streetNumber) {
        return "{\"phone\":\"0987654321\",\"email\":\"%s\",\"occupation\":\"TEACHER\",\"educationLevel\":\"Superior\",%s}"
                .formatted(email, address(streetNumber));
    }

    private static String patient(boolean withNationalId, String email, String streetNumber) {
        return """
                {%s"admissionDate":"%s","firstName":"Rosa Elena","lastName":"Ortiz Vega","birthDate":"1985-04-12",
                 "sex":"FEMALE","phone":"0991112233","email":"%s","occupation":"TEACHER","educationLevel":"Superior",
                 "hasHealthInsurance":false,%s}""".formatted(
                withNationalId ? "\"nationalId\":\"%s\",".formatted(TestPatients.uniqueNationalId()) : "",
                TestPatients.today(), email, address(streetNumber));
    }

    private static String unit(String code) {
        return "{\"name\":\"Equipo de prueba\",\"code\":\"%s\",\"type\":\"ULTRASOUND\"}".formatted(code);
    }

    /** A session whose numbers are all the same. */
    private static String session(int number) {
        return TestSessions.body(TestPatients.today(), number, "Movilización", """
                "painMap":[{"zone":"KNEE_FRONT_LEFT","intensity":%1$d}],
                "interventions":[{"intervention":"TENS","durationMinutes":%1$d}],
                "measurements":[{"kind":"STRENGTH","code":"KNEE_EXTENSORS","side":"LEFT","value":%1$d}],
                "homeExercises":[{"exercise":"GLUTE_BRIDGE","sets":%1$d,"repetitions":%1$d,"timesPerDay":%1$d}],"""
                .formatted(number)).replace("\"sessionTime\":\"09:30\"", "\"sessionTime\":\"00:00\"");
    }

    private static Long id(ResultActions created) throws Exception {
        return ((Number) JsonPath.read(created.andReturn().getResponse().getContentAsString(), "$.id")).longValue();
    }

    private ResultActions write(User user, MockHttpServletRequestBuilder request, String json) throws Exception {
        return mockMvc.perform(authenticated(user, request).contentType(MediaType.APPLICATION_JSON).content(json));
    }

    private MockHttpServletRequestBuilder authenticated(User user, MockHttpServletRequestBuilder request) {
        return request.header(HttpHeaders.AUTHORIZATION,
                "Bearer " + tokenService.issue(user, Instant.now()).token());
    }

    private User createUser(Role role) {
        return userRepository.save(User.create(uniqueEmail(), "not-a-real-hash", "Usuario de prueba", role, null,
                Instant.now()));
    }

    private static String uniqueEmail() {
        return "dato-" + UUID.randomUUID() + "@rehabelite.test";
    }

}
