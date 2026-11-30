package ec.rehabelite.clinicalrecords.domain.assessment;

import ec.rehabelite.clinicalrecords.domain.assessment.ExaminationCatalog.RomMovement;

/**
 * How a measured range compares with the normal range of its movement (MEJ-08). For a movement whose normal is greater
 * than 0°, the percentage of the normal (rounded down) and its grade: at least 90 % normal, 70 % mild, 50 % moderate
 * and below severe limitation (thresholds to be validated by the clinic). For a movement whose normal is 0° (elbow and
 * knee extension) there is no percentage: 0° is full extension, a negative value is an extension deficit and a
 * positive one a hyperextension.
 *
 * @param percent the percentage of the normal range, or null for a 0° movement or without a value
 * @param grade   the grade, or null without a value
 * @param label   what the screen shows next to the value ("85 %", "Déficit de 10°")
 */
public record RomEvaluation(Integer percent, Grade grade, String label) {

    /** The grades of the range of a movement, with the tone of the badge that shows them. */
    public enum Grade implements CatalogOption {
        NORMAL("Normal", "success"),
        MILD("Limitación leve", "info"),
        MODERATE("Limitación moderada", "warning"),
        SEVERE("Limitación severa", "danger"),
        FULL_EXTENSION("Extensión completa", "success"),
        EXTENSION_DEFICIT("Déficit de extensión", "warning"),
        HYPEREXTENSION("Hiperextensión", "info");

        private final String label;
        private final String tone;

        Grade(String label, String tone) {
            this.label = label;
            this.tone = tone;
        }

        @Override
        public String label() {
            return label;
        }

        public String tone() {
            return tone;
        }
    }

    public static final int NORMAL_FROM = 90;
    public static final int MILD_FROM = 70;
    public static final int MODERATE_FROM = 50;

    private static final RomEvaluation NONE = new RomEvaluation(null, null, "");

    public static RomEvaluation of(RomMovement movement, Integer degrees) {
        if (degrees == null) {
            return NONE;
        }
        if (movement.normalDegrees() == 0) {
            if (degrees < 0) {
                return new RomEvaluation(null, Grade.EXTENSION_DEFICIT, "Déficit de " + (-degrees) + "°");
            }
            return degrees == 0
                    ? new RomEvaluation(null, Grade.FULL_EXTENSION, Grade.FULL_EXTENSION.label())
                    : new RomEvaluation(null, Grade.HYPEREXTENSION, "Hiperextensión de " + degrees + "°");
        }
        int percent = Math.max(0, degrees * 100 / movement.normalDegrees());
        Grade grade = percent >= NORMAL_FROM ? Grade.NORMAL
                : percent >= MILD_FROM ? Grade.MILD
                : percent >= MODERATE_FROM ? Grade.MODERATE
                : Grade.SEVERE;
        return new RomEvaluation(percent, grade, percent + " %");
    }

}
