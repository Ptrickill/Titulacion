package ec.rehabelite.auth.web;

import ec.rehabelite.auth.CurrentUserProvider;
import ec.rehabelite.auth.application.StaffTermsService;
import io.swagger.v3.oas.annotations.Operation;
import io.swagger.v3.oas.annotations.media.Content;
import io.swagger.v3.oas.annotations.media.Schema;
import io.swagger.v3.oas.annotations.responses.ApiResponse;
import io.swagger.v3.oas.annotations.security.SecurityRequirements;
import io.swagger.v3.oas.annotations.tags.Tag;
import jakarta.validation.Valid;
import lombok.RequiredArgsConstructor;
import org.springframework.http.HttpStatus;
import org.springframework.http.MediaType;
import org.springframework.http.ProblemDetail;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.ResponseStatus;
import org.springframework.web.bind.annotation.RestController;

/** MEJ-22 (D159, D160): the terms of use and confidentiality of the staff. */
@RestController
@RequiredArgsConstructor
@Tag(name = "Condiciones del personal",
        description = "Condiciones de uso y confidencialidad que el personal acepta al activar su cuenta y cuando "
                + "cambian (MEJ-22)")
class StaffTermsController {

    private final StaffTermsService staffTerms;
    private final CurrentUserProvider currentUserProvider;

    @GetMapping(path = "/api/legal/staff-terms", produces = MediaType.APPLICATION_JSON_VALUE)
    @SecurityRequirements
    @Operation(summary = "Leer las condiciones del personal",
            description = "Público. Las condiciones de uso y confidencialidad vigentes, con su versión. No se audita.")
    @ApiResponse(responseCode = "200", description = "Condiciones vigentes")
    StaffTermsResponse current() {
        return StaffTermsResponse.of(staffTerms.current());
    }

    @PostMapping(path = "/api/users/me/staff-terms", consumes = MediaType.APPLICATION_JSON_VALUE)
    @ResponseStatus(HttpStatus.NO_CONTENT)
    @Operation(summary = "Aceptar las condiciones del personal",
            description = "Recepción, fisioterapeutas y dirección operativa: la cuenta del token acepta la versión "
                    + "vigente de las condiciones, que el inicio de sesión pide con staffTermsPending (D160). Aceptarla "
                    + "otra vez no cambia nada. Queda auditado como CREATE StaffTermsAcceptance, atribuido a la propia "
                    + "cuenta.")
    @ApiResponse(responseCode = "204", description = "Condiciones aceptadas")
    @ApiResponse(responseCode = "400", description = "La versión no es la vigente", content = @Content(
            mediaType = MediaType.APPLICATION_PROBLEM_JSON_VALUE, schema = @Schema(implementation = ProblemDetail.class)))
    @ApiResponse(responseCode = "403", description = "Cuenta de un paciente", content = @Content(
            mediaType = MediaType.APPLICATION_PROBLEM_JSON_VALUE, schema = @Schema(implementation = ProblemDetail.class)))
    void accept(@Valid @RequestBody AcceptStaffTermsRequest request) {
        staffTerms.accept(currentUserProvider.currentUserId().orElseThrow(), request.version());
    }

}
