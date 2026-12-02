package ec.rehabelite.appointments.web;

import static org.assertj.core.api.Assertions.assertThat;
import static org.hamcrest.Matchers.empty;
import static org.hamcrest.Matchers.nullValue;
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
import java.util.List;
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
 * MEJ-13 (D89–D93): booking an initial assessment assigns its physiotherapist to the patient, who appears in "Mis
 * Pacientes" ("Asignados a mí") as "Pendiente de valoración"; rescheduling it with another physiotherapist moves the
 * assignment, cancelling it passes it to the next initial assessment or removes it, and opening the treatment hands it
 * over to the responsible. The reception's registry shows the specialist's name, never clinical data.
 */
@AutoConfigureMockMvc
class AssignedSpecialistIntegrationTests extends AbstractIntegrationTest {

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
    private String lastName;
    private LocalDate monday;

    @BeforeEach
    void setUp() {
        String suffix = TestUnique.letters(8);
        reception = createUser(Role.ADMINISTRATOR, "Recepción Asignación");
        physio = createUser(Role.PHYSIOTHERAPIST, "Ana Asigna " + suffix);
        otherPhysio = createUser(Role.PHYSIOTHERAPIST, "Bruno Asigna " + suffix);
        staff = TestStaff.insertRecord(jdbc, physio.getId(), "Ana", "Asigna " + suffix);
        otherStaff = TestStaff.insertRecord(jdbc, otherPhysio.getId(), "Bruno", "Asigna " + suffix);
        TestStaff.insertSlots(jdbc, staff, "1 08:00 12:00", "3 08:00 12:00");
        TestStaff.insertSlots(jdbc, otherStaff, "1 08:00 12:00");
        lastName = "Asignada " + suffix;
        patient = TestPatients.insert(jdbc, "Rosa", lastName);
        LocalDate today = ClinicCalendar.today(Clock.systemUTC());
        monday = today.with(TemporalAdjusters.next(DayOfWeek.MONDAY)).plusWeeks(1);
    }

    @Test
    void anInitialAssessmentAssignsItsPhysiotherapistUntilTheTreatmentIsOpened() throws Exception {
        // A follow-up assigns nobody
        book(patient, staff, monday.plusDays(2), "08:00", "FOLLOW_UP").andExpect(status().isCreated());
        assertThat(assignment()).isNull();

        Long appointment = idOf(book(patient, staff, monday, "08:00", "INITIAL_ASSESSMENT")
                .andExpect(status().isCreated()));
        assertThat(assignment()).containsEntry("staff_record_id", staff).containsEntry("physiotherapist_id",
                physio.getId()).containsEntry("appointment_id", appointment);

        // "Mis Pacientes": the patient is the physiotherapist's, pending its assessment; not the other one's
        perform(physio, get("/api/physio/patients").param("assignedToMe", "true").param("q", lastName))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.totalElements").value(1))
                .andExpect(jsonPath("$.content[0].id").value(patient))
                .andExpect(jsonPath("$.content[0].pendingAssessment").value(true))
                .andExpect(jsonPath("$.content[0].assignedSpecialistName").value(physio.getFullName()))
                .andExpect(jsonPath("$.content[0].clinicalRecordId").value(nullValue()));
        perform(otherPhysio, get("/api/physio/patients").param("assignedToMe", "true").param("q", lastName))
                .andExpect(jsonPath("$.totalElements").value(0));
        // "Todos" still lists every patient (HU-07)
        perform(otherPhysio, get("/api/physio/patients").param("q", lastName))
                .andExpect(jsonPath("$.content[0].pendingAssessment").value(true));
        assertThat(registrySpecialist()).isEqualTo(physio.getFullName());

        // Rescheduled with another physiotherapist: the assignment follows the appointment
        perform(reception, put("/api/appointments/{id}", appointment).contentType(MediaType.APPLICATION_JSON)
                .content("{\"staffId\":%d,\"date\":\"%s\",\"start\":\"09:30\",\"type\":\"INITIAL_ASSESSMENT\"}"
                        .formatted(otherStaff, monday)))
                .andExpect(status().isOk());
        assertThat(assignment()).containsEntry("staff_record_id", otherStaff)
                .containsEntry("physiotherapist_id", otherPhysio.getId());
        assertThat(registrySpecialist()).isEqualTo(otherPhysio.getFullName());

        // Opening the record: the responsible takes over (HU-07: whoever opens it)
        perform(otherPhysio, post("/api/patients/{id}/clinical-record", patient)
                .contentType(MediaType.APPLICATION_JSON)
                .content("{\"treatment\":{\"chiefComplaint\":\"Dolor de hombro\"}}"))
                .andExpect(status().isCreated());
        assertThat(assignment()).isNull();
        perform(otherPhysio, get("/api/physio/patients").param("assignedToMe", "true").param("q", lastName))
                .andExpect(jsonPath("$.totalElements").value(1))
                .andExpect(jsonPath("$.content[0].pendingAssessment").value(false))
                .andExpect(jsonPath("$.content[0].currentTreatment.status").value("IN_ASSESSMENT"))
                .andExpect(jsonPath("$.content[0].currentTreatment.diagnosisCode").value(nullValue()));
        assertThat(registrySpecialist()).isEqualTo(otherPhysio.getFullName());
        // "Mi agenda" opens the assessment, and offers no session while it is in assessment
        perform(otherPhysio, get("/api/physio/appointments").param("weekStart", monday.toString()))
                .andExpect(jsonPath("$.appointments[0].activeTreatmentId").isNumber())
                .andExpect(jsonPath("$.appointments[0].treatmentInAssessment").value(true))
                .andExpect(jsonPath("$.appointments[0].canRegisterSession").value(false));
    }

    @Test
    void cancellingTheInitialAssessmentPassesTheAssignmentToTheNextOneOrRemovesIt() throws Exception {
        Long first = idOf(book(patient, staff, monday, "08:00", "INITIAL_ASSESSMENT").andExpect(status().isCreated()));
        Long second = idOf(book(patient, otherStaff, monday, "10:15", "INITIAL_ASSESSMENT")
                .andExpect(status().isCreated()));
        // The last booking assigns
        assertThat(assignment()).containsEntry("appointment_id", second);

        cancel(second);
        assertThat(assignment()).containsEntry("appointment_id", first).containsEntry("staff_record_id", staff);

        cancel(first);
        assertThat(assignment()).isNull();
        assertThat(registrySpecialist()).isNull();
        perform(physio, get("/api/physio/patients").param("assignedToMe", "true").param("q", lastName))
                .andExpect(jsonPath("$.content").value(empty()));
    }

    @Test
    void deactivatingThePhysiotherapistCancelsItsInitialAssessmentsAndRemovesTheAssignment() throws Exception {
        book(patient, staff, monday, "08:00", "INITIAL_ASSESSMENT").andExpect(status().isCreated());
        User director = createUser(Role.OPERATIONS_DIRECTOR, "Dirección Asignación");

        perform(director, patch("/api/users/{id}/status", physio.getId()).contentType(MediaType.APPLICATION_JSON)
                .content("{\"active\":false}")).andExpect(status().isOk());

        assertThat(assignment()).isNull();
    }

    /** D93: only the name of the specialist; the rows of the registry carry no clinical data. */
    @Test
    void theRegistryShowsOnlyTheNameOfTheSpecialist() throws Exception {
        book(patient, staff, monday, "08:00", "INITIAL_ASSESSMENT").andExpect(status().isCreated());

        String body = perform(reception, get("/api/people").param("q", lastName))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.content[0].specialistName").value(physio.getFullName()))
                .andReturn().getResponse().getContentAsString();

        Map<String, Object> row = JsonPath.read(body, "$.content[0]");
        assertThat(row.keySet()).doesNotContain("diagnosis", "diagnosisCode", "treatment", "status",
                "currentTreatment").contains("specialistName");
    }

    private Map<String, Object> assignment() {
        List<Map<String, Object>> rows = jdbc.queryForList("""
                SELECT staff_record_id, physiotherapist_id, appointment_id FROM assigned_specialists
                WHERE patient_id = ?""", patient);
        return rows.isEmpty() ? null : rows.getFirst();
    }

    private String registrySpecialist() throws Exception {
        String body = perform(reception, get("/api/people").param("q", lastName))
                .andExpect(status().isOk()).andReturn().getResponse().getContentAsString();
        return JsonPath.read(body, "$.content[0].specialistName");
    }

    private void cancel(Long id) throws Exception {
        perform(reception, patch("/api/appointments/{id}/status", id).contentType(MediaType.APPLICATION_JSON)
                .content("{\"status\":\"CANCELLED\"}")).andExpect(status().isOk());
    }

    private ResultActions book(Long patientId, Long staffId, LocalDate date, String start, String type)
            throws Exception {
        return perform(reception, post("/api/appointments").contentType(MediaType.APPLICATION_JSON).content("""
                {"patientId":%d,"staffId":%d,"date":"%s","start":"%s","type":"%s"}"""
                .formatted(patientId, staffId, date, start, type)));
    }

    private static Long idOf(ResultActions result) throws Exception {
        return ((Number) JsonPath.read(result.andReturn().getResponse().getContentAsString(), "$.id")).longValue();
    }

    private ResultActions perform(User user, MockHttpServletRequestBuilder request) throws Exception {
        return mockMvc.perform(request.header(HttpHeaders.AUTHORIZATION,
                "Bearer " + tokenService.issue(user, Instant.now()).token()));
    }

    private User createUser(Role role, String fullName) {
        return userRepository.save(User.create("asigna-" + UUID.randomUUID() + "@rehabelite.test",
                "not-a-real-hash", fullName, role, null, Instant.now()));
    }

}
