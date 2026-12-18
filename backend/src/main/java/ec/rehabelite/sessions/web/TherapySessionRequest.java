package ec.rehabelite.sessions.web;

import ec.rehabelite.sessions.domain.ProgressStatus;
import ec.rehabelite.sessions.domain.SessionComparison;
import ec.rehabelite.sessions.domain.SessionStatus;
import ec.rehabelite.sessions.domain.TherapySessionData;
import ec.rehabelite.sessions.domain.Tolerance;
import ec.rehabelite.sessions.web.PainMapDtos.PainZoneRequest;
import ec.rehabelite.sessions.web.SoapDtos.HomeExerciseRequest;
import ec.rehabelite.sessions.web.SoapDtos.InterventionRequest;
import ec.rehabelite.sessions.web.SoapDtos.MeasurementRequest;
import io.swagger.v3.oas.annotations.media.Schema;
import jakarta.validation.Valid;
import jakarta.validation.constraints.Max;
import jakarta.validation.constraints.Min;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.PastOrPresent;
import jakarta.validation.constraints.Size;
import java.time.LocalDate;
import java.time.LocalTime;
import java.util.List;

/**
 * The fields of a therapy session the physiotherapist writes, to register or correct it. There is no responsible
 * nor sequence number: the server assigns both, and any such property sent by the client is ignored. Since MEJ-10 it
 * carries the SOAP details and, only to register, the appointment of "Mi agenda".
 */
@Schema(description = "Datos de la sesión terapéutica en formato SOAP. El correlativo y el responsable los asigna el "
        + "servidor.")
record TherapySessionRequest(
        @Schema(description = "Fecha de la sesión, no posterior a hoy", example = "2026-11-05")
        @NotNull @PastOrPresent LocalDate sessionDate,

        @Schema(description = "Hora de la sesión", type = "string", example = "09:30")
        @NotNull LocalTime sessionTime,

        @Schema(description = "Tipo de sesión o intervención", example = "Fisioterapia lumbar mecánica")
        @NotBlank @Size(max = 50) String sessionType,

        @Schema(description = "Actividades realizadas; desde MEJ-10 es opcional si la sesión trae intervenciones",
                example = "Movilización lumbar, TENS 15 minutos", nullable = true)
        @Size(max = TEXT_MAX) String activitiesPerformed,

        @Schema(description = "Observaciones clínicas (uso interno)", example = "Buena tolerancia al ejercicio")
        @NotBlank @Size(max = TEXT_MAX) String clinicalObservations,

        @Schema(description = "Indicaciones para el paciente (opcional)", example = "Calor local 15 minutos en casa")
        @Size(max = TEXT_MAX) String patientInstructions,

        @Schema(description = "Escala EVA, de 0 a 10", example = "4")
        @NotNull @Min(0) @Max(10) Integer painScore,

        @Schema(description = "Estado de evolución", example = "IMPROVING")
        @NotNull ProgressStatus progressStatus,

        @Schema(description = "Estado de la sesión", example = "COMPLETED")
        @NotNull SessionStatus status,

        @Schema(description = "MEJ-09, opcional y solo en una sesión realizada: las zonas del mapa del dolor; una "
                + "lista vacía registra que no hay dolor y null, que no se registró el mapa", nullable = true)
        @Size(max = 60) List<@Valid PainZoneRequest> painMap,

        @Schema(description = "MEJ-10, solo al registrar: la cita de \"Mi agenda\" de la que sale la sesión; la cita "
                + "pasa a atendida y la sesión toma su fecha y hora. Al corregir se ignora", nullable = true)
        Long appointmentId,

        @Schema(description = "MEJ-10, S: comparado con la sesión anterior", nullable = true)
        SessionComparison comparedToPrevious,

        @Schema(description = "MEJ-10, A: tolerancia a la sesión", nullable = true)
        Tolerance tolerance,

        @Schema(description = "MEJ-10, O: mediciones clave opcionales", nullable = true)
        @Size(max = 30) List<@Valid MeasurementRequest> measurements,

        @Schema(description = "MEJ-10, P: intervenciones aplicadas con su duración", nullable = true)
        @Size(max = 30) List<@Valid InterventionRequest> interventions,

        @Schema(description = "MEJ-10, P: ejercicios para casa con su dosis", nullable = true)
        @Size(max = 30) List<@Valid HomeExerciseRequest> homeExercises) {

    /** Limit for the free-text (text) columns, so a request cannot carry arbitrarily long content. */
    static final int TEXT_MAX = 4000;

    TherapySessionData toData() {
        return new TherapySessionData(sessionDate, sessionTime, sessionType, activitiesPerformed,
                clinicalObservations, patientInstructions, painScore, progressStatus, status,
                PainZoneRequest.toZones(painMap),
                SoapDtos.toSoap(comparedToPrevious, tolerance, measurements, interventions, homeExercises));
    }

    /** Never print clinical data, e.g. in logs or debugger views. */
    @Override
    public String toString() {
        return "TherapySessionRequest[...]";
    }

}
