package ec.rehabelite.clinicalrecords.domain.assessment;

import static ec.rehabelite.clinicalrecords.domain.assessment.AssessmentRules.clean;
import static ec.rehabelite.clinicalrecords.domain.assessment.AssessmentRules.listOf;
import static ec.rehabelite.clinicalrecords.domain.assessment.AssessmentRules.require;
import static ec.rehabelite.clinicalrecords.domain.assessment.AssessmentRules.requireUnique;

import ec.rehabelite.clinicalrecords.domain.assessment.ExaminationCatalog.BodySide;
import ec.rehabelite.clinicalrecords.domain.assessment.ExaminationCatalog.FunctionalScale;
import ec.rehabelite.clinicalrecords.domain.assessment.ExaminationCatalog.MuscleGroup;
import ec.rehabelite.clinicalrecords.domain.assessment.ExaminationCatalog.PhysicalFinding;
import ec.rehabelite.clinicalrecords.domain.assessment.ExaminationCatalog.RomMovement;
import ec.rehabelite.clinicalrecords.domain.assessment.ExaminationCatalog.SpecialTest;
import ec.rehabelite.clinicalrecords.domain.assessment.ExaminationCatalog.TestResult;
import java.math.BigDecimal;
import java.math.RoundingMode;
import java.time.LocalDate;
import java.util.Comparator;
import java.util.List;

/**
 * The physical examination and the functional scales of an assessment (MEJ-08), normalized: findings in the order of
 * the catalog, the scales too, each measurement once per side, a side only for the movements, muscles and tests that have one, and
 * every value inside its range.
 */
public record ExaminationData(
        LocalDate assessedOn,
        List<PhysicalFinding> findings,
        String postureNote,
        String palpationNote,
        List<RomData> rom,
        List<StrengthData> strength,
        List<SpecialTestData> specialTests,
        List<ScaleData> scales) {

    static final String SIDE_REQUIRED = "Indique el lado (izquierdo o derecho) de %s.";
    static final String SIDE_NOT_ALLOWED = "%s no tiene lado.";

    public ExaminationData {
        require(assessedOn != null, "Indique la fecha de la valoración.");
        findings = listOf(findings).stream().distinct().sorted().toList();
        postureNote = clean(postureNote);
        palpationNote = clean(palpationNote);
        rom = listOf(rom);
        strength = listOf(strength);
        specialTests = listOf(specialTests);
        scales = listOf(scales).stream().sorted(Comparator.comparing(ScaleData::scale)).toList();
        requireUnique(rom, r -> r.movement() + ":" + r.side(), "Un movimiento se repite en el mismo lado.");
        requireUnique(strength, s -> s.muscleGroup() + ":" + s.side(), "Un grupo muscular se repite en el mismo lado.");
        requireUnique(specialTests, t -> t.test() + ":" + t.side(), "Una prueba especial se repite en el mismo lado.");
        requireUnique(scales, ScaleData::scale, "Una escala se repite en la misma valoración.");
    }

    static void checkSide(boolean sided, BodySide side, String what) {
        require(side != null, SIDE_REQUIRED.formatted(what));
        if (sided) {
            require(side != BodySide.NONE, SIDE_REQUIRED.formatted(what));
        } else {
            require(side == BodySide.NONE, SIDE_NOT_ALLOWED.formatted(what));
        }
    }

    /** Active and passive range of a movement, in degrees; at least one of both. */
    public record RomData(RomMovement movement, BodySide side, Integer activeDegrees, Integer passiveDegrees) {

        public RomData {
            require(movement != null, "Elija el movimiento.");
            checkSide(movement.sided(), side, movement.region().label() + " · " + movement.label());
            require(activeDegrees != null || passiveDegrees != null,
                    "Registre el rango activo o el pasivo de cada movimiento.");
            require(inRange(activeDegrees) && inRange(passiveDegrees),
                    "Los grados deben estar entre -90 y 200.");
        }

        private static boolean inRange(Integer degrees) {
            return degrees == null || (degrees >= -90 && degrees <= 200);
        }
    }

    /** A grade of the Daniels scale (0 to 5). */
    public record StrengthData(MuscleGroup muscleGroup, BodySide side, int grade) {

        public StrengthData {
            require(muscleGroup != null, "Elija el grupo muscular.");
            checkSide(muscleGroup.sided(), side, muscleGroup.label());
            require(grade >= 0 && grade <= 5, "La fuerza muscular (escala de Daniels) va de 0 a 5.");
        }
    }

    public record SpecialTestData(SpecialTest test, BodySide side, TestResult result) {

        public SpecialTestData {
            require(test != null && result != null, "Elija la prueba especial y su resultado.");
            checkSide(test.sided(), side, test.label());
        }
    }

    /** A score of a functional scale, with one decimal, inside the range of the scale. */
    public record ScaleData(FunctionalScale scale, LocalDate scoredOn, BigDecimal score) {

        public ScaleData {
            require(scale != null && scoredOn != null && score != null,
                    "Indique la escala, la fecha y el puntaje.");
            score = score.setScale(1, RoundingMode.HALF_UP);
            require(scale.accepts(score), "El puntaje de %s debe estar entre %s y %s.".formatted(scale.label(),
                    scale.min().toPlainString(), scale.max().toPlainString()));
        }
    }

    /** Never print clinical data, e.g. in logs or debugger views. */
    @Override
    public String toString() {
        return "ExaminationData[...]";
    }

}
