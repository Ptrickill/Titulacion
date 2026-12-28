package ec.rehabelite.auth.web;

import static org.assertj.core.api.Assertions.assertThat;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import ec.rehabelite.AbstractIntegrationTest;
import ec.rehabelite.RecordingMailSender;
import ec.rehabelite.TestStaff;
import ec.rehabelite.auth.Role;
import ec.rehabelite.auth.application.JwtTokenService;
import ec.rehabelite.auth.domain.User;
import ec.rehabelite.auth.domain.UserRepository;
import java.time.Instant;
import java.util.UUID;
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
 * MEJ-22 (RHE-111, D159–D161): a staff account accepts the terms of use and confidentiality in force when it is
 * activated, and an account activated before them accepts them at its next login.
 */
@AutoConfigureMockMvc
class StaffTermsIntegrationTests extends AbstractIntegrationTest {

    private static final String PASSWORD = "Clave.Personal2026";
    private static final String TERMS_REQUIRED = "Lea y acepte las condiciones de uso y confidencialidad para activar "
            + "su cuenta.";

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

    private String directorToken;

    @BeforeEach
    void setUp() {
        User director = userRepository.save(User.create("direccion-" + UUID.randomUUID() + "@rehabelite.test",
                "not-a-real-hash", "Dirección de las condiciones", Role.OPERATIONS_DIRECTOR, null, Instant.now()));
        directorToken = tokenService.issue(director, Instant.now()).token();
    }

    @Test
    void theTermsArePublicAndInForce() throws Exception {
        mockMvc.perform(get("/api/legal/staff-terms")).andExpect(status().isOk())
                .andExpect(jsonPath("$.version").value(TestStaff.STAFF_TERMS_VERSION))
                .andExpect(jsonPath("$.title").isNotEmpty())
                .andExpect(jsonPath("$.content").isNotEmpty());
    }

    @Test
    void theActivationOfAStaffAccountNeedsTheTermsInForce() throws Exception {
        String email = uniqueEmail();
        Long userId = TestStaff.registerAccount(mockMvc, directorToken, "PHYSIOTHERAPIST", email);
        String token = RecordingMailSender.tokenOf(mailSender.messagesTo(email).getLast());

        // The page reads the terms before the password, without spending the link
        lookup(token).andExpect(status().isOk())
                .andExpect(jsonPath("$.staffTerms.version").value(TestStaff.STAFF_TERMS_VERSION));
        lookup(token).andExpect(status().isOk());
        activate(token, null).andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.detail").value(TERMS_REQUIRED));
        activate(token, "0.9").andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.detail").value(TERMS_REQUIRED));

        activate(token, TestStaff.STAFF_TERMS_VERSION).andExpect(status().isNoContent());

        assertThat(jdbc.queryForObject("""
                SELECT count(*) FROM staff_terms_acceptances WHERE user_id = ? AND version = ?""", Integer.class,
                userId, TestStaff.STAFF_TERMS_VERSION)).isEqualTo(1);
        assertThat(jdbc.queryForObject("""
                SELECT count(*) FROM audit_logs a JOIN staff_terms_acceptances s ON s.id = a.entity_id
                WHERE a.action = 'CREATE' AND a.entity_type = 'StaffTermsAcceptance' AND s.user_id = ?
                AND a.user_id = ?""", Integer.class, userId, userId)).isEqualTo(1);
        login(email).andExpect(status().isOk()).andExpect(jsonPath("$.staffTermsPending").value(false));
        lookup(token).andExpect(status().isBadRequest());
    }

    @Test
    void anAccountActivatedBeforeTheTermsAcceptsThemAtItsNextLogin() throws Exception {
        String email = uniqueEmail();
        User account = userRepository.save(User.create(email, passwordEncoder.encode(PASSWORD),
                "Fisioterapeuta anterior", Role.PHYSIOTHERAPIST, null, Instant.now()));
        // An acceptance of an earlier version does not count for the version in force
        jdbc.update("INSERT INTO staff_terms_acceptances (user_id, version, accepted_at) VALUES (?, '0.9', now())",
                account.getId());

        login(email).andExpect(jsonPath("$.staffTermsPending").value(true));
        String bearer = "Bearer " + tokenService.issue(account, Instant.now()).token();
        accept(bearer, "0.9").andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.detail").value("Las condiciones de uso cambiaron. Vuelva a leerlas antes de "
                        + "aceptarlas."));
        accept(bearer, TestStaff.STAFF_TERMS_VERSION).andExpect(status().isNoContent());
        // Accepting again changes nothing
        accept(bearer, TestStaff.STAFF_TERMS_VERSION).andExpect(status().isNoContent());

        login(email).andExpect(jsonPath("$.staffTermsPending").value(false));
        assertThat(jdbc.queryForObject("""
                SELECT count(*) FROM audit_logs WHERE action = 'CREATE' AND entity_type = 'StaffTermsAcceptance'
                AND user_id = ?""", Integer.class, account.getId())).isEqualTo(1);
    }

    @Test
    void aPatientHasNoTermsOfTheStaff() throws Exception {
        String email = uniqueEmail();
        User patient = userRepository.save(User.create(email, passwordEncoder.encode(PASSWORD), "Paciente del portal",
                Role.PATIENT, null, Instant.now()));

        login(email).andExpect(jsonPath("$.staffTermsPending").value(false));
        accept("Bearer " + tokenService.issue(patient, Instant.now()).token(), TestStaff.STAFF_TERMS_VERSION)
                .andExpect(status().isForbidden());
    }

    private ResultActions lookup(String token) throws Exception {
        return mockMvc.perform(post("/api/auth/activation/lookup").contentType(MediaType.APPLICATION_JSON)
                .content("{\"token\":\"%s\"}".formatted(token)));
    }

    private ResultActions activate(String token, String version) throws Exception {
        String terms = version == null ? "null" : "\"" + version + "\"";
        return mockMvc.perform(post("/api/auth/activate").contentType(MediaType.APPLICATION_JSON).content("""
                {"token":"%s","password":"%s","passwordConfirmation":"%s","staffTermsVersion":%s}"""
                .formatted(token, PASSWORD, PASSWORD, terms)));
    }

    private ResultActions accept(String bearer, String version) throws Exception {
        return mockMvc.perform(post("/api/users/me/staff-terms").header(HttpHeaders.AUTHORIZATION, bearer)
                .contentType(MediaType.APPLICATION_JSON).content("{\"version\":\"%s\"}".formatted(version)));
    }

    private ResultActions login(String email) throws Exception {
        return mockMvc.perform(post("/api/auth/login").contentType(MediaType.APPLICATION_JSON)
                .content("{\"email\":\"%s\",\"password\":\"%s\"}".formatted(email, PASSWORD)));
    }

    private static String uniqueEmail() {
        return "condiciones-" + UUID.randomUUID() + "@rehabelite.test";
    }

}
