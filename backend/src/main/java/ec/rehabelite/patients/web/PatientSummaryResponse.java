package ec.rehabelite.patients.web;

import io.swagger.v3.oas.annotations.media.Schema;

/** Search result row: identification and contact data only, never clinical data. */
@Schema(description = "Paciente en los resultados de búsqueda")
record PatientSummaryResponse(
        @Schema(example = "15") Long id,
        @Schema(description = "Cédula; null para un paciente con pasaporte", example = "1710034065") String nationalId,
        @Schema(description = "La identificación como se muestra (MEJ-15)", example = "Cédula 1710034065")
        String identification,
        @Schema(description = "Número de historia clínica", example = "1710034065") String medicalRecordNumber,
        @Schema(description = "Nombres", example = "Juan Carlos") String firstName,
        @Schema(description = "Apellidos", example = "Pérez Gómez") String lastName,
        @Schema(description = "Edad en años cumplidos, calculada desde la fecha de nacimiento", example = "30")
        int age,
        @Schema(description = "Teléfono", example = "0987654321") String phone,
        @Schema(description = "Correo electrónico", example = "juan.perez@correo.ec") String email,
        @Schema(description = "Datos por completar: dirección registrada antes de MEJ-03 o teléfono fuera de la regla",
                example = "false") boolean needsCompletion,
        @Schema(description = "Consentimiento pendiente (MEJ-16): nunca aceptó el tratamiento de sus datos; puede "
                + "agendar citas, pero no recibir atención", example = "false") boolean consentPending) {

    /** Never print personal data, e.g. in logs or debugger views. */
    @Override
    public String toString() {
        return "PatientSummaryResponse[id=" + id + "]";
    }

}
