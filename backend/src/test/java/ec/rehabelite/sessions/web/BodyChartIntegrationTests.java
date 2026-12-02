package ec.rehabelite.sessions.web;

import static org.assertj.core.api.Assertions.assertThat;
import static org.hamcrest.Matchers.contains;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.put;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import com.jayway.jsonpath.JsonPath;
import ec.rehabelite.AbstractIntegrationTest;
import ec.rehabelite.TestClinicalRecords;
import ec.rehabelite.TestPatients;
import ec.rehabelite.TestSessions;
import ec.rehabelite.auth.Role;
import ec.rehabelite.auth.application.JwtTokenService;
import ec.rehabelite.auth.domain.User;
import ec.rehabelite.auth.domain.UserRepository;
import ec.rehabelite.clinicalrecords.BodyZone;
import ec.rehabelite.shared.domain.ClinicCalendar;
import jakarta.persistence.EntityManagerFactory;
import java.time.Clock;
import java.time.Instant;
import java.time.LocalDate;
import java.util.List;
import java.util.Map;
import java.util.UUID;
import org.hibernate.SessionFactory;
import org.hibernate.stat.Statistics;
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
 * MEJ-09: the interactive body chart of pain. The pain map of the initial assessment and of each session (validation,
 * audit, versions and codes stored without encryption), the evolution for the physiotherapist with a fixed number of
 * statements, the simplified version of the portal (only zones and intensity), the permissions and the clinical export.
 */
@AutoConfigureMockMvc
class BodyChartIntegrationTests extends AbstractIntegrationTest {

    private static final String RECORD = """
            {"treatment":{"diagnosisCode":"M54.5","chiefComplaint":"Dolor lumbar al levantar peso",
             "referringPhysician":"Dr. Carlos Andrade","severity":"MODERATE","initialPainScore":7,
             "plannedSessions":10}}""";

    private static final String KNEE_RADIATING = """
            {"zone":"KNEE_FRONT_LEFT","intensity":6,"types":["TINGLING","SHARP","SHARP"],"pattern":"INTERMITTENT",
             "depth":"DEEP","radiatesTo":"CALF_LEFT"}""";

    private static final String LUMBAR = """
            {"zone":"LUMBAR_SPINE","intensity":8,"types":["DULL"],"pattern":"CONSTANT"}""";

    @Autowired
    private MockMvc mockMvc;

    @Autowired
    private UserRepository userRepository;

    @Autowired
    private JwtTokenService tokenService;

    @Autowired
    private JdbcTemplate jdbc;

    @Autowired
    private EntityManagerFactory entityManagerFactory;

    private User physio;
    private User patientAccount;
    private Long patientId;
    private Long treatmentId;
    private LocalDate today;

    @BeforeEach
    void setUp() throws Exception {
        today = ClinicCalendar.today(Clock.systemUTC());
        physio = createUser(Role.PHYSIOTHERAPIST, "Fisio Mapa");
        patientAccount = createUser(Role.PATIENT, "Paciente Mapa");
        patientId = TestPatients.insert(jdbc, "Rosa", "Mapa " + UUID.randomUUID().toString().substring(0, 6));
        jdbc.update("UPDATE patients SET portal_user_id = ? WHERE id = ?", patientAccount.getId(), patientId);
        perform(physio, post("/api/patients/{id}/clinical-record", patientId).contentType(MediaType.APPLICATION_JSON)
                .content(RECORD)).andExpect(status().isCreated());
        TestClinicalRecords.assessAsBefore(jdbc, patientId, RECORD);
        treatmentId = jdbc.queryForObject("""
                SELECT t.id FROM treatments t JOIN clinical_records r ON r.id = t.clinical_record_id
                WHERE r.patient_id = ?""", Long.class, patientId);
    }

    // ----- the pain map of the initial assessment -----

    @Test
    void theInitialAssessmentRecordsItsPainMapAndStartsTheAssessment() throws Exception {
        putInitialMap("[" + KNEE_RADIATING + "," + LUMBAR + "]")
                .andExpect(status().isOk())
                // In the order of the catalog, each kind of pain once and in its order
                .andExpect(jsonPath("$[0].zone").value("KNEE_FRONT_LEFT"))
                .andExpect(jsonPath("$[0].types").value(contains("SHARP", "TINGLING")))
                .andExpect(jsonPath("$[0].radiatesTo").value("CALF_LEFT"))
                .andExpect(jsonPath("$[1].zone").value("LUMBAR_SPINE"))
                .andExpect(jsonPath("$[1].depth").doesNotExist());
        Long assessmentId = jdbc.queryForObject("SELECT id FROM assessments WHERE treatment_id = ? AND kind = "
                + "'INITIAL'", Long.class, treatmentId);
        assertThat(audits("CREATE", "Assessment", assessmentId)).isEqualTo(1);

        perform(physio, get("/api/treatments/{id}/assessment", treatmentId))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.initialPainMap.length()").value(2))
                .andExpect(jsonPath("$.initialPainMap[1].intensity").value(8))
                // The assessment started today, with the examination still empty
                .andExpect(jsonPath("$.initialAssessment.assessedOn").value(today.toString()))
                .andExpect(jsonPath("$.initialAssessment.rom.length()").value(0));

        // Codes and numbers of a closed catalog, stored as they are (not encrypted)
        assertThat(jdbc.queryForObject("SELECT zone_code || '|' || pain_types || '|' || radiates_to FROM "
                + "assessment_pain_zones WHERE assessment_id = ? AND zone_code = 'KNEE_FRONT_LEFT'", String.class,
                assessmentId)).isEqualTo("KNEE_FRONT_LEFT|SHARP,TINGLING|CALF_LEFT");

        // The same zones in another order change nothing; a real change is an UPDATE with a new version
        putInitialMap("[" + LUMBAR + "," + KNEE_RADIATING + "]").andExpect(status().isOk());
        assertThat(audits("UPDATE", "Assessment", assessmentId)).isZero();
        putInitialMap("[" + LUMBAR + "]").andExpect(status().isOk());
        assertThat(audits("UPDATE", "Assessment", assessmentId)).isEqualTo(1);
        assertThat(jdbc.queryForObject("SELECT count(DISTINCT rev) FROM assessment_pain_zones_aud WHERE "
                + "assessment_id = ?", Integer.class, assessmentId)).isEqualTo(2);

        // Recorded without zones: nothing hurts (not the same as not recorded)
        putInitialMap("[]").andExpect(status().isOk()).andExpect(jsonPath("$.length()").value(0));
        perform(physio, get("/api/treatments/{id}/assessment", treatmentId))
                .andExpect(jsonPath("$.initialPainMap.length()").value(0));
        // Saving the examination later keeps the map
        perform(physio, put("/api/treatments/{id}/initial-assessment", treatmentId)
                .contentType(MediaType.APPLICATION_JSON).content("{\"assessedOn\":\"" + today + "\"}"))
                .andExpect(status().isOk());
        putInitialMap("[" + LUMBAR + "]").andExpect(status().isOk());
        perform(physio, put("/api/treatments/{id}/initial-assessment", treatmentId)
                .contentType(MediaType.APPLICATION_JSON).content("{\"assessedOn\":\"" + today + "\","
                        + "\"findings\":[\"EDEMA\"]}"))
                .andExpect(status().isOk());
        perform(physio, get("/api/treatments/{id}/assessment", treatmentId))
                .andExpect(jsonPath("$.initialPainMap[0].zone").value("LUMBAR_SPINE"))
                .andExpect(jsonPath("$.initialAssessment.findings").value(contains("EDEMA")));
    }

    @Test
    void thePainMapChecksItsZones() throws Exception {
        putInitialMap("[" + LUMBAR + "," + LUMBAR + "]")
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.detail").value("Una zona se repite en el mapa del dolor: Columna lumbar."));
        putInitialMap("[{\"zone\":\"LUMBAR_SPINE\",\"intensity\":11}]").andExpect(status().isBadRequest());
        putInitialMap("[{\"zone\":\"LUMBAR_SPINE\",\"intensity\":4,\"radiatesTo\":\"LUMBAR_SPINE\"}]")
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.detail").value("Una zona no puede irradiar hacia sí misma."));
        putInitialMap("[{\"zone\":\"NOSE\",\"intensity\":4}]").andExpect(status().isBadRequest());
        assertThat(jdbc.queryForObject("SELECT count(*) FROM assessments WHERE treatment_id = ?", Integer.class,
                treatmentId)).isZero();

        jdbc.update("UPDATE treatments SET status = 'COMPLETED' WHERE id = ?", treatmentId);
        putInitialMap("[" + LUMBAR + "]")
                .andExpect(status().isUnprocessableContent())
                .andExpect(jsonPath("$.detail").value("Solo se edita la valoración de un tratamiento activo o en valoración."));
    }

    // ----- the pain map of a session -----

    @Test
    void aSessionRecordsItsOptionalPainMapAndItsCorrectionKeepsTheVersions() throws Exception {
        String registered = registerSession("09:00", 6, "COMPLETED", "[" + KNEE_RADIATING + "]")
                .andExpect(status().isCreated())
                .andExpect(jsonPath("$.painMap[0].zone").value("KNEE_FRONT_LEFT"))
                .andExpect(jsonPath("$.painMap[0].pattern").value("INTERMITTENT"))
                .andReturn().getResponse().getContentAsString();
        Long sessionId = ((Number) JsonPath.read(registered, "$.id")).longValue();
        assertThat(jdbc.queryForObject("SELECT pain_map_recorded FROM therapy_sessions WHERE id = ?", Boolean.class,
                sessionId)).isTrue();

        perform(physio, get("/api/therapy-sessions/{id}", sessionId))
                .andExpect(jsonPath("$.painMap[0].radiatesTo").value("CALF_LEFT"));
        // A page of sessions reads no zones
        perform(physio, get("/api/treatments/{id}/therapy-sessions", treatmentId))
                .andExpect(jsonPath("$.content[0].painMap").doesNotExist());

        // Correcting only the map is a correction: UPDATE, and Envers keeps the previous map
        String corrected = TestSessions.body(today, "09:00", 6, "COMPLETED")
                .replaceFirst("\\{", "{\"painMap\":[" + LUMBAR + "],");
        perform(physio, put("/api/therapy-sessions/{id}", sessionId).contentType(MediaType.APPLICATION_JSON)
                .content(corrected))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.painMap.length()").value(1))
                .andExpect(jsonPath("$.painMap[0].zone").value("LUMBAR_SPINE"));
        assertThat(audits("UPDATE", "TherapySession", sessionId)).isEqualTo(1);
        perform(physio, put("/api/therapy-sessions/{id}", sessionId).contentType(MediaType.APPLICATION_JSON)
                .content(corrected)).andExpect(status().isOk());
        assertThat(audits("UPDATE", "TherapySession", sessionId)).isEqualTo(1);
        perform(physio, get("/api/therapy-sessions/{id}/versions", sessionId))
                .andExpect(jsonPath("$.length()").value(2))
                .andExpect(jsonPath("$[0].session.painMap[0].zone").value("LUMBAR_SPINE"))
                .andExpect(jsonPath("$[1].session.painMap[0].zone").value("KNEE_FRONT_LEFT"));

        // Without a map: not recorded
        String withoutMap = registerSession("10:00", 5, "COMPLETED", null)
                .andExpect(status().isCreated())
                .andExpect(jsonPath("$.painMap").doesNotExist())
                .andReturn().getResponse().getContentAsString();
        assertThat(jdbc.queryForObject("SELECT pain_map_recorded FROM therapy_sessions WHERE id = ?", Boolean.class,
                ((Number) JsonPath.read(withoutMap, "$.id")).longValue())).isFalse();

        // Only a session that took place has a pain map
        registerSession("11:00", 5, "NO_SHOW", "[" + LUMBAR + "]")
                .andExpect(status().isUnprocessableContent())
                .andExpect(jsonPath("$.detail").value("El mapa del dolor solo se registra en una sesión realizada."));
    }

    // ----- the evolution -----

    @Test
    void theBodyChartShowsTheInitialMapAndTheSessionsThatRecordedOne() throws Exception {
        perform(physio, get("/api/treatments/{id}/body-chart", treatmentId))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.points.length()").value(0));

        putInitialMap("[" + KNEE_RADIATING + "," + LUMBAR + "]").andExpect(status().isOk());
        registerSession("11:00", 5, "COMPLETED", "[" + LUMBAR.replace("8", "5") + "]").andExpect(status().isCreated());
        registerSession("09:00", 6, "COMPLETED", null).andExpect(status().isCreated());
        registerSession("10:00", 4, "COMPLETED", "[]").andExpect(status().isCreated());

        perform(physio, get("/api/treatments/{id}/body-chart", treatmentId))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.treatmentId").value(treatmentId))
                .andExpect(jsonPath("$.patientId").value(patientId))
                .andExpect(jsonPath("$.active").value(true))
                .andExpect(jsonPath("$.points[*].label").value(contains("Evaluación inicial", "Sesión 3", "Sesión 1")))
                .andExpect(jsonPath("$.points[0].sessionId").doesNotExist())
                .andExpect(jsonPath("$.points[0].zones[0].types").value(contains("SHARP", "TINGLING")))
                .andExpect(jsonPath("$.points[1].zones.length()").value(0))
                .andExpect(jsonPath("$.points[2].zones[0].intensity").value(5));
        assertThat(audits("READ", "Treatment", treatmentId)).isEqualTo(2);
        perform(physio, get("/api/treatments/{id}/body-chart", 999_999_999L)).andExpect(status().isNotFound());
    }

    @Test
    void theBodyChartNeedsTheSameStatementsWhateverTheNumberOfMaps() throws Exception {
        putInitialMap("[" + LUMBAR + "]").andExpect(status().isOk());
        registerSession("08:00", 6, "COMPLETED", "[" + LUMBAR + "]").andExpect(status().isCreated());
        long one = statementsToReadTheBodyChart();
        // The token, the treatment, the initial map, the session maps and the audit entry
        assertThat(one).isLessThanOrEqualTo(5);

        String[] times = {"09:00", "10:00", "11:00", "12:00", "13:00"};
        for (String time : times) {
            registerSession(time, 5, "COMPLETED", "[" + KNEE_RADIATING + "," + LUMBAR + "]")
                    .andExpect(status().isCreated());
        }
        assertThat(statementsToReadTheBodyChart()).isEqualTo(one);
    }

    // ----- the portal -----

    @Test
    void thePortalSeesOnlyTheZonesAndTheirIntensity() throws Exception {
        putInitialMap("[" + KNEE_RADIATING + "]").andExpect(status().isOk());
        registerSession("09:00", 4, "COMPLETED", "[" + LUMBAR + "]").andExpect(status().isCreated());

        String body = perform(patientAccount, get("/api/portal/treatments/{id}/body-chart", treatmentId))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$[*].label").value(contains("Evaluación inicial", "Sesión 1")))
                .andExpect(jsonPath("$[0].zones[0].zone").value("KNEE_FRONT_LEFT"))
                .andExpect(jsonPath("$[0].zones[0].intensity").value(6))
                .andReturn().getResponse().getContentAsString();
        List<Map<String, Object>> maps = JsonPath.read(body, "$");
        assertThat(maps).allSatisfy(map -> assertThat(map).containsOnlyKeys("label", "date", "zones"));
        List<Map<String, Object>> zones = JsonPath.read(body, "$[*].zones[*]");
        assertThat(zones).allSatisfy(zone -> assertThat(zone).containsOnlyKeys("zone", "intensity"));
        // Never the kinds of pain nor where it radiates
        assertThat(body).doesNotContain("SHARP", "TINGLING", "CALF_LEFT", "INTERMITTENT", "DEEP");
        assertThat(jdbc.queryForObject("SELECT count(*) FROM audit_logs WHERE user_id = ? AND action = 'READ' "
                + "AND entity_type = 'Treatment' AND entity_id = ?", Integer.class, patientAccount.getId(),
                treatmentId)).isEqualTo(1);

        // The treatment of another patient: 403, audited
        User other = createUser(Role.PATIENT, "Otra Paciente");
        Long otherPatient = TestPatients.insert(jdbc, "Ana", "Otra " + UUID.randomUUID().toString().substring(0, 6));
        jdbc.update("UPDATE patients SET portal_user_id = ? WHERE id = ?", other.getId(), otherPatient);
        perform(other, get("/api/portal/treatments/{id}/body-chart", treatmentId))
                .andExpect(status().isForbidden())
                .andExpect(jsonPath("$.detail").value("No tiene acceso a ese tratamiento."));
    }

    // ----- permissions, catalog and export -----

    @Test
    void onlyThePhysiotherapistRecordsAndReadsTheMaps() throws Exception {
        for (Role role : List.of(Role.ADMINISTRATOR, Role.OPERATIONS_DIRECTOR, Role.PATIENT)) {
            User user = createUser(role, "Sin Acceso");
            perform(user, get("/api/treatments/{id}/body-chart", treatmentId)).andExpect(status().isForbidden());
            perform(user, put("/api/treatments/{id}/initial-assessment/pain-map", treatmentId)
                    .contentType(MediaType.APPLICATION_JSON).content("{\"zones\":[]}"))
                    .andExpect(status().isForbidden());
            assertThat(jdbc.queryForObject("SELECT count(*) FROM audit_logs WHERE user_id = ? "
                    + "AND action = 'ACCESS_DENIED'", Integer.class, user.getId())).isEqualTo(2);
        }
        for (Role role : List.of(Role.ADMINISTRATOR, Role.OPERATIONS_DIRECTOR, Role.PHYSIOTHERAPIST)) {
            perform(createUser(role, "Sin Portal"), get("/api/portal/treatments/{id}/body-chart", treatmentId))
                    .andExpect(status().isForbidden());
        }
    }

    @Test
    void theCatalogsHaveTheZonesOfTheSilhouetteAndTheKindsOfPain() throws Exception {
        perform(physio, get("/api/clinical-catalogs"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.bodyZones.length()").value(BodyZone.values().length))
                .andExpect(jsonPath("$.bodyZones[?(@.code == 'CALF_LEFT')].view").value(contains("BACK")))
                .andExpect(jsonPath("$.bodyZones[?(@.code == 'CALF_LEFT')].side").value(contains("LEFT")))
                .andExpect(jsonPath("$.painTypes[*].label").value(contains("Sordo", "Punzante", "Quemante",
                        "Hormigueo", "Entumecimiento", "Rigidez")))
                .andExpect(jsonPath("$.painPatterns[*].code").value(contains("CONSTANT", "INTERMITTENT")))
                .andExpect(jsonPath("$.painDepths[*].code").value(contains("SUPERFICIAL", "DEEP")));
    }

    @Test
    void theClinicalExportHasThePainMaps() throws Exception {
        putInitialMap("[" + KNEE_RADIATING + "]").andExpect(status().isOk());
        registerSession("09:00", 4, "COMPLETED", "[]").andExpect(status().isCreated());
        registerSession("10:00", 4, "COMPLETED", "[" + LUMBAR + "]").andExpect(status().isCreated());

        perform(physio, get("/api/patients/{id}/clinical-record/export.json", patientId))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.clinicalRecord.treatments[0].assessment[?(@.title == "
                        + "'Mapa del dolor de la valoración inicial')].entries[0].label")
                        .value(contains("Rodilla izquierda (frente)")))
                .andExpect(jsonPath("$.clinicalRecord.treatments[0].assessment[?(@.title == "
                        + "'Mapa del dolor de la valoración inicial')].entries[0].value")
                        .value(contains("EVA 6, punzante, hormigueo, intermitente, profundo, irradia a pantorrilla "
                                + "izquierda (espalda)")))
                .andExpect(jsonPath("$.clinicalRecord.treatments[0].sessions[0].painMap.length()").value(0))
                .andExpect(jsonPath("$.clinicalRecord.treatments[0].sessions[1].painMap[0]")
                        .value("Columna lumbar (espalda): EVA 8, sordo, constante"));
        perform(physio, get("/api/patients/{id}/clinical-record/export.pdf", patientId)).andExpect(status().isOk());
    }

    private ResultActions putInitialMap(String zones) throws Exception {
        return perform(physio, put("/api/treatments/{id}/initial-assessment/pain-map", treatmentId)
                .contentType(MediaType.APPLICATION_JSON).content("{\"zones\":" + zones + "}"));
    }

    /** A session of today at the given time; {@code painMap} is the JSON array of zones, or null without a map. */
    private ResultActions registerSession(String time, int painScore, String status, String painMap)
            throws Exception {
        String body = TestSessions.body(today, time, painScore, status);
        if (painMap != null) {
            body = body.replaceFirst("\\{", "{\"painMap\":" + painMap + ",");
        }
        return perform(physio, post("/api/treatments/{id}/therapy-sessions", treatmentId)
                .contentType(MediaType.APPLICATION_JSON).content(body));
    }

    private long statementsToReadTheBodyChart() throws Exception {
        Statistics statistics = entityManagerFactory.unwrap(SessionFactory.class).getStatistics();
        statistics.clear();
        perform(physio, get("/api/treatments/{id}/body-chart", treatmentId)).andExpect(status().isOk());
        return statistics.getPrepareStatementCount();
    }

    private int audits(String action, String entity, Long id) {
        return jdbc.queryForObject("""
                SELECT count(*) FROM audit_logs WHERE action = ? AND entity_type = ? AND entity_id = ?""",
                Integer.class, action, entity, id);
    }

    private ResultActions perform(User user, MockHttpServletRequestBuilder request) throws Exception {
        return mockMvc.perform(request.header(HttpHeaders.AUTHORIZATION,
                "Bearer " + tokenService.issue(user, Instant.now()).token()));
    }

    private User createUser(Role role, String fullName) {
        return userRepository.save(User.create("mapa-" + UUID.randomUUID() + "@rehabelite.test",
                "not-a-real-hash", fullName, role, null, Instant.now()));
    }

}
