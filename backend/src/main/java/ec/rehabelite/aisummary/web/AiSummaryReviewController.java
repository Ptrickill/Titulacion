package ec.rehabelite.aisummary.web;

import ec.rehabelite.aisummary.application.AiSummaryService;
import ec.rehabelite.aisummary.application.AiSummaryService.SectionText;
import ec.rehabelite.aisummary.domain.DiscardReason;
import ec.rehabelite.aisummary.web.AiSummaryController.SummaryResponse;
import io.swagger.v3.oas.annotations.Operation;
import io.swagger.v3.oas.annotations.media.Content;
import io.swagger.v3.oas.annotations.media.Schema;
import io.swagger.v3.oas.annotations.responses.ApiResponse;
import io.swagger.v3.oas.annotations.tags.Tag;
import jakarta.validation.Valid;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.NotEmpty;
import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.Size;
import java.util.List;
import lombok.RequiredArgsConstructor;
import org.springframework.http.HttpStatus;
import org.springframework.http.MediaType;
import org.springframework.http.ProblemDetail;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.ResponseStatus;
import org.springframework.web.bind.annotation.RestController;

/** HU-17: review of an AI summary already generated, to approve it (with its text edited or not) or discard it. */
@RestController
@RequestMapping("/api/ai-summaries/{id}")
@RequiredArgsConstructor
@Tag(name = "Resúmenes IA")
class AiSummaryReviewController {

    /** The longest text of a section the reviewer may leave. */
    static final int SECTION_MAX_LENGTH = 4000;

    private final AiSummaryService service;

    /** The most sections a request may carry; the summary's format says exactly which ones (MEJ-24). */
    static final int MAX_SECTIONS = 20;

    /** The sections as the reviewer approves them, plain text: each one of the summary, once. */
    record ApprovalRequest(@NotEmpty @Size(max = MAX_SECTIONS) List<@NotNull @Valid SectionRequest> sections) {
    }

    record SectionRequest(@NotBlank String key, @NotBlank @Size(max = SECTION_MAX_LENGTH) String text) {
    }

    /** @param reason OUTDATED, INACCURATE or AUTHOR_UNAVAILABLE */
    record DiscardRequest(@NotNull DiscardReason reason) {
    }

    @PostMapping(path = "/approve", consumes = MediaType.APPLICATION_JSON_VALUE,
            produces = MediaType.APPLICATION_JSON_VALUE)
    @Operation(summary = "Validar un resumen IA",
            description = "El fisioterapeuta que generó el resumen lo valida con cada una de sus secciones (key y "
                    + "text), editadas o no: nueve o, en los anteriores a MEJ-24, cinco (texto plano, hasta 4000 "
                    + "caracteres cada una). Desde entonces forma parte de la historia "
                    + "clínica, con quien lo validó y la fecha, y aparece en su exportación. Audita STATUS_CHANGE "
                    + "AiSummary.")
    @ApiResponse(responseCode = "200", description = "Resumen validado")
    @ApiResponse(responseCode = "400", description = "Una sección vacía, demasiado larga, repetida o "
            + "que falta", content = @Content(
            mediaType = MediaType.APPLICATION_PROBLEM_JSON_VALUE, schema = @Schema(implementation = ProblemDetail.class)))
    @ApiResponse(responseCode = "403", description = "El usuario no generó el resumen (se audita)", content = @Content(
            mediaType = MediaType.APPLICATION_PROBLEM_JSON_VALUE, schema = @Schema(implementation = ProblemDetail.class)))
    @ApiResponse(responseCode = "404", description = "El resumen no existe", content = @Content(
            mediaType = MediaType.APPLICATION_PROBLEM_JSON_VALUE, schema = @Schema(implementation = ProblemDetail.class)))
    @ApiResponse(responseCode = "422", description = "El resumen ya fue revisado, o el paciente no tiene "
            + "consentimiento o está bloqueado", content = @Content(mediaType = MediaType.APPLICATION_PROBLEM_JSON_VALUE,
                    schema = @Schema(implementation = ProblemDetail.class)))
    SummaryResponse approve(@PathVariable Long id, @Valid @RequestBody ApprovalRequest request) {
        return AiSummaryController.toResponse(service.approve(id, request.sections().stream()
                .map(section -> new SectionText(section.key(), section.text())).toList()));
    }

    @PostMapping(path = "/discard", consumes = MediaType.APPLICATION_JSON_VALUE)
    @ResponseStatus(HttpStatus.NO_CONTENT)
    @Operation(summary = "Descartar un resumen IA",
            description = "El fisioterapeuta que generó el resumen, o el responsable vigente del tratamiento, lo "
                    + "descarta con un motivo codificado: OUTDATED (desactualizado), INACCURATE (no refleja lo "
                    + "registrado) o AUTHOR_UNAVAILABLE (su autor ya no puede revisarlo). Un resumen descartado no "
                    + "vuelve a mostrarse: queda solo en la auditoría (STATUS_CHANGE AiSummary).")
    @ApiResponse(responseCode = "204", description = "Resumen descartado")
    @ApiResponse(responseCode = "400", description = "Falta el motivo o no es uno de los codificados", content =
            @Content(mediaType = MediaType.APPLICATION_PROBLEM_JSON_VALUE,
                    schema = @Schema(implementation = ProblemDetail.class)))
    @ApiResponse(responseCode = "403", description = "El usuario no generó el resumen ni es el responsable del "
            + "tratamiento (se audita)", content = @Content(mediaType = MediaType.APPLICATION_PROBLEM_JSON_VALUE,
                    schema = @Schema(implementation = ProblemDetail.class)))
    @ApiResponse(responseCode = "404", description = "El resumen no existe", content = @Content(
            mediaType = MediaType.APPLICATION_PROBLEM_JSON_VALUE, schema = @Schema(implementation = ProblemDetail.class)))
    @ApiResponse(responseCode = "422", description = "El resumen ya fue revisado", content = @Content(
            mediaType = MediaType.APPLICATION_PROBLEM_JSON_VALUE, schema = @Schema(implementation = ProblemDetail.class)))
    void discard(@PathVariable Long id, @Valid @RequestBody DiscardRequest request) {
        service.discard(id, request.reason());
    }

}
