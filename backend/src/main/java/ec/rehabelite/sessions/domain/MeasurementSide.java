package ec.rehabelite.sessions.domain;

/** The side of a key measurement (MEJ-10); NONE for a movement or a muscle group without side. */
public enum MeasurementSide {
    LEFT("izquierdo"), RIGHT("derecho"), NONE("");

    private final String label;

    MeasurementSide(String label) {
        this.label = label;
    }

    /** "izquierdo", "derecho", or empty without side. */
    public String label() {
        return label;
    }
}
