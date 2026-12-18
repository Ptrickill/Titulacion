package ec.rehabelite.clinicalrecords.web;

import ec.rehabelite.clinicalrecords.domain.TreatmentData;
import io.swagger.v3.oas.annotations.media.Schema;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.Size;

/**
 * A new treatment (MEJ-13): only the chief complaint and, optionally, the referring physician. It starts "En
 * valoración"; the ICD-10 diagnosis, the severity and the estimated sessions are recorded in "Diagnóstico y plan", and
 * the initial EVA comes from the pain map of the initial assessment.
 */
@Schema(description = "Tratamiento nuevo: solo el motivo de consulta y el médico remitente (opcional). Queda en "
        + "valoración hasta registrar el diagnóstico, la severidad, el plan y el mapa del dolor inicial")
record TreatmentRequest(
        @Schema(description = "Motivo de consulta, corto", example = "Dolor lumbar al levantar peso")
        @NotBlank @Size(max = CHIEF_COMPLAINT_MAX) String chiefComplaint,

        @Schema(description = "Médico remitente (opcional)", example = "Dr. Carlos Andrade")
        @Size(max = 150) String referringPhysician) {

    /** Limit for the free-text (text) columns, so a request cannot carry arbitrarily long content. */
    static final int TEXT_MAX = 4000;

    /** The chief complaint is a short text since MEJ-08. */
    static final int CHIEF_COMPLAINT_MAX = 200;

    TreatmentData toData() {
        return new TreatmentData(chiefComplaint, referringPhysician);
    }

    /** Never print clinical data, e.g. in logs or debugger views. */
    @Override
    public String toString() {
        return "TreatmentRequest[...]";
    }

}
