package ec.rehabelite.patients.web;

import ec.rehabelite.catalogs.AddressView;
import ec.rehabelite.patients.domain.HealthInsurer;
import ec.rehabelite.patients.domain.HealthPlanType;
import ec.rehabelite.patients.domain.IdentificationType;
import ec.rehabelite.patients.domain.Occupation;
import ec.rehabelite.shared.domain.Sex;
import io.swagger.v3.oas.annotations.media.Schema;
import java.time.Instant;
import java.time.LocalDate;

/** Admission and personal data of a patient; never clinical data. */
@Schema(description = "Datos de admisión y datos personales del paciente")
record PatientResponse(
        @Schema(example = "15") Long id,
        @Schema(description = "Tipo de identificación (MEJ-15)", example = "NATIONAL_ID")
        IdentificationType identificationType,
        @Schema(description = "Cédula; null para un paciente con pasaporte", example = "1710034065") String nationalId,
        @Schema(description = "País del pasaporte (ISO 3166-1 alfa-3); null con cédula", example = "null")
        String passportCountry,
        @Schema(description = "Número del pasaporte; null con cédula", example = "null") String passportNumber,
        @Schema(description = "La identificación como se muestra (MEJ-15)", example = "Cédula 1710034065")
        String identification,
        @Schema(description = "Número de historia clínica: la cédula o, con pasaporte, EXT y una secuencia",
                example = "1710034065")
        String medicalRecordNumber,
        @Schema(description = "Fecha de ingreso", example = "2026-10-29") LocalDate admissionDate,
        @Schema(description = "Nombres", example = "Juan Carlos") String firstName,
        @Schema(description = "Apellidos", example = "Pérez Gómez") String lastName,
        @Schema(description = "Fecha de nacimiento", example = "1996-03-15") LocalDate birthDate,
        @Schema(description = "Edad en años cumplidos, calculada desde la fecha de nacimiento (no se almacena)",
                example = "30")
        int age,
        @Schema(description = "Sexo", example = "MALE") Sex sex,
        @Schema(description = "Teléfono; null si se borró por una solicitud de eliminación", example = "0987654321")
        String phone,
        @Schema(description = "Correo electrónico; null si se borró por una solicitud de eliminación",
                example = "juan.perez@correo.ec")
        String email,
        @Schema(description = "Dirección estructurada (MEJ-03)") AddressView address,
        @Schema(description = "Ocupación como se muestra: la etiqueta de la lista, el texto de \"Otra\" o el texto "
                + "registrado antes de MEJ-14", example = "Ingeniero o arquitecto") String occupation,
        @Schema(description = "Código de la ocupación (MEJ-14); null si el texto anterior no se pudo codificar",
                example = "ENGINEER_OR_ARCHITECT") Occupation occupationCode,
        @Schema(description = "El texto de \"Otra\"; null con otro código", example = "null") String occupationOther,
        @Schema(description = "Nivel de instrucción", example = "Superior") String educationLevel,
        @Schema(description = "¿Tiene seguro de salud?; null si se borró por una solicitud de eliminación (MEJ-06)",
                example = "true") Boolean hasHealthInsurance,
        @Schema(description = "Aseguradora (MEJ-17); null sin seguro o si aún no se registró (\"Datos por completar\")",
                example = "BMI_IGUALAS") HealthInsurer healthInsurer,
        @Schema(description = "El texto de \"Otra (especifique)\"; null con otra aseguradora", example = "null")
        String healthInsurerOther,
        @Schema(description = "Tipo de plan de BMI Igualas Médicas; null con otra aseguradora", example = "CORPORATE")
        HealthPlanType healthPlanType,
        @Schema(description = "La aseguradora como se muestra: su nombre, con el plan si es BMI, o el texto de "
                + "\"Otra\"", example = "BMI Igualas Médicas (Corporativo)") String healthInsurerName,
        @Schema(description = "Autoidentificación étnica; null si no se indicó", example = "Mestizo")
        String ethnicSelfIdentification,
        @Schema(description = "Religión; null si no se indicó", example = "Católica") String religion,
        @Schema(description = "Datos por completar: dirección registrada antes de MEJ-03 o teléfono fuera de la regla",
                example = "false") boolean needsCompletion,
        @Schema(description = "Cuenta de acceso al portal (MEJ-02); null si aún no tiene")
        PortalAccountResponse portalAccount,
        @Schema(description = "Consentimiento pendiente (MEJ-06, MEJ-16): nunca aceptó el tratamiento de sus datos; no "
                + "recibe historias clínicas, tratamientos, sesiones ni acceso al portal nuevos, pero puede agendar "
                + "citas", example = "false")
        boolean consentPending,
        @Schema(description = "El día desde el que está pendiente (su registro); null si no está pendiente (MEJ-16)",
                example = "2026-12-10")
        LocalDate consentPendingSince,
        @Schema(description = "Días que lleva pendiente; null si no está pendiente (MEJ-16)", example = "3")
        Long consentPendingDays,
        @Schema(description = "Revocó el consentimiento para el tratamiento de sus datos (MEJ-16): no recibe atención "
                + "ni citas nuevas", example = "false")
        boolean consentRevoked,
        @Schema(description = "Representante legal (MEJ-16); null si no tiene")
        LegalRepresentativeResponse legalRepresentative,
        @Schema(description = "Menor de 15 años (MEJ-16): su representante legal da y revoca sus consentimientos",
                example = "false")
        boolean needsRepresentative,
        @Schema(description = "Bloqueado por una solicitud de eliminación aceptada (MEJ-06): nadie lo edita y sus "
                + "datos de contacto se borraron", example = "false")
        boolean blocked,
        @Schema(description = "Fecha y hora del bloqueo; null si no está bloqueado") Instant blockedAt,
        @Schema(description = "Fecha y hora de registro") Instant createdAt,
        @Schema(description = "Fecha y hora de la última actualización; null si nunca se actualizó")
        Instant updatedAt) {

    /** Never print personal data, e.g. in logs or debugger views. */
    @Override
    public String toString() {
        return "PatientResponse[id=" + id + "]";
    }

}
