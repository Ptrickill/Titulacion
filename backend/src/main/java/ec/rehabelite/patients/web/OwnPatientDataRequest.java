package ec.rehabelite.patients.web;

import ec.rehabelite.catalogs.AddressRequest;
import ec.rehabelite.patients.domain.Occupation;
import ec.rehabelite.patients.domain.OwnPatientData;
import ec.rehabelite.shared.web.ValidEmail;
import ec.rehabelite.shared.web.ValidPhone;
import io.swagger.v3.oas.annotations.media.Schema;
import jakarta.validation.Valid;
import jakarta.validation.constraints.AssertTrue;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.Size;

/**
 * MEJ-20: the data a patient reviews and completes by itself, with the same rules the reception uses (MEJ-14). Any
 * other property (identification, names, birth date, sex, insurance, role...) is not part of the request and is
 * ignored if a client sends it. The current password is needed only to change the email, and is never logged.
 */
@Schema(description = "Datos personales que el propio paciente revisa y completa (MEJ-20)")
record OwnPatientDataRequest(
        @Schema(description = "Teléfono: celular 09 y 8 dígitos, o fijo 0, código de provincia (2 a 7) y 7 dígitos",
                example = "0987654321")
        @NotBlank @ValidPhone String phone,

        @Schema(description = "Correo electrónico: el del portal; uno nuevo queda pendiente hasta confirmarlo",
                example = "juan.perez@correo.ec")
        @NotBlank @ValidEmail String email,

        @Schema(description = "Contraseña actual, obligatoria solo si cambia el correo", example = "null")
        @Size(max = 200) String currentPassword,

        @Schema(description = "Dirección estructurada (MEJ-03)")
        @NotNull @Valid AddressRequest address,

        @Schema(description = "Ocupación (MEJ-14): código de la lista", example = "ENGINEER_OR_ARCHITECT")
        @NotNull(message = "Elija una ocupación de la lista.") Occupation occupation,

        @Schema(description = "La ocupación, solo con OTHER (de 2 a 60 caracteres)", example = "Diseñadora gráfica")
        @Size(max = Occupation.OTHER_MAX_LENGTH) String occupationOther,

        @Schema(description = "Nivel de instrucción", example = "Superior")
        @NotBlank @Size(max = 50) String educationLevel,

        @Schema(description = "Autoidentificación étnica (opcional)", example = "Mestizo")
        @Size(max = 50) String ethnicSelfIdentification,

        @Schema(description = "Religión (opcional)", example = "Católica")
        @Size(max = 50) String religion) {

    OwnPatientData toOwnData() {
        return new OwnPatientData(phone, email, address.toAddress(), occupation, occupationOther, educationLevel,
                ethnicSelfIdentification, religion);
    }

    /** "Otra" needs its text (2 to 60 characters); any other code goes without it (MEJ-14). */
    @AssertTrue(message = Occupation.OTHER_MESSAGE)
    @Schema(hidden = true)
    boolean isOccupationOtherConsistent() {
        return occupation == null || occupation.acceptsOther(occupationOther);
    }

    /** Never print personal data nor the password, e.g. in logs or debugger views. */
    @Override
    public String toString() {
        return "OwnPatientDataRequest[...]";
    }

}
