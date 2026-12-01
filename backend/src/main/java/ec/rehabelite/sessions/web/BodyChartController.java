package ec.rehabelite.sessions.web;

import ec.rehabelite.sessions.application.BodyChartService;
import ec.rehabelite.sessions.application.BodyChartService.BodyChart;
import ec.rehabelite.sessions.web.PainMapDtos.BodyChartResponse;
import ec.rehabelite.sessions.web.PainMapDtos.PainMapPointResponse;
import ec.rehabelite.sessions.web.PainMapDtos.PainZoneResponse;
import io.swagger.v3.oas.annotations.Operation;
import io.swagger.v3.oas.annotations.media.Content;
import io.swagger.v3.oas.annotations.media.Schema;
import io.swagger.v3.oas.annotations.responses.ApiResponse;
import io.swagger.v3.oas.annotations.tags.Tag;
import java.util.ArrayList;
import java.util.List;
import lombok.RequiredArgsConstructor;
import org.springframework.http.MediaType;
import org.springframework.http.ProblemDetail;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.RestController;

/** The body chart of a treatment and its evolution (MEJ-09), only for the physiotherapist. */
@RestController
@RequiredArgsConstructor
@Tag(name = "Sesiones terapéuticas")
class BodyChartController {

    static final String INITIAL_LABEL = "Evaluación inicial";

    private final BodyChartService bodyChartService;

    @GetMapping(path = "/api/treatments/{treatmentId}/body-chart", produces = MediaType.APPLICATION_JSON_VALUE)
    @Operation(summary = "Mapa corporal del dolor y su evolución",
            description = "El mapa del dolor de la valoración inicial, si se registró, seguido del de cada sesión "
                    + "que lo registró, en orden cronológico (fecha, hora y correlativo). Cada zona trae su "
                    + "intensidad (EVA), tipos de dolor, si es constante o intermitente, superficial o profunda, y la "
                    + "zona hacia la que irradia. Número fijo de sentencias. Queda auditado como READ del tratamiento.")
    @ApiResponse(responseCode = "200", description = "Mapa corporal y su evolución")
    @ApiResponse(responseCode = "403", description = "El rol no es fisioterapeuta", content = @Content(
            mediaType = MediaType.APPLICATION_PROBLEM_JSON_VALUE, schema = @Schema(implementation = ProblemDetail.class)))
    @ApiResponse(responseCode = "404", description = "El tratamiento no existe", content = @Content(
            mediaType = MediaType.APPLICATION_PROBLEM_JSON_VALUE, schema = @Schema(implementation = ProblemDetail.class)))
    BodyChartResponse bodyChart(@PathVariable Long treatmentId) {
        BodyChart chart = bodyChartService.evolution(treatmentId);
        List<PainMapPointResponse> points = new ArrayList<>();
        if (chart.initial() != null) {
            points.add(new PainMapPointResponse(INITIAL_LABEL, chart.initial().assessedOn(), null, null,
                    PainZoneResponse.of(chart.initial().zones())));
        }
        chart.sessions().forEach(map -> points.add(new PainMapPointResponse("Sesión " + map.sequenceNumber(),
                map.sessionDate(), map.sessionId(), map.sequenceNumber(), PainZoneResponse.of(map.zones()))));
        return new BodyChartResponse(chart.treatment().id(), chart.treatment().patientId(), chart.treatment().active(),
                points);
    }

}
