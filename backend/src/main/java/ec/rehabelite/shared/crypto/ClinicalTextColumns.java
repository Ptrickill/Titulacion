package ec.rehabelite.shared.crypto;

import java.util.List;
import java.util.stream.Stream;

/**
 * Every column encrypted with {@link EncryptedText} (MEJ-06), including the Envers {@code _aud} tables. An entity field
 * that uses the converter must be listed in {@link #ALL}, and {@code ClinicalDataEncryptionIntegrationTests} checks
 * that the lists agree.
 * <p>
 * {@link #AT_V11} is frozen: it is the list V11 and the dev seed encrypt when they find plain text. It never grows,
 * because V11 runs on a new database before the tables of later migrations exist, and the text of those tables is
 * always written through the converter (never plain, rule 13).
 */
public final class ClinicalTextColumns {

    /** A table and its encrypted text columns. */
    public record Table(String name, List<String> columns) {
    }

    /** The encrypted columns as V11 left them (MEJ-06). Never change it. */
    public static final List<Table> AT_V11 = List.of(
            new Table("clinical_records", List.of("habits", "physical_activity", "allergies", "current_medication",
                    "personal_history", "surgical_history", "family_history")),
            new Table("treatments", List.of("chief_complaint", "current_illness", "complementary_tests", "goal")),
            new Table("treatments_aud", List.of("chief_complaint", "current_illness", "complementary_tests",
                    "goal")),
            new Table("treatment_status_changes", List.of("reason")),
            new Table("therapy_sessions", List.of("activities_performed", "clinical_observations",
                    "patient_instructions")),
            new Table("therapy_sessions_aud", List.of("activities_performed", "clinical_observations",
                    "patient_instructions")),
            new Table("ai_summaries", List.of("generated_content", "final_content")));

    /** The short free text of the structured assessment (MEJ-08, V15), in its tables and their _aud tables. */
    static final List<Table> MEJ_08 = withVersions(List.of(
            new Table("clinical_backgrounds", List.of("allergy_details", "note")),
            new Table("clinical_background_conditions", List.of("other_text")),
            new Table("clinical_background_surgeries", List.of("description")),
            new Table("clinical_background_medications", List.of("name", "dosage")),
            new Table("treatment_anamneses", List.of("mechanism_other", "expectations")),
            new Table("treatment_anamnesis_factors", List.of("other_text")),
            new Table("assessments", List.of("posture_note", "palpation_note")),
            new Table("treatment_plans", List.of("icf_note")),
            new Table("treatment_goals", List.of("description"))));

    /** Every encrypted column. */
    public static final List<Table> ALL = Stream.concat(AT_V11.stream(), MEJ_08.stream()).toList();

    private ClinicalTextColumns() {
    }

    private static List<Table> withVersions(List<Table> tables) {
        return tables.stream()
                .flatMap(table -> Stream.of(table, new Table(table.name() + "_aud", table.columns())))
                .toList();
    }

}
