package ec.rehabelite.clinicalrecords.domain.assessment;

import static ec.rehabelite.clinicalrecords.domain.assessment.AssessmentRules.clean;
import static ec.rehabelite.clinicalrecords.domain.assessment.AssessmentRules.listOf;
import static ec.rehabelite.clinicalrecords.domain.assessment.AssessmentRules.require;

import ec.rehabelite.clinicalrecords.domain.assessment.PlanCatalog.IcfItem;
import ec.rehabelite.clinicalrecords.domain.assessment.PlanCatalog.Intervention;
import java.util.List;

/**
 * The therapy plan of a treatment (MEJ-08): sessions per week, the ICF diagnosis (chips and a short note) and the
 * planned interventions, both in the order of the catalog. The estimated number of sessions is the treatment's
 * planned sessions, changed apart.
 */
public record PlanData(Integer frequencyPerWeek, List<IcfItem> icfItems, String icfNote,
        List<Intervention> interventions) {

    public PlanData {
        require(frequencyPerWeek == null || (frequencyPerWeek >= 1 && frequencyPerWeek <= 7),
                "La frecuencia debe ser de 1 a 7 sesiones por semana.");
        icfItems = listOf(icfItems).stream().distinct().sorted().toList();
        icfNote = clean(icfNote);
        interventions = listOf(interventions).stream().distinct().sorted().toList();
    }

    /** Never print clinical data, e.g. in logs or debugger views. */
    @Override
    public String toString() {
        return "PlanData[...]";
    }

}
