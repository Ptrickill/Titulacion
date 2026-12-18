package ec.rehabelite.staff.web;

import ec.rehabelite.auth.CurrentUserProvider;
import ec.rehabelite.catalogs.AddressFormatter;
import ec.rehabelite.staff.application.StaffRegistrationService;
import ec.rehabelite.staff.domain.StaffRecord;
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
 * MEJ-20: a staff member (reception, physiotherapist or operations director) reviews and completes its own personal
 * data. The record is always the one of the authenticated account: the route carries no id.
 */
@RestController
@RequestMapping(path = "/api/staff/me/personal-data", produces = MediaType.APPLICATION_JSON_VALUE)
@RequiredArgsConstructor
@Tag(name = "Mis datos (personal)", description = "Datos personales del propio miembro del personal (MEJ-20)")
class OwnStaffDataController {

    private final StaffRegistrationService registrationService;
    private final AddressFormatter addressFormatter;
    private final CurrentUserProvider currentUserProvider;

    @GetMapping
    @Operation(summary = "Mis datos personales",
            description = "Los datos del registro del personal de la cuenta: lo que puede completar (teléfono, correo y "
                    + "dirección) y, de solo lectura, la cédula, los nombres, la fecha de nacimiento, el sexo, el rol y "
                    + "el estado de la cuenta. reviewPending dice si se debe ofrecer la revisión al ingresar. No se "
                    + "audita (datos personales). Recepción, fisioterapeuta y dirección operativa.")
    @ApiResponse(responseCode = "200", description = "Datos del propio miembro del personal")
    @ApiResponse(responseCode = "404", description = "La cuenta no tiene un registro del personal", content = @Content(
            mediaType = MediaType.APPLICATION_PROBLEM_JSON_VALUE, schema = @Schema(implementation = ProblemDetail.class)))
    OwnStaffDataResponse get() {
        return responseOf(registrationService.findOwn(currentUserId()));
    }

    @PutMapping(consumes = MediaType.APPLICATION_JSON_VALUE)
    @Operation(summary = "Revisar y completar mis datos personales",
            description = "Reemplaza el teléfono, el correo y la dirección, con las reglas de la dirección operativa "
                    + "(MEJ-14), y registra la revisión aunque nada cambie. Los demás campos que lleguen se ignoran: el "
                    + "rol, los permisos y el estado de la cuenta nunca cambian. Un cambio audita UPDATE StaffRecord, "
                    + "atribuido a la propia persona. Un correo nuevo exige currentPassword (una contraseña equivocada "
                    + "cuenta como intento fallido de ingreso) y sigue el cambio de correo de MEJ-02.")
    @ApiResponse(responseCode = "200", description = "Datos guardados y revisión registrada")
    @ApiResponse(responseCode = "400", description = "Datos no válidos", content = @Content(
            mediaType = MediaType.APPLICATION_PROBLEM_JSON_VALUE, schema = @Schema(implementation = ProblemDetail.class)))
    @ApiResponse(responseCode = "404", description = "La cuenta no tiene un registro del personal", content = @Content(
            mediaType = MediaType.APPLICATION_PROBLEM_JSON_VALUE, schema = @Schema(implementation = ProblemDetail.class)))
    @ApiResponse(responseCode = "409", description = "El correo nuevo ya está registrado", content = @Content(
            mediaType = MediaType.APPLICATION_PROBLEM_JSON_VALUE, schema = @Schema(implementation = ProblemDetail.class)))
    @ApiResponse(responseCode = "422", description = "Falta la contraseña actual o no es correcta al cambiar el "
            + "correo", content = @Content(mediaType = MediaType.APPLICATION_PROBLEM_JSON_VALUE,
                    schema = @Schema(implementation = ProblemDetail.class)))
    @ApiResponse(responseCode = "503", description = "No se pudo enviar el enlace al correo nuevo; no cambió nada",
            content = @Content(mediaType = MediaType.APPLICATION_PROBLEM_JSON_VALUE,
                    schema = @Schema(implementation = ProblemDetail.class)))
    OwnStaffDataResponse update(@Valid @RequestBody OwnStaffDataRequest request) {
        StaffRecord record = registrationService.updateOwnData(currentUserId(), request.phone(), request.email(),
                request.address().toAddress(), request.currentPassword());
        return responseOf(record);
    }

    private OwnStaffDataResponse responseOf(StaffRecord record) {
        return OwnStaffDataResponse.of(record, registrationService.accountOf(record).orElse(null), addressFormatter);
    }

    private Long currentUserId() {
        return currentUserProvider.currentUserId()
                .orElseThrow(() -> new AccessDeniedException("Unauthenticated request"));
    }

}
