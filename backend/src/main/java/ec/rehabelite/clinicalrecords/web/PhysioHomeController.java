package ec.rehabelite.clinicalrecords.web;

import ec.rehabelite.clinicalrecords.application.PhysioHomeService;
import ec.rehabelite.clinicalrecords.application.PhysioHomeService.HomeTreatment;
import ec.rehabelite.clinicalrecords.application.PhysioHomeService.PhysioHome;
import ec.rehabelite.clinicalrecords.domain.Treatment;
import ec.rehabelite.clinicalrecords.web.AssessmentResponses.Labeled;
import io.swagger.v3.oas.annotations.Operation;
import io.swagger.v3.oas.annotations.media.Schema;
import io.swagger.v3.oas.annotations.responses.ApiResponse;
import io.swagger.v3.oas.annotations.tags.Tag;
import java.time.LocalDate;
import java.util.List;
import lombok.RequiredArgsConstructor;
import org.springframework.http.MediaType;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.RestController;

/** "Inicio" of the physiotherapist (MEJ-10): what is pending today among its own active treatments. */
@RestController
@RequiredArgsConstructor
@Tag(name = "Valoración fisioterapéutica")
class PhysioHomeController {

    private final PhysioHomeService homeService;

    @Schema(description = "Tratamiento activo o en valoración del fisioterapeuta en \"Inicio\"")
    record HomeTreatmentResponse(Long patientId, String patientName, Long treatmentId,
            @Schema(nullable = true, description = "MEJ-13: null en un tratamiento en valoración") String diagnosisCode,
            @Schema(nullable = true) String diagnosisDescription,
            @Schema(allowableValues = {"IN_ASSESSMENT", "ACTIVE"}) String status) {

        static HomeTreatmentResponse of(HomeTreatment home) {
            Treatment treatment = home.treatment();
            return new HomeTreatmentResponse(treatment.getClinicalRecord().getPatientId(), home.patientName(),
                    treatment.getId(), AssessmentWebMapper.diagnosisCode(treatment),
                    AssessmentWebMapper.diagnosisDescription(treatment), treatment.getStatus().name());
        }
    }

    @Schema(description = "Reevaluación pendiente")
    record DueReassessmentResponse(HomeTreatmentResponse treatment,
            @Schema(description = "Sesiones realizadas desde la última valoración") long sinceLastAssessment,
            @Schema(description = "Cada cuántas sesiones se reevalúa") int every,
            @Schema(nullable = true) LocalDate lastAssessedOn) {
    }

    @Schema(description = "Paciente con banderas rojas en Sí (derivación médica sugerida)")
    record RedFlagResponse(HomeTreatmentResponse treatment, List<Labeled> flags) {
    }

    @Schema(description = "Lo pendiente del día del fisioterapeuta, entre sus tratamientos activos")
    record PhysioHomeResponse(List<DueReassessmentResponse> pendingReassessments, List<RedFlagResponse> redFlags) {

        static PhysioHomeResponse of(PhysioHome home) {
            return new PhysioHomeResponse(
                    home.reassessments().stream().map(due -> new DueReassessmentResponse(
                            HomeTreatmentResponse.of(due.treatment()), due.status().sinceLastAssessment(),
                            due.status().every(), due.status().lastAssessedOn())).toList(),
                    home.redFlags().stream().map(flagged -> new RedFlagResponse(
                            HomeTreatmentResponse.of(flagged.treatment()),
                            flagged.flags().stream().map(flag -> new Labeled(flag.name(), flag.label())).toList()))
                            .toList());
        }
    }

    @GetMapping(path = "/api/physio/home", produces = MediaType.APPLICATION_JSON_VALUE)
    @Operation(summary = "Inicio del fisioterapeuta",
            description = "MEJ-10: entre los tratamientos de los que el fisioterapeuta autenticado es el responsable "
                    + "vigente, las reevaluaciones pendientes (de los activos) y los pacientes con banderas rojas en "
                    + "Sí (también de los que están en valoración, MEJ-13), "
                    + "por apellidos. Las citas del día salen de \"Mi agenda\". Cada tratamiento listado queda "
                    + "auditado como READ Treatment.")
    @ApiResponse(responseCode = "200", description = "Pendientes del día")
    PhysioHomeResponse home() {
        return PhysioHomeResponse.of(homeService.home());
    }

}
