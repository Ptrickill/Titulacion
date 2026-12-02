package ec.rehabelite.appointments.web;

import static org.assertj.core.api.Assertions.assertThat;
import static org.hamcrest.Matchers.contains;
import static org.hamcrest.Matchers.containsInAnyOrder;
import static org.hamcrest.Matchers.hasItem;
import static org.hamcrest.Matchers.not;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.patch;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.put;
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
import ec.rehabelite.shared.domain.ClinicCalendar;
import java.time.Clock;
import java.time.DayOfWeek;
import java.time.Instant;
import java.time.LocalDate;
import java.time.temporal.TemporalAdjusters;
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
import org.springframework.test.web.servlet.request.MockHttpServletRequestBuilder;

/**
 * MEJ-07: the reception's agenda (free slots, booking rules, rescheduling and cancelling), the physiotherapist's "Mi
 * agenda" and attendance, the patient's upcoming appointments in the portal, the schedule guard and the director's
 * weekly counts. Every test has its own physiotherapists, so the shared database never makes slots collide; the dates
 * are in a future week, except the appointments that must have started, which are inserted with SQL.
 */
@AutoConfigureMockMvc
class AppointmentIntegrationTests extends AbstractIntegrationTest {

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
    private User otherPhysio;
    private Long staff;
    private Long otherStaff;
    private Long patient;
    private LocalDate monday;
    private LocalDate wednesday;
    private LocalDate pastMonday;
    private LocalDate today;

    @BeforeEach
    void setUp() {
        reception = createUser(Role.ADMINISTRATOR, "Recepción Agenda");
        physio = createUser(Role.PHYSIOTHERAPIST, "Ana Agenda");
        otherPhysio = createUser(Role.PHYSIOTHERAPIST, "Bruno Agenda");
        String suffix = TestUnique.letters(8);
        staff = TestStaff.insertRecord(jdbc, physio.getId(), "Ana", "Agenda " + suffix);
        otherStaff = TestStaff.insertRecord(jdbc, otherPhysio.getId(), "Bruno", "Agenda " + suffix);
        TestStaff.insertSlots(jdbc, staff, "1 08:00 12:00", "3 14:00 18:00");
        TestStaff.insertSlots(jdbc, otherStaff, "1 08:00 12:00");
        patient = TestPatients.insert(jdbc, "Rosa", "Agenda " + suffix);
        today = ClinicCalendar.today(Clock.systemUTC());
        monday = today.with(TemporalAdjusters.next(DayOfWeek.MONDAY)).plusWeeks(1);
        wednesday = monday.plusDays(2);
        pastMonday = today.with(TemporalAdjusters.previous(DayOfWeek.MONDAY)).minusWeeks(1);
    }

    @Test
    void theAgendaOffersTheFreeSlotsAndABookingTakesOne() throws Exception {
        perform(reception, agenda(monday, staff))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.weekStart").value(monday.toString()))
                .andExpect(jsonPath("$.weekEnd").value(monday.plusDays(5).toString()))
                .andExpect(jsonPath("$.durationMinutes").value(45))
                .andExpect(jsonPath("$.physiotherapists.length()").value(1))
                .andExpect(jsonPath("$.physiotherapists[0].staffId").value(staff))
                // Monday 08:00-12:00 in steps of 45 minutes (11:45 would end at 12:30) and Wednesday 14:00-18:00
                .andExpect(jsonPath("$.freeSlots[?(@.date == '%s')].start".formatted(monday))
                        .value(containsInAnyOrder("08:00", "08:45", "09:30", "10:15", "11:00")))
                .andExpect(jsonPath("$.freeSlots[?(@.date == '%s')].start".formatted(wednesday))
                        .value(containsInAnyOrder("14:00", "14:45", "15:30", "16:15", "17:00")))
                .andExpect(jsonPath("$.appointments.length()").value(0));

        Long id = idOf(book(patient, staff, monday, "08:45", "INITIAL_ASSESSMENT")
                .andExpect(status().isCreated())
                .andExpect(jsonPath("$.end").value("09:30"))
                .andExpect(jsonPath("$.status").value("SCHEDULED"))
                .andExpect(jsonPath("$.type").value("INITIAL_ASSESSMENT"))
                .andExpect(jsonPath("$.physiotherapistName").value(org.hamcrest.Matchers.startsWith("Ana Agenda")))
                .andExpect(jsonPath("$.patientName").value(org.hamcrest.Matchers.startsWith("Rosa Agenda"))));

        perform(reception, agenda(monday, staff))
                .andExpect(jsonPath("$.appointments.length()").value(1))
                .andExpect(jsonPath("$.appointments[0].id").value(id))
                .andExpect(jsonPath("$.freeSlots[?(@.date == '%s')].start".formatted(monday))
                        .value(containsInAnyOrder("08:00", "09:30", "10:15", "11:00")));
        // "Todos" shows both physiotherapists of the test among the active ones
        perform(reception, agenda(monday, null))
                .andExpect(jsonPath("$.physiotherapists[*].staffId").value(hasItem(staff.intValue())))
                .andExpect(jsonPath("$.physiotherapists[*].staffId").value(hasItem(otherStaff.intValue())));
        assertThat(audits(id, "CREATE")).isEqualTo(1);
        assertThat(jdbc.queryForObject("SELECT user_id FROM audit_logs WHERE entity_type = 'Appointment' "
                + "AND entity_id = ?", Long.class, id)).isEqualTo(reception.getId());
    }

    @Test
    void aBookingMustFitTheScheduleBeInTheFutureAndOverlapNothing() throws Exception {
        book(patient, staff, monday, "08:45", "FOLLOW_UP").andExpect(status().isCreated());

        book(patient, staff, monday, "11:45", "FOLLOW_UP").andExpect(status().isUnprocessableContent())
                .andExpect(jsonPath("$.detail")
                        .value("La cita debe quedar dentro de una franja del horario del fisioterapeuta."));
        book(patient, staff, monday.plusDays(6), "08:00", "FOLLOW_UP").andExpect(status().isUnprocessableContent());
        book(patient, staff, pastMonday, "08:00", "FOLLOW_UP").andExpect(status().isUnprocessableContent())
                .andExpect(jsonPath("$.detail").value("No se puede agendar una cita en una fecha u hora que ya pasó."));

        Long other = TestPatients.insert(jdbc, "Luis", "Cruce");
        book(other, staff, monday, "09:00", "FOLLOW_UP").andExpect(status().isConflict())
                .andExpect(jsonPath("$.detail").value("Ese espacio acaba de ser tomado. Elija otro."));
        // Back-to-back is allowed
        book(other, staff, monday, "09:30", "FOLLOW_UP").andExpect(status().isCreated());
        // The patient cannot be in two places, even with another physiotherapist
        book(patient, otherStaff, monday, "09:00", "FOLLOW_UP").andExpect(status().isUnprocessableContent())
                .andExpect(jsonPath("$.detail").value("El paciente ya tiene otra cita que se cruza con ese horario."));

        Long withoutConsent = TestPatients.insertWithoutConsent(jdbc, "Elena", "Sin Consentimiento");
        book(withoutConsent, staff, monday, "10:15", "FOLLOW_UP").andExpect(status().isUnprocessableContent())
                .andExpect(jsonPath("$.detail").value("El paciente no tiene un consentimiento vigente para el "
                        + "tratamiento de sus datos. Regístrelo en su ficha."));
        Long blocked = TestPatients.insert(jdbc, "Pedro", "Bloqueado");
        jdbc.update("UPDATE patients SET blocked_at = now() WHERE id = ?", blocked);
        book(blocked, staff, monday, "10:15", "FOLLOW_UP").andExpect(status().isUnprocessableContent())
                .andExpect(jsonPath("$.detail")
                        .value("Los datos del paciente están bloqueados por una solicitud de eliminación."));

        book(999_999_999L, staff, monday, "10:15", "FOLLOW_UP").andExpect(status().isNotFound());
        book(patient, 999_999_999L, monday, "10:15", "FOLLOW_UP").andExpect(status().isNotFound())
                .andExpect(jsonPath("$.detail").value("El fisioterapeuta no existe."));
        jdbc.update("UPDATE users SET active = false WHERE id = ?", otherPhysio.getId());
        book(other, otherStaff, monday, "11:00", "FOLLOW_UP").andExpect(status().isUnprocessableContent())
                .andExpect(jsonPath("$.detail").value("El fisioterapeuta no está activo. Elija otro."));
        perform(reception, post("/api/appointments").contentType(MediaType.APPLICATION_JSON)
                .content("{\"patientId\":%d,\"staffId\":%d,\"date\":\"%s\"}".formatted(patient, staff, monday)))
                .andExpect(status().isBadRequest());
        perform(reception, agenda(monday.plusDays(1), null)).andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.detail").value("La semana debe empezar un lunes."));
        assertThat(jdbc.queryForObject("SELECT count(*) FROM appointments WHERE staff_record_id IN (?, ?)",
                Integer.class, staff, otherStaff)).isEqualTo(2);
    }

    @Test
    void reschedulingChecksTheRulesAgainAndAuditsOnlyRealChanges() throws Exception {
        Long id = idOf(book(patient, staff, monday, "08:00", "FOLLOW_UP").andExpect(status().isCreated()));
        Long taken = idOf(book(TestPatients.insert(jdbc, "Otra", "Paciente"), otherStaff, monday, "10:15",
                "FOLLOW_UP").andExpect(status().isCreated()));

        reschedule(id, staff, monday, "08:00", "FOLLOW_UP").andExpect(status().isOk());
        assertThat(audits(id, "UPDATE")).isZero();

        reschedule(id, otherStaff, monday, "10:30", "FOLLOW_UP").andExpect(status().isConflict());
        reschedule(id, otherStaff, monday, "09:30", "INITIAL_ASSESSMENT")
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.staffId").value(otherStaff))
                .andExpect(jsonPath("$.start").value("09:30"))
                .andExpect(jsonPath("$.end").value("10:15"))
                .andExpect(jsonPath("$.type").value("INITIAL_ASSESSMENT"));
        assertThat(audits(id, "UPDATE")).isEqualTo(1);
        reschedule(id, staff, wednesday, "18:00", "FOLLOW_UP").andExpect(status().isUnprocessableContent());

        Long started = insertAppointment(patient, staff, pastMonday, "08:00", "SCHEDULED");
        reschedule(started, staff, monday, "11:00", "FOLLOW_UP").andExpect(status().isUnprocessableContent())
                .andExpect(jsonPath("$.detail").value("Solo se puede reprogramar una cita agendada que aún no empieza."));
        changeStatus(reception, taken, "CANCELLED").andExpect(status().isOk());
        reschedule(taken, staff, monday, "11:00", "FOLLOW_UP").andExpect(status().isUnprocessableContent());
        reschedule(999_999_999L, staff, monday, "11:00", "FOLLOW_UP").andExpect(status().isNotFound());
    }

    @Test
    void theReceptionCancelsAndOnlyTheAppointmentsPhysiotherapistRecordsTheAttendance() throws Exception {
        Long future = idOf(book(patient, staff, monday, "08:00", "FOLLOW_UP").andExpect(status().isCreated()));
        Long started = insertAppointment(TestPatients.insert(jdbc, "Asistencia", "Pasada"), staff, pastMonday,
                "08:00", "SCHEDULED");

        changeStatus(physio, future, "ATTENDED").andExpect(status().isUnprocessableContent())
                .andExpect(jsonPath("$.detail").value("La asistencia se registra desde la hora de inicio de la cita."));
        changeStatus(otherPhysio, started, "ATTENDED").andExpect(status().isForbidden())
                .andExpect(jsonPath("$.detail").value("Solo el fisioterapeuta de la cita puede registrar su asistencia."));
        assertThat(jdbc.queryForObject("""
                SELECT count(*) FROM audit_logs WHERE action = 'ACCESS_DENIED' AND user_id = ?
                AND entity_type = 'appointments' AND entity_id = ?""", Integer.class, otherPhysio.getId(), started))
                .isEqualTo(1);
        changeStatus(reception, started, "ATTENDED").andExpect(status().isForbidden())
                .andExpect(jsonPath("$.detail").value("La asistencia la registra el fisioterapeuta de la cita."));
        changeStatus(physio, future, "CANCELLED").andExpect(status().isForbidden())
                .andExpect(jsonPath("$.detail").value("Solo la recepción puede cancelar una cita."));
        changeStatus(reception, future, "SCHEDULED").andExpect(status().isUnprocessableContent())
                .andExpect(jsonPath("$.detail").value("Transición de estado no permitida."));

        changeStatus(physio, started, "ATTENDED").andExpect(status().isOk())
                .andExpect(jsonPath("$.status").value("ATTENDED"));
        changeStatus(physio, started, "NO_SHOW").andExpect(status().isUnprocessableContent())
                .andExpect(jsonPath("$.detail").value("La asistencia solo se registra en una cita agendada."));
        changeStatus(reception, started, "CANCELLED").andExpect(status().isUnprocessableContent())
                .andExpect(jsonPath("$.detail").value("Solo se puede cancelar una cita agendada."));

        changeStatus(reception, future, "CANCELLED").andExpect(status().isOk())
                .andExpect(jsonPath("$.status").value("CANCELLED"));
        assertThat(audits(future, "STATUS_CHANGE")).isEqualTo(1);
        assertThat(audits(started, "STATUS_CHANGE")).isEqualTo(1);
        // A cancelled appointment frees its slot and leaves the agenda
        perform(reception, agenda(monday, staff))
                .andExpect(jsonPath("$.appointments.length()").value(0))
                .andExpect(jsonPath("$.freeSlots[?(@.date == '%s')].start".formatted(monday)).value(hasItem("08:00")));
    }

    @Test
    void myAgendaShowsTheWeekOfTheAuthenticatedPhysiotherapist() throws Exception {
        Long withRecord = TestPatients.insert(jdbc, "Con", "Historial");
        TestTreatments.insertRecord(jdbc, withRecord);
        book(patient, staff, monday, "08:00", "INITIAL_ASSESSMENT").andExpect(status().isCreated());
        book(withRecord, staff, wednesday, "14:00", "FOLLOW_UP").andExpect(status().isCreated());
        book(TestPatients.insert(jdbc, "De", "Otro"), otherStaff, monday, "08:00", "FOLLOW_UP")
                .andExpect(status().isCreated());

        perform(physio, get("/api/physio/appointments").param("weekStart", monday.toString()))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.staffId").value(staff))
                .andExpect(jsonPath("$.appointments.length()").value(2))
                .andExpect(jsonPath("$.appointments[0].date").value(monday.toString()))
                .andExpect(jsonPath("$.appointments[0].patientId").value(patient))
                .andExpect(jsonPath("$.appointments[0].hasClinicalRecord").value(false))
                .andExpect(jsonPath("$.appointments[0].canRecordAttendance").value(false))
                .andExpect(jsonPath("$.appointments[1].hasClinicalRecord").value(true));

        insertAppointment(patient, staff, pastMonday, "09:00", "SCHEDULED");
        perform(physio, get("/api/physio/appointments").param("weekStart", pastMonday.toString()))
                .andExpect(jsonPath("$.appointments.length()").value(1))
                .andExpect(jsonPath("$.appointments[0].canRecordAttendance").value(true));

        User withoutRecord = createUser(Role.PHYSIOTHERAPIST, "Sin Registro");
        perform(withoutRecord, get("/api/physio/appointments")).andExpect(status().isNotFound())
                .andExpect(jsonPath("$.detail").value("Su cuenta no tiene un registro del personal."));
    }

    @Test
    void thePortalShowsOnlyTheUpcomingAppointmentsOfItsOwnPatient() throws Exception {
        User account = createUser(Role.PATIENT, "Rosa Portal");
        jdbc.update("UPDATE patients SET portal_user_id = ? WHERE id = ?", account.getId(), patient);
        book(patient, staff, wednesday, "14:45", "FOLLOW_UP").andExpect(status().isCreated());
        book(patient, staff, monday, "08:00", "INITIAL_ASSESSMENT").andExpect(status().isCreated());
        Long cancelled = idOf(book(patient, staff, monday, "10:15", "FOLLOW_UP").andExpect(status().isCreated()));
        changeStatus(reception, cancelled, "CANCELLED").andExpect(status().isOk());
        insertAppointment(patient, staff, pastMonday, "08:00", "ATTENDED");
        book(TestPatients.insert(jdbc, "Otro", "Paciente"), staff, monday, "08:45", "FOLLOW_UP")
                .andExpect(status().isCreated());

        String body = perform(account, get("/api/portal/appointments"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.length()").value(2))
                .andExpect(jsonPath("$[0].date").value(monday.toString()))
                .andExpect(jsonPath("$[0].start").value("08:00"))
                .andExpect(jsonPath("$[0].type").value("INITIAL_ASSESSMENT"))
                .andExpect(jsonPath("$[1].date").value(wednesday.toString()))
                .andExpect(jsonPath("$[0].physiotherapistName").value(org.hamcrest.Matchers.startsWith("Ana Agenda")))
                .andReturn().getResponse().getContentAsString();
        Map<String, Object> first = JsonPath.read(body, "$[0]");
        assertThat(first).containsOnlyKeys("date", "start", "end", "type", "physiotherapistName");

        User unlinked = createUser(Role.PATIENT, "Sin Paciente");
        perform(unlinked, get("/api/portal/appointments")).andExpect(status().isNotFound());
        perform(reception, get("/api/portal/appointments")).andExpect(status().isForbidden());
    }

    @Test
    void aScheduleChangeCannotLeaveAppointmentsOutsideItsSlots() throws Exception {
        User director = createUser(Role.OPERATIONS_DIRECTOR, "Dirección Agenda");
        book(patient, staff, monday, "08:00", "FOLLOW_UP").andExpect(status().isCreated());
        // A scheduled appointment that already ended does not block anything
        insertAppointment(patient, staff, pastMonday, "10:00", "SCHEDULED");

        perform(director, put("/api/staff/{id}/schedule", staff).contentType(MediaType.APPLICATION_JSON)
                .content("{\"slots\":[{\"day\":\"WEDNESDAY\",\"start\":\"14:00\",\"end\":\"18:00\"}]}"))
                .andExpect(status().isUnprocessableContent())
                .andExpect(jsonPath("$.detail")
                        .value("Hay 1 cita agendada fuera del nuevo horario. Reprográmela antes de cambiarlo."));
        perform(director, put("/api/staff/{id}/schedule", staff).contentType(MediaType.APPLICATION_JSON)
                .content("{\"slots\":[{\"day\":\"MONDAY\",\"start\":\"07:30\",\"end\":\"09:00\"}]}"))
                .andExpect(status().isOk());
    }

    @Test
    void theBoardCountsTheAppointmentsOfTheCurrentWeekWithoutTheCancelledOnes() throws Exception {
        User director = createUser(Role.OPERATIONS_DIRECTOR, "Dirección Tablero");
        LocalDate weekStart = today.getDayOfWeek() == DayOfWeek.SUNDAY ? today.plusDays(1)
                : today.with(TemporalAdjusters.previousOrSame(DayOfWeek.MONDAY));
        insertAppointment(patient, staff, weekStart, "08:00", "SCHEDULED");
        insertAppointment(TestPatients.insert(jdbc, "Dos", "Tablero"), staff, weekStart, "09:00", "NO_SHOW");
        insertAppointment(TestPatients.insert(jdbc, "Tres", "Tablero"), staff, weekStart.plusDays(5), "08:00",
                "CANCELLED");
        insertAppointment(TestPatients.insert(jdbc, "Cuatro", "Tablero"), staff, weekStart.plusWeeks(1), "08:00",
                "SCHEDULED");

        perform(director, get("/api/operations/schedules"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.weekStart").value(weekStart.toString()))
                .andExpect(jsonPath("$.physiotherapists[?(@.staffId == %d)].weekAppointments".formatted(staff))
                        .value(contains(2)))
                .andExpect(jsonPath("$.physiotherapists[?(@.staffId == %d)].weekAppointments".formatted(otherStaff))
                        .value(contains(0)));
    }

    @Test
    void theAgendaIsOnlyForTheReception() throws Exception {
        User director = createUser(Role.OPERATIONS_DIRECTOR, "Dirección Sin Agenda");
        perform(physio, agenda(monday, null)).andExpect(status().isForbidden());
        perform(director, agenda(monday, null)).andExpect(status().isForbidden());
        perform(physio, post("/api/appointments").contentType(MediaType.APPLICATION_JSON).content("{}"))
                .andExpect(status().isForbidden());
        perform(reception, get("/api/physio/appointments")).andExpect(status().isForbidden());
        perform(reception, agenda(monday, 999_999_999L)).andExpect(status().isNotFound());
        // An inactive physiotherapist is not offered
        jdbc.update("UPDATE users SET active = false WHERE id = ?", otherPhysio.getId());
        perform(reception, agenda(monday, null))
                .andExpect(jsonPath("$.physiotherapists[*].staffId").value(not(hasItem(otherStaff.intValue()))));
    }

    private ResultActions book(Long patientId, Long staffId, LocalDate date, String start, String type)
            throws Exception {
        return perform(reception, post("/api/appointments").contentType(MediaType.APPLICATION_JSON).content("""
                {"patientId":%d,"staffId":%d,"date":"%s","start":"%s","type":"%s"}"""
                .formatted(patientId, staffId, date, start, type)));
    }

    private ResultActions reschedule(Long id, Long staffId, LocalDate date, String start, String type)
            throws Exception {
        return perform(reception, put("/api/appointments/{id}", id).contentType(MediaType.APPLICATION_JSON)
                .content("{\"staffId\":%d,\"date\":\"%s\",\"start\":\"%s\",\"type\":\"%s\"}"
                        .formatted(staffId, date, start, type)));
    }

    private ResultActions changeStatus(User user, Long id, String newStatus) throws Exception {
        return perform(user, patch("/api/appointments/{id}/status", id).contentType(MediaType.APPLICATION_JSON)
                .content("{\"status\":\"%s\"}".formatted(newStatus)));
    }

    private static MockHttpServletRequestBuilder agenda(LocalDate weekStart, Long staffId) {
        MockHttpServletRequestBuilder request = get("/api/appointments/agenda").param("weekStart",
                weekStart.toString());
        return staffId == null ? request : request.param("staffId", staffId.toString());
    }

    private Long insertAppointment(Long patientId, Long staffId, LocalDate date, String start, String status) {
        return jdbc.queryForObject("""
                INSERT INTO appointments (patient_id, staff_record_id, appointment_date, start_time, end_time,
                                          appointment_type, status)
                VALUES (?, ?, ?, CAST(? AS time), CAST(? AS time) + interval '45 minutes', 'FOLLOW_UP', ?)
                RETURNING id""", Long.class, patientId, staffId, date, start, start, status);
    }

    private int audits(Long appointmentId, String action) {
        return jdbc.queryForObject("""
                SELECT count(*) FROM audit_logs WHERE entity_type = 'Appointment' AND entity_id = ? AND action = ?""",
                Integer.class, appointmentId, action);
    }

    private static Long idOf(ResultActions result) throws Exception {
        return ((Number) JsonPath.read(result.andReturn().getResponse().getContentAsString(), "$.id")).longValue();
    }

    private ResultActions perform(User user, MockHttpServletRequestBuilder request) throws Exception {
        return mockMvc.perform(request.header(HttpHeaders.AUTHORIZATION,
                "Bearer " + tokenService.issue(user, Instant.now()).token()));
    }

    private User createUser(Role role, String fullName) {
        return userRepository.save(User.create("agenda-" + UUID.randomUUID() + "@rehabelite.test",
                "not-a-real-hash", fullName, role, null, Instant.now()));
    }

}
