package ec.rehabelite.auth.config;

import static ec.rehabelite.auth.Role.ADMINISTRATOR;
import static ec.rehabelite.auth.Role.OPERATIONS_DIRECTOR;
import static ec.rehabelite.auth.Role.PATIENT;
import static ec.rehabelite.auth.Role.PHYSIOTHERAPIST;
import static org.assertj.core.api.Assertions.assertThat;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.patch;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.put;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.content;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.header;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import ec.rehabelite.AbstractIntegrationTest;
import ec.rehabelite.auth.Role;
import ec.rehabelite.auth.application.JwtTokenService;
import ec.rehabelite.auth.domain.User;
import ec.rehabelite.auth.domain.UserRepository;
import java.time.Duration;
import java.time.Instant;
import java.util.Arrays;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.UUID;
import java.util.stream.Stream;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.Arguments;
import org.junit.jupiter.params.provider.MethodSource;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.webmvc.test.autoconfigure.AutoConfigureMockMvc;
import org.springframework.http.HttpHeaders;
import org.springframework.http.MediaType;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.test.web.servlet.request.RequestPostProcessor;

/**
 * HU-04: every API area is called with each role and without a token. Allowed roles get past security (an area
 * without a controller yet answers 404, and so does the portal for an account without a linked patient); other roles
 * get 403 and an ACCESS_DENIED audit entry; anonymous calls get 401 and are not audited.
 */
@AutoConfigureMockMvc
class RoleAccessIntegrationTests extends AbstractIntegrationTest {

    /** Expected access matrix, written independently of {@link RoleAccessRules}. */
    record Area(String path, String entityType, Long entityId, Set<Role> allowed) {

        Area(String path, String entityType, Long entityId, Role... allowed) {
            this(path, entityType, entityId, Set.of(allowed));
        }

        @Override
        public String toString() {
            return path;
        }

    }

    private static final List<Area> AREAS = List.of(
            new Area("/api/admin/settings", "admin", null, ADMINISTRATOR),
            // MEJ-05: account actions for both, each on its own accounts (the service answers 403 otherwise)
            new Area("/api/users/5", "users", 5L, ADMINISTRATOR, OPERATIONS_DIRECTOR),
            // MEJ-05: the reception's patient registry and the director's staff management; the national ID and email
            // lookup serves both registration forms
            new Area("/api/people", "people", null, ADMINISTRATOR),
            new Area("/api/people/stats", "people", null, ADMINISTRATOR),
            new Area("/api/people/matches", "people", null, ADMINISTRATOR, OPERATIONS_DIRECTOR),
            new Area("/api/staff", "staff", null, OPERATIONS_DIRECTOR),
            new Area("/api/staff/stats", "staff", null, OPERATIONS_DIRECTOR),
            new Area("/api/staff/4", "staff", 4L, OPERATIONS_DIRECTOR),
            // MEJ-20: every staff member reviews its own personal data; the patient, in the portal
            new Area("/api/staff/me/personal-data", "staff", null, ADMINISTRATOR, PHYSIOTHERAPIST,
                    OPERATIONS_DIRECTOR),
            // MEJ-04, MEJ-05: a physiotherapist's schedule (the reception reads it, the director also edits it),
            // "Mi horario" and the director's assignments
            new Area("/api/staff/4/schedule", "staff", 4L, ADMINISTRATOR, OPERATIONS_DIRECTOR),
            new Area("/api/physio/schedule", "physio", null, PHYSIOTHERAPIST),
            new Area("/api/operations/schedules", "operations", null, OPERATIONS_DIRECTOR),
            new Area("/api/operations/availability", "operations", null, OPERATIONS_DIRECTOR),
            // MEJ-11: the storage of the exam files, only totals
            new Area("/api/operations/exam-storage", "operations", null, OPERATIONS_DIRECTOR),
            new Area("/api/operations/treatments", "operations", null, OPERATIONS_DIRECTOR),
            new Area("/api/patients/12/portal-account", "patients", 12L, ADMINISTRATOR),
            new Area("/api/patients/12/clinical-record", "patients", 12L, PHYSIOTHERAPIST),
            // MEJ-06: consents, requests and the export of the personal data are the reception's; the export of the
            // clinical record is the physiotherapist's; only the director accepts an erasure; the patient sees its own
            // consents in the portal
            new Area("/api/patients/12/consents", "patients", 12L, ADMINISTRATOR),
            new Area("/api/patients/12/data-requests", "patients", 12L, ADMINISTRATOR),
            new Area("/api/patients/12/data-export.json", "patients", 12L, ADMINISTRATOR),
            new Area("/api/patients/12/data-export.pdf", "patients", 12L, ADMINISTRATOR),
            new Area("/api/patients/12/clinical-record/export.json", "patients", 12L, PHYSIOTHERAPIST),
            new Area("/api/patients/12/clinical-record/export.pdf", "patients", 12L, PHYSIOTHERAPIST),
            // MEJ-11: the exams and their files
            new Area("/api/patients/12/clinical-record/exams", "patients", 12L, PHYSIOTHERAPIST),
            new Area("/api/patients/12/clinical-record/exams/4/files/5", "patients", 12L, PHYSIOTHERAPIST),
            // MEJ-21: the reimbursement form of the patient's insurer
            new Area("/api/patients/12/clinical-record/reimbursement-form", "patients", 12L, PHYSIOTHERAPIST),
            new Area("/api/data-requests/erasures", "data-requests", null, OPERATIONS_DIRECTOR),
            // HU-16: the AI summaries of a treatment and the data they send
            new Area("/api/treatments/9/ai-summaries", "treatments", 9L, PHYSIOTHERAPIST),
            new Area("/api/treatments/9/ai-summaries/input", "treatments", 9L, PHYSIOTHERAPIST),
            // MEJ-12: the director's equipment; the occupancy for the whole staff (never a patient); the
            // physiotherapist's reservations
            new Area("/api/equipment/units", "equipment", null, OPERATIONS_DIRECTOR),
            new Area("/api/equipment/usage", "equipment", null, OPERATIONS_DIRECTOR),
            new Area("/api/equipment/occupancy", "equipment", null, ADMINISTRATOR, PHYSIOTHERAPIST,
                    OPERATIONS_DIRECTOR),
            new Area("/api/physio/equipment-units", "physio", null, PHYSIOTHERAPIST),
            new Area("/api/physio/equipment-reservations", "physio", null, PHYSIOTHERAPIST),
            // MEJ-07: the reception's agenda, "Mi agenda" of the physiotherapist and the patient's upcoming appointments
            new Area("/api/appointments/agenda", "appointments", null, ADMINISTRATOR),
            // MEJ-13: the guided booking of the reception
            new Area("/api/appointments/suggested-specialist", "appointments", null, ADMINISTRATOR),
            new Area("/api/appointments/free-slots", "appointments", null, ADMINISTRATOR),
            // TEC-17: the notice before cancelling appointments (the reception asks for patients, the director for both)
            new Area("/api/appointments/cancellation-preview", "appointments", null, ADMINISTRATOR,
                    OPERATIONS_DIRECTOR),
            new Area("/api/physio/appointments", "physio", null, PHYSIOTHERAPIST),
            new Area("/api/portal/appointments", "portal", null, PATIENT),
            new Area("/api/portal/consents", "portal", null, PATIENT),
            new Area("/api/portal/personal-data", "portal", null, PATIENT),
            new Area("/api/icd10-diagnoses", "icd10-diagnoses", null, PHYSIOTHERAPIST),
            // MEJ-08: the structured assessment and its catalogs are only the physiotherapist's
            new Area("/api/clinical-catalogs", "clinical-catalogs", null, PHYSIOTHERAPIST),
            new Area("/api/treatments/3/assessment", "treatments", 3L, PHYSIOTHERAPIST),
            // MEJ-09: the body chart of the physiotherapist; the portal has its own, simplified
            new Area("/api/treatments/3/body-chart", "treatments", 3L, PHYSIOTHERAPIST),
            // MEJ-10: the reassessments, their comparison and "Inicio" of the physiotherapist
            new Area("/api/treatments/3/assessments/comparison", "treatments", 3L, PHYSIOTHERAPIST),
            new Area("/api/physio/home", "physio", null, PHYSIOTHERAPIST),
            new Area("/api/patients/12/clinical-record/background", "patients", 12L, PHYSIOTHERAPIST),
            new Area("/api/physio/patients", "physio", null, PHYSIOTHERAPIST),
            new Area("/api/patients/12", "patients", 12L, ADMINISTRATOR, PHYSIOTHERAPIST),
            new Area("/api/clinical-records/7", "clinical-records", 7L, PHYSIOTHERAPIST),
            new Area("/api/treatments/3/history", "treatments", 3L, PHYSIOTHERAPIST),
            new Area("/api/physio/physiotherapists", "physio", null, PHYSIOTHERAPIST),
            new Area("/api/therapy-sessions", "therapy-sessions", null, PHYSIOTHERAPIST),
            new Area("/api/treatments/3/therapy-sessions", "treatments", 3L, PHYSIOTHERAPIST),
            new Area("/api/treatments/3/timeline", "treatments", 3L, PHYSIOTHERAPIST),
            new Area("/api/therapy-sessions/5", "therapy-sessions", 5L, PHYSIOTHERAPIST),
            new Area("/api/therapy-sessions/5/versions", "therapy-sessions", 5L, PHYSIOTHERAPIST),
            new Area("/api/ai-summaries/9", "ai-summaries", 9L, PHYSIOTHERAPIST),
            new Area("/api/ai-summaries/9/approve", "ai-summaries", 9L, PHYSIOTHERAPIST),
            new Area("/api/ai-summaries/9/discard", "ai-summaries", 9L, PHYSIOTHERAPIST),
            // Clinical data: the administrator never sees it (HU-06, HU-14)
            new Area("/api/reports/summary", "reports", null, OPERATIONS_DIRECTOR),
            new Area("/api/reports/treatments", "reports", null, OPERATIONS_DIRECTOR),
            new Area("/api/reports/physiotherapists", "reports", null, OPERATIONS_DIRECTOR),
            new Area("/api/reports/summary.pdf", "reports", null, OPERATIONS_DIRECTOR),
            new Area("/api/audit-logs", "audit-logs", null, OPERATIONS_DIRECTOR, ADMINISTRATOR),
            new Area("/api/audit-logs/users", "audit-logs", null, OPERATIONS_DIRECTOR, ADMINISTRATOR),
            new Area("/api/portal/treatments", "portal", null, PATIENT),
            new Area("/api/portal/treatments/9/progress", "portal/treatments", 9L, PATIENT),
            new Area("/api/portal/treatments/9/sessions", "portal/treatments", 9L, PATIENT),
            new Area("/api/portal/treatments/9/instructions", "portal/treatments", 9L, PATIENT),
            new Area("/api/portal/treatments/9/body-chart", "portal/treatments", 9L, PATIENT));

    @Autowired
    private MockMvc mockMvc;

    @Autowired
    private UserRepository userRepository;

    @Autowired
    private JwtTokenService tokenService;

    @Autowired
    private JdbcTemplate jdbc;

    static Stream<Arguments> areaAndRole() {
        return AREAS.stream().flatMap(area -> Arrays.stream(Role.values()).map(role -> Arguments.of(area, role)));
    }

    @ParameterizedTest(name = "{1} → {0}")
    @MethodSource("areaAndRole")
    void eachRoleOnlyReachesItsOwnAreas(Area area, Role role) throws Exception {
        User user = createUser(role);
        String token = tokenService.issue(user, Instant.now()).token();

        var result = mockMvc.perform(get(area.path()).header(HttpHeaders.AUTHORIZATION, "Bearer " + token));

        if (area.allowed().contains(role)) {
            int status = result.andReturn().getResponse().getStatus();
            assertThat(status).as("allowed role must pass security").isNotIn(401, 403);
            assertThat(accessDeniedEntries(user)).isEmpty();
        } else {
            result.andExpect(status().isForbidden())
                    .andExpect(content().contentTypeCompatibleWith(MediaType.APPLICATION_PROBLEM_JSON))
                    .andExpect(jsonPath("$.title").value("Acceso denegado"))
                    .andExpect(jsonPath("$.detail").value("No tiene permisos para realizar esta acción."))
                    .andExpect(jsonPath("$.status").value(403))
                    .andExpect(jsonPath("$.instance").value(area.path()));
            assertThat(accessDeniedEntries(user)).singleElement().satisfies(entry -> assertThat(entry)
                    .containsEntry("entity_type", area.entityType())
                    .containsEntry("entity_id", area.entityId())
                    .containsEntry("ip_address", "127.0.0.1"));
        }
    }

    @ParameterizedTest(name = "sin token → {0}")
    @MethodSource("areas")
    void anonymousRequestsGet401AndAreNotAudited(Area area) throws Exception {
        Integer before = anonymousAccessDeniedCount();

        mockMvc.perform(get(area.path()))
                .andExpect(status().isUnauthorized())
                .andExpect(header().string(HttpHeaders.WWW_AUTHENTICATE, "Bearer"))
                .andExpect(content().contentTypeCompatibleWith(MediaType.APPLICATION_PROBLEM_JSON))
                .andExpect(jsonPath("$.title").value("No autenticado"))
                .andExpect(jsonPath("$.detail").value("Debe iniciar sesión para acceder a este recurso."));

        assertThat(anonymousAccessDeniedCount()).isEqualTo(before);
    }

    static Stream<Area> areas() {
        return AREAS.stream();
    }

    /** Physiotherapists look patients up (GET, in the matrix above) but only the reception registers them. */
    @ParameterizedTest(name = "POST /api/patients → {0}")
    @MethodSource("roles")
    void onlyTheAdministratorRegistersPatients(Role role) throws Exception {
        User user = createUser(role);
        String token = tokenService.issue(user, Instant.now()).token();

        var result = mockMvc.perform(post("/api/patients").header(HttpHeaders.AUTHORIZATION, "Bearer " + token)
                .contentType(MediaType.APPLICATION_JSON).content("{}"));

        if (role == ADMINISTRATOR) {
            result.andExpect(status().isBadRequest());
            assertThat(accessDeniedEntries(user)).isEmpty();
        } else {
            result.andExpect(status().isForbidden());
            assertThat(accessDeniedEntries(user)).singleElement()
                    .satisfies(entry -> assertThat(entry).containsEntry("entity_type", "patients"));
        }
    }

    /** Physiotherapists look patients up, but only the administrator updates their data (HU-06). */
    @ParameterizedTest(name = "PUT /api/patients/12 → {0}")
    @MethodSource("roles")
    void onlyTheAdministratorUpdatesPatients(Role role) throws Exception {
        User user = createUser(role);
        String token = tokenService.issue(user, Instant.now()).token();

        var result = mockMvc.perform(put("/api/patients/12").header(HttpHeaders.AUTHORIZATION, "Bearer " + token)
                .contentType(MediaType.APPLICATION_JSON).content("{}"));

        if (role == ADMINISTRATOR) {
            result.andExpect(status().isBadRequest());
            assertThat(accessDeniedEntries(user)).isEmpty();
        } else {
            result.andExpect(status().isForbidden());
            assertThat(accessDeniedEntries(user)).singleElement().satisfies(entry -> assertThat(entry)
                    .containsEntry("entity_type", "patients")
                    .containsEntry("entity_id", 12L));
        }
    }

    /** The clinical record rule goes before PUT /api/patients/**: only physiotherapists edit the record (HU-09). */
    @ParameterizedTest(name = "PUT /api/patients/12/clinical-record → {0}")
    @MethodSource("roles")
    void onlyPhysiotherapistsEditClinicalRecords(Role role) throws Exception {
        User user = createUser(role);
        String token = tokenService.issue(user, Instant.now()).token();

        var result = mockMvc.perform(put("/api/patients/12/clinical-record")
                .header(HttpHeaders.AUTHORIZATION, "Bearer " + token)
                .contentType(MediaType.APPLICATION_JSON).content("{}"));

        if (role == PHYSIOTHERAPIST) {
            result.andExpect(status().isBadRequest());
            assertThat(accessDeniedEntries(user)).isEmpty();
        } else {
            result.andExpect(status().isForbidden());
            assertThat(accessDeniedEntries(user)).singleElement().satisfies(entry -> assertThat(entry)
                    .containsEntry("entity_type", "patients")
                    .containsEntry("entity_id", 12L));
        }
    }

    /** Only physiotherapists register (POST) and correct (PUT) therapy sessions (HU-10). */
    @ParameterizedTest(name = "POST y PUT de sesiones → {0}")
    @MethodSource("roles")
    void onlyPhysiotherapistsRegisterAndCorrectSessions(Role role) throws Exception {
        User user = createUser(role);
        String token = tokenService.issue(user, Instant.now()).token();

        var register = mockMvc.perform(post("/api/treatments/3/therapy-sessions")
                .header(HttpHeaders.AUTHORIZATION, "Bearer " + token)
                .contentType(MediaType.APPLICATION_JSON).content("{}"));
        var correct = mockMvc.perform(put("/api/therapy-sessions/5")
                .header(HttpHeaders.AUTHORIZATION, "Bearer " + token)
                .contentType(MediaType.APPLICATION_JSON).content("{}"));

        if (role == PHYSIOTHERAPIST) {
            register.andExpect(status().isBadRequest());
            correct.andExpect(status().isBadRequest());
            assertThat(accessDeniedEntries(user)).isEmpty();
        } else {
            register.andExpect(status().isForbidden());
            correct.andExpect(status().isForbidden())
                    .andExpect(jsonPath("$.detail").value("No tiene permisos para realizar esta acción."));
            assertThat(accessDeniedEntries(user)).extracting(entry -> entry.get("entity_type"))
                    .containsExactlyInAnyOrder("treatments", "therapy-sessions");
        }
    }

    /**
     * MEJ-04, MEJ-05: only the director edits a schedule (the reception only reads it); a physiotherapist only reads
     * its own, and the director alone reassigns treatments from /api/operations.
     */
    @ParameterizedTest(name = "PUT de horario y reasignación → {0}")
    @MethodSource("roles")
    void onlyTheDirectorEditsSchedulesAndReassigns(Role role) throws Exception {
        User user = createUser(role);
        String token = tokenService.issue(user, Instant.now()).token();

        var schedule = mockMvc.perform(put("/api/staff/4/schedule")
                .header(HttpHeaders.AUTHORIZATION, "Bearer " + token)
                .contentType(MediaType.APPLICATION_JSON).content("{}"));
        var reassign = mockMvc.perform(put("/api/operations/treatments/3/responsible")
                .header(HttpHeaders.AUTHORIZATION, "Bearer " + token)
                .contentType(MediaType.APPLICATION_JSON).content("{}"));

        if (role == OPERATIONS_DIRECTOR) {
            schedule.andExpect(status().isBadRequest());
        } else {
            schedule.andExpect(status().isForbidden());
        }
        if (role == OPERATIONS_DIRECTOR) {
            reassign.andExpect(status().isBadRequest());
        } else {
            reassign.andExpect(status().isForbidden());
        }
        assertThat(accessDeniedEntries(user)).extracting(entry -> entry.get("entity_type")).containsExactlyInAnyOrder(
                switch (role) {
                    case OPERATIONS_DIRECTOR -> new Object[] {};
                    case ADMINISTRATOR, PHYSIOTHERAPIST, PATIENT -> new Object[] {"staff", "operations/treatments"};
                });
    }

    /**
     * MEJ-07: the reception books and reschedules; the status change is open to the reception (cancel) and the
     * physiotherapist (attendance), and AppointmentService decides who sets each status.
     */
    @ParameterizedTest(name = "agenda: reserva y estado → {0}")
    @MethodSource("roles")
    void theReceptionBooksAndTheStatusChangeIsSharedWithThePhysiotherapist(Role role) throws Exception {
        User user = createUser(role);
        String token = tokenService.issue(user, Instant.now()).token();

        var book = mockMvc.perform(post("/api/appointments").header(HttpHeaders.AUTHORIZATION, "Bearer " + token)
                .contentType(MediaType.APPLICATION_JSON).content("{}"));
        var reschedule = mockMvc.perform(put("/api/appointments/5")
                .header(HttpHeaders.AUTHORIZATION, "Bearer " + token)
                .contentType(MediaType.APPLICATION_JSON).content("{}"));
        var statusChange = mockMvc.perform(patch("/api/appointments/5/status")
                .header(HttpHeaders.AUTHORIZATION, "Bearer " + token)
                .contentType(MediaType.APPLICATION_JSON).content("{}"));

        if (role == ADMINISTRATOR) {
            book.andExpect(status().isBadRequest());
            reschedule.andExpect(status().isBadRequest());
        } else {
            book.andExpect(status().isForbidden());
            reschedule.andExpect(status().isForbidden());
        }
        if (role == ADMINISTRATOR || role == PHYSIOTHERAPIST) {
            statusChange.andExpect(status().isBadRequest());
        } else {
            statusChange.andExpect(status().isForbidden());
        }
        assertThat(accessDeniedEntries(user)).extracting(entry -> entry.get("entity_type")).containsExactlyInAnyOrder(
                switch (role) {
                    case ADMINISTRATOR -> new Object[] {};
                    case PHYSIOTHERAPIST -> new Object[] {"appointments", "appointments"};
                    case OPERATIONS_DIRECTOR, PATIENT -> new Object[] {"appointments", "appointments", "appointments"};
                });
    }

    static Stream<Role> roles() {
        return Arrays.stream(Role.values());
    }

    @Test
    void expiredOrTamperedTokensGet401() throws Exception {
        User user = createUser(ADMINISTRATOR);
        String expired = tokenService.issue(user, Instant.now().minus(Duration.ofHours(2))).token();
        String valid = tokenService.issue(user, Instant.now()).token();
        String tampered = valid.substring(0, valid.length() - 2) + (valid.endsWith("A") ? "BB" : "AA");

        for (String token : List.of(expired, tampered, "not-a-jwt")) {
            mockMvc.perform(get("/api/people").header(HttpHeaders.AUTHORIZATION, "Bearer " + token))
                    .andExpect(status().isUnauthorized())
                    .andExpect(jsonPath("$.title").value("No autenticado"));
        }
        assertThat(accessDeniedEntries(user)).isEmpty();
    }

    @Test
    void endpointsOutsideTheAreasAreOpenToEveryAuthenticatedRole() throws Exception {
        for (Role role : Role.values()) {
            String token = tokenService.issue(createUser(role), Instant.now()).token();
            int status = mockMvc.perform(get("/api/auth/me").header(HttpHeaders.AUTHORIZATION, "Bearer " + token))
                    .andReturn().getResponse().getStatus();
            assertThat(status).as(role.name()).isNotIn(401, 403);
        }
    }

    @Test
    void loginStaysPublic() throws Exception {
        mockMvc.perform(post("/api/auth/login")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"email\":\"nadie-" + UUID.randomUUID() + "@rehabelite.test\",\"password\":\"x\"}"))
                .andExpect(status().isUnauthorized())
                .andExpect(jsonPath("$.title").value("Inicio de sesión fallido"));
    }

    @Test
    void theEmailedAccountLinksArePublic() throws Exception {
        // MEJ-01: used without a session. Wrong data gets 400 or 202, never 401
        String link = """
                {"token":"no-existe","password":"Clave.Nueva2026","passwordConfirmation":"Clave.Nueva2026"}""";
        for (String path : List.of("/api/auth/activate", "/api/auth/reset-password")) {
            mockMvc.perform(post(path).contentType(MediaType.APPLICATION_JSON).content(link))
                    .andExpect(status().isBadRequest())
                    .andExpect(jsonPath("$.detail").value("El enlace no es válido o ya venció. Solicite uno nuevo."));
        }
        mockMvc.perform(post("/api/auth/forgot-password").contentType(MediaType.APPLICATION_JSON)
                        .content("{\"email\":\"nadie-" + UUID.randomUUID() + "@rehabelite.test\"}"))
                .andExpect(status().isAccepted());
        // MEJ-22: the activation page reads the staff terms before the password
        mockMvc.perform(post("/api/auth/activation/lookup").contentType(MediaType.APPLICATION_JSON)
                        .content("{\"token\":\"no-existe\"}"))
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.detail").value("El enlace no es válido o ya venció. Solicite uno nuevo."));
        mockMvc.perform(get("/api/legal/staff-terms")).andExpect(status().isOk())
                .andExpect(jsonPath("$.version").isNotEmpty());
    }

    /** MEJ-22 (D160): only a staff account accepts the staff terms; a patient gets the audited 403. */
    @Test
    void theStaffTermsAreAcceptedByTheStaffOnly() throws Exception {
        for (Role role : List.of(ADMINISTRATOR, PHYSIOTHERAPIST, OPERATIONS_DIRECTOR)) {
            String token = tokenService.issue(createUser(role), Instant.now()).token();
            mockMvc.perform(post("/api/users/me/staff-terms").header(HttpHeaders.AUTHORIZATION, "Bearer " + token)
                            .contentType(MediaType.APPLICATION_JSON).content("{\"version\":\"0.0\"}"))
                    .andExpect(status().isBadRequest());
        }
        String patient = tokenService.issue(createUser(PATIENT), Instant.now()).token();
        mockMvc.perform(post("/api/users/me/staff-terms").header(HttpHeaders.AUTHORIZATION, "Bearer " + patient)
                        .contentType(MediaType.APPLICATION_JSON).content("{\"version\":\"0.0\"}"))
                .andExpect(status().isForbidden());
        mockMvc.perform(post("/api/users/me/staff-terms").contentType(MediaType.APPLICATION_JSON)
                .content("{\"version\":\"0.0\"}")).andExpect(status().isUnauthorized());
    }

    /** Invalid consent links are limited per IP (MEJ-16): this test uses an address of its own. */
    private static final RequestPostProcessor OWN_ADDRESS = request -> {
        request.setRemoteAddr("10.17.0.1");
        return request;
    };

    /**
     * MEJ-06: the privacy notice is public (linked from the login page). MEJ-16: the consent texts too, read by the
     * public page of the consent link, and the link's lookup and acceptance (an invalid token is the generic 400).
     */
    @Test
    void thePrivacyNoticeTheConsentTextsAndTheConsentLinkArePublic() throws Exception {
        mockMvc.perform(get("/api/legal/privacy-notice"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.title").value("Aviso de privacidad"))
                .andExpect(jsonPath("$.version").isNotEmpty());
        mockMvc.perform(get("/api/legal/consents")).andExpect(status().isOk());
        mockMvc.perform(post("/api/consent-requests/lookup").contentType(MediaType.APPLICATION_JSON)
                .content("{\"token\":\"no-existe\"}").with(OWN_ADDRESS)).andExpect(status().isBadRequest());
        mockMvc.perform(post("/api/consent-requests/acceptance").contentType(MediaType.APPLICATION_JSON)
                .content("{\"token\":\"no-existe\",\"dataProcessingVersion\":\"1.0\"}")
                .with(OWN_ADDRESS)).andExpect(status().isBadRequest());
        mockMvc.perform(get("/api/consent-requests/lookup")).andExpect(status().isUnauthorized());
        for (Role role : Role.values()) {
            String token = tokenService.issue(createUser(role), Instant.now()).token();
            mockMvc.perform(get("/api/legal/consents").header(HttpHeaders.AUTHORIZATION, "Bearer " + token))
                    .andExpect(status().isOk())
                    .andExpect(jsonPath("$[0].key").value("consent-data-processing"))
                    .andExpect(jsonPath("$[1].key").value("consent-email-communications"));
        }
    }

    /** MEJ-05: the reception and the director resend invitations (each to its own accounts); nobody else does. */
    @Test
    void resendingAnInvitationIsForTheReceptionAndTheDirectorOnly() throws Exception {
        for (Role role : List.of(PHYSIOTHERAPIST, PATIENT)) {
            String token = tokenService.issue(createUser(role), Instant.now()).token();
            mockMvc.perform(post("/api/users/5/resend-invitation")
                            .header(HttpHeaders.AUTHORIZATION, "Bearer " + token))
                    .andExpect(status().isForbidden());
        }
    }

    private User createUser(Role role) {
        // Tokens are issued directly, so the password hash is never checked
        return userRepository.save(User.create("rol-" + UUID.randomUUID() + "@rehabelite.test", "not-a-real-hash",
                "Usuario de prueba", role, null, Instant.now()));
    }

    private List<Map<String, Object>> accessDeniedEntries(User user) {
        return jdbc.queryForList("""
                SELECT entity_type, entity_id, ip_address FROM audit_logs
                WHERE user_id = ? AND action = 'ACCESS_DENIED'""", user.getId());
    }

    private Integer anonymousAccessDeniedCount() {
        return jdbc.queryForObject("SELECT count(*) FROM audit_logs WHERE user_id IS NULL AND action = 'ACCESS_DENIED'",
                Integer.class);
    }

}
