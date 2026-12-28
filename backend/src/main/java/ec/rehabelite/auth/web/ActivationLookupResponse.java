package ec.rehabelite.auth.web;

import io.swagger.v3.oas.annotations.media.Schema;

/** MEJ-22 (D159): what the activation page shows before the password. */
@Schema(description = "Lo que la página de activación muestra antes de la contraseña")
record ActivationLookupResponse(
        @Schema(description = "Condiciones que el personal debe aceptar para activar su cuenta; null para un paciente")
        StaffTermsResponse staffTerms) {
}
