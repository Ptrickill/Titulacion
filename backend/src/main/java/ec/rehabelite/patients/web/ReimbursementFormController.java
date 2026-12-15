package ec.rehabelite.patients.web;

import ec.rehabelite.patients.application.ReimbursementFormService;
import ec.rehabelite.patients.application.ReimbursementFormService.PrintableForm;
import io.swagger.v3.oas.annotations.Operation;
import io.swagger.v3.oas.annotations.media.Content;
import io.swagger.v3.oas.annotations.media.Schema;
import io.swagger.v3.oas.annotations.responses.ApiResponse;
import io.swagger.v3.oas.annotations.tags.Tag;
import lombok.RequiredArgsConstructor;
import org.springframework.http.CacheControl;
import org.springframework.http.ContentDisposition;
import org.springframework.http.HttpHeaders;
import org.springframework.http.MediaType;
import org.springframework.http.ProblemDetail;
import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.RestController;

@RestController
@RequiredArgsConstructor
@Tag(name = "Hoja de reembolso",
        description = "Hoja de reembolso oficial de la aseguradora privada del paciente (MEJ-21). Solo fisioterapeuta.")
class ReimbursementFormController {

    private final ReimbursementFormService service;

    @GetMapping("/api/patients/{patientId}/clinical-record/reimbursement-form")
    @Operation(summary = "Hoja de reembolso de la aseguradora del paciente",
            description = "El PDF oficial en blanco de la aseguradora del paciente, tal como lo publica la aseguradora, "
                    + "para imprimirlo y llenarlo a mano: Confiamed, BMI Igualas Médicas (Individual o Corporativo, "
                    + "según el plan), Ecuasanitas o Inmedical. No lleva ningún dato del paciente. Se envía inline con "
                    + "Cache-Control: no-store y Content-Security-Policy: sandbox, y queda auditado como EXPORT "
                    + "Patient (revela la aseguradora).")
    @ApiResponse(responseCode = "200", description = "PDF de la hoja de reembolso",
            content = @Content(mediaType = MediaType.APPLICATION_PDF_VALUE))
    @ApiResponse(responseCode = "403", description = "El rol no es fisioterapeuta", content = @Content(
            mediaType = MediaType.APPLICATION_PROBLEM_JSON_VALUE, schema = @Schema(implementation = ProblemDetail.class)))
    @ApiResponse(responseCode = "404", description = "El paciente no existe, o su aseguradora no tiene hoja (sin "
            + "seguro, aseguradora por registrar, Saludsa u \"Otra\")", content = @Content(
            mediaType = MediaType.APPLICATION_PROBLEM_JSON_VALUE, schema = @Schema(implementation = ProblemDetail.class)))
    ResponseEntity<byte[]> form(@PathVariable Long patientId) {
        PrintableForm form = service.formOf(patientId);
        return ResponseEntity.ok()
                .contentType(MediaType.APPLICATION_PDF)
                .cacheControl(CacheControl.noStore())
                .header(HttpHeaders.CONTENT_DISPOSITION,
                        ContentDisposition.inline().filename(form.fileName()).build().toString())
                .body(form.content());
    }

}
