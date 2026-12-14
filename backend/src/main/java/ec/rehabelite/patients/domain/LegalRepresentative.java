package ec.rehabelite.patients.domain;

import ec.rehabelite.shared.domain.NameCase;
import jakarta.persistence.Column;
import jakarta.persistence.Embeddable;
import jakarta.persistence.EnumType;
import jakarta.persistence.Enumerated;
import org.hibernate.annotations.JdbcTypeCode;
import org.hibernate.type.SqlTypes;

/**
 * The legal representative of a patient under 15 (MEJ-16): who gives and revokes its consents (LOPDP art. 21 and 24).
 * Names with a capital initial ({@link NameCase}) and an identification checked only by its format (the rules of the
 * national ID and of {@link Passport}): a representative may be a patient or a staff member too, so it never enters
 * the uniqueness of the identifications. Kept when an erasure request is accepted, like the patient's national ID.
 */
@Embeddable
public record LegalRepresentative(
        @Column(name = "representative_first_name", length = 100) String firstName,
        @Column(name = "representative_last_name", length = 100) String lastName,
        @Enumerated(EnumType.STRING)
        @Column(name = "representative_identification_type", length = 15) IdentificationType identificationType,
        @Column(name = "representative_national_id", length = 10) @JdbcTypeCode(SqlTypes.CHAR) String nationalId,
        @Column(name = "representative_passport_country", length = 3) @JdbcTypeCode(SqlTypes.CHAR)
        String passportCountry,
        @Column(name = "representative_passport_number", length = 20) String passportNumber,
        @Enumerated(EnumType.STRING)
        @Column(name = "representative_relationship", length = 20) RepresentativeRelationship relationship) {

    /** Below this age the representative consents for the patient; from it, the patient itself (LOPDP art. 21). */
    public static final int CONSENT_AGE = 15;
    public static final String REQUIRED_MESSAGE =
            "Registre al representante legal: el paciente tiene menos de 15 años.";

    public LegalRepresentative {
        firstName = NameCase.of(firstName);
        lastName = NameCase.of(lastName);
    }

    public static LegalRepresentative of(String firstName, String lastName, PatientIdentification identification,
            RepresentativeRelationship relationship) {
        return new LegalRepresentative(firstName, lastName, identification.type(),
                identification.isPassport() ? null : identification.nationalId(),
                identification.isPassport() ? identification.passportCountry() : null,
                identification.isPassport() ? identification.passportNumber() : null, relationship);
    }

    public PatientIdentification identification() {
        return new PatientIdentification(identificationType, nationalId, passportCountry, passportNumber);
    }

    public String fullName() {
        return firstName + " " + lastName;
    }

    /** As kept with a consent: "María Pérez López, Cédula 1710034065, Madre". */
    public String label() {
        return fullName() + ", " + identification().label() + ", " + relationship.label();
    }

    /** Never print personal data, e.g. in logs or debugger views. */
    @Override
    public String toString() {
        return "LegalRepresentative[...]";
    }

}
