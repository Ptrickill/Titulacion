package ec.rehabelite.clinicalrecords.application;

import ec.rehabelite.clinicalrecords.TreatmentSummaryBasis;
import ec.rehabelite.clinicalrecords.TreatmentSummaryBasis.CodedBlock;
import ec.rehabelite.clinicalrecords.domain.assessment.AnamnesisCatalog.FactorGroup;
import ec.rehabelite.clinicalrecords.domain.assessment.AnamnesisCatalog.Mechanism;
import ec.rehabelite.clinicalrecords.domain.assessment.AnamnesisData;
import ec.rehabelite.clinicalrecords.domain.assessment.Assessment;
import ec.rehabelite.clinicalrecords.domain.assessment.BackgroundCatalog.ConditionKind;
import ec.rehabelite.clinicalrecords.domain.assessment.BackgroundCatalog.MedicalCondition;
import ec.rehabelite.clinicalrecords.domain.assessment.BackgroundData;
import ec.rehabelite.clinicalrecords.domain.assessment.CatalogOption;
import ec.rehabelite.clinicalrecords.domain.assessment.ExaminationCatalog.AssessmentKind;
import ec.rehabelite.clinicalrecords.domain.assessment.ExaminationCatalog.FunctionalScale;
import ec.rehabelite.clinicalrecords.domain.assessment.ExaminationCatalog.TestResult;
import ec.rehabelite.clinicalrecords.domain.assessment.ExaminationData;
import ec.rehabelite.clinicalrecords.domain.assessment.ExaminationData.RomData;
import ec.rehabelite.clinicalrecords.domain.assessment.ExaminationData.ScaleData;
import ec.rehabelite.clinicalrecords.domain.assessment.ExaminationData.StrengthData;
import ec.rehabelite.clinicalrecords.domain.assessment.GoalProgress;
import ec.rehabelite.clinicalrecords.domain.assessment.PlanCatalog.GoalMetric;
import ec.rehabelite.clinicalrecords.domain.assessment.ReassessmentStatus;
import ec.rehabelite.clinicalrecords.domain.assessment.RomEvaluation;
import ec.rehabelite.clinicalrecords.domain.assessment.ScaleReading;
import ec.rehabelite.clinicalrecords.domain.assessment.TreatmentGoal;
import java.math.BigDecimal;
import java.time.LocalDate;
import java.util.ArrayList;
import java.util.List;
import java.util.Locale;
import java.util.Objects;
import java.util.function.Function;

/**
 * Writes the assessment of a treatment as coded lines for an AI summary (MEJ-24, D173 to D175). Unlike
 * {@link AssessmentDocument}, which writes the clinical export, it leaves out every free text, every date (it says the
 * day of the treatment) and what the privacy notice does not name (findings of the posture and the palpation, demand
 * of the work, allergies, surgeries, medication, expectations, consents of a procedure and yellow flags).
 */
final class CodedAssessment {

    static final String WITHOUT_DETAIL = " (sin detalle)";
    private static final int OLDEST_DECADE = 90;

    private CodedAssessment() {
    }

    /** The age by decades and the sex, never the age itself nor the birth date. */
    static List<String> patient(int age, String sex) {
        int decade = age / 10 * 10;
        return List.of("Rango de edad: " + (decade >= OLDEST_DECADE ? OLDEST_DECADE + " años o más"
                : decade + " a " + (decade + 9) + " años"),
                "Sexo: " + ("FEMALE".equals(sex) ? "Mujer" : "Hombre"));
    }

    /** The habits and the diseases chosen from the list. */
    static List<String> background(BackgroundData data) {
        List<String> lines = new ArrayList<>();
        if (data != null) {
            add(lines, "Actividad física", label(data.physicalActivity()));
            add(lines, "Tabaco", label(data.smoking()));
            add(lines, "Sueño", label(data.sleepQuality()));
            add(lines, "Enfermedades personales", conditions(data, ConditionKind.PERSONAL));
            add(lines, "Enfermedades familiares", conditions(data, ConditionKind.FAMILY));
        }
        return lines;
    }

    private static String conditions(BackgroundData data, ConditionKind kind) {
        return String.join(", ", data.conditions().stream().filter(c -> c.kind() == kind)
                .map(c -> c.condition().label() + (c.condition() == MedicalCondition.OTHER ? WITHOUT_DETAIL : ""))
                .toList());
    }

    static List<String> anamnesis(AnamnesisData data) {
        List<String> lines = new ArrayList<>();
        if (data != null) {
            add(lines, "Inicio del problema", onset(data));
            add(lines, "Mecanismo", data.mechanism() == null ? null
                    : data.mechanism().label() + (data.mechanism() == Mechanism.OTHER ? WITHOUT_DETAIL : ""));
            add(lines, "Evolución", label(data.course()));
            add(lines, "Irritabilidad", label(data.irritability()));
            for (FactorGroup group : FactorGroup.values()) {
                add(lines, group.label(), String.join(", ", data.factors().stream()
                        .filter(f -> f.factor().group() == group)
                        .map(f -> f.factor().label() + (f.factor().isOther() ? WITHOUT_DETAIL : ""))
                        .toList()));
            }
        }
        return lines;
    }

    /** In days before the treatment, as the notice says, whatever unit it was recorded in. */
    private static String onset(AnamnesisData data) {
        if (data.onsetValue() == null) {
            return null;
        }
        int days = data.onsetValue() * switch (data.onsetUnit()) {
            case DAYS -> 1;
            case WEEKS -> 7;
            case MONTHS -> 30;
            case YEARS -> 365;
        };
        return "aproximadamente " + days + (days == 1 ? " día" : " días") + " antes del tratamiento";
    }

    /** An assessment with its name, to say what a change is compared with. */
    private record Named(String name, ExaminationData data) {
    }

    /** One block per assessment, in chronological order: "Valoración inicial", "Reevaluación 1"... */
    static List<CodedBlock> assessments(List<Assessment> assessments, LocalDate startDate,
            Function<FunctionalScale, BigDecimal> minimalImportantChange) {
        List<CodedBlock> blocks = new ArrayList<>();
        List<Named> earlier = new ArrayList<>();
        Named initial = null;
        int reassessments = 0;
        for (Assessment assessment : assessments) {
            boolean isInitial = assessment.getKind() == AssessmentKind.INITIAL;
            String name = isInitial ? "Valoración inicial" : "Reevaluación " + ++reassessments;
            Named current = new Named(name, assessment.data());
            blocks.add(new CodedBlock(name + " · " + TreatmentSummaryBasis.dayOf(startDate,
                    assessment.getAssessedOn()), examination(current, earlier, initial, startDate,
                            minimalImportantChange)));
            if (isInitial) {
                initial = current;
            }
            earlier.addFirst(current);
        }
        return blocks;
    }

    private static List<String> examination(Named current, List<Named> earlier, Named initial, LocalDate startDate,
            Function<FunctionalScale, BigDecimal> minimalImportantChange) {
        ExaminationData data = current.data();
        List<String> lines = new ArrayList<>();
        for (RomData rom : data.rom()) {
            lines.add("Goniometría · " + AssessmentDocument.movement(rom.movement(), rom.side()) + ": " + rom(rom)
                    + changes(degrees(rom, rom.activeDegrees() != null), "°", earlier, initial,
                            examination -> examination.rom().stream()
                                    .filter(r -> r.movement() == rom.movement() && r.side() == rom.side())
                                    .map(r -> degrees(r, rom.activeDegrees() != null))
                                    .filter(Objects::nonNull).findFirst().orElse(null)));
        }
        for (StrengthData strength : data.strength()) {
            lines.add("Fuerza (Daniels) · " + strength.muscleGroup().label()
                    + AssessmentDocument.side(strength.side()) + ": " + strength.grade() + "/5"
                    + changes(BigDecimal.valueOf(strength.grade()), "", earlier, initial,
                            examination -> examination.strength().stream()
                                    .filter(s -> s.muscleGroup() == strength.muscleGroup()
                                            && s.side() == strength.side())
                                    .map(s -> BigDecimal.valueOf(s.grade())).findFirst().orElse(null)));
        }
        data.specialTests().forEach(t -> lines.add("Prueba especial · " + t.test().label()
                + AssessmentDocument.side(t.side()) + ": " + result(t.result())));
        for (ScaleData scale : data.scales()) {
            lines.add("Escala · " + scale(scale, initial, minimalImportantChange.apply(scale.scale()))
                    + changes(scale.score(), "", earlier, initial, examination -> scoreOf(examination, scale.scale()))
                    + (scale.scoredOn().equals(data.assessedOn()) ? ""
                            : "; aplicada el " + TreatmentSummaryBasis.dayOf(startDate, scale.scoredOn())));
        }
        return lines;
    }

    private static String rom(RomData rom) {
        List<String> parts = new ArrayList<>();
        if (rom.activeDegrees() != null) {
            parts.add("activo " + range(rom, rom.activeDegrees()));
        }
        if (rom.passiveDegrees() != null) {
            parts.add("pasivo " + range(rom, rom.passiveDegrees()));
        }
        return String.join(", ", parts) + "; normal " + rom.movement().normalDegrees() + "°";
    }

    /** "110° (81 %, limitación leve)"; a movement whose normal is 0° has no percentage, only its label. */
    private static String range(RomData rom, int degrees) {
        RomEvaluation evaluation = RomEvaluation.of(rom.movement(), degrees);
        return degrees + "° (" + (evaluation.percent() == null ? lower(evaluation.label())
                : evaluation.percent() + " % del normal, " + lower(evaluation.grade().label())) + ")";
    }

    private static BigDecimal degrees(RomData rom, boolean active) {
        Integer degrees = active ? rom.activeDegrees() : rom.passiveDegrees();
        return degrees == null ? null : BigDecimal.valueOf(degrees);
    }

    private static String result(TestResult result) {
        return switch (result) {
            case POSITIVE -> "positiva";
            case NEGATIVE -> "negativa";
            case NOT_PERFORMED -> "no realizada";
        };
    }

    /** The score with its band or, in a scale without bands, whether its change is large enough to matter. */
    private static String scale(ScaleData scale, Named initial, BigDecimal minimalImportantChange) {
        FunctionalScale catalog = scale.scale();
        ScaleReading reading = ScaleReading.of(catalog, scale.score(),
                initial == null ? null : scoreOf(initial.data(), catalog), minimalImportantChange);
        String text = catalog.label() + ": " + plain(scale.score()) + " " + catalog.unit() + " (de "
                + plain(catalog.min()) + " a " + plain(catalog.max()) + ", "
                + (catalog.higherIsWorse() ? "más es peor" : "más es mejor") + ")";
        if (reading.band() != null) {
            return text + ", " + lower(reading.band().label());
        }
        if (reading.change() == null) {
            return text;
        }
        return text + ", " + (Boolean.TRUE.equals(reading.meaningful()) ? "alcanza" : "no alcanza")
                + " el cambio mínimo importante (" + plain(reading.minimalImportantChange()) + ")"
                + (reading.improvement() == null ? "" : reading.improvement() ? ", mejora" : ", empeora");
    }

    private static BigDecimal scoreOf(ExaminationData examination, FunctionalScale scale) {
        return examination.scales().stream().filter(s -> s.scale() == scale).map(ScaleData::score).findFirst()
                .orElse(null);
    }

    /**
     * "; cambio +5° frente a la reevaluación 1 y +25° frente a la valoración inicial": against the most recent earlier
     * assessment that has the measure and, when it is another one, against the initial assessment.
     *
     * @param earlier the earlier assessments, the most recent first
     */
    private static String changes(BigDecimal value, String unit, List<Named> earlier, Named initial,
            Function<ExaminationData, BigDecimal> valueOf) {
        List<String> parts = new ArrayList<>();
        Named previous = earlier.stream().filter(a -> valueOf.apply(a.data()) != null).findFirst().orElse(null);
        if (previous != null) {
            parts.add(change(value, valueOf.apply(previous.data()), unit, previous.name()));
        }
        if (initial != null && previous != initial && valueOf.apply(initial.data()) != null) {
            parts.add(change(value, valueOf.apply(initial.data()), unit, initial.name()));
        }
        return parts.isEmpty() ? "" : "; cambio " + String.join(" y ", parts);
    }

    private static String change(BigDecimal value, BigDecimal reference, String unit, String name) {
        BigDecimal change = value.subtract(reference);
        return (change.signum() > 0 ? "+" : "") + plain(change) + unit + " frente a la " + lower(name);
    }

    /** A goal chosen from a template, with its target, its current value and its status. */
    static String goal(TreatmentGoal goal, GoalProgress progress) {
        StringBuilder text = new StringBuilder(goal.getTerm().label()).append(": ")
                .append(goal.getTemplate().label());
        if (goal.getMetric() != GoalMetric.OTHER && goal.getTargetValue() != null) {
            text.append(" · meta ").append(plain(goal.getTargetValue())).append(" (").append(goal.getMetric().label())
                    .append(AssessmentDocument.metricReference(goal.getMetricReference())).append(")");
            if (progress != null && progress.currentValue() != null) {
                text.append(" · valor actual ").append(plain(progress.currentValue()))
                        .append(progress.reached() ? ", alcanza la meta" : ", no alcanza la meta");
            }
        }
        return text.append(" · ").append(goal.getTargetWeeks()).append(" semanas · ")
                .append(lower(goal.getStatus().label())).toString();
    }

    static String reassessment(ReassessmentStatus status, boolean active) {
        if (!active) {
            return "no corresponde (el tratamiento no está en curso)";
        }
        return (status.due() ? "pendiente" : "todavía no corresponde") + " (cada " + status.every()
                + " sesiones realizadas; " + status.sinceLastAssessment() + " desde la última valoración)";
    }

    private static void add(List<String> lines, String label, String value) {
        if (value != null && !value.isBlank()) {
            lines.add(label + ": " + value);
        }
    }

    private static String label(CatalogOption option) {
        return option == null ? null : option.label();
    }

    private static String plain(BigDecimal value) {
        return value.stripTrailingZeros().toPlainString();
    }

    private static String lower(String text) {
        return text.toLowerCase(Locale.ROOT);
    }

}
