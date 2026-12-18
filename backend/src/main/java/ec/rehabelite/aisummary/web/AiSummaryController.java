package ec.rehabelite.aisummary.web;

import ec.rehabelite.aisummary.application.AiSummaryService;
import ec.rehabelite.aisummary.application.AiSummaryService.SummariesView;
import ec.rehabelite.aisummary.application.AiSummaryService.SummaryView;
import ec.rehabelite.aisummary.application.SummaryInput;
import ec.rehabelite.aisummary.application.SummarySections;
import io.swagger.v3.oas.annotations.Operation;
import io.swagger.v3.oas.annotations.media.Content;
import io.swagger.v3.oas.annotations.media.Schema;
import io.swagger.v3.oas.annotations.responses.ApiResponse;
import io.swagger.v3.oas.annotations.tags.Tag;
import java.net.URI;
import java.time.Instant;
import java.util.List;
import lombok.RequiredArgsConstructor;
import org.springframework.http.MediaType;
import org.springframework.http.ProblemDetail;
import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;

/** HU-16: AI summaries of the sessions of a treatment (physiotherapist only). */
@RestController
@RequestMapping("/api/treatments/{treatmentId}/ai-summaries")
@RequiredArgsConstructor
@Tag(name = "Resúmenes IA", description = "Resúmenes de las sesiones de un tratamiento escritos con la API de Claude "
        + "a partir de datos codificados, pendientes de validación (solo fisioterapeuta)")
class AiSummaryController {

    private final AiSummaryService service;

    record SummariesResponse(boolean available, String generationBlocked, List<SummaryResponse> summaries) {
    }

    /**
     * @param reviewedBy who approved it (HU-17), or null while pending
     * @param edited     it was approved with sections different from the ones the model wrote
     * @param canApprove the authenticated user may approve it now
     * @param canDiscard the authenticated user may discard it now
     */
    record SummaryResponse(Long id, String status, Instant generatedAt, PersonResponse generatedBy, String model,
            Integer sessionsIncluded, Integer lastSessionSequence, boolean newerSessions, SectionsResponse sections,
            Instant reviewedAt, PersonResponse reviewedBy, boolean edited, boolean canApprove, boolean canDiscard) {
    }

    record PersonResponse(Long id, String fullName) {
    }

    record SectionsResponse(String painEvolution, String treatmentResponse, String interventions, String attendance,
            String pointsToReview) {
    }

    record InputResponse(String text, int sessionsIncluded, int completedSessions, int lastSessionSequence) {
    }

    @GetMapping(produces = MediaType.APPLICATION_JSON_VALUE)
    @Operation(summary = "Listar los resúmenes IA del tratamiento",
            description = "Los resúmenes del más reciente al más antiguo, sin los descartados, con sus cinco secciones "
                    + "en texto plano (las validadas, si ya se revisó); available dice si el asistente está "
                    + "configurado y generationBlocked, el motivo por el que no se puede generar otro (o null). Cada "
                    + "resumen dice si el usuario puede validarlo (canApprove) o descartarlo (canDiscard). Audita READ "
                    + "AiSummary de cada resumen listado.")
    @ApiResponse(responseCode = "200", description = "Resúmenes del tratamiento")
    @ApiResponse(responseCode = "404", description = "El tratamiento no existe", content = @Content(
            mediaType = MediaType.APPLICATION_PROBLEM_JSON_VALUE, schema = @Schema(implementation = ProblemDetail.class)))
    SummariesResponse list(@PathVariable Long treatmentId) {
        SummariesView view = service.list(treatmentId);
        return new SummariesResponse(view.available(), view.generationBlocked(),
                view.summaries().stream().map(AiSummaryController::toResponse).toList());
    }

    @GetMapping(path = "/input", produces = MediaType.APPLICATION_JSON_VALUE)
    @Operation(summary = "Ver los datos que se enviarán al asistente",
            description = "Exactamente el texto que se enviaría a la API de Claude: diagnóstico, gravedad, EVA inicial, "
                    + "plan, objetivos y, por sesión, su número, el día del tratamiento, el estado, la EVA y los "
                    + "detalles SOAP de los catálogos. Nunca nombres, cédula, ids, fechas, textos libres, banderas "
                    + "amarillas, el mapa del dolor ni la evolución. Audita READ Treatment.")
    @ApiResponse(responseCode = "200", description = "Datos que se enviarán")
    @ApiResponse(responseCode = "404", description = "El tratamiento no existe", content = @Content(
            mediaType = MediaType.APPLICATION_PROBLEM_JSON_VALUE, schema = @Schema(implementation = ProblemDetail.class)))
    InputResponse input(@PathVariable Long treatmentId) {
        SummaryInput input = service.input(treatmentId);
        return new InputResponse(input.text(), input.sessionsIncluded(), input.completedSessions(),
                input.lastSessionSequence());
    }

    @PostMapping(produces = MediaType.APPLICATION_JSON_VALUE)
    @Operation(summary = "Generar un resumen IA",
            description = "Envía los datos codificados del tratamiento a la API de Claude y guarda el resumen como "
                    + "pendiente de revisión. Audita EXPORT Treatment al enviar los datos y CREATE AiSummary al "
                    + "guardarlo. Si el asistente no está configurado o falla, responde 503 y no guarda nada.")
    @ApiResponse(responseCode = "201", description = "Resumen generado, pendiente de revisión")
    @ApiResponse(responseCode = "404", description = "El tratamiento no existe", content = @Content(
            mediaType = MediaType.APPLICATION_PROBLEM_JSON_VALUE, schema = @Schema(implementation = ProblemDetail.class)))
    @ApiResponse(responseCode = "422", description = "Sin sesiones realizadas, con un resumen pendiente, o paciente "
            + "sin consentimiento o bloqueado", content = @Content(mediaType = MediaType.APPLICATION_PROBLEM_JSON_VALUE,
                    schema = @Schema(implementation = ProblemDetail.class)))
    @ApiResponse(responseCode = "503", description = "El asistente de IA no está disponible", content = @Content(
            mediaType = MediaType.APPLICATION_PROBLEM_JSON_VALUE, schema = @Schema(implementation = ProblemDetail.class)))
    ResponseEntity<SummaryResponse> generate(@PathVariable Long treatmentId) {
        SummaryView summary = service.generate(treatmentId);
        return ResponseEntity.created(URI.create("/api/treatments/" + treatmentId + "/ai-summaries/" + summary.id()))
                .body(toResponse(summary));
    }

    static SummaryResponse toResponse(SummaryView view) {
        SummarySections s = view.sections();
        return new SummaryResponse(view.id(), view.status().name(), view.generatedAt(),
                new PersonResponse(view.generatedById(), view.generatedByName()), view.model(),
                view.sessionsIncluded(), view.lastSessionSequence(), view.newerSessions(),
                new SectionsResponse(s.painEvolution(), s.treatmentResponse(), s.interventions(), s.attendance(),
                        s.pointsToReview()),
                view.reviewedAt(),
                view.reviewedById() == null ? null : new PersonResponse(view.reviewedById(), view.reviewedByName()),
                view.edited(), view.canApprove(), view.canDiscard());
    }

}
