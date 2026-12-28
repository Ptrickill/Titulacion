package ec.rehabelite.auth.web;

import io.swagger.v3.oas.annotations.media.Schema;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.Size;

/** Body of POST /api/users/me/staff-terms (MEJ-22, D160). */
@Schema(description = "Versión de las condiciones que el usuario leyó y acepta")
record AcceptStaffTermsRequest(
        @Schema(description = "Versión vigente de las condiciones", example = "1.0")
        @NotBlank @Size(max = 30) String version) {
}
