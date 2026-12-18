package ec.rehabelite.patients.web;

import ec.rehabelite.patients.domain.IdentificationType;
import ec.rehabelite.patients.domain.LegalRepresentative;
import ec.rehabelite.patients.domain.RepresentativeRelationship;
import io.swagger.v3.oas.annotations.media.Schema;

/** The legal representative of a patient under 15 (MEJ-16). */
@Schema(description = "Representante legal del paciente (MEJ-16)")
record LegalRepresentativeResponse(
        @Schema(description = "Nombres", example = "María José") String firstName,
        @Schema(description = "Apellidos", example = "Pérez López") String lastName,
        @Schema(description = "Tipo de identificación", example = "NATIONAL_ID") IdentificationType identificationType,
        @Schema(description = "Cédula; null con pasaporte", example = "1710034065") String nationalId,
        @Schema(description = "País del pasaporte; null con cédula", example = "null") String passportCountry,
        @Schema(description = "Número del pasaporte; null con cédula", example = "null") String passportNumber,
        @Schema(description = "La identificación como se muestra", example = "Cédula 1710034065")
        String identification,
        @Schema(description = "Parentesco", example = "MOTHER") RepresentativeRelationship relationship) {

    static LegalRepresentativeResponse of(LegalRepresentative representative) {
        return representative == null ? null : new LegalRepresentativeResponse(representative.firstName(),
                representative.lastName(), representative.identificationType(), representative.nationalId(),
                representative.passportCountry(), representative.passportNumber(),
                representative.identification().label(), representative.relationship());
    }

    /** Never print personal data, e.g. in logs or debugger views. */
    @Override
    public String toString() {
        return "LegalRepresentativeResponse[...]";
    }

}
