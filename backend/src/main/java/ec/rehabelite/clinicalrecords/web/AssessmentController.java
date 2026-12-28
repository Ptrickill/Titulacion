package ec.rehabelite.clinicalrecords.web;

import ec.rehabelite.clinicalrecords.application.AssessmentService;
import ec.rehabelite.clinicalrecords.domain.assessment.TreatmentGoal;
import ec.rehabelite.clinicalrecords.web.AssessmentRequests.AnamnesisRequest;
import ec.rehabelite.clinicalrecords.web.AssessmentRequests.BackgroundRequest;
import ec.rehabelite.clinicalrecords.web.AssessmentRequests.ExaminationRequest;
import ec.rehabelite.clinicalrecords.web.AssessmentRequests.FlagsRequest;
import ec.rehabelite.clinicalrecords.web.AssessmentRequests.GoalRequest;
import ec.rehabelite.clinicalrecords.web.AssessmentRequests.PainMapRequest;
import ec.rehabelite.clinicalrecords.web.AssessmentRequests.PlanRequest;
import ec.rehabelite.clinicalrecords.web.AssessmentRequests.ProcedureConsentRequest;
import ec.rehabelite.clinicalrecords.web.AssessmentRequests.ReassessmentRequest;
import ec.rehabelite.clinicalrecords.web.AssessmentResponses.AnamnesisResponse;
import ec.rehabelite.clinicalrecords.web.AssessmentResponses.AssessmentResponse;
import ec.rehabelite.clinicalrecords.web.AssessmentResponses.BackgroundResponse;
import ec.rehabelite.clinicalrecords.web.AssessmentResponses.ComparisonResponse;
import ec.rehabelite.clinicalrecords.web.AssessmentResponses.ExaminationResponse;
import ec.rehabelite.clinicalrecords.web.AssessmentResponses.FlagResponse;
import ec.rehabelite.clinicalrecords.web.AssessmentResponses.GoalResponse;
import ec.rehabelite.clinicalrecords.web.AssessmentResponses.PainZoneResponse;
import ec.rehabelite.clinicalrecords.web.AssessmentResponses.PlanResponse;
import ec.rehabelite.clinicalrecords.web.AssessmentResponses.ProcedureConsentResponse;
import io.swagger.v3.oas.annotations.Operation;
import io.swagger.v3.oas.annotations.media.Content;
import io.swagger.v3.oas.annotations.media.Schema;
import io.swagger.v3.oas.annotations.responses.ApiResponse;
import io.swagger.v3.oas.annotations.tags.Tag;
import jakarta.validation.Valid;
import java.util.List;
import lombok.RequiredArgsConstructor;
import org.springframework.http.HttpStatus;
import org.springframework.http.MediaType;
import org.springframework.http.ProblemDetail;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.PutMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.ResponseStatus;
import org.springframework.web.bind.annotation.RestController;

/**
 * The structured physiotherapy assessment (MEJ-08), only for the physiotherapist: the whole page and the save of each
 * tab. Saving needs an active treatment and a patient that may receive care.
 */
@RestController
@RequiredArgsConstructor
@Tag(name = "Valoración fisioterapéutica", description = "Valoración inicial estructurada (MEJ-08, solo fisioterapeuta)")
class AssessmentController {

    private static final String JSON = MediaType.APPLICATION_JSON_VALUE;
    private static final String PROBLEM = MediaType.APPLICATION_PROBLEM_JSON_VALUE;

    private final AssessmentService assessmentService;
    private final AssessmentWebMapper mapper;

    @GetMapping(path = "/api/treatments/{treatmentId}/assessment", produces = JSON)
    @Operation(summary = "Valoración del tratamiento",
            description = "La página completa: cabecera (paciente, edad, tratamiento, EVA actual y alertas: alergias, "
                    + "banderas rojas positivas y contraindicaciones), antecedentes, anamnesis, banderas, valoración "
                    + "inicial con sus cálculos, plan, objetivos, consentimientos del procedimiento y las notas del "
                    + "registro anterior. editBlocked dice por qué no se puede editar. Queda auditada como READ "
                    + "Treatment.")
    @ApiResponse(responseCode = "200", description = "Valoración del tratamiento")
    @ApiResponse(responseCode = "403", description = "El rol no es fisioterapeuta", content = @Content(
            mediaType = PROBLEM, schema = @Schema(implementation = ProblemDetail.class)))
    @ApiResponse(responseCode = "404", description = "El tratamiento no existe", content = @Content(
            mediaType = PROBLEM, schema = @Schema(implementation = ProblemDetail.class)))
    AssessmentResponse page(@PathVariable Long treatmentId) {
        return mapper.toResponse(assessmentService.page(treatmentId));
    }

    @PutMapping(path = "/api/patients/{patientId}/clinical-record/background", consumes = JSON, produces = JSON)
    @Operation(summary = "Guardar los antecedentes del paciente",
            description = "Hábitos, exigencia física del trabajo, alergias, contraindicaciones (Sí/No), condiciones "
                    + "personales y familiares, cirugías y medicación. Queda auditado como CREATE o UPDATE "
                    + "ClinicalBackground; los mismos datos no cambian nada.")
    @ApiResponse(responseCode = "200", description = "Antecedentes guardados")
    @ApiResponse(responseCode = "400", description = "Datos no válidos", content = @Content(mediaType = PROBLEM,
            schema = @Schema(implementation = ProblemDetail.class)))
    @ApiResponse(responseCode = "404", description = "El paciente no existe o no tiene historial", content =
            @Content(mediaType = PROBLEM, schema = @Schema(implementation = ProblemDetail.class)))
    @ApiResponse(responseCode = "422", description = "El paciente no puede recibir atención", content = @Content(
            mediaType = PROBLEM, schema = @Schema(implementation = ProblemDetail.class)))
    BackgroundResponse saveBackground(@PathVariable Long patientId,
            @Valid @RequestBody BackgroundRequest request) {
        return mapper.toResponse(assessmentService.saveBackground(patientId, request.toData()));
    }

    @PutMapping(path = "/api/treatments/{treatmentId}/anamnesis", consumes = JSON, produces = JSON)
    @Operation(summary = "Guardar la anamnesis",
            description = "Motivo de consulta, tiempo de evolución, mecanismo, evolución, lo que agrava y alivia el "
                    + "dolor, patrón de 24 horas, irritabilidad y expectativas. Queda auditado como CREATE o UPDATE "
                    + "Anamnesis, y UPDATE Treatment si cambia el motivo.")
    @ApiResponse(responseCode = "200", description = "Anamnesis guardada")
    @ApiResponse(responseCode = "422", description = "Tratamiento no activo o paciente sin atención", content =
            @Content(mediaType = PROBLEM, schema = @Schema(implementation = ProblemDetail.class)))
    AnamnesisResponse saveAnamnesis(@PathVariable Long treatmentId, @Valid @RequestBody AnamnesisRequest request) {
        return mapper.toResponse(assessmentService.saveAnamnesis(treatmentId, request.chiefComplaint(),
                request.toData()));
    }

    @PutMapping(path = "/api/treatments/{treatmentId}/flags", consumes = JSON, produces = JSON)
    @Operation(summary = "Guardar las banderas rojas y amarillas",
            description = "Cada bandera Sí/No. Una roja en Sí sugiere la derivación médica. Las amarillas solo las ve "
                    + "el fisioterapeuta. Queda auditado como CREATE o UPDATE Anamnesis.")
    @ApiResponse(responseCode = "200", description = "Banderas guardadas")
    List<FlagResponse> saveFlags(@PathVariable Long treatmentId, @Valid @RequestBody FlagsRequest request) {
        return mapper.flags(assessmentService.saveFlags(treatmentId, request.toAnswers()).flags());
    }

    @PutMapping(path = "/api/treatments/{treatmentId}/initial-assessment", consumes = JSON, produces = JSON)
    @Operation(summary = "Guardar la exploración y las escalas de la valoración inicial",
            description = "Postura y palpación, goniometría (con el porcentaje del rango normal calculado), escala "
                    + "de Daniels, pruebas especiales y escalas funcionales (con su interpretación). Queda auditado "
                    + "como CREATE o UPDATE Assessment.")
    @ApiResponse(responseCode = "200", description = "Valoración inicial guardada")
    @ApiResponse(responseCode = "400", description = "Datos no válidos (lado, rango, fecha futura)", content =
            @Content(mediaType = PROBLEM, schema = @Schema(implementation = ProblemDetail.class)))
    ExaminationResponse saveInitialAssessment(@PathVariable Long treatmentId,
            @Valid @RequestBody ExaminationRequest request) {
        return mapper.toResponse(assessmentService.saveInitialAssessment(treatmentId, request.toData()));
    }

    @PutMapping(path = "/api/treatments/{treatmentId}/initial-assessment/pain-map", consumes = JSON, produces = JSON)
    @Operation(summary = "Guardar el mapa del dolor de la valoración inicial",
            description = "MEJ-09: las zonas con dolor del mapa corporal, cada una con su intensidad (EVA), tipos de "
                    + "dolor, si es constante o intermitente, superficial o profunda, y la zona hacia la que irradia. "
                    + "Una lista vacía registra que no hay dolor. Sin valoración inicial, la empieza con la fecha de "
                    + "hoy. Queda auditado como CREATE o UPDATE Assessment; las mismas zonas no cambian nada.")
    @ApiResponse(responseCode = "200", description = "Mapa del dolor guardado")
    @ApiResponse(responseCode = "400", description = "Zona repetida, intensidad fuera de 0 a 10 o una zona que "
            + "irradia hacia sí misma", content = @Content(mediaType = PROBLEM,
                    schema = @Schema(implementation = ProblemDetail.class)))
    @ApiResponse(responseCode = "422", description = "Tratamiento no activo o paciente sin atención", content =
            @Content(mediaType = PROBLEM, schema = @Schema(implementation = ProblemDetail.class)))
    List<PainZoneResponse> saveInitialPainMap(@PathVariable Long treatmentId,
            @Valid @RequestBody PainMapRequest request) {
        return PainZoneResponse.of(assessmentService.saveInitialPainMap(treatmentId, request.toZones()));
    }

    @PutMapping(path = "/api/treatments/{treatmentId}/plan", consumes = JSON, produces = JSON)
    @Operation(summary = "Guardar el diagnóstico y el plan",
            description = "Desde MEJ-13, el diagnóstico CIE-10 y la severidad del tratamiento; además, las sesiones "
                    + "estimadas, la frecuencia semanal, el diagnóstico CIF, las intervenciones previstas y, desde "
                    + "MEJ-10, cada cuántas sesiones reevaluar. Queda auditado como CREATE o UPDATE TreatmentPlan, y "
                    + "UPDATE Treatment si cambian el diagnóstico, la severidad o las sesiones. Un tratamiento en "
                    + "valoración con el mapa del dolor inicial registrado pasa a activo (STATUS_CHANGE Treatment).")
    @ApiResponse(responseCode = "200", description = "Plan guardado")
    @ApiResponse(responseCode = "422", description = "El diagnóstico no existe en el catálogo CIE-10 o, desde "
            + "MEJ-23, no se puede usar como diagnóstico principal (salvo el que el tratamiento ya tiene), el "
            + "tratamiento no está activo ni en valoración, o el paciente no puede recibir atención", content = @Content(
                    mediaType = MediaType.APPLICATION_PROBLEM_JSON_VALUE,
                    schema = @Schema(implementation = ProblemDetail.class)))
    PlanResponse savePlan(@PathVariable Long treatmentId, @Valid @RequestBody PlanRequest request) {
        AssessmentService.SavedPlan saved = assessmentService.savePlan(treatmentId, request.diagnosisCode(),
                request.severity(), request.plannedSessions(), request.toData());
        return mapper.toResponse(saved.treatment(), saved.plan());
    }

    @PostMapping(path = "/api/treatments/{treatmentId}/goals", consumes = JSON, produces = JSON)
    @ResponseStatus(HttpStatus.CREATED)
    @Operation(summary = "Agregar un objetivo SMART", description = "Queda auditado como CREATE TreatmentGoal.")
    @ApiResponse(responseCode = "201", description = "Objetivo agregado")
    GoalResponse addGoal(@PathVariable Long treatmentId, @Valid @RequestBody GoalRequest request) {
        return AssessmentWebMapper.toResponse(assessmentService.addGoal(treatmentId, request.toData()));
    }

    @PutMapping(path = "/api/treatments/{treatmentId}/goals/{goalId}", consumes = JSON, produces = JSON)
    @Operation(summary = "Editar un objetivo SMART y su estado",
            description = "Al marcarlo logrado guarda el día de hoy. Queda auditado como UPDATE TreatmentGoal.")
    @ApiResponse(responseCode = "200", description = "Objetivo guardado")
    @ApiResponse(responseCode = "404", description = "El objetivo no es de este tratamiento", content = @Content(
            mediaType = PROBLEM, schema = @Schema(implementation = ProblemDetail.class)))
    GoalResponse updateGoal(@PathVariable Long treatmentId, @PathVariable Long goalId,
            @Valid @RequestBody GoalRequest request) {
        TreatmentGoal goal = assessmentService.updateGoal(treatmentId, goalId, request.toData(),
                request.statusOrDefault());
        return AssessmentWebMapper.toResponse(goal);
    }

    @PostMapping(path = "/api/treatments/{treatmentId}/reassessments", consumes = JSON, produces = JSON)
    @ResponseStatus(HttpStatus.CREATED)
    @Operation(summary = "Registrar una reevaluación",
            description = "MEJ-10: repite la goniometría, la fuerza y las escalas; guarda las sesiones realizadas del "
                    + "tratamiento, que reinician la cuenta de la próxima reevaluación. Los objetivos de "
                    + "achievedGoalIds pasan a logrados con la fecha de hoy. Devuelve la comparación actualizada. "
                    + "Queda auditada como CREATE Assessment y UPDATE TreatmentGoal por cada objetivo que cambia.")
    @ApiResponse(responseCode = "201", description = "Reevaluación registrada")
    @ApiResponse(responseCode = "400", description = "Sin mediciones ni escalas, fecha futura o valor fuera de rango",
            content = @Content(mediaType = PROBLEM, schema = @Schema(implementation = ProblemDetail.class)))
    @ApiResponse(responseCode = "404", description = "El tratamiento o un objetivo no existe", content = @Content(
            mediaType = PROBLEM, schema = @Schema(implementation = ProblemDetail.class)))
    @ApiResponse(responseCode = "422", description = "Tratamiento no activo o paciente sin atención", content =
            @Content(mediaType = PROBLEM, schema = @Schema(implementation = ProblemDetail.class)))
    ComparisonResponse reassess(@PathVariable Long treatmentId, @Valid @RequestBody ReassessmentRequest request) {
        return mapper.toResponse(assessmentService.reassess(treatmentId, request.toData(), request.goalIds()));
    }

    @GetMapping(path = "/api/treatments/{treatmentId}/assessments/comparison", produces = JSON)
    @Operation(summary = "Comparar las valoraciones del tratamiento",
            description = "MEJ-10: la valoración inicial y cada reevaluación en orden cronológico (goniometría, "
                    + "fuerza y escalas, con el cambio de las escalas frente a la inicial), la EVA actual, la "
                    + "reevaluación pendiente y cada objetivo con su valor actual y si alcanza la meta. Queda "
                    + "auditada como READ Treatment.")
    @ApiResponse(responseCode = "200", description = "Comparación")
    @ApiResponse(responseCode = "404", description = "El tratamiento no existe", content = @Content(
            mediaType = PROBLEM, schema = @Schema(implementation = ProblemDetail.class)))
    ComparisonResponse comparison(@PathVariable Long treatmentId) {
        return mapper.toResponse(assessmentService.comparison(treatmentId));
    }

    @PostMapping(path = "/api/treatments/{treatmentId}/procedure-consents", consumes = JSON, produces = JSON)
    @ResponseStatus(HttpStatus.CREATED)
    @Operation(summary = "Registrar el consentimiento de un procedimiento invasivo",
            description = "La fecha en que el paciente firmó el consentimiento clínico (punción seca); queda quién lo "
                    + "registró. No es un consentimiento de la LOPDP. Queda auditado como CREATE ProcedureConsent.")
    @ApiResponse(responseCode = "201", description = "Consentimiento registrado")
    @ApiResponse(responseCode = "422", description = "Ya estaba registrado", content = @Content(mediaType = PROBLEM,
            schema = @Schema(implementation = ProblemDetail.class)))
    ProcedureConsentResponse recordProcedureConsent(@PathVariable Long treatmentId,
            @Valid @RequestBody ProcedureConsentRequest request) {
        return AssessmentWebMapper.toResponse(assessmentService.recordProcedureConsent(treatmentId,
                request.intervention(), request.consentedOn()), null);
    }

}
