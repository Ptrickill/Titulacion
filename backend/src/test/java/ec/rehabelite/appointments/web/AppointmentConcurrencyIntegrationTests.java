package ec.rehabelite.appointments.web;

import static org.assertj.core.api.Assertions.assertThat;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;

import ec.rehabelite.AbstractIntegrationTest;
import ec.rehabelite.TestPatients;
import ec.rehabelite.TestStaff;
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
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.webmvc.test.autoconfigure.AutoConfigureMockMvc;
import org.springframework.http.HttpHeaders;
import org.springframework.http.MediaType;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.test.web.servlet.MockMvc;

/**
 * MEJ-07: simultaneous bookings. The physiotherapist's staff record is locked while booking, so of several requests
 * for the same slot exactly one succeeds and the others get 409; the same patient booked at the same time with two
 * physiotherapists (two different locks) is stopped by the patient's EXCLUDE constraint, answered as the 422 of the
 * rule it backs.
 */
@AutoConfigureMockMvc
class AppointmentConcurrencyIntegrationTests extends AbstractIntegrationTest {

    private static final int REQUESTS = 6;

    @Autowired
    private MockMvc mockMvc;

    @Autowired
    private UserRepository userRepository;

    @Autowired
    private JwtTokenService tokenService;

    @Autowired
    private JdbcTemplate jdbc;

    @Test
    void ofSimultaneousBookingsOfTheSameSlotExactlyOneSucceeds() throws Exception {
        String token = receptionToken();
        Long staff = physiotherapistWithMondayMorning();
        LocalDate monday = futureMonday();
        List<Callable<Integer>> requests = new ArrayList<>();
        for (int i = 0; i < REQUESTS; i++) {
            Long patient = TestPatients.insert(jdbc, "Paciente", "Simultáneo " + i);
            requests.add(() -> book(token, patient, staff, monday));
        }

        List<Integer> statuses = runTogether(requests);

        assertThat(statuses).filteredOn(code -> code == 201).hasSize(1);
        assertThat(statuses).filteredOn(code -> code == 409).hasSize(REQUESTS - 1);
        assertThat(jdbc.queryForObject("SELECT count(*) FROM appointments WHERE staff_record_id = ?", Integer.class,
                staff)).isEqualTo(1);
        assertThat(jdbc.queryForObject("""
                SELECT count(*) FROM audit_logs a JOIN appointments p ON p.id = a.entity_id
                WHERE a.entity_type = 'Appointment' AND a.action = 'CREATE' AND p.staff_record_id = ?""",
                Integer.class, staff)).isEqualTo(1);
    }

    @Test
    void theSamePatientBookedAtTheSameTimeWithTwoPhysiotherapistsGetsOnlyOne() throws Exception {
        String token = receptionToken();
        Long first = physiotherapistWithMondayMorning();
        Long second = physiotherapistWithMondayMorning();
        LocalDate monday = futureMonday();
        Long patient = TestPatients.insert(jdbc, "Paciente", "En Dos Lugares");

        List<Integer> statuses = runTogether(List.of(() -> book(token, patient, first, monday),
                () -> book(token, patient, second, monday)));

        assertThat(statuses).containsExactlyInAnyOrder(201, 422);
        assertThat(jdbc.queryForObject("SELECT count(*) FROM appointments WHERE patient_id = ?", Integer.class,
                patient)).isEqualTo(1);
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

    private int book(String token, Long patient, Long staff, LocalDate monday) throws Exception {
        return mockMvc.perform(post("/api/appointments").header(HttpHeaders.AUTHORIZATION, "Bearer " + token)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("""
                                {"patientId":%d,"staffId":%d,"date":"%s","start":"09:00","type":"FOLLOW_UP"}"""
                                .formatted(patient, staff, monday)))
                .andReturn().getResponse().getStatus();
    }

    private Long physiotherapistWithMondayMorning() {
        Long staff = TestStaff.insertPhysiotherapist(jdbc);
        TestStaff.insertSlots(jdbc, staff, "1 08:00 12:00");
        return staff;
    }

    private static LocalDate futureMonday() {
        return ClinicCalendar.today(Clock.systemUTC()).with(TemporalAdjusters.next(DayOfWeek.MONDAY)).plusWeeks(2);
    }

    private String receptionToken() {
        User reception = userRepository.save(User.create("agenda-concurrencia-" + UUID.randomUUID()
                + "@rehabelite.test", "not-a-real-hash", "Recepción", Role.ADMINISTRATOR, null, Instant.now()));
        return tokenService.issue(reception, Instant.now()).token();
    }

}
