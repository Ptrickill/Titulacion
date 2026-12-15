package ec.rehabelite.patients.web;

import ec.rehabelite.auth.CurrentUserProvider;
import ec.rehabelite.catalogs.AddressFormatter;
import ec.rehabelite.patients.application.PatientManagementService;
import ec.rehabelite.patients.application.PortalAccountService;
import ec.rehabelite.patients.domain.Patient;
import io.swagger.v3.oas.annotations.Operation;
import io.swagger.v3.oas.annotations.media.Content;
import io.swagger.v3.oas.annotations.media.Schema;
import io.swagger.v3.oas.annotations.responses.ApiResponse;
import io.swagger.v3.oas.annotations.tags.Tag;
import jakarta.validation.Valid;
import lombok.RequiredArgsConstructor;
import org.springframework.http.MediaType;
import org.springframework.http.ProblemDetail;
import org.springframework.security.access.AccessDeniedException;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PutMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;

/**
 * MEJ-20: the patient reviews and completes its own personal data in the portal. The patient is always the one linked
 * to the authenticated account: no route or body carries a patient id.
 */
@RestController
@RequestMapping(path = "/api/portal/personal-data", produces = MediaType.APPLICATION_JSON_VALUE)
@RequiredArgsConstructor
@Tag(name = "Portal del paciente", description = "Vista de solo lectura del propio tratamiento")
class PortalPersonalDataController {

    private final PatientManagementService managementService;
    private final PortalAccountService portalAccountService;
    private final AddressFormatter addressFormatter;
    private final CurrentUserProvider currentUserProvider;

    @GetMapping
    @Operation(summary = "Mis datos personales",
            description = "Los datos personales del paciente de la cuenta: lo que puede completar (teléfono, correo, "
                    + "dirección, ocupación, nivel de instrucción, etnia y religión) y, de solo lectura, la "
                    + "identificación, los nombres, la fecha de nacimiento, el sexo, el seguro con su aseguradora y el "
                    + "estado de la cuenta. reviewPending dice si el portal debe ofrecer la revisión al ingresar. No se "
                    + "audita (datos personales). Solo paciente.")
    @ApiResponse(responseCode = "200", description = "Datos del propio paciente")
    @ApiResponse(responseCode = "404", description = "La cuenta no tiene un paciente vinculado", content = @Content(
            mediaType = MediaType.APPLICATION_PROBLEM_JSON_VALUE, schema = @Schema(implementation = ProblemDetail.class)))
    OwnPatientDataResponse get() {
        return responseOf(managementService.findOwn(currentUserId()));
    }

    @PutMapping(consumes = MediaType.APPLICATION_JSON_VALUE)
    @Operation(summary = "Revisar y completar mis datos personales",
            description = "Reemplaza los datos que el paciente puede completar, con las reglas de la recepción "
                    + "(MEJ-14), y registra la revisión aunque nada cambie. Los campos de solo lectura que lleguen se "
                    + "ignoran. Un cambio audita UPDATE Patient, atribuido al propio paciente. Un correo nuevo exige "
                    + "currentPassword (una contraseña equivocada cuenta como intento fallido de ingreso) y sigue el "
                    + "cambio de correo de MEJ-02: enlace al correo nuevo, aviso al anterior y EMAIL_CHANGE User, sin "
                    + "los correos. Solo paciente.")
    @ApiResponse(responseCode = "200", description = "Datos guardados y revisión registrada")
    @ApiResponse(responseCode = "400", description = "Datos no válidos", content = @Content(
            mediaType = MediaType.APPLICATION_PROBLEM_JSON_VALUE, schema = @Schema(implementation = ProblemDetail.class)))
    @ApiResponse(responseCode = "404", description = "La cuenta no tiene un paciente vinculado", content = @Content(
            mediaType = MediaType.APPLICATION_PROBLEM_JSON_VALUE, schema = @Schema(implementation = ProblemDetail.class)))
    @ApiResponse(responseCode = "409", description = "El correo nuevo es de un miembro del personal o de otra cuenta",
            content = @Content(mediaType = MediaType.APPLICATION_PROBLEM_JSON_VALUE,
                    schema = @Schema(implementation = ProblemDetail.class)))
    @ApiResponse(responseCode = "422", description = "Paciente bloqueado, o falta la contraseña actual o no es "
            + "correcta al cambiar el correo", content = @Content(mediaType = MediaType.APPLICATION_PROBLEM_JSON_VALUE,
                    schema = @Schema(implementation = ProblemDetail.class)))
    @ApiResponse(responseCode = "503", description = "No se pudo enviar el enlace al correo nuevo; no cambió nada",
            content = @Content(mediaType = MediaType.APPLICATION_PROBLEM_JSON_VALUE,
                    schema = @Schema(implementation = ProblemDetail.class)))
    OwnPatientDataResponse update(@Valid @RequestBody OwnPatientDataRequest request) {
        Patient patient = managementService.updateOwnData(currentUserId(), request.toOwnData(),
                request.currentPassword());
        return responseOf(patient);
    }

    private OwnPatientDataResponse responseOf(Patient patient) {
        return OwnPatientDataResponse.of(patient, portalAccountService.accountOf(patient).orElse(null),
                addressFormatter);
    }

    private Long currentUserId() {
        return currentUserProvider.currentUserId()
                .orElseThrow(() -> new AccessDeniedException("Unauthenticated request"));
    }

}
