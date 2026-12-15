package ec.rehabelite.patients.web;

import ec.rehabelite.auth.AccountStatus;
import ec.rehabelite.auth.AccountSummary;
import ec.rehabelite.catalogs.AddressFormatter;
import ec.rehabelite.catalogs.AddressView;
import ec.rehabelite.patients.PatientConsents;
import ec.rehabelite.patients.domain.Occupation;
import ec.rehabelite.patients.domain.Patient;
import ec.rehabelite.shared.domain.Sex;
import io.swagger.v3.oas.annotations.media.Schema;
import java.time.Instant;
import java.time.LocalDate;

/**
 * MEJ-20: the patient's own data in the portal. The editable part (contact, occupation, education level, ethnic
 * self-identification and religion) next to what only the reception changes, read-only here: the identification,
 * names, birth date, sex, health insurance with its insurer, and the status of the account. Never ids of staff.
 */
@Schema(description = "Datos personales del propio paciente (MEJ-20)")
record OwnPatientDataResponse(
        @Schema(description = "Identificación (solo lectura)", example = "Cédula 1710034065") String identification,
        @Schema(description = "Nombres (solo lectura)") String firstName,
        @Schema(description = "Apellidos (solo lectura)") String lastName,
        @Schema(description = "Fecha de nacimiento (solo lectura)") LocalDate birthDate,
        @Schema(description = "Sexo (solo lectura)") Sex sex,
        @Schema(description = "¿Tiene seguro de salud? (solo lectura)") boolean hasHealthInsurance,
        @Schema(description = "Aseguradora (solo lectura: la registra la recepción)", example = "Saludsa")
        String healthInsurerName,
        @Schema(description = "Estado de la cuenta del portal (solo lectura)") AccountStatus accountStatus,
        @Schema(description = "Hay un correo nuevo esperando su confirmación") boolean emailChangePending,
        String phone,
        String email,
        AddressView address,
        Occupation occupation,
        String occupationOther,
        String educationLevel,
        String ethnicSelfIdentification,
        String religion,
        @Schema(description = "Última revisión de los datos por el paciente, o null") Instant reviewedAt,
        @Schema(description = "El portal ofrece revisar los datos al ingresar: nunca se revisaron o falta algo que "
                + "el paciente puede completar") boolean reviewPending,
        @Schema(description = "Por qué el paciente no puede editar sus datos (bloqueado), o null") String editBlocked) {

    static OwnPatientDataResponse of(Patient patient, AccountSummary account, AddressFormatter addressFormatter) {
        return new OwnPatientDataResponse(patient.identification().label(), patient.getFirstName(),
                patient.getLastName(), patient.getBirthDate(), patient.getSex(),
                Boolean.TRUE.equals(patient.getHasHealthInsurance()), patient.healthInsurerText(),
                account == null ? null : account.status(), account != null && account.emailChangePending(),
                patient.getPhone(), patient.getEmail(), addressFormatter.view(patient.getAddress()),
                patient.getOccupationCode(), patient.getOccupationOther(), patient.getEducationLevel(),
                patient.getEthnicSelfIdentification(), patient.getReligion(), patient.getPersonalDataReviewedAt(),
                patient.ownDataReviewPending(), patient.isBlocked() ? PatientConsents.PATIENT_BLOCKED : null);
    }

    /** Never print personal data, e.g. in logs or debugger views. */
    @Override
    public String toString() {
        return "OwnPatientDataResponse[...]";
    }

}
