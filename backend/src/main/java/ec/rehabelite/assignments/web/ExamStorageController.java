package ec.rehabelite.assignments.web;

import ec.rehabelite.assignments.application.ExamStorageIndicator;
import ec.rehabelite.assignments.application.ExamStorageIndicator.StorageStatus;
import io.swagger.v3.oas.annotations.Operation;
import io.swagger.v3.oas.annotations.responses.ApiResponse;
import io.swagger.v3.oas.annotations.tags.Tag;
import lombok.RequiredArgsConstructor;
import org.springframework.http.MediaType;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.RestController;

@RestController
@RequiredArgsConstructor
@Tag(name = "Almacenamiento de exámenes", description = "Espacio que ocupan los archivos de los exámenes frente a su "
        + "presupuesto (MEJ-11, solo dirección operativa). Sin datos clínicos.")
class ExamStorageController {

    private final ExamStorageIndicator indicator;

    @GetMapping(path = "/api/operations/exam-storage", produces = MediaType.APPLICATION_JSON_VALUE)
    @Operation(summary = "Almacenamiento de los exámenes",
            description = "Bytes que ocupa la tabla de archivos de exámenes (con índices y TOAST), número de archivos, "
                    + "presupuesto (app.exams.storage-budget), porcentaje usado y alert, verdadero desde "
                    + "app.exams.storage-alert-percent. Solo totales: no se audita.")
    @ApiResponse(responseCode = "200", description = "Uso del almacenamiento")
    StorageStatus examStorage() {
        return indicator.status();
    }

}
