package ec.rehabelite.clinicalrecords.domain;

import java.time.Instant;
import java.time.LocalDate;
import org.springframework.test.util.ReflectionTestUtils;

/**
 * Unit tests that need an ACTIVE treatment (MEJ-13): opens it IN_ASSESSMENT and completes its assessment with the
 * diagnosis, a moderate severity, the initial EVA and the planned sessions, as "Diagnóstico y plan" and the pain map
 * do. The completion does not count as an update, so updatedBy and updatedAt stay null as in a new treatment.
 */
public final class AssessedTreatments {

    private AssessedTreatments() {
    }

    public static Treatment open(ClinicalRecord record, Icd10Diagnosis diagnosis, int painScore, int plannedSessions,
            Long physiotherapistId, LocalDate startDate, Instant now) {
        Treatment treatment = record.openTreatment(new TreatmentData(" Dolor lumbar ", "Dr. Andrade"),
                physiotherapistId, startDate, now);
        treatment.changeDiagnosis(diagnosis, Severity.MODERATE, physiotherapistId, now);
        treatment.changeInitialPainScore(painScore, physiotherapistId, now);
        treatment.changePlannedSessions(plannedSessions, physiotherapistId, now);
        treatment.completeAssessmentIfReady(physiotherapistId, now).orElseThrow();
        ReflectionTestUtils.setField(treatment, "updatedBy", null);
        ReflectionTestUtils.setField(treatment, "updatedAt", null);
        return treatment;
    }

}
