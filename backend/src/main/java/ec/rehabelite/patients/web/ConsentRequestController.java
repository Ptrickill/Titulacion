package ec.rehabelite.patients.web;

import ec.rehabelite.patients.LegalText;
import ec.rehabelite.patients.application.ConsentRequestService;
import ec.rehabelite.patients.application.ConsentRequestService.LinkAcceptance;
import ec.rehabelite.patients.application.ConsentRequestService.LinkView;
import ec.rehabelite.patients.application.PortalAccess;
import io.swagger.v3.oas.annotations.Operation;
import io.swagger.v3.oas.annotations.media.Content;
import io.swagger.v3.oas.annotations.media.Schema;
import io.swagger.v3.oas.annotations.responses.ApiResponse;
import io.swagger.v3.oas.annotations.tags.Tag;
import jakarta.servlet.http.HttpServletRequest;
import jakarta.validation.Valid;
import jakarta.validation.constraints.Pattern;
import jakarta.validation.constraints.Size;
import java.time.Instant;
import java.util.List;
import lombok.RequiredArgsConstructor;
import org.springframework.http.HttpStatus;
import org.springframework.http.MediaType;
import org.springframework.http.ProblemDetail;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.ResponseStatus;
import org.springframework.web.bind.annotation.RestController;

/**
 * The public page of the consent link (MEJ-16, D21): the patient, or the legal representative of a patient under 15,
 * reads its consents and accepts them without signing in and, since MEJ-22, creates the password of its portal
 * account. The token goes in the body, never in the URL of a request, and an address that tries too many invalid links
 * receives the same generic answer.
 */
@RestController
@RequestMapping(path = "/api/consent-requests", produces = MediaType.APPLICATION_JSON_VALUE,
        consumes = MediaType.APPLICATION_JSON_VALUE)
@RequiredArgsConstructor
@Tag(name = "Enlace de consentimiento",
        description = "Página pública del enlace de consentimiento (MEJ-16) y del acceso al portal (MEJ-22)")
class ConsentRequestController {

    private final ConsentRequestService consentRequests;

    @PostMapping("/lookup")
    @Operation(summary = "Leer el enlace",
            description = "Público. Los nombres del paciente (o de su representante legal si tiene menos de 15 años), "
                    + "qué consentimientos ya están vigentes, los textos y qué se puede hacer con el acceso al portal "
                    + "(portalAccess, MEJ-22). Nunca el correo. Un enlace inválido, usado o "
                    + "vencido responde siempre el mismo 400; tras app.consents.max-invalid-links intentos inválidos "
                    + "por IP en app.consents.invalid-link-window, también un enlace válido. No se audita.")
    @ApiResponse(responseCode = "200", description = "Lo que pide el enlace")
    @ApiResponse(responseCode = "400", description = "El enlace no es válido o ya venció", content = @Content(
            mediaType = MediaType.APPLICATION_PROBLEM_JSON_VALUE, schema = @Schema(implementation = ProblemDetail.class)))
    ConsentLinkResponse lookup(@Valid @RequestBody LinkRequest request, HttpServletRequest http) {
        return ConsentLinkResponse.of(consentRequests.lookup(request.token(), http.getRemoteAddr()));
    }

    @PostMapping("/acceptance")
    @ResponseStatus(HttpStatus.NO_CONTENT)
    @Operation(summary = "Aceptar desde el enlace",
            description = "Público. El paciente (o su representante) acepta los consentimientos elegidos con el canal "
                    + "EMAIL_LINK y, con password y passwordConfirmation (MEJ-22, D150), crea en la misma transacción "
                    + "la cuenta del portal ya activada y vinculada al paciente, o activa la que estaba pendiente; el "
                    + "enlace queda usado. Si algo falla, no queda nada. Con los consentimientos ya vigentes, la "
                    + "contraseña sola crea la cuenta, con el tratamiento de datos vigente. Queda auditado como CREATE "
                    + "PatientConsent sin usuario, con la IP, y CREATE User, ACTIVATION User y UPDATE Patient. Mismo "
                    + "400 genérico que la lectura; una contraseña inválida responde 400 sin gastar el enlace.")
    @ApiResponse(responseCode = "204", description = "Consentimientos aceptados y, con contraseña, acceso creado")
    @ApiResponse(responseCode = "400", description = "El enlace no es válido o ya venció, no eligió ninguno, o la "
            + "contraseña no cumple las reglas o no coincide con su confirmación", content = @Content(
            mediaType = MediaType.APPLICATION_PROBLEM_JSON_VALUE, schema = @Schema(implementation = ProblemDetail.class)))
    @ApiResponse(responseCode = "409", description = "Otra cuenta usa el correo del paciente", content = @Content(
            mediaType = MediaType.APPLICATION_PROBLEM_JSON_VALUE, schema = @Schema(implementation = ProblemDetail.class)))
    @ApiResponse(responseCode = "422", description = "El texto del consentimiento cambió, falta el tratamiento de "
            + "datos para el portal, o el acceso al portal ya está activo o desactivado", content = @Content(
            mediaType = MediaType.APPLICATION_PROBLEM_JSON_VALUE, schema = @Schema(implementation = ProblemDetail.class)))
    void accept(@Valid @RequestBody LinkAcceptanceRequest request, HttpServletRequest http) {
        consentRequests.acceptWithLink(new LinkAcceptance(request.token(), request.dataProcessingVersion(),
                request.emailCommunicationsVersion(), request.password(), request.passwordConfirmation()),
                http.getRemoteAddr());
    }

    @Schema(description = "El token del enlace")
    record LinkRequest(@Schema(description = "Token del enlace del correo") @Size(max = 100) String token) {

        /** Never print the token, e.g. in logs or debugger views. */
        @Override
        public String toString() {
            return "LinkRequest[...]";
        }

    }

    @Schema(description = "El token del enlace y los consentimientos que se aceptan")
    record LinkAcceptanceRequest(
            @Schema(description = "Token del enlace del correo") @Size(max = 100) String token,
            @Schema(description = "Versión vigente del tratamiento de datos, o null si ya está vigente",
                    example = "1.0") @Size(max = 30) String dataProcessingVersion,
            @Schema(description = "Versión vigente de las comunicaciones por correo, o null para no aceptarlas",
                    example = "1.0") @Size(max = 30) String emailCommunicationsVersion,
            @Schema(description = "MEJ-22: contraseña del acceso al portal, de 8 a 72 caracteres con al menos una letra "
                    + "y un número; null para aceptar sin crear el acceso", example = "Clave.Segura2026",
                    format = "password")
            @Size(min = 8, max = 72)
            @Pattern(regexp = "^(?=.*\\p{L})(?=.*\\d).+$", message = "debe contener al menos una letra y un número")
            String password,
            @Schema(description = "MEJ-22: la misma contraseña; va junto con password", example = "Clave.Segura2026",
                    format = "password") @Size(max = 100) String passwordConfirmation) {

        /** Never print the token or the passwords, e.g. in logs or debugger views. */
        @Override
        public String toString() {
            return "LinkAcceptanceRequest[...]";
        }

    }

    @Schema(description = "Lo que pide el enlace de consentimiento")
    record ConsentLinkResponse(
            @Schema(description = "Nombres del paciente, o de su representante legal si tiene menos de 15 años",
                    example = "Ana María") String firstName,
            @Schema(description = "MEJ-22: nombres del paciente, para decir por quién acepta el representante",
                    example = "Ana María") String patientFirstName,
            @Schema(description = "El representante legal acepta por un paciente menor de 15 años", example = "false")
            boolean forRepresentative,
            @Schema(description = "El tratamiento de datos ya está vigente", example = "false")
            boolean dataProcessingCurrent,
            @Schema(description = "Las comunicaciones por correo ya están vigentes", example = "false")
            boolean emailCommunicationsCurrent,
            @Schema(description = "Textos vigentes, DATA_PROCESSING primero") List<LegalText> texts,
            @Schema(description = "Cuándo vence el enlace") Instant expiresAt,
            @Schema(description = "MEJ-22: CAN_CREATE (crea el acceso con la contraseña), CAN_ACTIVATE (activa la "
                    + "cuenta pendiente), ALREADY_ACTIVE, INACTIVE (la reactiva la recepción) o EMAIL_TAKEN (otra cuenta "
                    + "usa el correo)", example = "CAN_CREATE") PortalAccess portalAccess) {

        static ConsentLinkResponse of(LinkView view) {
            return new ConsentLinkResponse(view.firstName(), view.patientFirstName(), view.forRepresentative(),
                    view.dataProcessingCurrent(), view.emailCommunicationsCurrent(), view.texts(), view.expiresAt(),
                    view.portalAccess());
        }

        /** Never print personal data, e.g. in logs or debugger views. */
        @Override
        public String toString() {
            return "ConsentLinkResponse[...]";
        }

    }

}
