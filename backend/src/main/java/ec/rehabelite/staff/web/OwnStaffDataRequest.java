package ec.rehabelite.staff.web;

import ec.rehabelite.catalogs.AddressRequest;
import ec.rehabelite.shared.web.ValidEmail;
import ec.rehabelite.shared.web.ValidPhone;
import io.swagger.v3.oas.annotations.media.Schema;
import jakarta.validation.Valid;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.Size;

/**
 * MEJ-20: what a staff member completes by itself, with the rules the operations director uses (MEJ-14). Names,
 * national ID, birth date, sex and role are not here: any of them sent by the client is ignored.
 */
@Schema(description = "Datos que el propio miembro del personal completa (MEJ-20)")
record OwnStaffDataRequest(
        @Schema(description = "Teléfono", example = "0987654321") @NotBlank @ValidPhone String phone,

        @Schema(description = "Correo electrónico; si cambia, exige la contraseña actual y la cuenta debe confirmarlo",
                example = "lucia.mora@correo.ec")
        @NotBlank @ValidEmail String email,

        @Schema(description = "Contraseña actual: solo se exige si cambia el correo")
        @Size(max = 200) String currentPassword,

        @Schema(description = "Dirección estructurada") @NotNull @Valid AddressRequest address) {

    /** Never print personal data nor the password, e.g. in logs or debugger views. */
    @Override
    public String toString() {
        return "OwnStaffDataRequest[...]";
    }

}
