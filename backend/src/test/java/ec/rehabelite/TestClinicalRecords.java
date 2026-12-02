package ec.rehabelite;

import java.util.regex.Matcher;
import java.util.regex.Pattern;
import org.springframework.jdbc.core.JdbcTemplate;

/** Request bodies of the clinical record and its treatments (HU-07) for the integration tests; synthetic data. */
public final class TestClinicalRecords {

    public static final String TREATMENT = """
            {"diagnosisCode":"M54.5","chiefComplaint":"Dolor lumbar al levantar peso",
             "currentIllness":"Tres semanas de evolución","referringPhysician":"Dr. Carlos Andrade",
             "complementaryTests":"Radiografía lumbar","severity":"MODERATE","painType":"Punzante",
             "painLocation":"Región lumbar","initialPainScore":6,"painFrequency":"Intermitente",
             "sessionFrequency":"3 veces por semana","goal":"Reducir el dolor","plannedSessions":10}""";

    private TestClinicalRecords() {
    }

    /**
     * MEJ-13: a record or a treatment created through the API starts IN_ASSESSMENT with only its chief complaint. The
     * tests written before MEJ-13 need it as it was then: ACTIVE, with the diagnosis, the severity, the initial EVA and
     * the planned sessions of their request body. This completes the patient's treatment in assessment with them, by
     * SQL in the table and in its versions (treatments_aud), as if it had been created that way. Nothing happens if
     * the patient has no treatment in assessment (the creation was rejected). The assessment flow itself is tested
     * through the API in AdmissionFlowIntegrationTests. The free texts of the old request (current illness, tests, pain
     * and session texts, goal), which a new treatment no longer takes, are restored too.
     */
    public static void assessAsBefore(JdbcTemplate jdbc, Long patientId, String body) {
        String diagnosis = text(body, "diagnosisCode", "M54.5");
        String severity = text(body, "severity", "MODERATE");
        int painScore = Integer.parseInt(text(body, "initialPainScore", "6"));
        int sessions = Integer.parseInt(text(body, "plannedSessions", "10"));
        Long treatmentId = jdbc.query("""
                SELECT t.id FROM treatments t JOIN clinical_records r ON r.id = t.clinical_record_id
                WHERE r.patient_id = ? AND t.status = 'IN_ASSESSMENT'""",
                rs -> rs.next() ? rs.getLong(1) : null, patientId);
        if (treatmentId == null) {
            return;
        }
        for (String table : new String[] {"treatments", "treatments_aud"}) {
            jdbc.update("UPDATE " + table + """
                     SET diagnosis_code = ?, severity = ?, initial_pain_score = ?, planned_sessions = ?,
                        status = 'ACTIVE', current_illness = ?, complementary_tests = ?, goal = ?, pain_type = ?,
                        pain_location = ?, pain_frequency = ?, session_frequency = ?
                    WHERE id = ?""", diagnosis, severity, painScore, sessions,
                    encrypted(body, "currentIllness"), encrypted(body, "complementaryTests"), encrypted(body, "goal"),
                    text(body, "painType", null), text(body, "painLocation", null), text(body, "painFrequency", null),
                    text(body, "sessionFrequency", null), treatmentId);
        }
    }

    /** The free texts of the request before MEJ-08 are encrypted columns (MEJ-06). */
    private static String encrypted(String body, String property) {
        String value = text(body, property, null);
        return value == null ? null : TestClinicalText.encrypt(value);
    }

    private static String text(String body, String property, String fallback) {
        Matcher matcher = Pattern.compile("\"" + property + "\"\\s*:\\s*\"?([^\",}]+)").matcher(body);
        return matcher.find() ? matcher.group(1).strip() : fallback;
    }

    /** POST /api/patients/{id}/clinical-record: habits and history with the first treatment. */
    public static String record(String habits) {
        return """
                {"habits":"%s","physicalActivity":"Camina 30 minutos","allergies":"Ninguna conocida",
                 "currentMedication":"Ibuprofeno 400 mg","personalHistory":"Hipertensión controlada",
                 "surgicalHistory":"Apendicectomía (2010)","familyHistory":"Madre con artrosis","treatment":%s}"""
                .formatted(habits, TREATMENT);
    }

}
