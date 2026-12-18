package ec.rehabelite.patients.web;

import ec.rehabelite.patients.domain.IdentificationType;
import ec.rehabelite.patients.domain.LegalRepresentative;
import ec.rehabelite.patients.domain.RepresentativeRelationship;
import ec.rehabelite.shared.web.ValidNationalId;
import ec.rehabelite.shared.web.ValidPersonName;
import io.swagger.v3.oas.annotations.media.Schema;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.Size;

/**
 * The legal representative of a patient under 15 (MEJ-16), who gives and revokes its consents (LOPDP art. 21 and 24).
 * The identification is checked only by its format, like the patient's (MEJ-14, MEJ-15): a representative may be a
 * patient or a staff member too, so it is never checked for uniqueness.
 */
@Schema(description = "Representante legal de un paciente menor de 15 años (MEJ-16)")
@ValidIdentification
record LegalRepresentativeRequest(
        @Schema(description = "Nombres", example = "María José")
        @NotBlank @ValidPersonName String firstName,

        @Schema(description = "Apellidos", example = "Pérez López")
        @NotBlank @ValidPersonName String lastName,

        @Schema(description = "Tipo de identificación: NATIONAL_ID o PASSPORT; si se omite, NATIONAL_ID",
                example = "NATIONAL_ID")
        IdentificationType identificationType,

        @Schema(description = "Cédula, con NATIONAL_ID", example = "1710034065")
        @ValidNationalId String nationalId,

        @Schema(description = "País del pasaporte (ISO 3166-1 alfa-3), con PASSPORT", example = "COL")
        @Size(max = 3) String passportCountry,

        @Schema(description = "Número del pasaporte, con PASSPORT", example = "AB123456")
        @Size(max = 40) String passportNumber,

        @Schema(description = "Parentesco: MOTHER, FATHER o LEGAL_GUARDIAN", example = "MOTHER")
        @NotNull(message = "Elija el parentesco del representante.") RepresentativeRelationship relationship)
        implements IdentificationRequest {

    @Override
    public IdentificationType requestedIdentificationType() {
        return identificationType == null ? IdentificationType.NATIONAL_ID : identificationType;
    }

    LegalRepresentative toRepresentative() {
        return LegalRepresentative.of(firstName, lastName, sentIdentification(), relationship);
    }

    static LegalRepresentative toRepresentative(LegalRepresentativeRequest request) {
        return request == null ? null : request.toRepresentative();
    }

    /** Never print personal data, e.g. in logs or debugger views. */
    @Override
    public String toString() {
        return "LegalRepresentativeRequest[...]";
    }

}
