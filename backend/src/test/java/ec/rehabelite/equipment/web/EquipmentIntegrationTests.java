package ec.rehabelite.equipment.web;

import static org.assertj.core.api.Assertions.assertThat;
import static org.hamcrest.Matchers.contains;
import static org.hamcrest.Matchers.hasItem;
import static org.hamcrest.Matchers.not;
import static org.hamcrest.Matchers.startsWith;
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
 * MEJ-12: the director's catalog, status and maintenance of the equipment, the occupancy calendar (never the patient)
 * and the usage; the physiotherapist's reservations with the warning of the contraindications (D73, it never blocks),
 * the release, and the reservations following their appointment (cancelled by the reception or the system,
 * rescheduled with the same or another physiotherapist). The units are shared by the whole run, so every test creates
 * its own with a unique code and looks only at them.
 */
@AutoConfigureMockMvc
class EquipmentIntegrationTests extends AbstractIntegrationTest {

    @Autowired
    private MockMvc mockMvc;

    @Autowired
    private UserRepository userRepository;

    @Autowired
    private JwtTokenService tokenService;

    @Autowired
    private JdbcTemplate jdbc;

    private User director;
    private User reception;
    private User physio;
    private User otherPhysio;
    private Long staff;
    private Long otherStaff;
    private Long patient;
    private LocalDate monday;
    private String suffix;

    @BeforeEach
    void setUp() {
        director = createUser(Role.OPERATIONS_DIRECTOR, "Dirección Equipos");
        reception = createUser(Role.ADMINISTRATOR, "Recepción Equipos");
        physio = createUser(Role.PHYSIOTHERAPIST, "Ana Equipos");
        otherPhysio = createUser(Role.PHYSIOTHERAPIST, "Bruno Equipos");
        suffix = TestUnique.letters(8);
        staff = TestStaff.insertRecord(jdbc, physio.getId(), "Ana", "Equipos " + suffix);
        otherStaff = TestStaff.insertRecord(jdbc, otherPhysio.getId(), "Bruno", "Equipos " + suffix);
        TestStaff.insertSlots(jdbc, staff, "1 08:00 12:00");
        TestStaff.insertSlots(jdbc, otherStaff, "1 08:00 12:00");
        patient = TestPatients.insert(jdbc, "Rosa", "Equipos " + suffix);
        monday = ClinicCalendar.today(Clock.systemUTC()).with(TemporalAdjusters.next(DayOfWeek.MONDAY)).plusWeeks(1);
    }

    @Test
    void theDirectorKeepsTheCatalogWithAUniqueCode() throws Exception {
        String code = code("US");
        Long id = idOf(perform(director, post("/api/equipment/units").contentType(MediaType.APPLICATION_JSON)
                .content("""
                        {"name":"  Ultrasonido   terapéutico ","code":"%s","type":"ULTRASOUND"}"""
                        .formatted(code.toLowerCase())))
                .andExpect(status().isCreated())
                .andExpect(jsonPath("$.name").value("Ultrasonido terapéutico"))
                .andExpect(jsonPath("$.code").value(code))
                .andExpect(jsonPath("$.typeLabel").value("Ultrasonido"))
                .andExpect(jsonPath("$.status").value("AVAILABLE"))
                .andExpect(jsonPath("$.statusLabel").value("Disponible"))
                .andExpect(jsonPath("$.upcomingReservations").value(0)));
        assertThat(audits("EquipmentUnit", id, "CREATE")).isEqualTo(1);

        perform(director, post("/api/equipment/units").contentType(MediaType.APPLICATION_JSON)
                .content("{\"name\":\"Otro\",\"code\":\"%s\",\"type\":\"LASER\"}".formatted(code)))
                .andExpect(status().isConflict())
                .andExpect(jsonPath("$.detail").value("Ya existe un equipo con ese código."))
                .andExpect(jsonPath("$.field").value("code"));
        perform(director, post("/api/equipment/units").contentType(MediaType.APPLICATION_JSON)
                .content("{\"name\":\"Mal\",\"code\":\"-X\",\"type\":\"LASER\"}"))
                .andExpect(status().isBadRequest());

        String same = "{\"name\":\"Ultrasonido terapéutico\",\"code\":\"%s\",\"type\":\"ULTRASOUND\"}".formatted(code);
        perform(director, put("/api/equipment/units/{id}", id).contentType(MediaType.APPLICATION_JSON).content(same))
                .andExpect(status().isOk());
        assertThat(audits("EquipmentUnit", id, "UPDATE")).isZero();
        perform(director, put("/api/equipment/units/{id}", id).contentType(MediaType.APPLICATION_JSON)
                .content(same.replace("terapéutico", "portátil")))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.name").value("Ultrasonido portátil"));
        assertThat(audits("EquipmentUnit", id, "UPDATE")).isEqualTo(1);

        perform(director, get("/api/equipment/units"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$[?(@.id == %d)].code".formatted(id)).value(contains(code)));
        perform(physio, get("/api/physio/equipment-units"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$[?(@.id == %d)].type".formatted(id)).value(contains("ULTRASOUND")));
    }

    @Test
    void theReservationWarnsAboutTheContraindicationsAndKeepsTheConfirmation() throws Exception {
        Long record = TestTreatments.insertRecord(jdbc, patient);
        jdbc.update("INSERT INTO clinical_backgrounds (clinical_record_id, pacemaker, pregnancy) VALUES (?, true, false)",
                record);
        Long treatment = TestTreatments.insertFor(jdbc, record, "ACTIVE", LocalDate.now().minusDays(10), 6, 10);
        Long plan = jdbc.queryForObject("INSERT INTO treatment_plans (treatment_id) VALUES (?) RETURNING id",
                Long.class, treatment);
        jdbc.update("INSERT INTO treatment_plan_interventions (plan_id, intervention_code) VALUES (?, 'TENS')", plan);
        Long tens = unit("TENS", "ELECTROTHERAPY");
        Long cold = unit("CRI", "CRYOTHERAPY");
        Long appointment = insertAppointment(patient, staff, monday, "08:00", "SCHEDULED");

        perform(physio, get("/api/physio/appointments/{id}/equipment-options", appointment)
                .param("start", "08:00").param("end", "08:20"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.appointmentStart").value("08:00"))
                .andExpect(jsonPath("$.appointmentEnd").value("08:45"))
                .andExpect(jsonPath("$.suggestedTypes").value(contains("ELECTROTHERAPY")))
                .andExpect(jsonPath("$.contraindications[*].code").value(contains("PACEMAKER")))
                .andExpect(jsonPath("$.warnings[?(@.type == 'ELECTROTHERAPY')].contraindications[*].code")
                        .value(contains("PACEMAKER")))
                .andExpect(jsonPath("$.warnings[?(@.type == 'CRYOTHERAPY')]").isEmpty())
                .andExpect(jsonPath("$.units[?(@.id == %d)].available".formatted(tens)).value(contains(true)));
        assertThat(audits("ClinicalRecord", record, "READ")).isEqualTo(1);

        perform(physio, reserve(appointment, tens, "08:00", "08:20", false))
                .andExpect(status().isUnprocessableContent())
                .andExpect(jsonPath("$.detail").value(startsWith("El paciente tiene contraindicaciones para "
                        + "Electroterapia (corrientes analgésicas y de estimulación): Marcapasos.")))
                .andExpect(jsonPath("$.contraindications").value(contains("PACEMAKER")));
        Long reservation = idOf(perform(physio, reserve(appointment, tens, "08:00", "08:20", true))
                .andExpect(status().isCreated())
                .andExpect(jsonPath("$.unitCode").value(startsWith("TENS-")))
                .andExpect(jsonPath("$.start").value("08:00"))
                .andExpect(jsonPath("$.end").value("08:20"))
                .andExpect(jsonPath("$.status").value("ACTIVE"))
                .andExpect(jsonPath("$.contraindicationConfirmed").value(true)));
        assertThat(audits("EquipmentReservation", reservation, "CREATE")).isEqualTo(1);
        assertThat(audits("ContraindicationOverride", reservation, "CREATE")).isEqualTo(1);
        assertThat(jdbc.queryForObject("SELECT contraindication_confirmed_by FROM equipment_reservations WHERE id = ?",
                Long.class, reservation)).isEqualTo(physio.getId());

        // Cryotherapy has nothing to warn about: no confirmation needed
        Long noWarning = idOf(perform(physio, reserve(appointment, cold, "08:20", "08:45", false))
                .andExpect(status().isCreated())
                .andExpect(jsonPath("$.contraindicationConfirmed").value(false)));
        assertThat(audits("ContraindicationOverride", noWarning, "CREATE")).isZero();
        perform(physio, reserve(appointment, tens, "08:30", "08:40", true))
                .andExpect(status().isUnprocessableContent())
                .andExpect(jsonPath("$.detail").value("Ese equipo ya está reservado para esta cita."));
        perform(physio, get("/api/physio/appointments/{id}/equipment-reservations", appointment))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$[*].id").value(contains(reservation.intValue(), noWarning.intValue())));
    }

    @Test
    void theNewTypesAreReservedAndThePercussionWarnsAboutTheDeepVeinThrombosis() throws Exception {
        Long record = TestTreatments.insertRecord(jdbc, patient);
        jdbc.update("""
                INSERT INTO clinical_backgrounds (clinical_record_id, deep_vein_thrombosis, anticoagulation, epilepsy)
                VALUES (?, true, false, null)""", record);
        TestTreatments.insertFor(jdbc, record, "ACTIVE", LocalDate.now().minusDays(10), 6, 10);
        Long percussion = idOf(perform(director, post("/api/equipment/units").contentType(MediaType.APPLICATION_JSON)
                .content("{\"name\":\"Percutor\",\"code\":\"%s\",\"type\":\"PERCUSSION\"}".formatted(code("PERC"))))
                .andExpect(status().isCreated())
                .andExpect(jsonPath("$.typeLabel").value("Percutor de alta intensidad")));
        Long treadmill = unit("CAM", "TREADMILL");
        Long appointment = insertAppointment(patient, staff, monday, "08:00", "SCHEDULED");

        perform(physio, get("/api/physio/appointments/{id}/equipment-options", appointment))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.contraindications[*].code").value(contains("DEEP_VEIN_THROMBOSIS")))
                .andExpect(jsonPath("$.warnings[?(@.type == 'PERCUSSION')].contraindications[*].code")
                        .value(contains("DEEP_VEIN_THROMBOSIS")))
                .andExpect(jsonPath("$.warnings[?(@.type == 'TREADMILL')]").isEmpty());
        perform(physio, reserve(appointment, percussion, "08:00", "08:15", false))
                .andExpect(status().isUnprocessableContent())
                .andExpect(jsonPath("$.detail").value(startsWith("El paciente tiene contraindicaciones para "
                        + "Percutor de alta intensidad: Trombosis venosa profunda (actual o reciente).")))
                .andExpect(jsonPath("$.contraindications").value(contains("DEEP_VEIN_THROMBOSIS")));
        perform(physio, reserve(appointment, percussion, "08:00", "08:15", true))
                .andExpect(status().isCreated())
                .andExpect(jsonPath("$.contraindicationConfirmed").value(true));
        perform(physio, reserve(appointment, treadmill, "08:15", "08:45", false))
                .andExpect(status().isCreated())
                .andExpect(jsonPath("$.contraindicationConfirmed").value(false));
    }

    @Test
    void aUnitIsNeverReservedTwiceAtTheSameTimeAndOnlyForAnOwnAppointment() throws Exception {
        Long tens = unit("TENS", "ELECTROTHERAPY");
        Long first = insertAppointment(patient, staff, monday, "08:00", "SCHEDULED");
        Long second = insertAppointment(TestPatients.insert(jdbc, "Luis", "Equipos " + suffix), otherStaff, monday,
                "08:00", "SCHEDULED");
        perform(physio, reserve(first, tens, "08:00", "08:30", false)).andExpect(status().isCreated());

        perform(otherPhysio, reserve(second, tens, "08:15", "08:45", false))
                .andExpect(status().isConflict())
                .andExpect(jsonPath("$.detail").value("Ese equipo ya está reservado en ese horario. Elija otro."));
        perform(otherPhysio, get("/api/physio/appointments/{id}/equipment-options", second)
                .param("start", "08:00").param("end", "08:30"))
                .andExpect(jsonPath("$.units[?(@.id == %d)].unavailableReason".formatted(tens))
                        .value(contains("Reservado de 08:00 a 08:30")));
        // Back to back is allowed
        perform(otherPhysio, reserve(second, tens, "08:30", "08:45", false)).andExpect(status().isCreated());

        perform(otherPhysio, reserve(first, tens, "08:30", "08:45", false))
                .andExpect(status().isForbidden())
                .andExpect(jsonPath("$.detail")
                        .value("Solo el fisioterapeuta de la cita puede reservar equipos para ella."));
        assertThat(jdbc.queryForObject("""
                SELECT count(*) FROM audit_logs WHERE action = 'ACCESS_DENIED' AND user_id = ?""", Integer.class,
                otherPhysio.getId())).isEqualTo(1);
        perform(physio, reserve(first, tens, "08:30", "09:00", false))
                .andExpect(status().isUnprocessableContent())
                .andExpect(jsonPath("$.detail")
                        .value("La reserva debe quedar dentro del horario de la cita, de 08:00 a 08:45."));
        Long cancelled = insertAppointment(patient, staff, monday, "10:00", "CANCELLED");
        perform(physio, reserve(cancelled, tens, "10:00", "10:20", false))
                .andExpect(status().isUnprocessableContent())
                .andExpect(jsonPath("$.detail")
                        .value("Solo se reservan equipos para una cita agendada que aún no termina."));
    }

    @Test
    void twoReservationsOfTheSameUnitAtOnceGiveOneConflict() throws Exception {
        Long tens = unit("TENS", "ELECTROTHERAPY");
        Long first = insertAppointment(patient, staff, monday, "09:00", "SCHEDULED");
        Long second = insertAppointment(TestPatients.insert(jdbc, "Mia", "Equipos " + suffix), otherStaff, monday,
                "09:00", "SCHEDULED");

        List<Integer> statuses = runTogether(List.of(
                () -> perform(physio, reserve(first, tens, "09:00", "09:30", false)).andReturn().getResponse()
                        .getStatus(),
                () -> perform(otherPhysio, reserve(second, tens, "09:10", "09:40", false)).andReturn().getResponse()
                        .getStatus()));

        assertThat(statuses).containsExactlyInAnyOrder(201, 409);
        assertThat(jdbc.queryForObject("""
                SELECT count(*) FROM equipment_reservations WHERE unit_id = ? AND status = 'ACTIVE'""", Integer.class,
                tens)).isEqualTo(1);
    }

    @Test
    void outOfServiceAndMaintenanceReleaseTheReservationsOnlyWhenConfirmed() throws Exception {
        Long tens = unit("TENS", "ELECTROTHERAPY");
        Long laser = unit("LAS", "LASER");
        Long appointment = insertAppointment(patient, staff, monday, "08:00", "SCHEDULED");
        Long onTens = idOf(perform(physio, reserve(appointment, tens, "08:00", "08:20", false)));
        Long onLaser = idOf(perform(physio, reserve(appointment, laser, "08:20", "08:40", false)));

        perform(director, statusOf(tens, "OUT_OF_SERVICE", false))
                .andExpect(status().isUnprocessableContent())
                .andExpect(jsonPath("$.detail").value("El equipo tiene 1 reserva activa. Confirme para liberarlas."))
                .andExpect(jsonPath("$.affectedReservations").value(1));
        perform(director, statusOf(tens, "OUT_OF_SERVICE", true))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.unit.status").value("OUT_OF_SERVICE"))
                .andExpect(jsonPath("$.releasedReservations").value(1));
        assertThat(audits("EquipmentUnit", tens, "STATUS_CHANGE")).isEqualTo(1);
        assertThat(audits("EquipmentReservation", onTens, "STATUS_CHANGE")).isEqualTo(1);
        perform(physio, reserve(appointment, tens, "08:00", "08:20", false))
                .andExpect(status().isUnprocessableContent())
                .andExpect(jsonPath("$.detail").value("El equipo está fuera de servicio. Elija otro."));

        String block = """
                {"date":"%s","start":"08:30","end":"10:00","reason":"Calibración","releaseReservations":%s}""";
        perform(director, post("/api/equipment/units/{id}/maintenance-blocks", laser)
                .contentType(MediaType.APPLICATION_JSON).content(block.formatted(monday, false)))
                .andExpect(status().isUnprocessableContent())
                .andExpect(jsonPath("$.affectedReservations").value(1));
        Long blockId = ((Number) JsonPath.read(perform(director,
                post("/api/equipment/units/{id}/maintenance-blocks", laser).contentType(MediaType.APPLICATION_JSON)
                        .content(block.formatted(monday, true)))
                .andExpect(status().isCreated())
                .andExpect(jsonPath("$.block.start").value("08:30"))
                .andExpect(jsonPath("$.releasedReservations").value(1))
                .andReturn().getResponse().getContentAsString(), "$.block.id")).longValue();
        assertThat(audits("EquipmentMaintenanceBlock", blockId, "CREATE")).isEqualTo(1);
        perform(physio, reserve(appointment, laser, "08:20", "08:40", false))
                .andExpect(status().isConflict())
                .andExpect(jsonPath("$.detail")
                        .value("El equipo tiene un mantenimiento programado en ese horario. Elija otro."));
        perform(director, post("/api/equipment/units/{id}/maintenance-blocks", laser)
                .contentType(MediaType.APPLICATION_JSON).content(block.formatted(monday.plusDays(6), false)))
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.detail").value("El mantenimiento se programa de lunes a sábado."));

        // "Mi agenda" shows both releases with their reason
        perform(physio, get("/api/physio/equipment-reservations").param("weekStart", monday.toString()))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.reservations[?(@.id == %d)].releaseReasonLabel".formatted(onTens))
                        .value(contains("Equipo fuera de uso")))
                .andExpect(jsonPath("$.reservations[?(@.id == %d)].releaseReasonLabel".formatted(onLaser))
                        .value(contains("Mantenimiento del equipo")));

        perform(director, post("/api/equipment/maintenance-blocks/{id}/cancellation", blockId))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.cancelled").value(true));
        perform(director, post("/api/equipment/maintenance-blocks/{id}/cancellation", blockId))
                .andExpect(status().isUnprocessableContent())
                .andExpect(jsonPath("$.detail").value("El mantenimiento ya fue cancelado."));
        assertThat(jdbc.queryForObject("SELECT status FROM equipment_reservations WHERE id = ?", String.class,
                onLaser)).isEqualTo("RELEASED");
    }

    @Test
    void theOccupancyShowsThePhysiotherapistButNeverThePatient() throws Exception {
        Long tens = unit("TENS", "ELECTROTHERAPY");
        Long appointment = insertAppointment(patient, staff, monday, "08:00", "SCHEDULED");
        Long reservation = idOf(perform(physio, reserve(appointment, tens, "08:00", "08:20", false)));

        for (User user : List.of(director, reception, physio)) {
            String body = perform(user, get("/api/equipment/occupancy").param("date", monday.plusDays(2).toString())
                    .param("view", "WEEK"))
                    .andExpect(status().isOk())
                    .andExpect(jsonPath("$.from").value(monday.toString()))
                    .andExpect(jsonPath("$.to").value(monday.plusDays(5).toString()))
                    .andExpect(jsonPath("$.units[*].id").value(hasItem(tens.intValue())))
                    .andExpect(jsonPath("$.reservations[?(@.id == %d)].physiotherapistName".formatted(reservation))
                            .value(contains("Ana Equipos " + suffix)))
                    .andReturn().getResponse().getContentAsString();
            assertThat(body).doesNotContain("Rosa").doesNotContain("patient")
                    .doesNotContain(TestPatients.nationalIdOf(jdbc, patient));
        }
        perform(director, get("/api/equipment/occupancy").param("date", monday.toString()))
                .andExpect(jsonPath("$.from").value(monday.toString()))
                .andExpect(jsonPath("$.to").value(monday.toString()));
        perform(reception, get("/api/equipment/units")).andExpect(status().isForbidden());
        perform(physio, statusOf(tens, "MAINTENANCE", true)).andExpect(status().isForbidden());
    }

    @Test
    void theUsageCountsTheReservationsOfAttendedAppointments() throws Exception {
        Long tens = unit("TENS", "ELECTROTHERAPY");
        LocalDate pastMonday = ClinicCalendar.today(Clock.systemUTC())
                .with(TemporalAdjusters.previous(DayOfWeek.MONDAY)).minusWeeks(1);
        Long attended = insertAppointment(patient, staff, pastMonday, "08:00", "ATTENDED");
        Long noShow = insertAppointment(patient, staff, pastMonday, "09:00", "NO_SHOW");
        insertReservation(tens, attended, staff, pastMonday, "08:00", "08:30");
        insertReservation(tens, noShow, staff, pastMonday, "09:00", "09:20");

        perform(director, get("/api/equipment/usage").param("from", pastMonday.toString())
                .param("to", pastMonday.plusDays(6).toString()))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.clinicDays").value(6))
                .andExpect(jsonPath("$.units[?(@.unitId == %d)].usedMinutes".formatted(tens)).value(contains(30)))
                .andExpect(jsonPath("$.units[?(@.unitId == %d)].reservations".formatted(tens)).value(contains(1)))
                .andExpect(jsonPath("$.units[?(@.unitId == %d)].availableMinutes".formatted(tens))
                        .value(contains(6 * 13 * 60)))
                .andExpect(jsonPath("$.units[?(@.unitId == %d)].occupancyPercent".formatted(tens))
                        .value(contains(0.6)));
        perform(director, get("/api/equipment/usage").param("from", pastMonday.toString())
                .param("to", pastMonday.minusDays(1).toString()))
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.detail").value("La fecha inicial no puede ser posterior a la fecha final."));
    }

    @Test
    void thePhysiotherapistReleasesItsOwnReservation() throws Exception {
        Long tens = unit("TENS", "ELECTROTHERAPY");
        Long appointment = insertAppointment(patient, staff, monday, "08:00", "SCHEDULED");
        Long reservation = idOf(perform(physio, reserve(appointment, tens, "08:00", "08:20", false)));

        perform(otherPhysio, post("/api/physio/equipment-reservations/{id}/release", reservation))
                .andExpect(status().isForbidden())
                .andExpect(jsonPath("$.detail").value("Solo el fisioterapeuta de la cita puede liberar su reserva."));
        perform(physio, post("/api/physio/equipment-reservations/{id}/release", reservation))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.status").value("RELEASED"))
                .andExpect(jsonPath("$.releaseReason").value("PHYSIOTHERAPIST"));
        perform(physio, post("/api/physio/equipment-reservations/{id}/release", reservation))
                .andExpect(status().isUnprocessableContent())
                .andExpect(jsonPath("$.detail").value("La reserva ya fue liberada."));
        assertThat(audits("EquipmentReservation", reservation, "STATUS_CHANGE")).isEqualTo(1);
        // A released reservation by the physiotherapist is not shown in "Mi agenda"
        perform(physio, get("/api/physio/equipment-reservations").param("weekStart", monday.toString()))
                .andExpect(jsonPath("$.reservations[*].id").value(not(hasItem(reservation.intValue()))));
    }

    @Test
    void aCancelledAppointmentReleasesItsReservationsWhoeverCancelsIt() throws Exception {
        Long tens = unit("TENS", "ELECTROTHERAPY");
        Long byReception = insertAppointment(patient, staff, monday, "08:00", "SCHEDULED");
        Long reservation = idOf(perform(physio, reserve(byReception, tens, "08:00", "08:20", false)));

        perform(reception, patch("/api/appointments/{id}/status", byReception).contentType(MediaType.APPLICATION_JSON)
                .content("{\"status\":\"CANCELLED\"}"))
                .andExpect(status().isOk());
        assertThat(releaseReason(reservation)).isEqualTo("APPOINTMENT_CANCELLED");

        Long bySystem = insertAppointment(patient, staff, monday, "09:00", "SCHEDULED");
        Long other = idOf(perform(physio, reserve(bySystem, tens, "09:00", "09:20", false)));
        // MEJ-16: the reception records the revocation of a patient without email
        TestPatients.clearEmail(jdbc, patient);
        perform(reception, post("/api/patients/{id}/consents/DATA_PROCESSING/revocation", patient)
                .contentType(MediaType.APPLICATION_JSON)
                .content("{\"reason\":\"El paciente lo pidió por escrito en recepción.\"}"))
                .andExpect(status().isOk());
        assertThat(releaseReason(other)).isEqualTo("APPOINTMENT_CANCELLED");
        assertThat(audits("EquipmentReservation", other, "STATUS_CHANGE")).isEqualTo(1);
    }

    @Test
    void aRescheduledAppointmentMovesItsReservationsOrReleasesTheOnesThatDoNotFit() throws Exception {
        Long tens = unit("TENS", "ELECTROTHERAPY");
        Long laser = unit("LAS", "LASER");
        Long appointment = insertAppointment(patient, staff, monday, "08:00", "SCHEDULED");
        Long onTens = idOf(perform(physio, reserve(appointment, tens, "08:10", "08:30", false)));
        Long onLaser = idOf(perform(physio, reserve(appointment, laser, "08:30", "08:45", false)));
        // Another appointment takes the laser where the moved reservation would land
        Long blocking = insertAppointment(TestPatients.insert(jdbc, "Teo", "Equipos " + suffix), otherStaff, monday,
                "09:00", "SCHEDULED");
        perform(otherPhysio, reserve(blocking, laser, "09:30", "09:45", false)).andExpect(status().isCreated());

        reschedule(appointment, staff, "09:00")
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.releasedEquipmentReservations").value(1));
        assertThat(jdbc.queryForMap("SELECT start_time::text AS s, end_time::text AS e, status FROM "
                + "equipment_reservations WHERE id = ?", onTens))
                .containsEntry("s", "09:10:00").containsEntry("e", "09:30:00").containsEntry("status", "ACTIVE");
        assertThat(releaseReason(onLaser)).isEqualTo("APPOINTMENT_RESCHEDULED");
        assertThat(audits("EquipmentReservation", onTens, "UPDATE")).isEqualTo(1);

        reschedule(appointment, otherStaff, "10:00")
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.releasedEquipmentReservations").value(1));
        assertThat(releaseReason(onTens)).isEqualTo("APPOINTMENT_RESCHEDULED");
        // A rescheduling without reservations says nothing about them
        reschedule(appointment, otherStaff, "11:00")
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.releasedEquipmentReservations").value(0));
    }

    private ResultActions reschedule(Long id, Long staffId, String start) throws Exception {
        return perform(reception, put("/api/appointments/{id}", id).contentType(MediaType.APPLICATION_JSON)
                .content("{\"staffId\":%d,\"date\":\"%s\",\"start\":\"%s\",\"type\":\"FOLLOW_UP\"}"
                        .formatted(staffId, monday, start)));
    }

    private static MockHttpServletRequestBuilder reserve(Long appointment, Long unit, String start, String end,
            boolean confirmed) {
        return post("/api/physio/appointments/{id}/equipment-reservations", appointment)
                .contentType(MediaType.APPLICATION_JSON)
                .content("""
                        {"unitId":%d,"start":"%s","end":"%s","contraindicationsConfirmed":%s}"""
                        .formatted(unit, start, end, confirmed));
    }

    private static MockHttpServletRequestBuilder statusOf(Long unit, String status, boolean release) {
        return patch("/api/equipment/units/{id}/status", unit).contentType(MediaType.APPLICATION_JSON)
                .content("{\"status\":\"%s\",\"releaseReservations\":%s}".formatted(status, release));
    }

    private String code(String prefix) {
        return prefix + "-" + TestUnique.letters(8).toUpperCase();
    }

    private Long unit(String prefix, String type) throws Exception {
        return idOf(perform(director, post("/api/equipment/units").contentType(MediaType.APPLICATION_JSON)
                .content("{\"name\":\"Equipo de prueba\",\"code\":\"%s\",\"type\":\"%s\"}".formatted(code(prefix),
                        type)))
                .andExpect(status().isCreated()));
    }

    private Long insertAppointment(Long patientId, Long staffId, LocalDate date, String start, String status) {
        return jdbc.queryForObject("""
                INSERT INTO appointments (patient_id, staff_record_id, appointment_date, start_time, end_time,
                                          appointment_type, status)
                VALUES (?, ?, ?, CAST(? AS time), CAST(? AS time) + interval '45 minutes', 'FOLLOW_UP', ?)
                RETURNING id""", Long.class, patientId, staffId, date, start, start, status);
    }

    private void insertReservation(Long unit, Long appointment, Long staffId, LocalDate date, String start,
            String end) {
        jdbc.update("""
                INSERT INTO equipment_reservations (unit_id, appointment_id, staff_record_id, reservation_date,
                                                    start_time, end_time)
                VALUES (?, ?, ?, ?, CAST(? AS time), CAST(? AS time))""", unit, appointment, staffId, date, start, end);
    }

    private String releaseReason(Long reservation) {
        return jdbc.queryForObject("SELECT release_reason FROM equipment_reservations WHERE id = ?", String.class,
                reservation);
    }

    private int audits(String entity, Long id, String action) {
        return jdbc.queryForObject("""
                SELECT count(*) FROM audit_logs WHERE entity_type = ? AND entity_id = ? AND action = ?""",
                Integer.class, entity, id, action);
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

    private static Long idOf(ResultActions result) throws Exception {
        return ((Number) JsonPath.read(result.andReturn().getResponse().getContentAsString(), "$.id")).longValue();
    }

    private ResultActions perform(User user, MockHttpServletRequestBuilder request) throws Exception {
        return mockMvc.perform(request.header(HttpHeaders.AUTHORIZATION,
                "Bearer " + tokenService.issue(user, Instant.now()).token()));
    }

    private User createUser(Role role, String fullName) {
        return userRepository.save(User.create("equipos-" + UUID.randomUUID() + "@rehabelite.test",
                "not-a-real-hash", fullName, role, null, Instant.now()));
    }

}
