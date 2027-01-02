package ec.rehabelite.shared.web;

import static org.assertj.core.api.Assertions.assertThat;
import static org.hamcrest.Matchers.containsString;
import static org.hamcrest.Matchers.not;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.put;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.content;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import ec.rehabelite.AbstractIntegrationTest;
import ec.rehabelite.TestUnique;
import ec.rehabelite.auth.Role;
import ec.rehabelite.auth.application.JwtTokenService;
import ec.rehabelite.auth.domain.User;
import ec.rehabelite.auth.domain.UserRepository;
import java.time.Instant;
import java.util.Locale;
import java.util.UUID;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.ValueSource;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.webmvc.test.autoconfigure.AutoConfigureMockMvc;
import org.springframework.http.HttpHeaders;
import org.springframework.http.MediaType;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.test.web.servlet.ResultActions;
import org.springframework.test.web.servlet.request.MockHttpServletRequestBuilder;

/**
 * TEC-23: an enum of a request is only read by its name, and a text with the null character, which PostgreSQL does not
 * store, is a request that is not valid instead of a conflict.
 */
@AutoConfigureMockMvc
class RequestValuesIntegrationTests extends AbstractIntegrationTest {

    private static final String NOT_VALID = "La solicitud no tiene un formato válido.";

    @Autowired
    private MockMvc mockMvc;

    @Autowired
    private UserRepository userRepository;

    @Autowired
    private JwtTokenService tokenService;

    @Autowired
    private JdbcTemplate jdbc;

    private User physio;
    private User reception;
    private User director;

    @BeforeEach
    void setUp() {
        physio = createUser(Role.PHYSIOTHERAPIST);
        reception = createUser(Role.ADMINISTRATOR);
        director = createUser(Role.OPERATIONS_DIRECTOR);
    }

    @ParameterizedTest
    @ValueSource(strings = {"2", "\"2\"", "0", "\"0\"", "-1", "99", "1.5"})
    void anEnumFieldDoesNotAcceptAPosition(String position) throws Exception {
        String code = "TEC23-" + TestUnique.letters(6).toUpperCase(Locale.ROOT);

        perform(director, post("/api/equipment/units"), unit("Equipo de prueba", code, position))
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.detail").value(NOT_VALID));

        assertThat(units(code)).isZero();
        perform(director, post("/api/equipment/units"), unit("Equipo de prueba", code, "\"ULTRASOUND\""))
                .andExpect(status().isCreated())
                .andExpect(jsonPath("$.type").value("ULTRASOUND"));
    }

    @ParameterizedTest
    @ValueSource(strings = {"2", "\"2\""})
    void anEnumInsideAListDoesNotAcceptAPosition(String position) throws Exception {
        String path = "/api/treatments/999999999/initial-assessment/pain-map";

        perform(physio, put(path), painMap("\"SHARP\", " + position))
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.detail").value(NOT_VALID));
        // The names are read: the answer is then about the treatment
        perform(physio, put(path), painMap("\"SHARP\"")).andExpect(status().isNotFound());
    }

    @Test
    void aSearchWithTheNullCharacterAnswers400() throws Exception {
        for (String path : new String[] {"/api/patients", "/api/people"}) {
            mockMvc.perform(authenticated(reception, get(path).param("q", "a\u0000b")))
                    .andExpect(status().isBadRequest())
                    .andExpect(jsonPath("$.title").value("Solicitud no válida"))
                    .andExpect(jsonPath("$.detail").value(NOT_VALID))
                    .andExpect(content().string(not(containsString("\\u0000"))));
        }
    }

    @Test
    void aStoredTextWithTheNullCharacterAnswers400AndARealConstraintStill409() throws Exception {
        String code = "TEC23-" + TestUnique.letters(6).toUpperCase(Locale.ROOT);

        perform(director, post("/api/equipment/units"), unit("Equipo\\u0000", code, "\"LASER\""))
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.detail").value(NOT_VALID));
        assertThat(units(code)).isZero();

        perform(director, post("/api/equipment/units"), unit("Equipo", code, "\"LASER\""))
                .andExpect(status().isCreated());
        perform(director, post("/api/equipment/units"), unit("Otro", code, "\"LASER\""))
                .andExpect(status().isConflict())
                .andExpect(jsonPath("$.detail").value("Ya existe un equipo con ese código."));
    }

    private static String unit(String name, String code, String type) {
        return "{\"name\": \"%s\", \"code\": \"%s\", \"type\": %s}".formatted(name, code, type);
    }

    private static String painMap(String types) {
        return "{\"zones\": [{\"zone\": \"KNEE_FRONT_LEFT\", \"intensity\": 5, \"types\": [%s]}]}".formatted(types);
    }

    private Integer units(String code) {
        return jdbc.queryForObject("SELECT count(*) FROM equipment_units WHERE code = ?", Integer.class, code);
    }

    private ResultActions perform(User user, MockHttpServletRequestBuilder request, String json) throws Exception {
        return mockMvc.perform(authenticated(user, request).contentType(MediaType.APPLICATION_JSON).content(json));
    }

    private MockHttpServletRequestBuilder authenticated(User user, MockHttpServletRequestBuilder request) {
        return request.header(HttpHeaders.AUTHORIZATION,
                "Bearer " + tokenService.issue(user, Instant.now()).token());
    }

    private User createUser(Role role) {
        return userRepository.save(User.create("valores-" + UUID.randomUUID() + "@rehabelite.test",
                "not-a-real-hash", "Usuario de prueba", role, null, Instant.now()));
    }

}
