package ec.rehabelite.clinicalrecords.application;

import ec.rehabelite.clinicalrecords.Contraindication;
import ec.rehabelite.clinicalrecords.DocumentSection;
import ec.rehabelite.clinicalrecords.DocumentSection.Entry;
import ec.rehabelite.clinicalrecords.PainZone;
import ec.rehabelite.clinicalrecords.domain.assessment.AnamnesisCatalog.FactorGroup;
import ec.rehabelite.clinicalrecords.domain.assessment.AnamnesisCatalog.FlagGroup;
import ec.rehabelite.clinicalrecords.domain.assessment.AnamnesisData;
import ec.rehabelite.clinicalrecords.domain.assessment.AnamnesisData.FactorData;
import ec.rehabelite.clinicalrecords.domain.assessment.AnamnesisData.FlagAnswer;
import ec.rehabelite.clinicalrecords.domain.assessment.BackgroundCatalog.ConditionKind;
import ec.rehabelite.clinicalrecords.domain.assessment.BackgroundData;
import ec.rehabelite.clinicalrecords.domain.assessment.BackgroundData.ConditionData;
import ec.rehabelite.clinicalrecords.domain.assessment.CatalogOption;
import ec.rehabelite.clinicalrecords.domain.assessment.ExaminationCatalog.BodySide;
import ec.rehabelite.clinicalrecords.domain.assessment.ExaminationCatalog.FindingGroup;
import ec.rehabelite.clinicalrecords.domain.assessment.ExaminationCatalog.FunctionalScale;
import ec.rehabelite.clinicalrecords.domain.assessment.ExaminationCatalog.RomMovement;
import ec.rehabelite.clinicalrecords.domain.assessment.ExaminationData;
import ec.rehabelite.clinicalrecords.domain.assessment.ExaminationData.RomData;
import ec.rehabelite.clinicalrecords.domain.assessment.PlanCatalog.GoalMetric;
import ec.rehabelite.clinicalrecords.domain.assessment.PlanCatalog.GoalStatus;
import ec.rehabelite.clinicalrecords.domain.assessment.PlanData;
import ec.rehabelite.clinicalrecords.domain.assessment.ProcedureConsent;
import ec.rehabelite.clinicalrecords.domain.assessment.RomEvaluation;
import ec.rehabelite.clinicalrecords.domain.assessment.ScaleReading;
import ec.rehabelite.clinicalrecords.domain.assessment.TreatmentGoal;
import java.math.BigDecimal;
import java.time.LocalDate;
import java.time.format.DateTimeFormatter;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.List;
import java.util.Map;
import java.util.stream.Collectors;

/**
 * The structured assessment (MEJ-08) written in Spanish for the export of the clinical record: one section per part,
 * only with what was recorded. The yellow flags go in their own section marked for internal use of the
 * physiotherapist.
 */
final class AssessmentDocument {

    static final String INTERNAL_USE = "Uso interno del fisioterapeuta";

    private static final DateTimeFormatter DATE = DateTimeFormatter.ofPattern("dd/MM/yyyy");

    private AssessmentDocument() {
    }

    /** The sections of the patient's history, or none when it was not recorded. */
    static List<DocumentSection> background(BackgroundData data) {
        if (data == null) {
            return List.of();
        }
        List<Entry> entries = new ArrayList<>();
        add(entries, "Actividad física", label(data.physicalActivity()));
        add(entries, "Tabaco", label(data.smoking()));
        add(entries, "Sueño", label(data.sleepQuality()));
        add(entries, "Exigencia física del trabajo", label(data.workDemand()));
        if (data.hasAllergies() != null) {
            add(entries, "Alergias", data.hasAllergies()
                    ? "Sí" + (data.allergyDetails() == null ? "" : ": " + data.allergyDetails())
                    : "No");
        }
        add(entries, "Contraindicaciones", contraindications(data));
        add(entries, "Antecedentes personales", conditions(data, ConditionKind.PERSONAL));
        add(entries, "Antecedentes familiares", conditions(data, ConditionKind.FAMILY));
        add(entries, "Cirugías", join(data.surgeries().stream()
                .map(s -> s.description() + (s.year() == null ? "" : " (" + s.year() + ")")).toList()));
        add(entries, "Medicación", join(data.medications().stream()
                .map(m -> m.name() + (m.dosage() == null ? "" : " · " + m.dosage())).toList()));
        add(entries, "Nota", data.note());
        return entries.isEmpty() ? List.of() : List.of(new DocumentSection("Antecedentes", false, entries));
    }

    /** The sections of the assessment of a treatment, in the order of its tabs. */
    static List<DocumentSection> treatment(AnamnesisData anamnesis, List<FlagAnswer> flags,
            List<PainZone> painMap, ExaminationData initial, List<ExaminationData> reassessments, PlanData plan,
            List<TreatmentGoal> goals, List<ProcedureConsent> consents) {
        List<DocumentSection> sections = new ArrayList<>();
        if (anamnesis != null) {
            section(sections, "Anamnesis", false, anamnesis(anamnesis));
        }
        if (painMap != null) {
            section(sections, "Mapa del dolor de la valoración inicial", false, painMap(painMap));
        }
        section(sections, "Banderas rojas", false, flags(flags, FlagGroup.RED));
        section(sections, "Banderas amarillas", true, flags(flags, FlagGroup.YELLOW));
        if (initial != null) {
            section(sections, "Valoración inicial del " + initial.assessedOn().format(DATE), false,
                    examination(initial));
        }
        // MEJ-10: each reassessment, in chronological order
        for (ExaminationData reassessment : reassessments) {
            section(sections, "Reevaluación del " + reassessment.assessedOn().format(DATE), false,
                    examination(reassessment));
        }
        List<Entry> planEntries = new ArrayList<>();
        if (plan != null) {
            add(planEntries, "Diagnóstico CIF", join(plan.icfItems().stream().map(i -> i.label()).toList()));
            add(planEntries, "Nota CIF", plan.icfNote());
            add(planEntries, "Frecuencia", plan.frequencyPerWeek() == null ? null
                    : plan.frequencyPerWeek() + " sesiones por semana");
            add(planEntries, "Intervenciones previstas",
                    join(plan.interventions().stream().map(CatalogOption::label).toList()));
            add(planEntries, "Reevaluación", plan.reassessmentEvery() == null ? null
                    : "cada " + plan.reassessmentEvery() + " sesiones realizadas");
        }
        for (ProcedureConsent consent : consents) {
            add(planEntries, "Consentimiento del procedimiento", consent.getIntervention().label() + ", firmado el "
                    + consent.getConsentedOn().format(DATE));
        }
        section(sections, "Diagnóstico y plan", false, planEntries);
        section(sections, "Objetivos SMART", false, goals.stream()
                .map(goal -> new Entry(goal.getTerm().label(), goal(goal))).toList());
        return sections;
    }

    /** One entry per painful zone (MEJ-09), or "Sin dolor" when the map was recorded without zones. */
    static List<Entry> painMap(List<PainZone> zones) {
        if (zones.isEmpty()) {
            return List.of(new Entry("Zonas", "Sin dolor"));
        }
        return zones.stream().map(zone -> new Entry(zone.zone().labelWithView(), zone.details())).toList();
    }

    private static List<Entry> anamnesis(AnamnesisData data) {
        List<Entry> entries = new ArrayList<>();
        add(entries, "Tiempo de evolución", data.onsetValue() == null ? null
                : data.onsetValue() + " " + data.onsetUnit().label().toLowerCase());
        add(entries, "Mecanismo", data.mechanismOther() != null ? "Otro: " + data.mechanismOther()
                : label(data.mechanism()));
        add(entries, "Evolución", label(data.course()));
        for (FactorGroup group : FactorGroup.values()) {
            add(entries, group.label(), join(data.factors().stream().filter(f -> f.factor().group() == group)
                    .map(AssessmentDocument::factor).toList()));
        }
        add(entries, "Irritabilidad", label(data.irritability()));
        add(entries, "Expectativas del paciente", data.expectations());
        return entries;
    }

    private static String factor(FactorData factor) {
        return factor.otherText() == null ? factor.factor().label() : "Otro: " + factor.otherText();
    }

    private static List<Entry> flags(List<FlagAnswer> flags, FlagGroup group) {
        return flags.stream().filter(f -> f.flag().group() == group)
                .map(f -> new Entry(f.flag().label(), f.positive() ? "Sí" : "No")).toList();
    }

    private static List<Entry> examination(ExaminationData data) {
        List<Entry> entries = new ArrayList<>();
        for (FindingGroup group : FindingGroup.values()) {
            String findings = join(data.findings().stream().filter(f -> f.group() == group)
                    .map(CatalogOption::label).toList());
            String note = group == FindingGroup.POSTURE ? data.postureNote() : data.palpationNote();
            add(entries, group.label(), join(java.util.stream.Stream.of(findings, note)
                    .filter(text -> text != null && !text.isBlank()).toList()));
        }
        for (RomData rom : data.rom()) {
            add(entries, "Goniometría · " + movement(rom.movement(), rom.side()), rom(rom));
        }
        data.strength().forEach(s -> add(entries, "Fuerza · " + s.muscleGroup().label() + side(s.side()),
                s.grade() + "/5 (Daniels)"));
        data.specialTests().forEach(t -> add(entries, "Prueba · " + t.test().label() + side(t.side()),
                t.result().label()));
        data.scales().forEach(s -> add(entries, s.scale().label(), scale(s.scale(), s.score(), s.scoredOn())));
        return entries;
    }

    static String movement(RomMovement movement, BodySide side) {
        return movement.region().label() + " " + movement.label().toLowerCase() + side(side);
    }

    private static String rom(RomData rom) {
        List<String> parts = new ArrayList<>();
        if (rom.activeDegrees() != null) {
            parts.add("activo " + rom.activeDegrees() + "° (" + RomEvaluation.of(rom.movement(), rom.activeDegrees())
                    .label() + ")");
        }
        if (rom.passiveDegrees() != null) {
            parts.add("pasivo " + rom.passiveDegrees() + "° (" + RomEvaluation.of(rom.movement(),
                    rom.passiveDegrees()).label() + ")");
        }
        return String.join(", ", parts) + "; normal " + rom.movement().normalDegrees() + "°";
    }

    private static String scale(FunctionalScale scale, BigDecimal score, LocalDate scoredOn) {
        ScaleReading reading = ScaleReading.of(scale, score, null, null);
        return score.toPlainString() + " " + scale.unit() + (reading.band() == null ? ""
                : " · " + reading.band().label()) + " · " + scoredOn.format(DATE);
    }

    private static String goal(TreatmentGoal goal) {
        String text = goal.getDescription() != null ? goal.getDescription() : goal.getTemplate().label();
        String target = goal.getMetric() == GoalMetric.OTHER || goal.getTargetValue() == null ? ""
                : " · meta " + goal.getTargetValue().stripTrailingZeros().toPlainString() + " ("
                        + goal.getMetric().label() + metricReference(goal.getMetricReference()) + ")";
        String status = goal.getStatus() == GoalStatus.ACHIEVED
                ? "logrado el " + goal.getAchievedOn().format(DATE)
                : goal.getStatus().label().toLowerCase();
        return text + target + " · " + goal.getTargetWeeks() + " semanas · " + status;
    }

    /** ": Rodilla flexión" or ": Oswestry" for the movement or scale a goal measures; also for {@link CodedAssessment}. */
    static String metricReference(String code) {
        if (code == null) {
            return "";
        }
        return Arrays.stream(RomMovement.values()).filter(m -> m.name().equals(code)).findFirst()
                .map(m -> ": " + m.region().label() + " " + m.label().toLowerCase())
                .or(() -> Arrays.stream(FunctionalScale.values()).filter(s -> s.name().equals(code)).findFirst()
                        .map(s -> ": " + s.label()))
                .orElse("");
    }

    private static String contraindications(BackgroundData data) {
        Map<Contraindication, Boolean> answers = new java.util.EnumMap<>(Contraindication.class);
        put(answers, Contraindication.PACEMAKER, data.pacemaker());
        put(answers, Contraindication.PREGNANCY, data.pregnancy());
        put(answers, Contraindication.METAL_IMPLANTS, data.metalImplants());
        put(answers, Contraindication.ACTIVE_CANCER, data.activeCancer());
        put(answers, Contraindication.IMPAIRED_SENSATION, data.impairedSensation());
        put(answers, Contraindication.ANTICOAGULATION, data.anticoagulation());
        put(answers, Contraindication.DEEP_VEIN_THROMBOSIS, data.deepVeinThrombosis());
        put(answers, Contraindication.EPILEPSY, data.epilepsy());
        return join(answers.entrySet().stream()
                .map(e -> e.getKey().label() + ": " + (e.getValue() ? "Sí" : "No")).toList());
    }

    private static void put(Map<Contraindication, Boolean> answers, Contraindication key, Boolean value) {
        if (value != null) {
            answers.put(key, value);
        }
    }

    private static String conditions(BackgroundData data, ConditionKind kind) {
        return join(data.conditions().stream().filter(c -> c.kind() == kind).map(AssessmentDocument::condition)
                .toList());
    }

    private static String condition(ConditionData condition) {
        return condition.otherText() == null ? condition.condition().label() : "Otra: " + condition.otherText();
    }

    static String side(BodySide side) {
        return side == BodySide.NONE ? "" : " (" + side.label().toLowerCase() + ")";
    }

    private static void section(List<DocumentSection> sections, String title, boolean internalUse,
            List<Entry> entries) {
        if (!entries.isEmpty()) {
            sections.add(new DocumentSection(title, internalUse, List.copyOf(entries)));
        }
    }

    private static void add(List<Entry> entries, String label, String value) {
        if (value != null && !value.isBlank()) {
            entries.add(new Entry(label, value));
        }
    }

    private static String label(CatalogOption option) {
        return option == null ? null : option.label();
    }

    private static String join(List<String> values) {
        return values.isEmpty() ? null : values.stream().collect(Collectors.joining(", "));
    }

}
