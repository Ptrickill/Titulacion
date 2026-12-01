package ec.rehabelite.sessions.domain;

/** S of a SOAP session (MEJ-10): how the patient feels compared with the previous session. */
public enum SessionComparison {
    BETTER("Mejor"), SAME("Igual"), WORSE("Peor");

    private final String label;

    SessionComparison(String label) {
        this.label = label;
    }

    public String label() {
        return label;
    }
}
