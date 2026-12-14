package ec.rehabelite.patients.domain;

/** How the legal representative of a patient under 15 is related to it (MEJ-16), with its label in Spanish. */
public enum RepresentativeRelationship {
    MOTHER("Madre"),
    FATHER("Padre"),
    LEGAL_GUARDIAN("Tutor legal");

    private final String label;

    RepresentativeRelationship(String label) {
        this.label = label;
    }

    public String label() {
        return label;
    }

}
