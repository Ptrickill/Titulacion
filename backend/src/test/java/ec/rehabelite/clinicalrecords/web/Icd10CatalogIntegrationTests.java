package ec.rehabelite.clinicalrecords.web;

import static org.assertj.core.api.Assertions.assertThat;
import static org.hamcrest.Matchers.contains;
import static org.hamcrest.Matchers.everyItem;
import static org.hamcrest.Matchers.hasItem;
import static org.hamcrest.Matchers.is;
import static org.hamcrest.Matchers.not;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.put;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import ec.rehabelite.AbstractIntegrationTest;
import ec.rehabelite.TestPatients;
import ec.rehabelite.TestUnique;
import ec.rehabelite.auth.Role;
import ec.rehabelite.auth.application.JwtTokenService;
import ec.rehabelite.auth.domain.User;
import ec.rehabelite.auth.domain.UserRepository;
import java.io.IOException;
import java.io.InputStream;
import java.nio.charset.StandardCharsets;
import java.time.Instant;
import java.util.ArrayList;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.UUID;
import java.util.regex.Matcher;
import java.util.regex.Pattern;
import java.util.stream.Collectors;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.webmvc.test.autoconfigure.AutoConfigureMockMvc;
import org.springframework.core.io.ClassPathResource;
import org.springframework.http.HttpHeaders;
import org.springframework.http.MediaType;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.test.web.servlet.ResultActions;
import org.springframework.test.web.servlet.request.MockHttpServletRequestBuilder;

/**
 * MEJ-23 (D164–D169): the full ICD-10 list of the DEIS (V31). Every code is loaded, but only the principal ones without
 * U82–U85 can be chosen: the search offers only those, frequent first, and the plan rejects the others with a 422
 * unless the treatment already had that code. The 152 codes of V2 and V25 stay principal, selectable and frequent.
 */
@AutoConfigureMockMvc
class Icd10CatalogIntegrationTests extends AbstractIntegrationTest {

    private static final String NOT_SELECTABLE =
            "Ese código CIE-10 no se puede usar como diagnóstico principal. Elija otro del catálogo.";
    /** A code inserted by V2 or V25: {@code ('M54.5', 'Lumbago…')} or, aligned, {@code ('G20',   'Enfermedad…')}. */
    private static final Pattern INSERTED_CODE = Pattern.compile("\\('([A-Z][0-9]{2}(?:\\.[0-9])?)', +'");

    @Autowired
    private MockMvc mockMvc;

    @Autowired
    private UserRepository userRepository;

    @Autowired
    private JwtTokenService tokenService;

    @Autowired
    private JdbcTemplate jdbc;

    private User physio;

    @BeforeEach
    void setUp() {
        physio = userRepository.save(User.create("cie10-" + UUID.randomUUID() + "@rehabelite.test",
                "not-a-real-hash", "Fisio Catálogo " + TestUnique.letters(6), Role.PHYSIOTHERAPIST, null,
                Instant.now()));
    }

    @Test
    void loadsTheWholeListOfTheDeisWithItsKindsAndTheSelectableCodes() {
        assertThat(jdbc.queryForObject("SELECT count(*) FROM icd10_diagnoses", Integer.class)).isEqualTo(12_548);
        Map<String, Integer> byKind = jdbc.queryForList(
                "SELECT code_kind, count(*) AS total FROM icd10_diagnoses GROUP BY code_kind").stream()
                .collect(Collectors.toMap(row -> (String) row.get("code_kind"),
                        row -> ((Number) row.get("total")).intValue()));
        assertThat(byKind).containsExactlyInAnyOrderEntriesOf(
                Map.of("PRINCIPAL", 8_910, "COMPLEMENTARY", 331, "EXTERNAL_CAUSE", 3_307));
        assertThat(count("selectable")).isEqualTo(8_891);
        assertThat(count("code_kind = 'PRINCIPAL' AND NOT selectable AND left(code, 3) BETWEEN 'U82' AND 'U85'"))
                .isEqualTo(19);
        assertThat(count("frequent")).isEqualTo(155);
        assertThat(count("frequent AND NOT selectable")).isZero();
        // The category is the first three characters; a code of three has none
        assertThat(count("length(code) > 3 AND parent_code <> left(code, 3)")).isZero();
        assertThat(count("length(code) = 3 AND parent_code IS NOT NULL")).isZero();
        assertThat(jdbc.queryForObject("SELECT description FROM icd10_diagnoses WHERE code = 'G20'", String.class))
                .isEqualTo("Enfermedad de Parkinson");
    }

    /**
     * Daniel's check before V31: the 152 codes that V2 and V25 loaded (and that treatments may already have) are in
     * the principal-diagnosis sheet, outside U82–U85, so they can still be chosen. Read from the migrations
     * themselves, so the list cannot drift from what was loaded.
     */
    @Test
    void theCodesLoadedBeforeTheFullListArePrincipalSelectableAndFrequent() throws IOException {
        Set<String> loaded = new LinkedHashSet<>(insertedCodes("V2__icd10_initial_catalog.sql"));
        loaded.addAll(insertedCodes("V25__icd10_physiotherapy_catalog.sql"));
        assertThat(loaded).hasSize(152).contains("I69.0", "I69.4", "T90.5", "T91.3", "Z47.8", "Z50.1", "Z96.6",
                "Z98.1");

        List<String> offered = jdbc.queryForList("""
                SELECT code FROM icd10_diagnoses
                WHERE code = ANY(?) AND code_kind = 'PRINCIPAL' AND selectable AND frequent""", String.class,
                (Object) loaded.toArray(String[]::new));
        assertThat(offered).containsExactlyInAnyOrderElementsOf(loaded);
        assertThat(jdbc.queryForList("""
                SELECT code FROM icd10_diagnoses WHERE frequent AND NOT (code = ANY(?)) ORDER BY code""",
                String.class, (Object) loaded.toArray(String[]::new)))
                .containsExactly("G21.4", "M79.7", "R29.6");
    }

    @Test
    void theSearchOffersTheFrequentCodesFirstAndAcceptsTheCodeWithoutItsDotOrWithTheX() throws Exception {
        // M54.0 and M54.8 are not frequent: they follow the seven frequent M54
        diagnoses("m54")
                .andExpect(jsonPath("$[*].code").value(contains("M54.1", "M54.2", "M54.3", "M54.4", "M54.5", "M54.6",
                        "M54.9", "M54.0", "M54.8")))
                .andExpect(jsonPath("$[0].frequent").value(true))
                .andExpect(jsonPath("$[7].frequent").value(false));
        diagnoses("M545").andExpect(jsonPath("$[*].code").value(contains("M54.5")));
        diagnoses("m54.5").andExpect(jsonPath("$[*].code").value(contains("M54.5")));
        diagnoses("G20X")
                .andExpect(jsonPath("$[*].code").value(contains("G20")))
                .andExpect(jsonPath("$[0].description").value("Enfermedad de Parkinson"));
        diagnoses("fibromialgia")
                .andExpect(jsonPath("$[0].code").value("M79.7"))
                .andExpect(jsonPath("$[0].frequent").value(true));
        // Without a search, the frequent ones
        diagnoses("")
                .andExpect(jsonPath("$.length()").value(20))
                .andExpect(jsonPath("$[*].frequent").value(everyItem(is(true))));
        // A description term: the frequent first, then the rest, at most 20
        diagnoses("rodilla").andExpect(jsonPath("$.length()").value(20))
                .andExpect(jsonPath("$[0].frequent").value(true));
    }

    @Test
    void theSearchNeverOffersTheAsteriskTheExternalCausesNorU82ToU85() throws Exception {
        diagnoses("G99.0").andExpect(jsonPath("$[*].code").value(not(hasItem("G99.0"))));
        diagnoses("V01").andExpect(jsonPath("$.length()").value(0));
        diagnoses("U82").andExpect(jsonPath("$.length()").value(0));
        diagnoses("resistencia a penicilina").andExpect(jsonPath("$[*].code").value(not(hasItem("U82.0"))));
        diagnoses("aneurisma de la aorta en enfermedades")
                .andExpect(jsonPath("$[*].code").value(not(hasItem("I79.0"))));
    }

    @Test
    void thePlanRejectsACodeThatCannotBeChosenButKeepsTheOneTheTreatmentAlreadyHas() throws Exception {
        Long treatmentId = treatmentInAssessment();
        for (String code : List.of("G99.0", "V01.0", "U82.0")) {
            savePlan(treatmentId, code)
                    .andExpect(status().isUnprocessableContent())
                    .andExpect(jsonPath("$.detail").value(NOT_SELECTABLE));
        }
        savePlan(treatmentId, "G20X").andExpect(status().isUnprocessableContent())
                .andExpect(jsonPath("$.detail").value("El diagnóstico CIE-10 no existe en el catálogo."));
        savePlan(treatmentId, "M79.7").andExpect(status().isOk())
                .andExpect(jsonPath("$.diagnosisCode").value("M79.7"))
                .andExpect(jsonPath("$.diagnosisDescription").value("Fibromialgia"));

        // A treatment saved with a code that can no longer be chosen keeps it while it does not change
        jdbc.update("UPDATE treatments SET diagnosis_code = 'G99.0' WHERE id = ?", treatmentId);
        savePlan(treatmentId, "g99.0").andExpect(status().isOk())
                .andExpect(jsonPath("$.diagnosisCode").value("G99.0"));
        savePlan(treatmentId, "G20").andExpect(status().isOk());
        savePlan(treatmentId, "G99.0").andExpect(status().isUnprocessableContent())
                .andExpect(jsonPath("$.detail").value(NOT_SELECTABLE));
    }

    /** D169: after ANALYZE, the description and the code prefix use their indexes of V30. */
    @Test
    void theSearchPredicatesUseTheirIndexes() {
        jdbc.execute("ANALYZE icd10_diagnoses");
        assertThat(plan("normalize_text(description) LIKE '%' || normalize_text('ciatica') || '%'"))
                .contains("ix_icd10_diagnoses_description_trgm");
        assertThat(plan("replace(code, '.', '') LIKE 'M54' || '%'")).contains("ix_icd10_diagnoses_code_prefix");
    }

    private String plan(String predicate) {
        return String.join("\n", jdbc.queryForList(
                "EXPLAIN SELECT code FROM icd10_diagnoses WHERE " + predicate, String.class));
    }

    private Integer count(String predicate) {
        return jdbc.queryForObject("SELECT count(*) FROM icd10_diagnoses WHERE " + predicate, Integer.class);
    }

    private static List<String> insertedCodes(String migration) throws IOException {
        try (InputStream in = new ClassPathResource("db/migration/" + migration).getInputStream()) {
            Matcher matcher = INSERTED_CODE.matcher(new String(in.readAllBytes(), StandardCharsets.UTF_8));
            List<String> codes = new ArrayList<>();
            while (matcher.find()) {
                codes.add(matcher.group(1));
            }
            return codes;
        }
    }

    private Long treatmentInAssessment() throws Exception {
        Long patientId = TestPatients.insert(jdbc, "Rosa", "Catálogo " + TestUnique.letters(8));
        perform(post("/api/patients/{id}/clinical-record", patientId).contentType(MediaType.APPLICATION_JSON)
                .content("{\"treatment\":{\"chiefComplaint\":\"Dolor generalizado\"}}"))
                .andExpect(status().isCreated());
        return jdbc.queryForObject("""
                SELECT t.id FROM treatments t JOIN clinical_records r ON r.id = t.clinical_record_id
                WHERE r.patient_id = ?""", Long.class, patientId);
    }

    private ResultActions savePlan(Long treatmentId, String code) throws Exception {
        return perform(put("/api/treatments/{id}/plan", treatmentId).contentType(MediaType.APPLICATION_JSON)
                .content("{\"diagnosisCode\":\"%s\",\"severity\":\"MODERATE\",\"plannedSessions\":10}"
                        .formatted(code)));
    }

    private ResultActions diagnoses(String query) throws Exception {
        return perform(get("/api/icd10-diagnoses").param("q", query)).andExpect(status().isOk());
    }

    private ResultActions perform(MockHttpServletRequestBuilder request) throws Exception {
        return mockMvc.perform(request.header(HttpHeaders.AUTHORIZATION,
                "Bearer " + tokenService.issue(physio, Instant.now()).token()));
    }

}
