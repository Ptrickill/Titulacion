package ec.rehabelite.sessions.web;

import static org.assertj.core.api.Assertions.assertThat;
import static org.hamcrest.Matchers.contains;
import static org.hamcrest.Matchers.hasItem;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.put;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import com.jayway.jsonpath.JsonPath;
import ec.rehabelite.AbstractIntegrationTest;
import ec.rehabelite.TestClinicalRecords;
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
 * MEJ-10: the SOAP therapy session. Its details (comparison, key measurements, tolerance, interventions with their
 * duration and home exercises with their dose) and their rules, the session registered from an appointment of "Mi
 * agenda" (D61, D62), the dry needling without its consent (D64), the versions, the timeline, the portal (D66) and the
 * clinical export.
 */
@AutoConfigureMockMvc
class SoapSessionIntegrationTests extends AbstractIntegrationTest {

    private static final String RECORD = """
            {"treatment":{"diagnosisCode":"M54.5","chiefComplaint":"Dolor lumbar al levantar peso",
             "referringPhysician":"Dr. Carlos Andrade","severity":"MODERATE","initialPainScore":7,
             "plannedSessions":10}}""";

    private static final String SOAP = """
            "comparedToPrevious":"BETTER","tolerance":"GOOD",
            "measurements":[{"kind":"STRENGTH","code":"KNEE_EXTENSORS","side":"LEFT","value":4},
                            {"kind":"ROM","code":"KNEE_FLEXION","side":"LEFT","value":110},
                            {"kind":"ROM","code":"TRUNK_FLEXION","side":"NONE","value":60}],
            "interventions":[{"intervention":"TENS","durationMinutes":10},
                             {"intervention":"MANUAL_THERAPY","durationMinutes":15}],
            "homeExercises":[{"exercise":"GLUTE_BRIDGE","sets":3,"repetitions":10,"timesPerDay":2}],""";

    @Autowired
    private MockMvc mockMvc;

    @Autowired
    private UserRepository userRepository;

    @Autowired
    private JwtTokenService tokenService;

    @Autowired
    private JdbcTemplate jdbc;

    private User physio;
    private User patientAccount;
    private Long patientId;
    private Long treatmentId;
    private Long staffId;
    private LocalDate today;
    /** A weekday before today, inside the treatment, for an appointment that already started. */
    private LocalDate pastDay;

    @BeforeEach
    void setUp() throws Exception {
        today = ClinicCalendar.today(Clock.systemUTC());
        pastDay = weekday(today.minusDays(3), -1);
        String suffix = TestUnique.letters(8);
        physio = createUser(Role.PHYSIOTHERAPIST, "Fisio Soap");
        patientAccount = createUser(Role.PATIENT, "Paciente Soap");
        staffId = TestStaff.insertRecord(jdbc, physio.getId(), "Ana", "Soap " + suffix);
        patientId = TestPatients.insert(jdbc, "Rosa", "Soap " + suffix);
        jdbc.update("UPDATE patients SET portal_user_id = ? WHERE id = ?", patientAccount.getId(), patientId);
        perform(physio, post("/api/patients/{id}/clinical-record", patientId).contentType(MediaType.APPLICATION_JSON)
                .content(RECORD)).andExpect(status().isCreated());
        TestClinicalRecords.assessAsBefore(jdbc, patientId, RECORD);
        treatmentId = jdbc.queryForObject("""
                SELECT t.id FROM treatments t JOIN clinical_records r ON r.id = t.clinical_record_id
                WHERE r.patient_id = ?""", Long.class, patientId);
        // The treatment started two weeks ago, so a past appointment fits in it
        jdbc.update("UPDATE treatments SET start_date = ? WHERE id = ?", today.minusDays(14), treatmentId);
    }

    // ----- the SOAP details -----

    @Test
    void aSoapSessionKeepsItsDetailsInTheOrderOfTheCatalogs() throws Exception {
        String body = register(session("COMPLETED", SOAP + "\"activitiesPerformed\":null,"))
                .andExpect(status().isCreated())
                .andExpect(jsonPath("$.activitiesPerformed").doesNotExist())
                .andExpect(jsonPath("$.soap.comparedToPrevious").value("BETTER"))
                .andExpect(jsonPath("$.soap.tolerance").value("GOOD"))
                // Range of motion first, each list in the order of its catalog
                .andExpect(jsonPath("$.soap.measurements[*].code",
                        contains("TRUNK_FLEXION", "KNEE_FLEXION", "KNEE_EXTENSORS")))
                .andExpect(jsonPath("$.soap.measurements[1].label").value("Rodilla · Flexión"))
                .andExpect(jsonPath("$.soap.interventions[*].code", contains("MANUAL_THERAPY", "TENS")))
                .andExpect(jsonPath("$.soap.interventions[0].durationMinutes").value(15))
                .andExpect(jsonPath("$.soap.homeExercises[0].label").value("Puente de glúteos"))
                .andExpect(jsonPath("$.soap.homeExercises[0].dosage")
                        .value("3 series de 10 repeticiones, 2 veces al día"))
                .andReturn().getResponse().getContentAsString();
        Long sessionId = idOf(body);

        perform(physio, get("/api/therapy-sessions/{id}", sessionId))
                .andExpect(jsonPath("$.soap.interventions.length()").value(2));
        // The timeline carries the SOAP blocks; a page of sessions does not read them
        perform(physio, get("/api/treatments/{id}/timeline", treatmentId))
                .andExpect(jsonPath("$.sessions[0].soap.tolerance").value("GOOD"));
        perform(physio, get("/api/treatments/{id}/therapy-sessions", treatmentId))
                .andExpect(jsonPath("$.content[0].soap").doesNotExist());

        // Codes of closed catalogs, stored as they are
        assertThat(jdbc.queryForList("SELECT intervention_code || ':' || duration_minutes FROM "
                + "therapy_session_interventions WHERE therapy_session_id = ? ORDER BY id", String.class, sessionId))
                .containsExactly("MANUAL_THERAPY:15", "TENS:10");
    }

    @Test
    void theSoapDetailsAreValidated() throws Exception {
        register(session("RESCHEDULED", SOAP)).andExpect(status().isUnprocessableContent())
                .andExpect(jsonPath("$.detail").value("La comparación, las mediciones, la tolerancia, las "
                        + "intervenciones y los ejercicios para casa solo se registran en una sesión realizada."));
        register(session("COMPLETED", "\"activitiesPerformed\":\"  \",")).andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.detail")
                        .value("Indique las actividades realizadas o elija las intervenciones aplicadas."));
        register(session("COMPLETED", "\"interventions\":[{\"intervention\":\"YOGA\",\"durationMinutes\":10}],"))
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.detail").value("La intervención no existe en el catálogo."));
        register(session("COMPLETED", "\"interventions\":[{\"intervention\":\"TENS\",\"durationMinutes\":121}],"))
                .andExpect(status().isBadRequest());
        register(session("COMPLETED",
                "\"measurements\":[{\"kind\":\"ROM\",\"code\":\"KNEE_FLEXION\",\"side\":\"NONE\",\"value\":90}],"))
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.detail").value("Indique el lado (izquierdo o derecho) de Rodilla · Flexión."));
        register(session("COMPLETED",
                "\"measurements\":[{\"kind\":\"STRENGTH\",\"code\":\"KNEE_EXTENSORS\",\"side\":\"LEFT\",\"value\":6}],"))
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.detail").value("La fuerza muscular (escala de Daniels) va de 0 a 5."));
        register(session("COMPLETED", "\"homeExercises\":[{\"exercise\":\"GLUTE_BRIDGE\",\"sets\":3,"
                + "\"repetitions\":10,\"timesPerDay\":2},{\"exercise\":\"GLUTE_BRIDGE\",\"sets\":1,"
                + "\"repetitions\":5,\"timesPerDay\":1}],"))
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.detail").value("Un ejercicio para casa se repite en la sesión."));
        assertThat(jdbc.queryForObject("SELECT count(*) FROM therapy_sessions WHERE treatment_id = ?", Integer.class,
                treatmentId)).isZero();
    }

    /** MEJ-12: an intervention that needs equipment records the unit used, of its type; the response names it. */
    @Test
    void anInterventionRecordsTheUnitOfEquipmentUsed() throws Exception {
        String code = "US-" + TestUnique.letters(8).toUpperCase();
        Long ultrasound = jdbc.queryForObject("""
                INSERT INTO equipment_units (name, equipment_type, code) VALUES ('Ultrasonido terapéutico',
                'ULTRASOUND', ?) RETURNING id""", Long.class, code);
        String withUnit = "\"interventions\":[{\"intervention\":\"%s\",\"durationMinutes\":10,"
                + "\"equipmentUnitId\":%d}],";

        Long sessionId = idOf(register(session("COMPLETED", withUnit.formatted("ULTRASOUND", ultrasound)))
                .andExpect(status().isCreated())
                .andExpect(jsonPath("$.soap.interventions[0].equipmentUnitId").value(ultrasound))
                .andExpect(jsonPath("$.soap.interventions[0].equipmentLabel")
                        .value("Ultrasonido terapéutico (" + code + ")"))
                .andReturn().getResponse().getContentAsString());
        perform(physio, get("/api/treatments/{id}/timeline", treatmentId))
                .andExpect(jsonPath("$.sessions[0].soap.interventions[0].equipmentLabel")
                        .value("Ultrasonido terapéutico (" + code + ")"));
        assertThat(jdbc.queryForObject("SELECT equipment_unit_id FROM therapy_session_interventions "
                + "WHERE therapy_session_id = ?", Long.class, sessionId)).isEqualTo(ultrasound);

        register(session("COMPLETED", withUnit.formatted("LASER", ultrasound)))
                .andExpect(status().isUnprocessableContent())
                .andExpect(jsonPath("$.detail").value("Ultrasonido terapéutico (" + code + ") no es un equipo de "
                        + "láser."));
        register(session("COMPLETED", withUnit.formatted("MANUAL_THERAPY", ultrasound)))
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.detail").value("Terapia manual no usa un equipo."));
        register(session("COMPLETED", withUnit.formatted("ULTRASOUND", 0L)))
                .andExpect(status().isUnprocessableContent())
                .andExpect(jsonPath("$.detail").value("El equipo elegido no existe."));
    }

    /**
     * MEJ-18: the new interventions and the material used, not reservable: codes in the order of the catalog, kept
     * with the intervention and its version, in the export, never in the portal.
     */
    @Test
    void anInterventionRecordsTheMaterialUsedAndThePortalNeverSeesIt() throws Exception {
        String withMaterial = "\"interventions\":[{\"intervention\":\"STRENGTHENING\",\"durationMinutes\":20,"
                + "\"materials\":[\"ELASTIC_BAND\",\"WEIGHTS\"]},{\"intervention\":\"BALANCE_EXERCISES\","
                + "\"durationMinutes\":10,\"materials\":[\"BOSU\"]},{\"intervention\":\"GAIT_TRAINING\","
                + "\"durationMinutes\":15}],";

        Long sessionId = idOf(register(session("COMPLETED", withMaterial))
                .andExpect(status().isCreated())
                .andExpect(jsonPath("$.soap.interventions[*].code")
                        .value(contains("STRENGTHENING", "GAIT_TRAINING", "BALANCE_EXERCISES")))
                .andExpect(jsonPath("$.soap.interventions[0].materials[*].code").value(contains("WEIGHTS",
                        "ELASTIC_BAND")))
                .andExpect(jsonPath("$.soap.interventions[0].materials[*].label").value(contains("Pesas",
                        "Banda elástica")))
                .andExpect(jsonPath("$.soap.interventions[1].materials").isEmpty())
                .andReturn().getResponse().getContentAsString());
        assertThat(jdbc.queryForList("""
                SELECT materials FROM therapy_session_interventions WHERE therapy_session_id = ? ORDER BY id""",
                String.class, sessionId)).contains("WEIGHTS,ELASTIC_BAND", "BOSU").containsNull();
        perform(physio, get("/api/therapy-sessions/{id}/versions", sessionId))
                .andExpect(jsonPath("$[0].session.soap.interventions[0].materials[*].code")
                        .value(contains("WEIGHTS", "ELASTIC_BAND")));
        perform(physio, get("/api/patients/{id}/clinical-record/export.json", patientId))
                .andExpect(jsonPath("$.clinicalRecord.treatments[0].sessions[0].soapDetails[0][1]")
                        .value("Fortalecimiento (20 min, material: Pesas, Banda elástica); Entrenamiento de marcha "
                                + "(15 min); Ejercicios de equilibrio (10 min, material: Bosu)"));

        String portal = perform(patientAccount, get("/api/portal/treatments/{id}/sessions", treatmentId))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$[0].activitiesPerformed").value("Fortalecimiento, Entrenamiento de marcha, "
                        + "Ejercicios de equilibrio. Movilización lumbar"))
                .andReturn().getResponse().getContentAsString();
        assertThat(portal).doesNotContain("material", "Pesas", "Banda elástica", "Bosu", "WEIGHTS", "equipment");

        register(session("COMPLETED", "\"interventions\":[{\"intervention\":\"STRETCHING\",\"durationMinutes\":5,"
                + "\"materials\":[\"TREADMILL\"]}],"))
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.detail").value("El material no existe en el catálogo."));
        register(session("COMPLETED", "\"interventions\":[{\"intervention\":\"STRETCHING\",\"durationMinutes\":5,"
                + "\"materials\":[\"BOSU\",\"BOSU\"]}],"))
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.detail").value("Un material se repite en la intervención."));
    }

    @Test
    void dryNeedlingNeedsTheConsentOfTheProcedure() throws Exception {
        String needling = "\"interventions\":[{\"intervention\":\"DRY_NEEDLING\",\"durationMinutes\":10}],";
        register(session("COMPLETED", needling)).andExpect(status().isUnprocessableContent())
                .andExpect(jsonPath("$.detail").value("Punción seca necesita el consentimiento del procedimiento: "
                        + "regístrelo en el plan de la valoración antes de aplicarla."));

        perform(physio, post("/api/treatments/{id}/procedure-consents", treatmentId)
                .contentType(MediaType.APPLICATION_JSON)
                .content("{\"intervention\":\"DRY_NEEDLING\",\"consentedOn\":\"" + today + "\"}"))
                .andExpect(status().isCreated());
        register(session("COMPLETED", needling)).andExpect(status().isCreated());
    }

    @Test
    void aCorrectionOfTheSoapDetailsKeepsThePreviousVersion() throws Exception {
        Long sessionId = idOf(register(session("COMPLETED", SOAP)).andExpect(status().isCreated())
                .andReturn().getResponse().getContentAsString());

        perform(physio, put("/api/therapy-sessions/{id}", sessionId).contentType(MediaType.APPLICATION_JSON)
                .content(session("COMPLETED", SOAP.replace("\"GOOD\"", "\"FAIR\""))))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.soap.tolerance").value("FAIR"));
        assertThat(jdbc.queryForObject("""
                SELECT count(*) FROM audit_logs WHERE action = 'UPDATE' AND entity_type = 'TherapySession'
                  AND entity_id = ?""", Integer.class, sessionId)).isEqualTo(1);
        perform(physio, get("/api/therapy-sessions/{id}/versions", sessionId))
                .andExpect(jsonPath("$[*].session.soap.tolerance", contains("FAIR", "GOOD")))
                .andExpect(jsonPath("$[1].session.soap.interventions.length()").value(2));
    }

    // ----- the session from an appointment -----

    @Test
    void aSessionFromAnAppointmentTakesItsDayAndTimeAndMarksItAttended() throws Exception {
        Long appointmentId = insertAppointment(patientId, staffId, pastDay, "09:00", "SCHEDULED");
        LocalDate week = pastDay.with(DayOfWeek.MONDAY);
        perform(physio, get("/api/physio/appointments").param("weekStart", week.toString()))
                .andExpect(jsonPath("$.appointments[?(@.id == " + appointmentId + ")].canRegisterSession")
                        .value(contains(true)));

        String body = register(session("COMPLETED", "\"appointmentId\":" + appointmentId + ","))
                .andExpect(status().isCreated())
                .andExpect(jsonPath("$.appointmentId").value(appointmentId))
                // The day and the time of the appointment, not those of the request
                .andExpect(jsonPath("$.sessionDate").value(pastDay.toString()))
                .andExpect(jsonPath("$.sessionTime").value("09:00:00"))
                .andReturn().getResponse().getContentAsString();

        assertThat(jdbc.queryForObject("SELECT status FROM appointments WHERE id = ?", String.class, appointmentId))
                .isEqualTo("ATTENDED");
        assertThat(jdbc.queryForObject("""
                SELECT count(*) FROM audit_logs WHERE action = 'STATUS_CHANGE' AND entity_type = 'Appointment'
                  AND entity_id = ?""", Integer.class, appointmentId)).isEqualTo(1);
        perform(physio, get("/api/physio/appointments").param("weekStart", week.toString()))
                .andExpect(jsonPath("$.appointments[?(@.id == " + appointmentId + ")].sessionId")
                        .value(contains(idOf(body).intValue())))
                .andExpect(jsonPath("$.appointments[?(@.id == " + appointmentId + ")].canRegisterSession")
                        .value(contains(false)));

        // The same appointment never gets a second session
        register(session("COMPLETED", "\"appointmentId\":" + appointmentId + ","))
                .andExpect(status().isUnprocessableContent())
                .andExpect(jsonPath("$.detail").value("Esa cita ya tiene una sesión registrada."));
        // A correction keeps the day and the time of the appointment
        perform(physio, put("/api/therapy-sessions/{id}", idOf(body)).contentType(MediaType.APPLICATION_JSON)
                .content(session("COMPLETED", "")))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.sessionDate").value(pastDay.toString()));
    }

    @Test
    void anAttendedAppointmentWithoutSessionAlsoTakesOne() throws Exception {
        Long appointmentId = insertAppointment(patientId, staffId, pastDay, "10:00", "ATTENDED");
        register(session("COMPLETED", "\"appointmentId\":" + appointmentId + ","))
                .andExpect(status().isCreated());
        assertThat(jdbc.queryForObject("""
                SELECT count(*) FROM audit_logs WHERE action = 'STATUS_CHANGE' AND entity_type = 'Appointment'
                  AND entity_id = ?""", Integer.class, appointmentId)).isZero();
    }

    @Test
    void anAppointmentOfAnotherPhysiotherapistIsForbiddenAndAudited() throws Exception {
        User other = createUser(Role.PHYSIOTHERAPIST, "Otro Fisio");
        Long otherStaff = TestStaff.insertRecord(jdbc, other.getId(), "Bruno", "Soap " + UUID.randomUUID());
        Long appointmentId = insertAppointment(patientId, otherStaff, pastDay, "11:00", "SCHEDULED");

        register(session("COMPLETED", "\"appointmentId\":" + appointmentId + ","))
                .andExpect(status().isForbidden())
                .andExpect(jsonPath("$.detail").value("Solo el fisioterapeuta de la cita puede registrar su sesión."));
        assertThat(jdbc.queryForObject("""
                SELECT count(*) FROM audit_logs WHERE action = 'ACCESS_DENIED' AND user_id = ?
                  AND entity_type = 'treatments'""", Integer.class, physio.getId())).isEqualTo(1);
        assertThat(jdbc.queryForObject("SELECT status FROM appointments WHERE id = ?", String.class, appointmentId))
                .isEqualTo("SCHEDULED");
    }

    @Test
    void anAppointmentOfAnotherPatientNotStartedOrMissedIsRejected() throws Exception {
        Long otherPatient = TestPatients.insert(jdbc, "Otro", "Paciente " + UUID.randomUUID().toString()
                .substring(0, 6));
        Long ofOther = insertAppointment(otherPatient, staffId, pastDay, "12:00", "SCHEDULED");
        register(session("COMPLETED", "\"appointmentId\":" + ofOther + ","))
                .andExpect(status().isUnprocessableContent())
                .andExpect(jsonPath("$.detail").value("La cita es de otro paciente: registre la sesión en el "
                        + "tratamiento de ese paciente."));

        Long future = insertAppointment(patientId, staffId, weekday(today.plusDays(3), 1), "09:00", "SCHEDULED");
        register(session("COMPLETED", "\"appointmentId\":" + future + ","))
                .andExpect(status().isUnprocessableContent())
                .andExpect(jsonPath("$.detail").value("La sesión de una cita se registra desde su hora de inicio."));

        Long missed = insertAppointment(patientId, staffId, pastDay, "15:00", "NO_SHOW");
        register(session("COMPLETED", "\"appointmentId\":" + missed + ","))
                .andExpect(status().isUnprocessableContent())
                .andExpect(jsonPath("$.detail").value("Solo se registra la sesión de una cita agendada o atendida."));

        register(session("COMPLETED", "\"appointmentId\":999999999,")).andExpect(status().isNotFound());
        assertThat(jdbc.queryForObject("SELECT count(*) FROM therapy_sessions WHERE treatment_id = ?", Integer.class,
                treatmentId)).isZero();
    }

    // ----- portal and export -----

    @Test
    void thePortalSeesTheExercisesAndTheInterventionsButNeverTheOtherSoapDetails() throws Exception {
        register(session("COMPLETED", SOAP)).andExpect(status().isCreated());

        String body = perform(patientAccount, get("/api/portal/treatments/{id}/sessions", treatmentId))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$[0].activitiesPerformed")
                        .value("Terapia manual, Corrientes analgésicas (TENS). Movilización lumbar"))
                .andExpect(jsonPath("$[0].homeExercises[0].name").value("Puente de glúteos"))
                .andExpect(jsonPath("$[0].homeExercises[0].dosage")
                        .value("3 series de 10 repeticiones, 2 veces al día"))
                .andReturn().getResponse().getContentAsString();
        assertThat(body).doesNotContain("tolerance", "GOOD", "comparedToPrevious", "BETTER", "measurements",
                "KNEE_FLEXION", "durationMinutes", "soap");
        List<Map<String, Object>> exercises = JsonPath.read(body, "$[0].homeExercises");
        assertThat(exercises.getFirst().keySet()).containsExactlyInAnyOrder("name", "dosage");
    }

    @Test
    void theClinicalExportHasTheSoapDetails() throws Exception {
        register(session("COMPLETED", SOAP)).andExpect(status().isCreated());
        perform(physio, get("/api/patients/{id}/clinical-record/export.json", patientId))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.clinicalRecord.treatments[0].sessions[0].soapDetails[*][0]", contains(
                        "Comparado con la sesión anterior", "Mediciones", "Tolerancia", "Intervenciones",
                        "Ejercicios para casa")))
                .andExpect(jsonPath("$.clinicalRecord.treatments[0].sessions[0].soapDetails[3][1]")
                        .value("Terapia manual (15 min); Corrientes analgésicas (TENS) (10 min)"));
        perform(physio, get("/api/patients/{id}/clinical-record/export.pdf", patientId)).andExpect(status().isOk());
    }

    @Test
    void theCatalogsHaveTheHomeExercises() throws Exception {
        perform(physio, get("/api/clinical-catalogs"))
                .andExpect(jsonPath("$.homeExercises[?(@.code == 'GLUTE_BRIDGE')].label")
                        .value(contains("Puente de glúteos")))
                .andExpect(jsonPath("$.homeExercises[?(@.code == 'GLUTE_BRIDGE')].group")
                        .value(contains("HIP_PELVIS")))
                // MEJ-18: the groups of the interventions, the material and the new templates
                .andExpect(jsonPath("$.interventionGroups[*].code").value(contains("MANUAL_THERAPY",
                        "THERAPEUTIC_EXERCISE", "NEUROREHABILITATION", "PHYSICAL_AGENTS", "OTHER")))
                .andExpect(jsonPath("$.interventions[?(@.code == 'ELECTRICAL_STIMULATION')].label")
                        .value(contains("Corrientes de estimulación (EMS)")))
                .andExpect(jsonPath("$.interventions[?(@.code == 'STATIONARY_BIKE_EXERCISE')].equipmentType")
                        .value(contains("STATIONARY_BIKE")))
                .andExpect(jsonPath("$.interventions[?(@.code == 'VIRTUAL_REALITY_THERAPY')].group")
                        .value(contains("NEUROREHABILITATION")))
                .andExpect(jsonPath("$.materials[*].code").value(contains("WEIGHTS", "BOSU", "BOBATH_BALL",
                        "ELASTIC_BAND")))
                .andExpect(jsonPath("$.homeExercises[?(@.code == 'BAND_ROW')].label")
                        .value(contains("Remo con banda elástica")))
                .andExpect(jsonPath("$.contraindications[*].code").value(hasItem("EPILEPSY")));
    }

    /** A completed session of yesterday; {@code extra} goes as is at the start of the object. */
    private String session(String status, String extra) {
        return """
                {%s"sessionDate":"%s","sessionTime":"09:30","sessionType":"Fisioterapia lumbar mecánica",
                 "activitiesPerformed":"Movilización lumbar","clinicalObservations":"Buena tolerancia",
                 "patientInstructions":"Calor local","painScore":4,"progressStatus":"IMPROVING",
                 "status":"%s"}""".formatted(extra, today.minusDays(1), status)
                // A key repeated by the extra fields wins as the first one: remove the default
                .replace(extra.contains("\"activitiesPerformed\"")
                        ? "\"activitiesPerformed\":\"Movilización lumbar\"," : "\u0000", "");
    }

    private ResultActions register(String body) throws Exception {
        return perform(physio, post("/api/treatments/{id}/therapy-sessions", treatmentId)
                .contentType(MediaType.APPLICATION_JSON).content(body));
    }

    private Long insertAppointment(Long patient, Long staff, LocalDate date, String start, String status) {
        return jdbc.queryForObject("""
                INSERT INTO appointments (patient_id, staff_record_id, appointment_date, start_time, end_time,
                                          appointment_type, status)
                VALUES (?, ?, ?, CAST(? AS time), CAST(? AS time) + interval '45 minutes', 'FOLLOW_UP', ?)
                RETURNING id""", Long.class, patient, staff, date, start, start, status);
    }

    /** The day itself, or the next one in {@code step} direction, that is not a Sunday (the clinic is closed). */
    private static LocalDate weekday(LocalDate day, int step) {
        return day.getDayOfWeek() == DayOfWeek.SUNDAY ? day.plusDays(step) : day;
    }

    private static Long idOf(String body) {
        return ((Number) JsonPath.read(body, "$.id")).longValue();
    }

    private ResultActions perform(User user, MockHttpServletRequestBuilder request) throws Exception {
        return mockMvc.perform(request.header(HttpHeaders.AUTHORIZATION,
                "Bearer " + tokenService.issue(user, Instant.now()).token()));
    }

    private User createUser(Role role, String fullName) {
        return userRepository.save(User.create("soap-" + UUID.randomUUID() + "@rehabelite.test",
                "not-a-real-hash", fullName, role, null, Instant.now()));
    }

}
