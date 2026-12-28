package ec.rehabelite.patients.web;

import ec.rehabelite.patients.ConsentType;
import ec.rehabelite.patients.application.ConsentRequestService;
import ec.rehabelite.patients.application.ConsentRequestService.SentRequest;
import ec.rehabelite.patients.application.ConsentService;
import io.swagger.v3.oas.annotations.Operation;
import io.swagger.v3.oas.annotations.media.Content;
import io.swagger.v3.oas.annotations.media.Schema;
import io.swagger.v3.oas.annotations.responses.ApiResponse;
import io.swagger.v3.oas.annotations.tags.Tag;
import jakarta.validation.Valid;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.Size;
import java.time.Instant;
import lombok.RequiredArgsConstructor;
import org.springframework.http.MediaType;
import org.springframework.http.ProblemDetail;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;

/**
 * The consents of a patient at the reception desk (MEJ-06, MEJ-16). Since MEJ-16 only the patient gives and revokes
 * them: the reception sends the code to its email and the patient types it at the desk. The only exception is a
 * patient without email: the reception records its signature on paper, or its revocation, with a reason.
 */
@RestController
@RequestMapping(path = "/api/patients/{patientId}/consents", produces = MediaType.APPLICATION_JSON_VALUE)
@RequiredArgsConstructor
@Tag(name = "Consentimientos", description = "Consentimientos de los pacientes (MEJ-06, MEJ-16). Solo recepción.")
class PatientConsentController {

    private final ConsentService consentService;
    private final ConsentRequestService consentRequests;

    @GetMapping
    @Operation(summary = "Consentimientos del paciente",
            description = "Estado de cada consentimiento, su historial y el código enviado que aún sirve (MEJ-16). No "
                    + "se audita: no son datos clínicos.")
    @ApiResponse(responseCode = "200", description = "Consentimientos del paciente")
    @ApiResponse(responseCode = "404", description = "El paciente no existe", content = @Content(
            mediaType = MediaType.APPLICATION_PROBLEM_JSON_VALUE, schema = @Schema(implementation = ProblemDetail.class)))
    PatientConsentsResponse list(@PathVariable Long patientId) {
        return response(patientId);
    }

    @PostMapping("/code")
    @Operation(summary = "Enviar el código de consentimiento",
            description = "MEJ-16: envía al correo del paciente (o de su representante, si tiene menos de 15 años) un "
                    + "código de 6 dígitos y un enlace de un solo uso para aceptar sus consentimientos. El código "
                    + "anterior deja de servir. Hasta app.consents.max-sends-per-hour por hora. Queda auditado como "
                    + "CONSENT_CODE_SENT ConsentRequest; nunca se guarda ni se registra el código.")
    @ApiResponse(responseCode = "200", description = "Código enviado")
    @ApiResponse(responseCode = "404", description = "El paciente no existe", content = @Content(
            mediaType = MediaType.APPLICATION_PROBLEM_JSON_VALUE, schema = @Schema(implementation = ProblemDetail.class)))
    @ApiResponse(responseCode = "422", description = "El paciente está bloqueado, no tiene correo, necesita su "
            + "representante, ya tiene sus consentimientos vigentes o se alcanzó el límite de envíos", content = @Content(
                    mediaType = MediaType.APPLICATION_PROBLEM_JSON_VALUE,
                    schema = @Schema(implementation = ProblemDetail.class)))
    @ApiResponse(responseCode = "503", description = "No se pudo enviar el correo", content = @Content(
            mediaType = MediaType.APPLICATION_PROBLEM_JSON_VALUE, schema = @Schema(implementation = ProblemDetail.class)))
    PatientConsentsResponse sendCode(@PathVariable Long patientId) {
        consentRequests.send(patientId);
        return response(patientId);
    }

    @PostMapping(path = "/code-acceptance", consumes = MediaType.APPLICATION_JSON_VALUE)
    @Operation(summary = "Aceptar con el código",
            description = "MEJ-16: en el mostrador, el paciente escribe el código que recibió y elige sus "
                    + "consentimientos (canal EMAIL_CODE). Un código incorrecto cuenta como intento aunque la respuesta "
                    + "sea un error; tras app.consents.max-attempts deja de servir. Queda auditado como CREATE "
                    + "PatientConsent por cada uno.")
    @ApiResponse(responseCode = "200", description = "Consentimientos aceptados")
    @ApiResponse(responseCode = "400", description = "No eligió ningún consentimiento", content = @Content(
            mediaType = MediaType.APPLICATION_PROBLEM_JSON_VALUE, schema = @Schema(implementation = ProblemDetail.class)))
    @ApiResponse(responseCode = "404", description = "El paciente no existe", content = @Content(
            mediaType = MediaType.APPLICATION_PROBLEM_JSON_VALUE, schema = @Schema(implementation = ProblemDetail.class)))
    @ApiResponse(responseCode = "422", description = "El código no es correcto, venció o ya no quedan intentos; la "
            + "versión no es la vigente o el paciente está bloqueado", content = @Content(
                    mediaType = MediaType.APPLICATION_PROBLEM_JSON_VALUE,
                    schema = @Schema(implementation = ProblemDetail.class)))
    PatientConsentsResponse acceptWithCode(@PathVariable Long patientId,
            @Valid @RequestBody CodeAcceptanceRequest request) {
        consentRequests.acceptWithCode(patientId, request.code(), request.dataProcessingVersion(),
                request.emailCommunicationsVersion());
        return response(patientId);
    }

    @PostMapping(path = "/physical-signature", consumes = MediaType.APPLICATION_JSON_VALUE)
    @Operation(summary = "Registrar la firma física (paciente sin correo)",
            description = "MEJ-16: la única excepción. Solo para un paciente sin correo y solo DATA_PROCESSING, con un "
                    + "motivo obligatorio que se guarda (canal PHYSICAL_SIGNATURE). Queda auditado como CREATE "
                    + "PatientConsent.")
    @ApiResponse(responseCode = "200", description = "Consentimiento registrado")
    @ApiResponse(responseCode = "404", description = "El paciente no existe", content = @Content(
            mediaType = MediaType.APPLICATION_PROBLEM_JSON_VALUE, schema = @Schema(implementation = ProblemDetail.class)))
    @ApiResponse(responseCode = "422", description = "El paciente tiene correo, está bloqueado, necesita su "
            + "representante, ya tiene vigente el consentimiento o la versión no es la vigente", content = @Content(
                    mediaType = MediaType.APPLICATION_PROBLEM_JSON_VALUE,
                    schema = @Schema(implementation = ProblemDetail.class)))
    PatientConsentsResponse signOnPaper(@PathVariable Long patientId,
            @Valid @RequestBody PhysicalSignatureRequest request) {
        consentService.signOnPaper(patientId, ConsentType.DATA_PROCESSING, request.version(), request.reason());
        return response(patientId);
    }

    @PostMapping(path = "/{type}/revocation", consumes = MediaType.APPLICATION_JSON_VALUE)
    @Operation(summary = "Registrar la revocación (paciente sin correo)",
            description = "MEJ-16: un paciente con correo revoca desde su portal (422). Para uno sin correo, la "
                    + "recepción registra la revocación con su motivo. Revocar DATA_PROCESSING cancela sus citas que "
                    + "aún no empiezan y bloquea la atención nueva; lo ya registrado se conserva. Queda auditado como "
                    + "STATUS_CHANGE PatientConsent.")
    @ApiResponse(responseCode = "200", description = "Consentimiento revocado")
    @ApiResponse(responseCode = "404", description = "El paciente no existe", content = @Content(
            mediaType = MediaType.APPLICATION_PROBLEM_JSON_VALUE, schema = @Schema(implementation = ProblemDetail.class)))
    @ApiResponse(responseCode = "422", description = "El paciente tiene correo o el consentimiento no está vigente",
            content = @Content(mediaType = MediaType.APPLICATION_PROBLEM_JSON_VALUE,
                    schema = @Schema(implementation = ProblemDetail.class)))
    PatientConsentsResponse revoke(@PathVariable Long patientId, @PathVariable ConsentType type,
            @Valid @RequestBody RevocationRequest request) {
        consentService.revokeWithoutEmail(patientId, type, request.reason());
        return response(patientId);
    }

    private PatientConsentsResponse response(Long patientId) {
        return new PatientConsentsResponse(consentService.consentsOf(patientId),
                consentService.historyOf(patientId).stream().map(ConsentHistoryResponse::of).toList(),
                consentRequests.openRequestOf(patientId).map(SentCodeResponse::of).orElse(null));
    }

    @Schema(description = "Código escrito por el paciente y los consentimientos que acepta")
    record CodeAcceptanceRequest(
            @Schema(description = "Código de 6 dígitos", example = "123456")
            @NotBlank(message = "Escriba el código que recibió el paciente.") @Size(max = 20) String code,
            @Schema(description = "Versión vigente del tratamiento de datos, o null si ya está vigente",
                    example = "1.0") @Size(max = 30) String dataProcessingVersion,
            @Schema(description = "Versión vigente de las comunicaciones por correo, o null para no aceptarlas",
                    example = "1.0") @Size(max = 30) String emailCommunicationsVersion) {

        /** Never print the code, e.g. in logs or debugger views. */
        @Override
        public String toString() {
            return "CodeAcceptanceRequest[...]";
        }

    }

    @Schema(description = "Firma física de un paciente sin correo, con su motivo")
    record PhysicalSignatureRequest(
            @Schema(description = "Versión vigente del texto firmado", example = "1.0")
            @NotBlank @Size(max = 30) String version,
            @Schema(description = "Por qué firma en papel, de 10 a 300 caracteres",
                    example = "Paciente adulto mayor sin correo electrónico.")
            @NotBlank(message = "Escriba el motivo.")
            @Size(min = 10, max = 300, message = "El motivo debe tener entre 10 y 300 caracteres.") String reason) {
    }

    @Schema(description = "Revocación de un paciente sin correo, con su motivo")
    record RevocationRequest(
            @Schema(description = "Por qué se revoca, de 10 a 300 caracteres",
                    example = "El paciente lo pidió por escrito en recepción.")
            @NotBlank(message = "Escriba el motivo.")
            @Size(min = 10, max = 300, message = "El motivo debe tener entre 10 y 300 caracteres.") String reason) {
    }

    @Schema(description = "El código enviado que aún sirve")
    record SentCodeResponse(
            @Schema(description = "Cuándo se envió") Instant sentAt,
            @Schema(description = "Cuándo vence el código") Instant codeExpiresAt,
            @Schema(description = "Cuándo vence el enlace") Instant linkExpiresAt,
            @Schema(description = "Intentos que le quedan al código", example = "5") int attemptsLeft,
            @Schema(description = "MEJ-22: el paciente ya aceptó con el código; el enlace sigue vigente para que cree "
                    + "su acceso al portal", example = "false") boolean codeUsed) {

        static SentCodeResponse of(SentRequest sent) {
            return new SentCodeResponse(sent.sentAt(), sent.codeExpiresAt(), sent.linkExpiresAt(),
                    sent.attemptsLeft(), sent.codeUsed());
        }

    }

}
