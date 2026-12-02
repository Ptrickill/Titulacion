package ec.rehabelite.clinicalrecords.domain;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import ec.rehabelite.shared.domain.BusinessRuleException;
import java.time.Instant;
import java.time.LocalDate;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.ValueSource;
import org.springframework.beans.BeanUtils;
import org.springframework.test.util.ReflectionTestUtils;

class ClinicalRecordTests {

    private static final Long PHYSIO_ID = 7L;
    private static final Instant NOW = Instant.parse("2026-10-30T15:00:00Z");
    private static final LocalDate TODAY = LocalDate.of(2026, 10, 30);

    @Test
    void firstTreatmentStartsInAssessmentWithOnlyItsComplaintAndTheOpeningPhysiotherapistAsResponsible() {
        ClinicalRecord record = ClinicalRecord.create(15L, history(), PHYSIO_ID, NOW);

        Treatment treatment = record.openTreatment(treatment(), PHYSIO_ID, TODAY, NOW);

        assertThat(record.getTreatments()).containsExactly(treatment);
        assertThat(record.getPatientId()).isEqualTo(15L);
        assertThat(record.getHabits()).isEqualTo("No fuma");
        assertThat(treatment.getStatus()).isEqualTo(TreatmentStatus.IN_ASSESSMENT);
        assertThat(treatment.isOpen()).isTrue();
        assertThat(treatment.isAssessed()).isFalse();
        assertThat(treatment.getStartDate()).isEqualTo(TODAY);
        assertThat(treatment.getChiefComplaint()).isEqualTo("Dolor lumbar");
        assertThat(treatment.getReferringPhysician()).isNull();
        assertThat(treatment.getDiagnosis()).isNull();
        assertThat(treatment.getSeverity()).isNull();
        assertThat(treatment.getInitialPainScore()).isNull();
        assertThat(treatment.getPlannedSessions()).isNull();
        assertThat(treatment.getCreatedBy()).isEqualTo(PHYSIO_ID);
        assertThat(treatment.currentResponsible()).hasValueSatisfying(assignment -> {
            assertThat(assignment.getPhysiotherapistId()).isEqualTo(PHYSIO_ID);
            assertThat(assignment.getValidFrom()).isEqualTo(NOW);
            assertThat(assignment.isCurrent()).isTrue();
        });
    }

    @Test
    void theChiefComplaintIsRequired() {
        ClinicalRecord record = ClinicalRecord.create(15L, history(), PHYSIO_ID, NOW);

        assertThatThrownBy(() -> record.openTreatment(new TreatmentData("  ", "Dr. Andrade"), PHYSIO_ID, TODAY, NOW))
                .isInstanceOf(BusinessRuleException.class)
                .hasMessage(Treatment.CHIEF_COMPLAINT_REQUIRED);
    }

    @Test
    void onlyOneTreatmentCanBeOpenAlsoWhileItIsBeingAssessed() {
        ClinicalRecord record = ClinicalRecord.create(15L, history(), PHYSIO_ID, NOW);
        record.openTreatment(treatment(), PHYSIO_ID, TODAY, NOW);

        assertThatThrownBy(() -> record.openTreatment(treatment(), PHYSIO_ID, TODAY, NOW))
                .isInstanceOf(BusinessRuleException.class)
                .hasMessage(ClinicalRecord.ACTIVE_TREATMENT_EXISTS);
        assertThat(record.getTreatments()).hasSize(1);
    }

    @Test
    void onlyOneTreatmentCanBeActive() {
        ClinicalRecord record = ClinicalRecord.create(15L, history(), PHYSIO_ID, NOW);
        AssessedTreatments.open(record, diagnosis(), 5, 10, PHYSIO_ID, TODAY, NOW);

        assertThatThrownBy(() -> record.openTreatment(treatment(), PHYSIO_ID, TODAY, NOW))
                .isInstanceOf(BusinessRuleException.class)
                .hasMessage(ClinicalRecord.ACTIVE_TREATMENT_EXISTS);
        assertThat(record.getTreatments()).hasSize(1);
    }

    @Test
    void aNewTreatmentCanStartOnceThePreviousOneIsClosed() {
        ClinicalRecord record = ClinicalRecord.create(15L, history(), PHYSIO_ID, NOW);
        Treatment first = AssessedTreatments.open(record, diagnosis(), 5, 10, PHYSIO_ID, TODAY, NOW);
        ReflectionTestUtils.setField(first, "status", TreatmentStatus.COMPLETED);

        Treatment second = record.openTreatment(treatment(), 8L, TODAY, NOW);

        assertThat(record.getTreatments()).containsExactly(first, second);
        assertThat(second.currentResponsible()).hasValueSatisfying(
                assignment -> assertThat(assignment.getPhysiotherapistId()).isEqualTo(8L));
    }

    @ParameterizedTest
    @ValueSource(ints = {-1, 11})
    void painScoreMustBeBetweenZeroAndTen(int painScore) {
        ClinicalRecord record = ClinicalRecord.create(15L, history(), PHYSIO_ID, NOW);
        Treatment treatment = record.openTreatment(treatment(), PHYSIO_ID, TODAY, NOW);

        assertThatThrownBy(() -> treatment.changeInitialPainScore(painScore, PHYSIO_ID, NOW))
                .isInstanceOf(BusinessRuleException.class)
                .hasMessage(Treatment.PAIN_SCORE_OUT_OF_RANGE);
    }

    @ParameterizedTest
    @ValueSource(ints = {0, -3})
    void plannedSessionsMustBePositive(int plannedSessions) {
        ClinicalRecord record = ClinicalRecord.create(15L, history(), PHYSIO_ID, NOW);
        Treatment treatment = record.openTreatment(treatment(), PHYSIO_ID, TODAY, NOW);

        assertThatThrownBy(() -> treatment.changePlannedSessions(plannedSessions, PHYSIO_ID, NOW))
                .isInstanceOf(BusinessRuleException.class)
                .hasMessage(Treatment.PLANNED_SESSIONS_NOT_POSITIVE);
    }

    @Test
    void updateReplacesTheHistoryAndRecordsWhoAndWhenWithoutTouchingTheTreatments() {
        ClinicalRecord record = ClinicalRecord.create(15L, history(), PHYSIO_ID, NOW);
        Treatment treatment = AssessedTreatments.open(record, diagnosis(), 5, 10, PHYSIO_ID, TODAY, NOW);
        Instant later = NOW.plusSeconds(3600);
        ClinicalHistoryData edited = new ClinicalHistoryData("Fuma 2 cigarrillos al día ", "Natación", "Penicilina",
                "Paracetamol", "Diabetes tipo 2", "Ninguno", "Padre hipertenso");

        boolean changed = record.update(edited, 8L, later);

        assertThat(changed).isTrue();
        assertThat(record.historyData()).isEqualTo(edited);
        assertThat(record.getHabits()).isEqualTo("Fuma 2 cigarrillos al día");
        assertThat(record.getUpdatedBy()).isEqualTo(8L);
        assertThat(record.getUpdatedAt()).isEqualTo(later);
        assertThat(record.getCreatedBy()).isEqualTo(PHYSIO_ID);
        assertThat(record.getTreatments()).containsExactly(treatment);
        assertThat(treatment.getUpdatedAt()).isNull();
    }

    @Test
    void theSameHistoryChangesNothing() {
        ClinicalRecord record = ClinicalRecord.create(15L, history(), PHYSIO_ID, NOW);

        // The values are stripped, so surrounding spaces are not a change either
        boolean changed = record.update(history(), 8L, NOW.plusSeconds(60));

        assertThat(changed).isFalse();
        assertThat(record.getUpdatedBy()).isNull();
        assertThat(record.getUpdatedAt()).isNull();
    }

    static ClinicalHistoryData history() {
        return new ClinicalHistoryData(" No fuma ", "Camina", "Ninguna", "Ninguna", "Ninguno", "Ninguno",
                "Ninguno");
    }

    /** MEJ-13: a new treatment only has its chief complaint; the referring physician is optional. */
    static TreatmentData treatment() {
        return new TreatmentData(" Dolor lumbar ", "  ");
    }

    static Icd10Diagnosis diagnosis() {
        Icd10Diagnosis diagnosis = BeanUtils.instantiateClass(Icd10Diagnosis.class);
        ReflectionTestUtils.setField(diagnosis, "code", "M54.5");
        ReflectionTestUtils.setField(diagnosis, "description", "Lumbago no especificado");
        return diagnosis;
    }

}
