package ec.rehabelite.clinicalrecords.domain.assessment;

import static ec.rehabelite.clinicalrecords.domain.assessment.AssessmentRules.clean;
import static ec.rehabelite.clinicalrecords.domain.assessment.AssessmentRules.listOf;
import static ec.rehabelite.clinicalrecords.domain.assessment.AssessmentRules.require;
import static ec.rehabelite.clinicalrecords.domain.assessment.AssessmentRules.requireUnique;

import ec.rehabelite.clinicalrecords.domain.assessment.AnamnesisCatalog.ClinicalFlag;
import ec.rehabelite.clinicalrecords.domain.assessment.AnamnesisCatalog.Course;
import ec.rehabelite.clinicalrecords.domain.assessment.AnamnesisCatalog.Irritability;
import ec.rehabelite.clinicalrecords.domain.assessment.AnamnesisCatalog.Mechanism;
import ec.rehabelite.clinicalrecords.domain.assessment.AnamnesisCatalog.OnsetUnit;
import ec.rehabelite.clinicalrecords.domain.assessment.AnamnesisCatalog.PainFactor;
import java.util.Comparator;
import java.util.List;

/**
 * The anamnesis of a treatment (MEJ-08, tab "Anamnesis"), normalized. The chief complaint lives in the treatment.
 * The time since onset is a number and its unit, both or none; the text of "Otro" goes only with that option.
 */
public record AnamnesisData(
        Integer onsetValue,
        OnsetUnit onsetUnit,
        Mechanism mechanism,
        String mechanismOther,
        Course course,
        Irritability irritability,
        List<FactorData> factors,
        String expectations) {

    static final String ONSET_BOTH = "Indique el tiempo de evolución con su número y su unidad.";

    public AnamnesisData {
        mechanismOther = mechanism == Mechanism.OTHER ? clean(mechanismOther) : null;
        require(mechanism != Mechanism.OTHER || mechanismOther != null, "Escriba cuál es el otro mecanismo.");
        require((onsetValue == null) == (onsetUnit == null), ONSET_BOTH);
        expectations = clean(expectations);
        factors = listOf(factors).stream().sorted(Comparator.comparing(FactorData::factor)).toList();
        requireUnique(factors, FactorData::factor, "Un factor del dolor se repite.");
    }

    /** What aggravates or relieves the pain, or its 24-hour pattern. */
    public record FactorData(PainFactor factor, String otherText) {

        public FactorData {
            otherText = factor.isOther() ? clean(otherText) : null;
            require(!factor.isOther() || otherText != null, "Escriba cuál es el otro factor.");
        }

        @Override
        public String toString() {
            return "FactorData[" + factor + "]";
        }
    }

    /** A red or yellow flag answered Yes or No. */
    public record FlagAnswer(ClinicalFlag flag, boolean positive) {
    }

    /** The answers in the order of the catalog, each flag once. */
    public static List<FlagAnswer> normalizeFlags(List<FlagAnswer> answers) {
        List<FlagAnswer> sorted = listOf(answers).stream().sorted(Comparator.comparing(FlagAnswer::flag)).toList();
        requireUnique(sorted, FlagAnswer::flag, "Una bandera se repite.");
        return sorted;
    }

    /** Never print clinical data, e.g. in logs or debugger views. */
    @Override
    public String toString() {
        return "AnamnesisData[...]";
    }

}
