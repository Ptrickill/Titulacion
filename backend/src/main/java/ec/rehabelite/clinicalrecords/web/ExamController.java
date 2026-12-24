package ec.rehabelite.clinicalrecords.web;

import ec.rehabelite.clinicalrecords.BodyZone;
import ec.rehabelite.clinicalrecords.application.ExamService;
import ec.rehabelite.clinicalrecords.application.ExamService.ExamView;
import ec.rehabelite.clinicalrecords.application.ExamService.ExamsView;
import ec.rehabelite.clinicalrecords.application.ExamService.FileContent;
import ec.rehabelite.clinicalrecords.domain.exam.Exam;
import ec.rehabelite.clinicalrecords.domain.exam.ExamData;
import ec.rehabelite.clinicalrecords.domain.exam.ExamFileInfo;
import ec.rehabelite.clinicalrecords.domain.exam.ExamType;
import io.swagger.v3.oas.annotations.Operation;
import io.swagger.v3.oas.annotations.media.Content;
import io.swagger.v3.oas.annotations.media.Schema;
import io.swagger.v3.oas.annotations.responses.ApiResponse;
import io.swagger.v3.oas.annotations.tags.Tag;
import jakarta.validation.Valid;
import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.PastOrPresent;
import jakarta.validation.constraints.Size;
import java.net.URI;
import java.time.Instant;
import java.time.LocalDate;
import java.util.List;
import lombok.RequiredArgsConstructor;
import org.springframework.http.CacheControl;
import org.springframework.http.ContentDisposition;
import org.springframework.http.HttpHeaders;
import org.springframework.http.MediaType;
import org.springframework.http.ProblemDetail;
import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.PutMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RequestPart;
import org.springframework.web.bind.annotation.RestController;
import org.springframework.web.multipart.MultipartFile;

/** MEJ-11: complementary exams of the clinical record with their encrypted files (physiotherapist only). */
@RestController
@RequestMapping("/api/patients/{patientId}/clinical-record/exams")
@RequiredArgsConstructor
@Tag(name = "Exámenes complementarios", description = "Exámenes del historial clínico y sus archivos cifrados "
        + "(solo fisioterapeuta)")
class ExamController {

    private final ExamService examService;

    record ExamRequest(
            @NotNull(message = "Elija el tipo de examen.") ExamType type,
            @NotNull(message = "Indique la fecha del examen.")
            @PastOrPresent(message = "La fecha del examen no puede ser posterior a hoy.") LocalDate examDate,
            Long treatmentId,
            BodyZone zoneCode,
            @Size(max = 500, message = "Los hallazgos admiten hasta 500 caracteres.") String findings) {

        ExamData toData() {
            return new ExamData(type, examDate, treatmentId, zoneCode, findings);
        }
    }

    record ExamsResponse(String editBlocked, List<TreatmentOptionResponse> treatments, List<ExamResponse> exams,
            long maxFileBytes, int maxFilesPerExam) {
    }

    record TreatmentOptionResponse(Long id, int number, LocalDate startDate, String status, String diagnosisCode) {
    }

    record ExamResponse(Long id, Long treatmentId, String type, String typeLabel, LocalDate examDate,
            String zoneCode, String zoneLabel, String findings, Instant createdAt, Instant updatedAt,
            List<ExamFileResponse> files) {
    }

    record ExamFileResponse(Long id, String originalName, String contentType, long sizeBytes, int exifOrientation,
            Instant createdAt) {
    }

    @GetMapping(produces = MediaType.APPLICATION_JSON_VALUE)
    @Operation(summary = "Listar los exámenes del paciente",
            description = "Los exámenes del historial, del más reciente al más antiguo, con sus archivos (nombre, "
                    + "tipo y tamaño, nunca su contenido), los tratamientos a los que se pueden vincular y "
                    + "editBlocked (el motivo por el que no se pueden agregar ni editar, o null). Audita READ de cada "
                    + "examen listado.")
    @ApiResponse(responseCode = "200", description = "Exámenes del paciente")
    @ApiResponse(responseCode = "404", description = "El paciente no existe o no tiene historial clínico",
            content = @Content(mediaType = MediaType.APPLICATION_PROBLEM_JSON_VALUE,
                    schema = @Schema(implementation = ProblemDetail.class)))
    ExamsResponse list(@PathVariable Long patientId) {
        ExamsView view = examService.list(patientId);
        return new ExamsResponse(view.editBlocked(),
                view.treatments().stream().map(t -> new TreatmentOptionResponse(t.id(), t.number(), t.startDate(),
                        t.status().name(), t.diagnosisCode())).toList(),
                view.exams().stream().map(ExamController::toResponse).toList(), view.maxFileBytes(),
                ExamService.MAX_FILES_PER_EXAM);
    }

    @PostMapping(consumes = MediaType.APPLICATION_JSON_VALUE, produces = MediaType.APPLICATION_JSON_VALUE)
    @Operation(summary = "Registrar un examen",
            description = "Tipo, fecha (hoy o antes), tratamiento del historial (opcional), zona del mapa corporal "
                    + "(opcional) y hallazgos (hasta 500 caracteres, se guardan cifrados). Los archivos se agregan "
                    + "después. Audita CREATE Exam.")
    @ApiResponse(responseCode = "201", description = "Examen registrado")
    @ApiResponse(responseCode = "400", description = "Datos no válidos", content = @Content(
            mediaType = MediaType.APPLICATION_PROBLEM_JSON_VALUE, schema = @Schema(implementation = ProblemDetail.class)))
    @ApiResponse(responseCode = "404", description = "El paciente no existe o no tiene historial clínico",
            content = @Content(mediaType = MediaType.APPLICATION_PROBLEM_JSON_VALUE,
                    schema = @Schema(implementation = ProblemDetail.class)))
    @ApiResponse(responseCode = "422", description = "Tratamiento de otro historial, o paciente sin consentimiento "
            + "o bloqueado", content = @Content(mediaType = MediaType.APPLICATION_PROBLEM_JSON_VALUE,
                    schema = @Schema(implementation = ProblemDetail.class)))
    ResponseEntity<ExamResponse> create(@PathVariable Long patientId, @Valid @RequestBody ExamRequest request) {
        Exam exam = examService.create(patientId, request.toData());
        return ResponseEntity
                .created(URI.create("/api/patients/" + patientId + "/clinical-record/exams/" + exam.getId()))
                .body(toResponse(new ExamView(exam, List.of())));
    }

    @PutMapping(path = "/{examId}", consumes = MediaType.APPLICATION_JSON_VALUE,
            produces = MediaType.APPLICATION_JSON_VALUE)
    @Operation(summary = "Editar un examen",
            description = "Reemplaza sus datos (no sus archivos). Los mismos datos no cambian ni auditan nada; un "
                    + "cambio real audita UPDATE Exam y Envers guarda la versión anterior.")
    @ApiResponse(responseCode = "200", description = "Examen con sus archivos")
    @ApiResponse(responseCode = "404", description = "El paciente, el historial o el examen no existe",
            content = @Content(mediaType = MediaType.APPLICATION_PROBLEM_JSON_VALUE,
                    schema = @Schema(implementation = ProblemDetail.class)))
    ExamResponse update(@PathVariable Long patientId, @PathVariable Long examId,
            @Valid @RequestBody ExamRequest request) {
        return toResponse(examService.update(patientId, examId, request.toData()));
    }

    @PostMapping(path = "/{examId}/files", consumes = MediaType.MULTIPART_FORM_DATA_VALUE,
            produces = MediaType.APPLICATION_JSON_VALUE)
    @Operation(summary = "Adjuntar un archivo al examen",
            description = "PDF, JPG o PNG de hasta 8 MB (app.exams.max-file-size). El tipo se reconoce por su "
                    + "contenido y debe coincidir con la extensión; un PDF cifrado o un archivo ilegible se rechaza. "
                    + "Se le quitan los metadatos (EXIF, XMP, comentarios, información del documento) y una imagen "
                    + "de más de 2000 px por lado se reduce. Se guarda cifrado en la base. Audita CREATE ExamFile.")
    @ApiResponse(responseCode = "201", description = "Archivo guardado")
    @ApiResponse(responseCode = "413", description = "La petición supera el tamaño permitido", content = @Content(
            mediaType = MediaType.APPLICATION_PROBLEM_JSON_VALUE, schema = @Schema(implementation = ProblemDetail.class)))
    @ApiResponse(responseCode = "422", description = "Tamaño excedido, tipo no admitido o distinto de la extensión, "
            + "PDF cifrado, archivo ilegible o examen con el máximo de archivos", content = @Content(
                    mediaType = MediaType.APPLICATION_PROBLEM_JSON_VALUE,
                    schema = @Schema(implementation = ProblemDetail.class)))
    @ApiResponse(responseCode = "503", description = "El servidor procesa un archivo a la vez y esta subida no tuvo su "
            + "turno en 2 minutos (app.exams.processing-wait); no se guardó nada", content = @Content(
                    mediaType = MediaType.APPLICATION_PROBLEM_JSON_VALUE,
                    schema = @Schema(implementation = ProblemDetail.class)))
    ResponseEntity<ExamFileResponse> addFile(@PathVariable Long patientId, @PathVariable Long examId,
            @RequestPart("file") MultipartFile file) {
        ExamFileInfo info = examService.addFile(patientId, examId, file.getOriginalFilename(), file.getSize(),
                file::getBytes);
        return ResponseEntity.created(URI.create("/api/patients/" + patientId + "/clinical-record/exams/" + examId
                + "/files/" + info.id())).body(toResponse(info));
    }

    @GetMapping(path = "/{examId}/files/{fileId}")
    @Operation(summary = "Ver o descargar un archivo del examen",
            description = "El archivo descifrado, con Cache-Control: no-store, X-Content-Type-Options: nosniff y "
                    + "Content-Security-Policy: sandbox. disposition=inline (por defecto) para verlo audita READ "
                    + "ExamFile; disposition=attachment para descargarlo audita EXPORT ExamFile. Se descarga como "
                    + "examen-<id>-<n>.<ext>, nunca con su nombre original.")
    @ApiResponse(responseCode = "200", description = "Contenido del archivo")
    @ApiResponse(responseCode = "404", description = "El paciente, el historial, el examen o el archivo no existe",
            content = @Content(mediaType = MediaType.APPLICATION_PROBLEM_JSON_VALUE,
                    schema = @Schema(implementation = ProblemDetail.class)))
    ResponseEntity<byte[]> file(@PathVariable Long patientId, @PathVariable Long examId, @PathVariable Long fileId,
            @RequestParam(defaultValue = "inline") Disposition disposition) {
        boolean download = disposition == Disposition.attachment;
        FileContent content = examService.file(patientId, examId, fileId, download);
        ContentDisposition header = (download ? ContentDisposition.attachment() : ContentDisposition.inline())
                .filename(content.fileName()).build();
        return ResponseEntity.ok()
                .contentType(MediaType.parseMediaType(content.contentType()))
                .cacheControl(CacheControl.noStore())
                // X-Content-Type-Options: nosniff and the sandbox CSP come from SecurityConfig
                .header(HttpHeaders.CONTENT_DISPOSITION, header.toString())
                .body(content.content());
    }

    /** How the file is requested: to view it or to download it. */
    enum Disposition {
        inline, attachment
    }

    private static ExamResponse toResponse(ExamView view) {
        Exam exam = view.exam();
        return new ExamResponse(exam.getId(), exam.getTreatmentId(), exam.getType().name(), exam.getType().label(),
                exam.getExamDate(), exam.getZone() == null ? null : exam.getZone().name(),
                exam.getZone() == null ? null : exam.getZone().labelWithView(), exam.getFindings(),
                exam.getCreatedAt(), exam.getUpdatedAt(),
                view.files().stream().map(ExamController::toResponse).toList());
    }

    private static ExamFileResponse toResponse(ExamFileInfo file) {
        return new ExamFileResponse(file.id(), file.originalName(), file.contentType(), file.sizeBytes(),
                file.exifOrientation(), file.createdAt());
    }

}
