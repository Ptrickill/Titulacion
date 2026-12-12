package ec.rehabelite.patients.web;

import ec.rehabelite.catalogs.AddressRequest;
import ec.rehabelite.patients.application.RegisterPatientCommand;
import ec.rehabelite.patients.domain.IdentificationType;
import ec.rehabelite.patients.domain.Occupation;
import ec.rehabelite.patients.domain.PersonalData;
import ec.rehabelite.shared.domain.Sex;
import ec.rehabelite.shared.web.NotOlderThanDays;
import ec.rehabelite.shared.web.ValidBirthDate;
import ec.rehabelite.shared.web.ValidEmail;
import ec.rehabelite.shared.web.ValidNationalId;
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
 * Admission and personal data only: no clinical data, and no medical record number (the server assigns it). MEJ-15:
 * the national ID or, for a patient without one, a passport.
 */
@Schema(description = "Datos de admisión y datos personales del nuevo paciente")
@ValidIdentification
record RegisterPatientRequest(
        @Schema(description = "Tipo de identificación (MEJ-15): NATIONAL_ID (cédula, también la de un extranjero "
                + "residente) o PASSPORT; si se omite, NATIONAL_ID", example = "NATIONAL_ID")
        IdentificationType identificationType,

        @Schema(description = "Cédula ecuatoriana, obligatoria con NATIONAL_ID; también será el número de historia "
                + "clínica", example = "1710034065")
        @ValidNationalId String nationalId,

        @Schema(description = "País que emitió el pasaporte (ISO 3166-1 alfa-3), obligatorio con PASSPORT",
                example = "COL")
        @Size(max = 3) String passportCountry,

        @Schema(description = "Número del pasaporte, de 5 a 20 letras o dígitos, obligatorio con PASSPORT; se guarda en "
                + "mayúsculas. El número de historia clínica será EXT y una secuencia", example = "AB123456")
        @Size(max = 40) String passportNumber,

        @Schema(description = "Fecha de ingreso; si se omite, la fecha de hoy", example = "2026-10-29")
        @PastOrPresent(message = "La fecha de ingreso no puede ser futura.")
        @NotOlderThanDays(value = 5, message = "La fecha de ingreso puede ser de hasta 5 días atrás.")
        LocalDate admissionDate,

        @Schema(description = "Nombres", example = "Juan Carlos")
        @NotBlank @ValidPersonName String firstName,

        @Schema(description = "Apellidos", example = "Pérez Gómez")
        @NotBlank @ValidPersonName String lastName,

        @Schema(description = "Fecha de nacimiento; la edad se calcula a partir de ella", example = "1996-03-15")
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
        @Size(max = 50) String religion,

        @Schema(description = "Versión vigente del texto del consentimiento para el tratamiento de datos personales y "
                + "de salud que firmó el paciente (MEJ-06, obligatorio: GET /api/legal/consents)",
                example = "0.1-borrador")
        @NotBlank(message = "Registre el consentimiento firmado del paciente para el tratamiento de sus datos "
                + "personales y de salud.")
        @Size(max = 30) String dataProcessingConsentVersion,

        @Schema(description = "Versión vigente del texto del consentimiento para comunicaciones por correo, si el "
                + "paciente lo firmó; null si no (MEJ-06, opcional)", example = "0.1-borrador")
        @Size(max = 30) String emailCommunicationsConsentVersion) implements IdentificationRequest {

    @Override
    public IdentificationType requestedIdentificationType() {
        return identificationType == null ? IdentificationType.NATIONAL_ID : identificationType;
    }

    RegisterPatientCommand toCommand() {
        String emailVersion = emailCommunicationsConsentVersion == null || emailCommunicationsConsentVersion.isBlank()
                ? null
                : emailCommunicationsConsentVersion;
        return new RegisterPatientCommand(sentIdentification(), admissionDate, new PersonalData(firstName, lastName,
                birthDate, sex, phone, email, address.toAddress(), occupation, occupationOther, educationLevel,
                hasHealthInsurance, ethnicSelfIdentification, religion), dataProcessingConsentVersion, emailVersion);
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
        return "RegisterPatientRequest[...]";
    }

}
