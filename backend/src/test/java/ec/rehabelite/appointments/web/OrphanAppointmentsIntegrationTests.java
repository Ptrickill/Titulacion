package ec.rehabelite.appointments.web;

import static org.assertj.core.api.Assertions.assertThat;
import static org.hamcrest.Matchers.contains;
import static org.hamcrest.Matchers.containsInAnyOrder;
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
import ec.rehabelite.TestUnique;
import ec.rehabelite.appointments.RecordingAppointmentLifecycle;
import ec.rehabelite.appointments.RescheduledAppointment;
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
import java.util.ArrayList;
import java.util.List;
import java.util.UUID;
import java.util.concurrent.Callable;
import java.util.concurrent.CountDownLatch;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import java.util.concurrent.Future;
import java.util.concurrent.TimeUnit;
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
 * TEC-17: the future scheduled appointments of a deactivated physiotherapist, of a patient whose DATA_PROCESSING
 * consent is revoked and of a patient whose erasure is accepted are cancelled in the same transaction, with the reason
 * of the system; appointments that already started, attended and of other people are kept. Also the notice before
 * (the count), "Canceladas por el sistema" in the agenda, the extension point and the races with a booking.
 */
@AutoConfigureMockMvc
class OrphanAppointmentsIntegrationTests extends AbstractIntegrationTest {

    @Autowired
    private MockMvc mockMvc;

    @Autowired
    private UserRepository userRepository;

    @Autowired
    private JwtTokenService tokenService;

    @Autowired
    private JdbcTemplate jdbc;

    @Autowired
    private RecordingAppointmentLifecycle lifecycle;

    private User reception;
    private User director;
    private User physio;
    private Long staff;
    private Long otherStaff;
    private LocalDate monday;
    private LocalDate pastMonday;

    @BeforeEach
    void setUp() {
        reception = createUser(Role.ADMINISTRATOR, "Recepción Huérfanas");
        director = createUser(Role.OPERATIONS_DIRECTOR, "Dirección Huérfanas");
        physio = createUser(Role.PHYSIOTHERAPIST, "Ana Huérfanas");
        User otherPhysio = createUser(Role.PHYSIOTHERAPIST, "Bruno Huérfanas");
        String suffix = TestUnique.letters(8);
        staff = TestStaff.insertRecord(jdbc, physio.getId(), "Ana", "Huérfanas " + suffix);
        otherStaff = TestStaff.insertRecord(jdbc, otherPhysio.getId(), "Bruno", "Huérfanas " + suffix);
        TestStaff.insertSlots(jdbc, staff, "1 08:00 12:00", "3 08:00 12:00");
        TestStaff.insertSlots(jdbc, otherStaff, "1 08:00 12:00");
        LocalDate today = ClinicCalendar.today(Clock.systemUTC());
        monday = today.with(TemporalAdjusters.next(DayOfWeek.MONDAY)).plusWeeks(1);
        pastMonday = today.with(TemporalAdjusters.previous(DayOfWeek.MONDAY)).minusWeeks(1);
    }

    @Test
    void deactivatingAPhysiotherapistCancelsItsAppointmentsThatHaveNotStarted() throws Exception {
        Long first = book(TestPatients.insert(jdbc, "Rosa", "Huérfana"), staff, monday, "08:00");
        Long second = book(TestPatients.insert(jdbc, "Luis", "Huérfano"), staff, monday.plusDays(2), "09:30");
        Long started = insertAppointment(TestPatients.insert(jdbc, "Pasada", "Agendada"), staff, pastMonday,
                "08:00", "SCHEDULED");
        Long attended = insertAppointment(TestPatients.insert(jdbc, "Pasada", "Atendida"), staff, pastMonday,
                "09:00", "ATTENDED");
        Long ofAnother = book(TestPatients.insert(jdbc, "Otro", "Fisioterapeuta"), otherStaff, monday, "08:00");

        perform(director, preview("staffId", staff)).andExpect(status().isOk())
                .andExpect(jsonPath("$.count").value(2));
        perform(reception, preview("staffId", staff)).andExpect(status().isForbidden())
                .andExpect(jsonPath("$.detail").value("La recepción solo consulta las citas de los pacientes."));

        perform(director, patch("/api/users/{id}/status", physio.getId()).contentType(MediaType.APPLICATION_JSON)
                .content("{\"active\":false}")).andExpect(status().isOk());

        assertCancelled(first, "PHYSIOTHERAPIST_INACTIVE");
        assertCancelled(second, "PHYSIOTHERAPIST_INACTIVE");
        assertThat(statusOf(started)).isEqualTo("SCHEDULED");
        assertThat(statusOf(attended)).isEqualTo("ATTENDED");
        assertThat(statusOf(ofAnother)).isEqualTo("SCHEDULED");
        assertThat(reasonOf(ofAnother)).isNull();
        // Audited as STATUS_CHANGE Appointment, by the director who deactivated the account
        assertThat(statusChangesBy(director, first, second)).isEqualTo(2);
        assertThat(lifecycle.cancelled()).contains(first, second).doesNotContain(started, ofAnother);
        perform(director, preview("staffId", staff)).andExpect(jsonPath("$.count").value(0));

        // "Canceladas por el sistema": only on request, also of a physiotherapist no longer active
        perform(reception, agenda(monday)).andExpect(jsonPath("$.systemCancelled.length()").value(0));
        perform(reception, agenda(monday).param("includeSystemCancelled", "true"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.systemCancelled[?(@.staffId == %d)].id".formatted(staff))
                        .value(containsInAnyOrder(first.intValue(), second.intValue())))
                .andExpect(jsonPath("$.systemCancelled[?(@.id == %d)].cancellationReason".formatted(first))
                        .value(contains("PHYSIOTHERAPIST_INACTIVE")))
                .andExpect(jsonPath("$.systemCancelled[?(@.id == %d)].physiotherapistName".formatted(first))
                        .value(contains(org.hamcrest.Matchers.startsWith("Ana Huérfanas"))))
                .andExpect(jsonPath("$.systemCancelled[?(@.id == %d)].patientName".formatted(first))
                        .value(contains(org.hamcrest.Matchers.startsWith("Rosa Huérfana"))))
                .andExpect(jsonPath("$.appointments[?(@.id == %d)]".formatted(first)).isEmpty());

        // Reactivating the account restores nothing
        perform(director, patch("/api/users/{id}/status", physio.getId()).contentType(MediaType.APPLICATION_JSON)
                .content("{\"active\":true}")).andExpect(status().isOk());
        assertThat(statusOf(first)).isEqualTo("CANCELLED");
    }

    @Test
    void revokingTheDataProcessingConsentCancelsThePatientsAppointmentsWithAnyPhysiotherapist() throws Exception {
        // MEJ-16: the patient revokes it in its portal
        Long patient = TestPatients.insert(jdbc, "Marta", "Revocada");
        User account = createUser(Role.PATIENT, "Marta Revocada");
        jdbc.update("UPDATE patients SET portal_user_id = ? WHERE id = ?", account.getId(), patient);
        Long first = book(patient, staff, monday, "08:00");
        Long second = book(patient, otherStaff, monday, "10:15");
        Long started = insertAppointment(patient, staff, pastMonday, "10:00", "SCHEDULED");
        Long ofAnother = book(TestPatients.insert(jdbc, "Otro", "Paciente"), staff, monday, "09:30");

        perform(reception, preview("patientId", patient)).andExpect(status().isOk())
                .andExpect(jsonPath("$.count").value(2));

        perform(account, post("/api/portal/consents/DATA_PROCESSING/revocation")).andExpect(status().isOk());

        assertCancelled(first, "CONSENT_REVOKED");
        assertCancelled(second, "CONSENT_REVOKED");
        assertThat(statusOf(started)).isEqualTo("SCHEDULED");
        assertThat(statusOf(ofAnother)).isEqualTo("SCHEDULED");
        assertThat(statusChangesBy(account, first, second)).isEqualTo(2);
        // A revoked consent blocks new bookings (adjustment B)
        perform(reception, bookRequest(patient, staff, monday, "11:15"))
                .andExpect(status().isUnprocessableContent())
                .andExpect(jsonPath("$.detail").value("El paciente revocó el consentimiento para el tratamiento de "
                        + "sus datos: no se le pueden agendar citas."));
        // Revoking EMAIL_COMMUNICATIONS cancels nothing
        Long other = TestPatients.insert(jdbc, "Correo", "Revocado");
        TestPatients.grantConsent(jdbc, other, "EMAIL_COMMUNICATIONS");
        TestPatients.clearEmail(jdbc, other);
        Long kept = book(other, otherStaff, monday, "08:00");
        perform(reception, revocation(other, "EMAIL_COMMUNICATIONS")).andExpect(status().isOk());
        assertThat(statusOf(kept)).isEqualTo("SCHEDULED");
    }

    @Test
    void aPatientWithAPendingConsentIsBookedButABlockedOneIsNot() throws Exception {
        // Adjustment B: a pending consent blocks care, not the agenda
        Long pending = TestPatients.insertWithoutConsent(jdbc, "Pendiente", "Agendable");
        Long appointment = book(pending, staff, monday, "08:00");
        perform(reception, put("/api/appointments/{id}", appointment).contentType(MediaType.APPLICATION_JSON)
                .content("{\"staffId\":%d,\"date\":\"%s\",\"start\":\"09:30\",\"type\":\"FOLLOW_UP\"}"
                        .formatted(staff, monday)))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.consentPending").value(true));
        perform(reception, agenda(monday))
                .andExpect(jsonPath("$.appointments[?(@.id == %d)].consentPending".formatted(appointment))
                        .value(true));
        perform(physio, get("/api/physio/appointments").param("weekStart", monday.toString()))
                .andExpect(jsonPath("$.appointments[?(@.id == %d)].consentPending".formatted(appointment))
                        .value(true));

        Long blocked = TestPatients.insert(jdbc, "Bloqueada", "Sin Agenda");
        jdbc.update("UPDATE patients SET blocked_at = now() WHERE id = ?", blocked);
        perform(reception, bookRequest(blocked, staff, monday, "10:15"))
                .andExpect(status().isUnprocessableContent())
                .andExpect(jsonPath("$.detail").value("Los datos del paciente están bloqueados por una solicitud de "
                        + "eliminación."));
    }

    @Test
    void acceptingAnErasureCancelsThePatientsAppointmentsAsBlocked() throws Exception {
        Long patient = TestPatients.insert(jdbc, "Teresa", "Eliminada");
        Long first = book(patient, staff, monday, "08:00");
        Long second = book(patient, otherStaff, monday, "10:15");
        String body = perform(reception, post("/api/patients/{id}/data-requests", patient)
                .contentType(MediaType.APPLICATION_JSON)
                .content("{\"type\":\"ERASURE\",\"receivedOn\":\"%s\"}"
                        .formatted(ClinicCalendar.today(Clock.systemUTC()))))
                .andExpect(status().isCreated()).andReturn().getResponse().getContentAsString();
        Long request = ((Number) JsonPath.read(body, "$.id")).longValue();

        perform(director, preview("patientId", patient)).andExpect(jsonPath("$.count").value(2));
        perform(director, post("/api/data-requests/erasures/{id}/acceptance", request)
                .contentType(MediaType.APPLICATION_JSON)
                .content("{\"identificationNumber\":\"%s\",\"response\":\"Solicitud atendida.\"}"
                        .formatted(TestPatients.nationalIdOf(jdbc, patient))))
                .andExpect(status().isOk());

        // The reason is the erasure, although the erasure also revokes the consents
        assertCancelled(first, "PATIENT_BLOCKED");
        assertCancelled(second, "PATIENT_BLOCKED");
        assertThat(statusChangesBy(director, first, second)).isEqualTo(2);
    }

    @Test
    void theReceptionsCancellationKeepsNoReasonAndEveryChangeReachesTheExtensions() throws Exception {
        Long patient = TestPatients.insert(jdbc, "Elsa", "Extensiones");
        Long cancelled = book(patient, staff, monday, "08:00");
        Long moved = book(TestPatients.insert(jdbc, "Mario", "Movido"), staff, monday, "09:30");

        perform(reception, patch("/api/appointments/{id}/status", cancelled).contentType(MediaType.APPLICATION_JSON)
                .content("{\"status\":\"CANCELLED\"}")).andExpect(status().isOk())
                .andExpect(jsonPath("$.cancellationReason").doesNotExist());
        assertThat(reasonOf(cancelled)).isNull();
        assertThat(lifecycle.cancelled()).contains(cancelled);

        perform(reception, put("/api/appointments/{id}", moved).contentType(MediaType.APPLICATION_JSON)
                .content("{\"staffId\":%d,\"date\":\"%s\",\"start\":\"10:15\",\"type\":\"FOLLOW_UP\"}"
                        .formatted(otherStaff, monday)))
                .andExpect(status().isOk());
        RescheduledAppointment change = lifecycle.rescheduled().stream()
                .filter(candidate -> candidate.appointmentId().equals(moved)).findFirst().orElseThrow();
        assertThat(change.previousStaffId()).isEqualTo(staff);
        assertThat(change.staffId()).isEqualTo(otherStaff);
        assertThat(change.previousStart()).hasToString("09:30");
        assertThat(change.start()).hasToString("10:15");
        assertThat(change.changedStaff()).isTrue();
        // A manual cancellation is not shown as cancelled by the system
        perform(reception, agenda(monday).param("includeSystemCancelled", "true"))
                .andExpect(jsonPath("$.systemCancelled[?(@.id == %d)]".formatted(cancelled)).isEmpty());
    }

    @Test
    void thePreviewNeedsExactlyOnePersonAndIsNotForThePhysiotherapist() throws Exception {
        perform(director, get("/api/appointments/cancellation-preview")).andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.detail").value("Indique un fisioterapeuta o un paciente, no ambos."));
        perform(director, preview("staffId", staff).param("patientId", "1")).andExpect(status().isBadRequest());
        perform(physio, preview("patientId", 1L)).andExpect(status().isForbidden());
        assertThat(jdbc.queryForObject("""
                SELECT count(*) FROM audit_logs WHERE action = 'READ' AND entity_type = 'Appointment'""",
                Integer.class)).isZero();
    }

    @Test
    void aBookingAtTheSameTimeAsTheDeactivationNeverLeavesAnOrphanAppointment() throws Exception {
        for (int round = 0; round < 4; round++) {
            User target = createUser(Role.PHYSIOTHERAPIST, "Carrera " + round);
            Long targetStaff = TestStaff.insertRecord(jdbc, target.getId(), "Carrera",
                    "Fisioterapeuta " + TestUnique.letters(8));
            TestStaff.insertSlots(jdbc, targetStaff, "1 08:00 12:00");
            Long patient = TestPatients.insert(jdbc, "Carrera", "Paciente " + round);

            List<Integer> statuses = runTogether(List.of(
                    () -> perform(reception, bookRequest(patient, targetStaff, monday, "09:00"))
                            .andReturn().getResponse().getStatus(),
                    () -> perform(director, patch("/api/users/{id}/status", target.getId())
                            .contentType(MediaType.APPLICATION_JSON).content("{\"active\":false}"))
                            .andReturn().getResponse().getStatus()));

            assertThat(statuses.get(0)).isIn(201, 422);
            assertThat(statuses.get(1)).isEqualTo(200);
            assertThat(jdbc.queryForObject("""
                    SELECT count(*) FROM appointments WHERE staff_record_id = ? AND status = 'SCHEDULED'""",
                    Integer.class, targetStaff)).isZero();
        }
    }

    @Test
    void aBookingAtTheSameTimeAsTheRevocationNeverLeavesAnOrphanAppointment() throws Exception {
        for (int round = 0; round < 4; round++) {
            Long patient = TestPatients.insert(jdbc, "Carrera", "Revocación " + round);
            // MEJ-16: the reception records the revocation of a patient without email
            TestPatients.clearEmail(jdbc, patient);
            String start = List.of("08:00", "08:45", "09:30", "10:15").get(round);

            List<Integer> statuses = runTogether(List.of(
                    () -> perform(reception, bookRequest(patient, staff, monday.plusDays(2), start))
                            .andReturn().getResponse().getStatus(),
                    () -> perform(reception, revocation(patient, "DATA_PROCESSING"))
                            .andReturn().getResponse().getStatus()));

            assertThat(statuses.get(0)).isIn(201, 422);
            assertThat(statuses.get(1)).isEqualTo(200);
            assertThat(jdbc.queryForObject("""
                    SELECT count(*) FROM appointments WHERE patient_id = ? AND status = 'SCHEDULED'""",
                    Integer.class, patient)).isZero();
        }
    }

    private void assertCancelled(Long id, String reason) {
        assertThat(statusOf(id)).isEqualTo("CANCELLED");
        assertThat(reasonOf(id)).isEqualTo(reason);
    }

    private String statusOf(Long id) {
        return jdbc.queryForObject("SELECT status FROM appointments WHERE id = ?", String.class, id);
    }

    private String reasonOf(Long id) {
        return jdbc.queryForObject("SELECT cancellation_reason FROM appointments WHERE id = ?", String.class, id);
    }

    private int statusChangesBy(User user, Long... ids) {
        return jdbc.queryForObject("""
                SELECT count(*) FROM audit_logs WHERE entity_type = 'Appointment' AND action = 'STATUS_CHANGE'
                AND user_id = ? AND entity_id = ANY(?)""", Integer.class, user.getId(), ids);
    }

    private Long book(Long patientId, Long staffId, LocalDate date, String start) throws Exception {
        String body = perform(reception, bookRequest(patientId, staffId, date, start))
                .andExpect(status().isCreated()).andReturn().getResponse().getContentAsString();
        return ((Number) JsonPath.read(body, "$.id")).longValue();
    }

    private static MockHttpServletRequestBuilder bookRequest(Long patientId, Long staffId, LocalDate date,
            String start) {
        return post("/api/appointments").contentType(MediaType.APPLICATION_JSON).content("""
                {"patientId":%d,"staffId":%d,"date":"%s","start":"%s","type":"FOLLOW_UP"}"""
                .formatted(patientId, staffId, date, start));
    }

    /** MEJ-16: the revocation the reception records for a patient without email, with its reason. */
    private static MockHttpServletRequestBuilder revocation(Long patientId, String type) {
        return post("/api/patients/{id}/consents/{type}/revocation", patientId, type)
                .contentType(MediaType.APPLICATION_JSON)
                .content("{\"reason\":\"El paciente lo pidió por escrito en recepción.\"}");
    }

    private static MockHttpServletRequestBuilder preview(String parameter, Long id) {
        return get("/api/appointments/cancellation-preview").param(parameter, id.toString());
    }

    private static MockHttpServletRequestBuilder agenda(LocalDate weekStart) {
        return get("/api/appointments/agenda").param("weekStart", weekStart.toString());
    }

    private Long insertAppointment(Long patientId, Long staffId, LocalDate date, String start, String status) {
        return jdbc.queryForObject("""
                INSERT INTO appointments (patient_id, staff_record_id, appointment_date, start_time, end_time,
                                          appointment_type, status)
                VALUES (?, ?, ?, CAST(? AS time), CAST(? AS time) + interval '45 minutes', 'FOLLOW_UP', ?)
                RETURNING id""", Long.class, patientId, staffId, date, start, start, status);
    }

    private List<Integer> runTogether(List<Callable<Integer>> requests) throws Exception {
        CountDownLatch start = new CountDownLatch(1);
        ExecutorService pool = Executors.newFixedThreadPool(requests.size());
        try {
            List<Future<Integer>> futures = new ArrayList<>();
            for (Callable<Integer> request : requests) {
                futures.add(pool.submit(() -> {
                    start.await();
                    return request.call();
                }));
            }
            start.countDown();
            List<Integer> statuses = new ArrayList<>();
            for (Future<Integer> future : futures) {
                statuses.add(future.get(30, TimeUnit.SECONDS));
            }
            return statuses;
        } finally {
            pool.shutdownNow();
        }
    }

    private ResultActions perform(User user, MockHttpServletRequestBuilder request) throws Exception {
        return mockMvc.perform(request.header(HttpHeaders.AUTHORIZATION,
                "Bearer " + tokenService.issue(user, Instant.now()).token()));
    }

    private User createUser(Role role, String fullName) {
        return userRepository.save(User.create("huerfanas-" + UUID.randomUUID() + "@rehabelite.test",
                "not-a-real-hash", fullName, role, null, Instant.now()));
    }

}
