package ec.rehabelite.aisummary.application;

import java.util.Arrays;
import java.util.List;
import java.util.Optional;

/**
 * Which sections an AI summary has, in their order (MEJ-24, D176, D179). A summary keeps the format it was generated
 * with: the ones of HU-16 are still read, approved and exported with their five sections, and the new ones have nine.
 */
public enum SummaryFormat {

    /** HU-16: the five sections of the first summaries. */
    V1(1, List.of(
            new Section("painEvolution", "Evolución del dolor"),
            new Section("treatmentResponse", "Respuesta al tratamiento"),
            new Section("interventions", "Intervenciones"),
            new Section("attendance", "Asistencia"),
            new Section("pointsToReview", "Puntos a revisar"))),

    /** MEJ-24: the nine sections. */
    V2(2, List.of(
            new Section("synthesis", "Síntesis"),
            new Section("initialState", "Estado inicial"),
            new Section("painEvolution", "Evolución del dolor"),
            new Section("functionalEvolution", "Evolución funcional"),
            new Section("treatmentResponse", "Respuesta al tratamiento"),
            new Section("interventions", "Intervenciones"),
            new Section("goals", "Objetivos"),
            new Section("attendance", "Asistencia"),
            new Section("pointsToReview", "Puntos a revisar")));

    /** The format of the summaries generated now. */
    public static final SummaryFormat CURRENT = V2;

    /**
     * @param key   its name in the JSON of the model, of the database and of the API
     * @param title its Spanish title, as the screen and the clinical export show it
     */
    public record Section(String key, String title) {
    }

    private final int version;
    private final List<Section> sections;

    SummaryFormat(int version, List<Section> sections) {
        this.version = version;
        this.sections = sections;
    }

    public int version() {
        return version;
    }

    public List<Section> sections() {
        return sections;
    }

    static Optional<SummaryFormat> ofVersion(int version) {
        return Arrays.stream(values()).filter(format -> format.version == version).findFirst();
    }

}
