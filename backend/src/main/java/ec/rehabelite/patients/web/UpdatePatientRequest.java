package ec.rehabelite.patients.web;

import ec.rehabelite.catalogs.AddressRequest;
import ec.rehabelite.patients.domain.Occupation;
import ec.rehabelite.patients.domain.PersonalData;
import ec.rehabelite.shared.domain.Sex;
import ec.rehabelite.shared.web.ValidBirthDate;
import ec.rehabelite.shared.web.ValidEmail;
import ec.rehabelite.shared.web.ValidPersonName;
import ec.rehabelite.shared.web.ValidPhone;
import io.swagger.v3.oas.annotations.media.Schema;
import jakarta.validation.Valid;
import jakarta.validation.constraints.AssertTrue;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.Past;
import jakarta.validation.constraints.PastOrPresent;
import jakarta.validation.constraints.Size;
import java.time.LocalDate;

/**
 * New admission date and personal data. There is no national ID or medical record number: they never change, and
 * if a client sends them they are ignored. Same rules as {@link RegisterPatientRequest}.
 */
@Schema(description = "Datos de admisión y personales actualizados (la cédula y el número de historia no cambian)")
record UpdatePatientRequest(
        @Schema(description = "Fecha de ingreso", example = "2026-10-29")
        @NotNull @PastOrPresent(message = "La fecha de ingreso no puede ser futura.") LocalDate admissionDate,

        @Schema(description = "Nombres", example = "Juan Carlos")
        @NotBlank @ValidPersonName String firstName,

        @Schema(description = "Apellidos", example = "Pérez Gómez")
        @NotBlank @ValidPersonName String lastName,

        @Schema(description = "Fecha de nacimiento", example = "1996-03-15")
        @NotNull @Past @ValidBirthDate LocalDate birthDate,

        @Schema(description = "Sexo", example = "MALE")
        @NotNull Sex sex,

        @Schema(description = "Teléfono: celular 09 y 8 dígitos, o fijo 0, código de provincia (2 a 7) y 7 dígitos",
                example = "0987654321")
        @NotBlank @ValidPhone String phone,

        @Schema(description = "Correo electrónico", example = "juan.perez@correo.ec")
        @NotBlank @ValidEmail String email,

        @Schema(description = "Dirección estructurada (MEJ-03)")
        @NotNull @Valid AddressRequest address,

        @Schema(description = "Ocupación (MEJ-14): código de la lista", example = "ENGINEER_OR_ARCHITECT")
        @NotNull(message = "Elija una ocupación de la lista.") Occupation occupation,

        @Schema(description = "La ocupación, solo con OTHER (de 2 a 60 caracteres)", example = "Diseñadora gráfica")
        @Size(max = Occupation.OTHER_MAX_LENGTH) String occupationOther,

        @Schema(description = "Nivel de instrucción", example = "Superior")
        @NotBlank @Size(max = 50) String educationLevel,

        @Schema(description = "¿Tiene seguro de salud?", example = "true")
        @NotNull Boolean hasHealthInsurance,

        @Schema(description = "Autoidentificación étnica (opcional)", example = "Mestizo")
        @Size(max = 50) String ethnicSelfIdentification,

        @Schema(description = "Religión (opcional)", example = "Católica")
        @Size(max = 50) String religion) {

    PersonalData toPersonalData() {
        return new PersonalData(firstName, lastName, birthDate, sex, phone, email, address.toAddress(), occupation,
                occupationOther, educationLevel, hasHealthInsurance, ethnicSelfIdentification, religion);
    }

    /** "Otra" needs its text (2 to 60 characters); any other code goes without it (MEJ-14). */
    @AssertTrue(message = Occupation.OTHER_MESSAGE)
    @Schema(hidden = true)
    boolean isOccupationOtherConsistent() {
        return occupation == null || occupation.acceptsOther(occupationOther);
    }

    /** Never print personal data, e.g. in logs or debugger views. */
    @Override
    public String toString() {
        return "UpdatePatientRequest[...]";
    }

}
