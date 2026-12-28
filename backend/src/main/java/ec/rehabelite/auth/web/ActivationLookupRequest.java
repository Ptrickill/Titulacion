package ec.rehabelite.auth.web;

import io.swagger.v3.oas.annotations.media.Schema;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.Size;

/** Body of POST /api/auth/activation/lookup (MEJ-22): the token of the activation link. */
@Schema(description = "Enlace del correo de activación")
record ActivationLookupRequest(
        @Schema(description = "Token del enlace del correo") @NotBlank @Size(max = 100) String token) {

    /** The token is a credential: never print it. */
    @Override
    public String toString() {
        return "ActivationLookupRequest[...]";
    }

}
