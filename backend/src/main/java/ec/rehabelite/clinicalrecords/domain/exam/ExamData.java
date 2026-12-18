package ec.rehabelite.clinicalrecords.domain.exam;

import ec.rehabelite.clinicalrecords.BodyZone;
import java.time.LocalDate;

/**
 * What an exam records (MEJ-11): its type, its day, the treatment it belongs to (or none), the body zone it studies
 * (or none) and short findings (or none, stored trimmed and encrypted).
 */
public record ExamData(ExamType type, LocalDate examDate, Long treatmentId, BodyZone zone, String findings) {

    public ExamData {
        findings = findings == null || findings.isBlank() ? null : findings.strip();
    }

    /** Never print clinical data, e.g. in logs or debugger views. */
    @Override
    public String toString() {
        return "ExamData[...]";
    }

}
