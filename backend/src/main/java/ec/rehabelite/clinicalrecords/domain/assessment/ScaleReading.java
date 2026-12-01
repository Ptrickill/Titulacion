package ec.rehabelite.clinicalrecords.domain.assessment;

import ec.rehabelite.clinicalrecords.domain.assessment.ExaminationCatalog.FunctionalScale;
import ec.rehabelite.clinicalrecords.domain.assessment.ExaminationCatalog.ScaleBand;
import java.math.BigDecimal;

/**
 * How to read a score of a functional scale (MEJ-08). A scale with bands (Oswestry, NDI, Lysholm) gives the band of the
 * score. A scale without bands (QuickDASH, LEFS) gives its change against the score of the initial assessment and
 * whether it reaches the minimal important change (to be validated by the clinic); there is no change on the initial
 * assessment itself.
 *
 * @param band                   the band of the score, or null for a scale without bands
 * @param change                 score minus the initial score, or null without an initial score
 * @param minimalImportantChange the minimal important change of the scale, or null for a scale with bands
 * @param improvement            whether the change goes in the good direction of the scale (null without change)
 * @param meaningful             whether the change reaches the minimal important change (null without change)
 */
public record ScaleReading(ScaleBand band, BigDecimal change, BigDecimal minimalImportantChange, Boolean improvement,
        Boolean meaningful) {

    public static ScaleReading of(FunctionalScale scale, BigDecimal score, BigDecimal initialScore,
            BigDecimal minimalImportantChange) {
        if (scale.hasBands()) {
            ScaleBand band = scale.bands().stream().filter(b -> b.contains(score)).findFirst().orElse(null);
            return new ScaleReading(band, null, null, null, null);
        }
        if (initialScore == null) {
            return new ScaleReading(null, null, minimalImportantChange, null, null);
        }
        BigDecimal change = score.subtract(initialScore);
        boolean improvement = scale.higherIsWorse() ? change.signum() < 0 : change.signum() > 0;
        boolean meaningful = change.abs().compareTo(minimalImportantChange) >= 0;
        return new ScaleReading(null, change, minimalImportantChange, change.signum() == 0 ? null : improvement,
                meaningful);
    }

}
