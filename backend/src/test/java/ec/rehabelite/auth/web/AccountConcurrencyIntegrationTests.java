package ec.rehabelite.auth.web;

import static org.assertj.core.api.Assertions.assertThat;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.put;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import ec.rehabelite.AbstractIntegrationTest;
import ec.rehabelite.TestStaff;
import ec.rehabelite.auth.Role;
import ec.rehabelite.auth.application.JwtTokenService;
import ec.rehabelite.auth.domain.User;
import ec.rehabelite.auth.domain.UserRepository;
import java.nio.charset.StandardCharsets;
import java.security.MessageDigest;
import java.security.NoSuchAlgorithmException;
import java.time.Instant;
import java.util.ArrayList;
import java.util.HexFormat;
import java.util.List;
import java.util.UUID;
import java.util.concurrent.Callable;
import java.util.concurrent.CyclicBarrier;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import java.util.concurrent.Future;
import java.util.concurrent.TimeUnit;
import java.util.function.Supplier;
import java.util.stream.IntStream;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.webmvc.test.autoconfigure.AutoConfigureMockMvc;
import org.springframework.http.HttpHeaders;
import org.springframework.http.MediaType;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.security.crypto.password.PasswordEncoder;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.test.web.servlet.request.MockHttpServletRequestBuilder;
import org.springframework.transaction.support.TransactionTemplate;

/**
 * RHE-61: simultaneous operations on one account. Two logins used to deadlock (each audit entry holds a share lock on
 * the row of its user, which the update of the account then had to upgrade), and wrong passwords sent at the same time
 * were counted as one, so the lockout of CP-02 could be dodged.
 */
@AutoConfigureMockMvc
class AccountConcurrencyIntegrationTests extends AbstractIntegrationTest {

    private static final String PASSWORD = "Clave.Segura2026";
    private static final String NEW_PASSWORD = "Clave.Nueva2027";
    /** The overlap depends on the machine: each case repeats enough to have failed every time before the fix. */
    private static final int ROUNDS = 8;

    @Autowired
    private MockMvc mockMvc;

    @Autowired
    private UserRepository userRepository;

    @Autowired
    private PasswordEncoder passwordEncoder;

    @Autowired
    private JwtTokenService tokenService;

    @Autowired
    private JdbcTemplate jdbc;

    @Autowired
    private TransactionTemplate transactionTemplate;

    @Test
    void simultaneousLoginsOfOneAccountAllSucceed() throws Exception {
        User user = createUser(Role.PHYSIOTHERAPIST);

        for (int round = 0; round < ROUNDS; round++) {
            assertThat(atTheSameTime(login(user, PASSWORD), login(user, PASSWORD))).containsExactly(200, 200);
        }

        assertThat(jdbc.queryForObject("SELECT count(*) FROM audit_logs WHERE action = 'LOGIN' AND user_id = ?",
                Long.class, user.getId())).isEqualTo(2L * ROUNDS);
    }

    @Test
    void everySimultaneousWrongPasswordIsCounted() throws Exception {
        User user = createUser(Role.PHYSIOTHERAPIST);

        assertThat(atTheSameTime(repeat(4, () -> login(user, "Clave.Incorrecta1")))).containsOnly(401);

        assertThat(failedAttempts(user)).isEqualTo(4);
    }

    @Test
    void simultaneousWrongPasswordsLockTheAccountLikeConsecutiveOnes() throws Exception {
        User user = createUser(Role.PHYSIOTHERAPIST);

        assertThat(atTheSameTime(repeat(8, () -> login(user, "Clave.Incorrecta1")))).containsOnly(401);

        // The fifth one locks the account; the others find it locked and are not counted
        assertThat(failedAttempts(user)).isEqualTo(User.MAX_FAILED_ATTEMPTS);
        mockMvc.perform(login(user, PASSWORD)).andExpect(status().isUnauthorized());
    }

    /** MEJ-20: the current password asked to change the own email counts towards the same lock. */
    @Test
    void everySimultaneousWrongCurrentPasswordIsCounted() throws Exception {
        User user = createStaff();

        assertThat(atTheSameTime(repeat(4,
                () -> changeOwnEmail(user, uniqueEmail("nuevo"), "Clave.Incorrecta1"))))
                .containsOnly(422);

        assertThat(failedAttempts(user)).isEqualTo(4);
    }

    @Test
    void twoSimultaneousChangesOfTheOwnEmailDoNotDeadlock() throws Exception {
        User user = createStaff();

        for (int round = 0; round < ROUNDS; round++) {
            assertThat(atTheSameTime(changeOwnEmail(user, uniqueEmail("uno"), PASSWORD),
                    changeOwnEmail(user, uniqueEmail("dos"), PASSWORD))).doesNotContain(500);
        }
    }

    /** Two links of the same account used at once: neither deadlocks, and neither undoes what the other changed. */
    @Test
    void resettingThePasswordWhileTheNewEmailIsConfirmedKeepsBothChanges() throws Exception {
        for (int round = 0; round < ROUNDS; round++) {
            User user = createUser(Role.PHYSIOTHERAPIST);
            String next = uniqueEmail("confirmado");
            jdbc.update("UPDATE users SET pending_email = ? WHERE id = ?", next, user.getId());
            String reset = insertLink(user, "PASSWORD_RESET");
            String confirm = insertLink(user, "EMAIL_CHANGE");

            assertThat(atTheSameTime(
                    json(post("/api/auth/reset-password"), """
                            {"token":"%s","password":"%s","passwordConfirmation":"%s"}"""
                            .formatted(reset, NEW_PASSWORD, NEW_PASSWORD)),
                    json(post("/api/auth/confirm-email"), "{\"token\":\"%s\"}".formatted(confirm))))
                    .containsExactly(204, 204);

            User after = userRepository.findById(user.getId()).orElseThrow();
            assertThat(after.getEmail()).isEqualTo(next);
            assertThat(passwordEncoder.matches(NEW_PASSWORD, after.getPasswordHash())).isTrue();
        }
    }

    /** An operation that read the account before it was deactivated must not enable it again. */
    @Test
    void anUpdateWritesOnlyWhatItChangedSoADeactivationIsNotUndone() {
        User user = createUser(Role.PHYSIOTHERAPIST);

        transactionTemplate.executeWithoutResult(status -> {
            User readBefore = userRepository.findById(user.getId()).orElseThrow();
            try (ExecutorService other = Executors.newSingleThreadExecutor()) {
                other.submit(() -> jdbc.update("UPDATE users SET active = false WHERE id = ?", user.getId()));
            }
            readBefore.registerSuccessfulLogin(Instant.now());
        });

        User after = userRepository.findById(user.getId()).orElseThrow();
        assertThat(after.isActive()).isFalse();
        assertThat(after.getLastLoginAt()).isNotNull();
    }

    /** Sends every request at once, each from its thread, and returns their statuses in order (500 for an exception). */
    private List<Integer> atTheSameTime(MockHttpServletRequestBuilder... requests) throws Exception {
        CyclicBarrier start = new CyclicBarrier(requests.length);
        ExecutorService pool = Executors.newFixedThreadPool(requests.length);
        try {
            List<Callable<Integer>> calls = new ArrayList<>();
            for (MockHttpServletRequestBuilder request : requests) {
                calls.add(() -> {
                    start.await(10, TimeUnit.SECONDS);
                    return mockMvc.perform(request).andReturn().getResponse().getStatus();
                });
            }
            List<Integer> statuses = new ArrayList<>();
            for (Future<Integer> status : pool.invokeAll(calls, 60, TimeUnit.SECONDS)) {
                statuses.add(status.get());
            }
            return statuses;
        } finally {
            pool.shutdownNow();
        }
    }

    private static MockHttpServletRequestBuilder[] repeat(int times, Supplier<MockHttpServletRequestBuilder> request) {
        return IntStream.range(0, times).mapToObj(i -> request.get()).toArray(MockHttpServletRequestBuilder[]::new);
    }

    private static MockHttpServletRequestBuilder login(User user, String password) {
        return json(post("/api/auth/login"),
                "{\"email\":\"%s\",\"password\":\"%s\"}".formatted(user.getEmail(), password));
    }

    private MockHttpServletRequestBuilder changeOwnEmail(User user, String email, String currentPassword) {
        String token = tokenService.issue(user, Instant.now()).token();
        return json(put("/api/staff/me/personal-data"), """
                {"phone":"0987654321","email":"%s","currentPassword":"%s",
                 "address":{"provinceCode":"17","cantonCode":"1701","parishCode":"170156","mainStreet":"Av. Ilaló",
                            "streetNumber":"N12-34","crossStreet":"Río Pita","reference":"Frente al parque"}}"""
                .formatted(email, currentPassword)).header(HttpHeaders.AUTHORIZATION, "Bearer " + token);
    }

    private static MockHttpServletRequestBuilder json(MockHttpServletRequestBuilder request, String body) {
        return request.contentType(MediaType.APPLICATION_JSON).content(body);
    }

    private int failedAttempts(User user) {
        return userRepository.findById(user.getId()).orElseThrow().getFailedAttempts();
    }

    private User createStaff() {
        User user = createUser(Role.PHYSIOTHERAPIST);
        TestStaff.insertRecord(jdbc, user.getId(), "Simultánea", "Prueba");
        return user;
    }

    private User createUser(Role role) {
        return userRepository.save(User.create(uniqueEmail("simultaneo"), passwordEncoder.encode(PASSWORD),
                "Cuenta Simultánea", role, null, Instant.now()));
    }

    /** A link that still works, stored like the real one (only its SHA-256); returns the token of the email. */
    private String insertLink(User user, String purpose) throws NoSuchAlgorithmException {
        String token = UUID.randomUUID().toString();
        String hash = HexFormat.of().formatHex(
                MessageDigest.getInstance("SHA-256").digest(token.getBytes(StandardCharsets.UTF_8)));
        jdbc.update("""
                INSERT INTO account_tokens (user_id, purpose, token_hash, created_at, expires_at)
                VALUES (?, ?, ?, now(), now() + interval '1 hour')""", user.getId(), purpose, hash);
        return token;
    }

    private static String uniqueEmail(String prefix) {
        return prefix + "-" + UUID.randomUUID() + "@rehabelite.test";
    }

}
