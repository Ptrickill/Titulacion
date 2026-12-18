package ec.rehabelite.shared.domain;

import jakarta.persistence.Column;
import jakarta.persistence.Embeddable;
import org.hibernate.annotations.JdbcTypeCode;
import org.hibernate.type.SqlTypes;

/**
 * Structured address of a patient or a staff member (MEJ-03, MEJ-02): the parish with its canton and province
 * (official codes of INEC's Clasificador Geográfico Estadístico), the main street, the number (optional), the cross
 * street and a reference. Text is stored trimmed and a blank number or reference as null.
 * <p>
 * A patient registered before MEJ-03 has only the reference (its former free-text address), and a staff account that
 * existed before MEJ-02 has no address at all: the address is incomplete ({@link #isComplete()}) until it is
 * completed when the person is edited.
 */
@Embeddable
public record PostalAddress(
        @Column(name = "province_code", length = 2) @JdbcTypeCode(SqlTypes.CHAR) String provinceCode,
        @Column(name = "canton_code", length = 4) @JdbcTypeCode(SqlTypes.CHAR) String cantonCode,
        @Column(name = "parish_code", length = 6) @JdbcTypeCode(SqlTypes.CHAR) String parishCode,
        @Column(name = "main_street", length = 150) String mainStreet,
        @Column(name = "street_number", length = 20) String streetNumber,
        @Column(name = "cross_street", length = 150) String crossStreet,
        @Column(name = "address_reference", length = 255) String reference) {

    public PostalAddress {
        provinceCode = blankToNull(provinceCode);
        cantonCode = blankToNull(cantonCode);
        parishCode = blankToNull(parishCode);
        mainStreet = blankToNull(mainStreet);
        streetNumber = blankToNull(streetNumber);
        crossStreet = blankToNull(crossStreet);
        reference = blankToNull(reference);
    }

    /** Lengths of the parts (MEJ-14); the frontend applies the same ones ({@code app-address-fields}). */
    public static final int STREET_MIN_LENGTH = 3;
    public static final int STREET_MAX_LENGTH = 100;
    public static final int NUMBER_MAX_LENGTH = 15;
    public static final int REFERENCE_MIN_LENGTH = 2;
    public static final int REFERENCE_MAX_LENGTH = 100;
    /** Letters, digits, hyphen, slash and spaces: "N12-34", "Oe3-45", "S/N", "Lote 5". */
    public static final String NUMBER_PATTERN = "^[\\p{IsLatin}0-9/ \\-]+$";

    public static final String STREET_MESSAGE = "Escriba entre 3 y 100 caracteres.";
    public static final String NUMBER_MESSAGE = "Use letras, dígitos, guion o barra (por ejemplo N12-34 o S/N).";
    public static final String NUMBER_LENGTH_MESSAGE = "Escriba hasta 15 caracteres.";
    public static final String REFERENCE_MESSAGE = "Escriba entre 2 y 100 caracteres.";

    /** The place and both streets are present; the number and the reference are optional parts. */
    public boolean isComplete() {
        return provinceCode != null && cantonCode != null && parishCode != null && mainStreet != null
                && crossStreet != null;
    }

    /**
     * Complete and following the lengths of MEJ-14: both streets, the reference and, if present, the number. An
     * address registered before with longer or shorter parts is still shown, but the person needs completion.
     */
    public boolean followsRules() {
        return isComplete()
                && lengthWithin(mainStreet, STREET_MIN_LENGTH, STREET_MAX_LENGTH)
                && lengthWithin(crossStreet, STREET_MIN_LENGTH, STREET_MAX_LENGTH)
                && lengthWithin(reference, REFERENCE_MIN_LENGTH, REFERENCE_MAX_LENGTH)
                && (streetNumber == null || streetNumber.length() <= NUMBER_MAX_LENGTH
                        && streetNumber.matches(NUMBER_PATTERN));
    }

    private static boolean lengthWithin(String value, int min, int max) {
        return value != null && value.length() >= min && value.length() <= max;
    }

    /** Whether an address (possibly null: Hibernate maps an all-null embeddable to null) is complete. */
    public static boolean isComplete(PostalAddress address) {
        return address != null && address.isComplete();
    }

    /** Whether an address (possibly null) is complete and follows the lengths of MEJ-14. */
    public static boolean followsRules(PostalAddress address) {
        return address != null && address.followsRules();
    }

    private static String blankToNull(String value) {
        return value == null || value.isBlank() ? null : value.strip().replaceAll("\\s+", " ");
    }

    /** Never print personal data, e.g. in logs or debugger views. */
    @Override
    public String toString() {
        return "PostalAddress[...]";
    }

}
