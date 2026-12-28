package ec.rehabelite.auth.web;

import ec.rehabelite.auth.application.AccountAccessService;
import ec.rehabelite.auth.application.AuthService;
import ec.rehabelite.auth.application.InvalidCredentialsException;
import ec.rehabelite.auth.application.LoginResult;
import ec.rehabelite.auth.application.StaffTermsService;
import ec.rehabelite.shared.config.AppProperties;
import io.swagger.v3.oas.annotations.Operation;
import io.swagger.v3.oas.annotations.media.Content;
import io.swagger.v3.oas.annotations.media.ExampleObject;
import io.swagger.v3.oas.annotations.media.Schema;
import io.swagger.v3.oas.annotations.responses.ApiResponse;
import io.swagger.v3.oas.annotations.security.SecurityRequirements;
import io.swagger.v3.oas.annotations.tags.Tag;
import jakarta.validation.Valid;
import lombok.RequiredArgsConstructor;
import org.springframework.http.HttpStatus;
import org.springframework.http.MediaType;
import org.springframework.http.ProblemDetail;
import org.springframework.web.bind.annotation.ExceptionHandler;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.ResponseStatus;
import org.springframework.web.bind.annotation.RestController;

@RestController
@RequestMapping("/api/auth")
@RequiredArgsConstructor
@Tag(name = "Autenticación",
        description = "Inicio de sesión, activación de cuentas y restablecimiento de contraseña")
class AuthController {

    static final String LOGIN_FAILED_TITLE = "Inicio de sesión fallido";

    private final AuthService authService;
    private final AccountAccessService accountAccessService;
    private final StaffTermsService staffTerms;
    private final AppProperties properties;

    @PostMapping(path = "/login", consumes = MediaType.APPLICATION_JSON_VALUE,
            produces = MediaType.APPLICATION_JSON_VALUE)
    @SecurityRequirements
    @Operation(summary = "Iniciar sesión",
            description = "Valida el correo y la contraseña y devuelve un JWT con el id, correo, nombre completo y rol "
                    + "del usuario. Tras 5 intentos fallidos consecutivos la cuenta se bloquea 15 minutos. "
                    + "Las credenciales inválidas, la cuenta bloqueada, la cuenta inactiva y la cuenta pendiente de "
                    + "activación reciben el mismo mensaje.")
    @ApiResponse(responseCode = "200", description = "Inicio de sesión correcto")
    @ApiResponse(responseCode = "400", description = "Datos con formato no válido",
            content = @Content(mediaType = MediaType.APPLICATION_PROBLEM_JSON_VALUE,
                    schema = @Schema(implementation = ProblemDetail.class)))
    @ApiResponse(responseCode = "401", description = "Credenciales inválidas o cuenta bloqueada",
            content = @Content(mediaType = MediaType.APPLICATION_PROBLEM_JSON_VALUE,
                    schema = @Schema(implementation = ProblemDetail.class),
                    examples = @ExampleObject(value = """
                            {
                              "title": "Inicio de sesión fallido",
                              "status": 401,
                              "detail": "Correo o contraseña incorrectos, o la cuenta está bloqueada temporalmente.",
                              "instance": "/api/auth/login"
                            }""")))
    LoginResponse login(@Valid @RequestBody LoginRequest request) {
        LoginResult result = authService.login(request.email(), request.password());
        return LoginResponse.from(result, properties.session().idleTimeout(), properties.session().idleWarning(),
                staffTerms.pendingFor(result.userId(), result.role()));
    }

    @PostMapping(path = "/activation/lookup", consumes = MediaType.APPLICATION_JSON_VALUE,
            produces = MediaType.APPLICATION_JSON_VALUE)
    @SecurityRequirements
    @Operation(summary = "Leer qué pide un enlace de activación",
            description = "Público (MEJ-22, D159). Sin gastar el enlace, dice si la cuenta debe aceptar las condiciones "
                    + "de uso y confidencialidad del personal para activarse y las devuelve; para un paciente, "
                    + "staffTerms es null. No se audita.")
    @ApiResponse(responseCode = "200", description = "El enlace sirve")
    @ApiResponse(responseCode = "400", description = "Enlace inexistente, usado, reemplazado o vencido, o de una "
            + "cuenta desactivada o ya activada (mismo mensaje en todos los casos)", content = @Content(
            mediaType = MediaType.APPLICATION_PROBLEM_JSON_VALUE, schema = @Schema(implementation = ProblemDetail.class)))
    ActivationLookupResponse activationLookup(@Valid @RequestBody ActivationLookupRequest request) {
        return new ActivationLookupResponse(accountAccessService.activationTerms(request.token())
                .map(StaffTermsResponse::of).orElse(null));
    }

    @PostMapping(path = "/activate", consumes = MediaType.APPLICATION_JSON_VALUE)
    @ResponseStatus(HttpStatus.NO_CONTENT)
    @SecurityRequirements
    @Operation(summary = "Activar la cuenta",
            description = "Público. Con el enlace del correo de activación, define la primera contraseña (de 8 a 72 "
                    + "caracteres, con al menos una letra y un número) y marca el correo como verificado. El enlace "
                    + "vence en 48 horas y sirve una sola vez; uno nuevo reemplaza a los anteriores. El personal "
                    + "acepta además las condiciones de uso y confidencialidad vigentes con staffTermsVersion (MEJ-22). "
                    + "Queda auditado como ACTIVATION y, para el personal, CREATE StaffTermsAcceptance.")
    @ApiResponse(responseCode = "204", description = "Cuenta activada; ya puede iniciar sesión")
    @ApiResponse(responseCode = "400", description = "Contraseña que no cumple las reglas, confirmación distinta, "
            + "enlace inexistente, usado, reemplazado o vencido (mismo mensaje en todos los casos del enlace), o "
            + "personal que no aceptó las condiciones vigentes; el enlace no se gasta", content = @Content(
            mediaType = MediaType.APPLICATION_PROBLEM_JSON_VALUE, schema = @Schema(implementation = ProblemDetail.class)))
    void activate(@Valid @RequestBody ActivateAccountRequest request) {
        accountAccessService.activate(request.token(), request.password(), request.passwordConfirmation(),
                request.staffTermsVersion());
    }

    @PostMapping(path = "/forgot-password", consumes = MediaType.APPLICATION_JSON_VALUE,
            produces = MediaType.APPLICATION_JSON_VALUE)
    @ResponseStatus(HttpStatus.ACCEPTED)
    @SecurityRequirements
    @Operation(summary = "Solicitar el restablecimiento de la contraseña",
            description = "Público. Responde siempre 202 con el mismo mensaje, exista o no el correo. Solo envía el "
                    + "enlace (válido 1 hora) si la cuenta existe, está habilitada y activada, y recibió menos de 3 "
                    + "enlaces en la última hora. Cada solicitud queda auditada como RESET_REQUEST, sin el correo.")
    @ApiResponse(responseCode = "202", description = "Solicitud recibida")
    @ApiResponse(responseCode = "400", description = "Correo con formato no válido", content = @Content(
            mediaType = MediaType.APPLICATION_PROBLEM_JSON_VALUE, schema = @Schema(implementation = ProblemDetail.class)))
    MessageResponse forgotPassword(@Valid @RequestBody ForgotPasswordRequest request) {
        accountAccessService.requestPasswordReset(request.email());
        return new MessageResponse(AccountAccessService.RESET_REQUESTED);
    }

    @PostMapping(path = "/reset-password", consumes = MediaType.APPLICATION_JSON_VALUE)
    @ResponseStatus(HttpStatus.NO_CONTENT)
    @SecurityRequirements
    @Operation(summary = "Restablecer la contraseña",
            description = "Público. Con el enlace del correo de restablecimiento, define una contraseña nueva con las "
                    + "mismas reglas que la activación. Reinicia los intentos fallidos y el bloqueo, y cierra las "
                    + "sesiones abiertas: los tokens emitidos antes dejan de ser válidos. Queda auditado como "
                    + "PASSWORD_RESET.")
    @ApiResponse(responseCode = "204", description = "Contraseña restablecida; ya puede iniciar sesión")
    @ApiResponse(responseCode = "400", description = "Contraseña que no cumple las reglas, confirmación distinta, o "
            + "enlace inexistente, usado, reemplazado o vencido (mismo mensaje en todos los casos del enlace)",
            content = @Content(
            mediaType = MediaType.APPLICATION_PROBLEM_JSON_VALUE, schema = @Schema(implementation = ProblemDetail.class)))
    void resetPassword(@Valid @RequestBody SetPasswordRequest request) {
        accountAccessService.resetPassword(request.token(), request.password(), request.passwordConfirmation());
    }

    @PostMapping(path = "/confirm-email", consumes = MediaType.APPLICATION_JSON_VALUE)
    @ResponseStatus(HttpStatus.NO_CONTENT)
    @SecurityRequirements
    @Operation(summary = "Confirmar el nuevo correo",
            description = "Público. Con el enlace enviado al nuevo correo cuando el administrador lo cambió (MEJ-02), "
                    + "ese correo pasa a ser el de inicio de sesión. La contraseña no cambia y las sesiones abiertas "
                    + "con el correo anterior se cierran. El enlace vence en 48 horas y sirve una sola vez. Queda "
                    + "auditado como EMAIL_CONFIRMATION, sin ninguno de los dos correos.")
    @ApiResponse(responseCode = "204", description = "Correo confirmado; ya puede iniciar sesión con él")
    @ApiResponse(responseCode = "400", description = "Enlace inexistente, usado, reemplazado o vencido, o de una "
            + "cuenta desactivada (mismo mensaje en todos los casos)", content = @Content(
            mediaType = MediaType.APPLICATION_PROBLEM_JSON_VALUE, schema = @Schema(implementation = ProblemDetail.class)))
    void confirmEmail(@Valid @RequestBody ConfirmEmailRequest request) {
        accountAccessService.confirmEmail(request.token());
    }

    @ExceptionHandler(InvalidCredentialsException.class)
    ProblemDetail handleInvalidCredentials(InvalidCredentialsException ex) {
        ProblemDetail problem = ProblemDetail.forStatusAndDetail(HttpStatus.UNAUTHORIZED, ex.getMessage());
        problem.setTitle(LOGIN_FAILED_TITLE);
        return problem;
    }

}
