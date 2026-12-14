package ec.rehabelite.patients.web;

import ec.rehabelite.patients.ConsentChannel;
import ec.rehabelite.patients.ConsentType;
import ec.rehabelite.patients.domain.PatientConsent;
import io.swagger.v3.oas.annotations.media.Schema;
import java.time.Instant;

/** One consent of the history (MEJ-06), never deleted. */
@Schema(description = "Consentimiento del historial del paciente")
record ConsentHistoryResponse(
        @Schema(example = "7") Long id,
        @Schema(description = "Tipo", example = "DATA_PROCESSING") ConsentType type,
        @Schema(description = "Versión del texto aceptado", example = "0.1-borrador") String textVersion,
        @Schema(description = "Cómo se dio", example = "PHYSICAL_SIGNATURE") ConsentChannel channel,
        @Schema(description = "Fecha y hora en que se dio") Instant grantedAt,
        @Schema(description = "Reemplazado por la aceptación de una versión nueva; null si no") Instant replacedAt,
        @Schema(description = "Fecha y hora de la revocación; null si no se revocó") Instant revokedAt,
        @Schema(description = "Cómo se revocó; null si no se revocó", example = "PORTAL")
        ConsentChannel revocationChannel,
        @Schema(description = "MEJ-16: por qué un paciente sin correo firmó en papel; null si no",
                example = "Paciente adulto mayor sin correo electrónico.") String exceptionReason,
        @Schema(description = "MEJ-16: por qué la recepción registró la revocación; null si no") String revocationReason,
        @Schema(description = "MEJ-16: lo dio el representante legal de un menor de 15 años", example = "false")
        boolean givenByRepresentative,
        @Schema(description = "MEJ-16: quién era el representante cuando lo dio; null si no",
                example = "María Pérez, Cédula 1710034065, Madre") String representativeLabel) {

    static ConsentHistoryResponse of(PatientConsent consent) {
        return new ConsentHistoryResponse(consent.getId(), consent.getType(), consent.getTextVersion(),
                consent.getChannel(), consent.getGrantedAt(), consent.getReplacedAt(), consent.getRevokedAt(),
                consent.getRevocationChannel(), consent.getExceptionReason(), consent.getRevocationReason(),
                consent.isGivenByRepresentative(), consent.getRepresentativeLabel());
    }

}
