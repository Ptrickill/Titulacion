package ec.rehabelite.appointments.web;

import static org.assertj.core.api.Assertions.assertThat;
import static org.hamcrest.Matchers.contains;
import static org.hamcrest.Matchers.everyItem;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.content;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import com.jayway.jsonpath.JsonPath;
import ec.rehabelite.AbstractIntegrationTest;
import ec.rehabelite.TestPatients;
import ec.rehabelite.TestStaff;
import ec.rehabelite.TestTreatments;
import ec.rehabelite.TestUnique;
import ec.rehabelite.auth.Role;
import ec.rehabelite.auth.application.JwtTokenService;
import ec.rehabelite.auth.domain.User;
import ec.rehabelite.auth.domain.UserRepository;
import ec.rehabelite.patients.PatientConsents;
import ec.rehabelite.shared.domain.ClinicCalendar;
import java.time.Clock;
import java.time.DayOfWeek;
import java.time.Instant;
import java.time.LocalDate;
import java.time.temporal.TemporalAdjusters;
import java.util.List;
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
 * MEJ-13 (D94, D95): the guided booking of the reception. It preselects the physiotherapist (the responsible of the
 * open treatment for a follow-up, the assigned one for an initial assessment) and offers its next free slots; a series
 * of follow-ups books in one transaction what fits and returns what clashes. Not clinical data: only names and times.
 */
@AutoConfigureMockMvc
class GuidedBookingIntegrationTests extends AbstractIntegrationTest {

    @Autowired
    private MockMvc mockMvc;

    @Autowired
    private UserRepository userRepository;

    @Autowired
    private JwtTokenService tokenService;

    @Autowired
    private JdbcTemplate jdbc;

    private User reception;
    private User physio;
    private Long staff;
    private Long patient;
    private LocalDate today;
    private LocalDate monday;

    @BeforeEach
    void setUp() {
        String suffix = TestUnique.letters(8);
        reception = createUser(Role.ADMINISTRATOR, "Recepción Guía");
        physio = createUser(Role.PHYSIOTHERAPIST, "Ana Guía " + suffix);
        staff = TestStaff.insertRecord(jdbc, physio.getId(), "Ana", "Guía " + suffix);
        TestStaff.insertSlots(jdbc, staff, "1 08:00 12:00", "3 08:00 12:00");
        patient = TestPatients.insert(jdbc, "Rosa", "Guía " + suffix);
        today = ClinicCalendar.today(Clock.systemUTC());
        monday = today.with(TemporalAdjusters.next(DayOfWeek.MONDAY)).plusWeeks(1);
    }

    @Test
    void theSuggestedSpecialistIsTheResponsibleOfAFollowUpAndTheAssignedOneOfAnInitialAssessment() throws Exception {
        perform(reception, suggested(patient, "INITIAL_ASSESSMENT")).andExpect(status().isOk())
                .andExpect(content().string(""));
        perform(reception, suggested(patient, "FOLLOW_UP")).andExpect(status().isOk())
                .andExpect(content().string(""));

        book(patient, monday, "08:00", "INITIAL_ASSESSMENT").andExpect(status().isCreated());
        perform(reception, suggested(patient, "INITIAL_ASSESSMENT"))
                .andExpect(jsonPath("$.staffId").value(staff))
                .andExpect(jsonPath("$.fullName").value(org.hamcrest.Matchers.startsWith("Ana Guía")))
                .andExpect(jsonPath("$.source").value("ASSIGNED"));

        Long followed = TestPatients.insert(jdbc, "Luis", "Seguimiento");
        Long treatment = TestTreatments.insertFor(jdbc, TestTreatments.insertRecord(jdbc, followed), "ACTIVE", today,
                6, 10);
        TestTreatments.assignResponsible(jdbc, treatment, physio.getId());
        perform(reception, suggested(followed, "FOLLOW_UP"))
                .andExpect(jsonPath("$.staffId").value(staff))
                .andExpect(jsonPath("$.source").value("RESPONSIBLE"));
        perform(reception, suggested(999_999_999L, "FOLLOW_UP")).andExpect(status().isNotFound());
        perform(physio, suggested(patient, "FOLLOW_UP")).andExpect(status().isForbidden());
    }

    @Test
    void theNextFreeSlotsComeFromTheScheduleForTwoWeeks() throws Exception {
        book(patient, monday, "08:45", "FOLLOW_UP").andExpect(status().isCreated());

        String body = perform(reception, get("/api/appointments/free-slots").param("staffId", staff.toString()))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.staffId").value(staff))
                .andExpect(jsonPath("$.from").value(today.toString()))
                .andExpect(jsonPath("$.to").value(today.plusDays(13).toString()))
                .andExpect(jsonPath("$.durationMinutes").value(45))
                .andReturn().getResponse().getContentAsString();

        List<String> dates = JsonPath.read(body, "$.slots[*].date");
        assertThat(dates).isNotEmpty().allSatisfy(date -> {
            LocalDate day = LocalDate.parse(date);
            assertThat(day).isBetween(today, today.plusDays(13));
            assertThat(day.getDayOfWeek()).isIn(DayOfWeek.MONDAY, DayOfWeek.WEDNESDAY);
        });
        if (!monday.isAfter(today.plusDays(13))) {
            List<String> mondayStarts = JsonPath.read(body, "$.slots[?(@.date == '%s')].start".formatted(monday));
            assertThat(mondayStarts).containsExactly("08:00", "09:30", "10:15", "11:00");
        }
        perform(reception, get("/api/appointments/free-slots").param("staffId", "999999999"))
                .andExpect(status().isNotFound());
        perform(reception, get("/api/appointments/free-slots").param("staffId", staff.toString()).param("days", "29"))
                .andExpect(status().isBadRequest());
    }

    @Test
    void aSeriesBooksWhatFitsAndReturnsWhatClashes() throws Exception {
        Long other = TestPatients.insert(jdbc, "Otra", "Paciente");
        LocalDate wednesday = monday.plusDays(2);
        book(other, wednesday, "08:00", "FOLLOW_UP").andExpect(status().isCreated());

        String body = series("[1, 3]", "08:00", 4, monday)
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.created.length()").value(3))
                .andExpect(jsonPath("$.created[*].date").value(contains(monday.toString(),
                        monday.plusWeeks(1).toString(), wednesday.plusWeeks(1).toString())))
                .andExpect(jsonPath("$.created[*].type").value(everyItem(org.hamcrest.Matchers.is("FOLLOW_UP"))))
                .andExpect(jsonPath("$.conflicts.length()").value(1))
                .andExpect(jsonPath("$.conflicts[0].date").value(wednesday.toString()))
                .andExpect(jsonPath("$.conflicts[0].start").value("08:00"))
                .andExpect(jsonPath("$.conflicts[0].reason").value("Ese espacio acaba de ser tomado. Elija otro."))
                .andReturn().getResponse().getContentAsString();

        List<Integer> ids = JsonPath.read(body, "$.created[*].id");
        assertThat(jdbc.queryForObject("""
                SELECT count(*) FROM audit_logs WHERE action = 'CREATE' AND entity_type = 'Appointment'
                  AND user_id = ? AND entity_id = ANY (CAST(? AS bigint[]))""", Integer.class, reception.getId(),
                ids.stream().map(Long::valueOf).toArray(Long[]::new))).isEqualTo(3);
        // Out of the schedule, too
        series("[2]", "08:00", 1, monday).andExpect(jsonPath("$.created").value(org.hamcrest.Matchers.empty()))
                .andExpect(jsonPath("$.conflicts[0].reason")
                        .value("La cita debe quedar dentro de una franja del horario del fisioterapeuta."));
    }

    @Test
    void aSeriesIsValidated() throws Exception {
        series("[7]", "08:00", 2, monday).andExpect(status().isBadRequest());
        series("[]", "08:00", 2, monday).andExpect(status().isBadRequest());
        series("[1]", "08:00", 31, monday).andExpect(status().isBadRequest());
        series("[1]", "08:00", 2, today.minusDays(1)).andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.detail").value("La serie no puede empezar en una fecha que ya pasó."));
        // MEJ-16: a revoked consent stops the series (a pending one does not)
        Long revoked = TestPatients.insert(jdbc, "Con", "Revocado");
        jdbc.update("UPDATE patient_consents SET revoked_at = now(), revocation_channel = 'PORTAL' "
                + "WHERE patient_id = ?", revoked);
        perform(reception, post("/api/appointments/series").contentType(MediaType.APPLICATION_JSON).content("""
                {"patientId":%d,"staffId":%d,"days":[1],"start":"08:00","count":1,"from":"%s"}"""
                .formatted(revoked, staff, monday))).andExpect(status().isUnprocessableContent())
                .andExpect(jsonPath("$.detail").value(PatientConsents.CONSENT_REVOKED));
        perform(physio, post("/api/appointments/series").contentType(MediaType.APPLICATION_JSON).content("""
                {"patientId":%d,"staffId":%d,"days":[1],"start":"08:00","count":1}"""
                .formatted(patient, staff))).andExpect(status().isForbidden());
        assertThat(jdbc.queryForObject("SELECT count(*) FROM appointments WHERE staff_record_id = ?", Integer.class,
                staff)).isZero();
    }

    private ResultActions series(String days, String start, int count, LocalDate from) throws Exception {
        return perform(reception, post("/api/appointments/series").contentType(MediaType.APPLICATION_JSON).content("""
                {"patientId":%d,"staffId":%d,"days":%s,"start":"%s","count":%d,"from":"%s"}"""
                .formatted(patient, staff, days, start, count, from)));
    }

    private static MockHttpServletRequestBuilder suggested(Long patientId, String type) {
        return get("/api/appointments/suggested-specialist").param("patientId", patientId.toString())
                .param("type", type);
    }

    private ResultActions book(Long patientId, LocalDate date, String start, String type) throws Exception {
        return perform(reception, post("/api/appointments").contentType(MediaType.APPLICATION_JSON).content("""
                {"patientId":%d,"staffId":%d,"date":"%s","start":"%s","type":"%s"}"""
                .formatted(patientId, staff, date, start, type)));
    }

    private ResultActions perform(User user, MockHttpServletRequestBuilder request) throws Exception {
        return mockMvc.perform(request.header(HttpHeaders.AUTHORIZATION,
                "Bearer " + tokenService.issue(user, Instant.now()).token()));
    }

    private User createUser(Role role, String fullName) {
        return userRepository.save(User.create("guia-" + UUID.randomUUID() + "@rehabelite.test",
                "not-a-real-hash", fullName, role, null, Instant.now()));
    }

}
