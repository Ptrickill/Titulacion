package ec.rehabelite.clinicalrecords.domain.assessment;

import static ec.rehabelite.clinicalrecords.domain.assessment.AssessmentRules.clean;
import static ec.rehabelite.clinicalrecords.domain.assessment.AssessmentRules.require;

import ec.rehabelite.clinicalrecords.domain.assessment.ExaminationCatalog.FunctionalScale;
import ec.rehabelite.clinicalrecords.domain.assessment.ExaminationCatalog.RomMovement;
import ec.rehabelite.clinicalrecords.domain.assessment.PlanCatalog.GoalMetric;
import ec.rehabelite.clinicalrecords.domain.assessment.PlanCatalog.GoalTemplate;
import ec.rehabelite.clinicalrecords.domain.assessment.PlanCatalog.GoalTerm;
import java.math.BigDecimal;
import java.math.RoundingMode;
import java.util.Arrays;

/**
 * A SMART goal (MEJ-08): term, a template or a short text, what it measures (with the movement or the scale it
 * refers to), the target value and the deadline in weeks. A template fixes the metric. Every metric but OTHER needs a
 * target inside its range.
 */
public record GoalData(GoalTerm term, GoalTemplate template, String description, GoalMetric metric,
        String metricReference, BigDecimal targetValue, int targetWeeks) {

    public GoalData {
        description = clean(description);
        require(term != null, "Indique el plazo del objetivo.");
        require(template != null || description != null, "Elija una plantilla o escriba el objetivo.");
        if (template != null) {
            metric = template.metric();
        }
        require(metric != null, "Indique qué mide el objetivo.");
        metricReference = clean(metricReference);
        targetValue = targetValue == null ? null : targetValue.setScale(1, RoundingMode.HALF_UP);
        require(targetWeeks >= 1 && targetWeeks <= 104, "El plazo del objetivo va de 1 a 104 semanas.");
        switch (metric) {
            case PAIN_SCORE -> {
                metricReference = null;
                require(targetValue != null && between(targetValue, 0, 10), "La EVA meta va de 0 a 10.");
            }
            case ROM_DEGREES -> {
                require(isMovement(metricReference), "Elija el movimiento que mide el objetivo.");
                require(targetValue != null && between(targetValue, -90, 200),
                        "Los grados meta deben estar entre -90 y 200.");
            }
            case SCALE_SCORE -> {
                require(isScale(metricReference), "Elija la escala que mide el objetivo.");
                FunctionalScale scale = FunctionalScale.valueOf(metricReference);
                require(targetValue != null && scale.accepts(targetValue),
                        "El puntaje meta debe estar dentro del rango de la escala.");
            }
            case OTHER -> metricReference = null;
        }
    }

    private static boolean between(BigDecimal value, int min, int max) {
        return value.compareTo(BigDecimal.valueOf(min)) >= 0 && value.compareTo(BigDecimal.valueOf(max)) <= 0;
    }

    private static boolean isMovement(String code) {
        return code != null && Arrays.stream(RomMovement.values()).anyMatch(m -> m.name().equals(code));
    }

    private static boolean isScale(String code) {
        return code != null && Arrays.stream(FunctionalScale.values()).anyMatch(s -> s.name().equals(code));
    }

    /** Never print clinical data, e.g. in logs or debugger views. */
    @Override
    public String toString() {
        return "GoalData[...]";
    }

}
