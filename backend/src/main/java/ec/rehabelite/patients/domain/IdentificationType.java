package ec.rehabelite.patients.domain;

/**
 * How a patient is identified (MEJ-15): the Ecuadorian national ID (also the one the Civil Registry gives a resident
 * foreigner) or, without it, a passport. The staff is always identified by its national ID.
 */
public enum IdentificationType {

    NATIONAL_ID("Cédula"),
    PASSPORT("Pasaporte");

    private final String label;

    IdentificationType(String label) {
        this.label = label;
    }

    public String label() {
        return label;
    }

}
