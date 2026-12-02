package ec.rehabelite.sessions.domain;

/** A of a SOAP session (MEJ-10): how the patient tolerated the session. */
public enum Tolerance {
    GOOD("Buena"), FAIR("Regular"), POOR("Mala");

    private final String label;

    Tolerance(String label) {
        this.label = label;
    }

    public String label() {
        return label;
    }
}
