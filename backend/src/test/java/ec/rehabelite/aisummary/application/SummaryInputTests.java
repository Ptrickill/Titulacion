package ec.rehabelite.aisummary.application;

import static org.assertj.core.api.Assertions.assertThat;

import ec.rehabelite.clinicalrecords.TreatmentSummary;
import ec.rehabelite.clinicalrecords.TreatmentSummaryBasis;
import ec.rehabelite.sessions.CodedSessionView;
import ec.rehabelite.sessions.CodedSessionView.CodedDetail;
import java.time.LocalDate;
import java.util.List;
import org.junit.jupiter.api.Test;

/** HU-16: the text of the input of an AI summary, from the coded data of a treatment and its sessions. */
class SummaryInputTests {

    private static final LocalDate START = LocalDate.of(2026, 11, 2);

    @Test
    void eachSessionSaysItsDayOfTheTreatmentAndOnlyATakenPlaceOneHasItsPain() {
        TreatmentSummary treatment = new TreatmentSummary(1L, 2L, true, START, 7, 10, "M54.5",
                "Lumbago no especificado", false);
        TreatmentSummaryBasis basis = new TreatmentSummaryBasis("En curso", "Moderada", 3, List.of("TENS",
                "Terapia manual"), List.of("Corto plazo: Reducir el dolor · meta 3 (EVA) · 4 semanas · en curso"));
        List<CodedSessionView> sessions = List.of(
                new CodedSessionView(1, START, "COMPLETED", true, 6,
                        List.of(new CodedDetail("Tolerancia", "Buena"))),
                new CodedSessionView(2, START.plusDays(3), "NO_SHOW", false, 6, List.of()),
                new CodedSessionView(3, START.plusDays(7), "RESCHEDULED", false, 0, List.of()));

        SummaryInput input = SummaryInput.of(treatment, basis, sessions);

        assertThat(input.text()).isEqualTo("""
                Tratamiento
                - Diagnóstico CIE-10: M54.5 Lumbago no especificado
                - Estado: En curso
                - Gravedad: Moderada
                - EVA inicial: 7/10
                - Sesiones planificadas: 10
                - Frecuencia prevista: 3 por semana
                - Intervenciones previstas: TENS, Terapia manual

                Objetivos
                - Corto plazo: Reducir el dolor · meta 3 (EVA) · 4 semanas · en curso

                Sesiones registradas (3)
                Sesión 1 · día 1 del tratamiento · Realizada · EVA 6/10
                  - Tolerancia: Buena
                Sesión 2 · día 4 del tratamiento · No asistió
                Sesión 3 · día 8 del tratamiento · Reprogramada""");
        assertThat(input.sessionsIncluded()).isEqualTo(3);
        assertThat(input.completedSessions()).isEqualTo(1);
        assertThat(input.lastSessionSequence()).isEqualTo(3);
        assertThat(input.toString()).doesNotContain("Lumbago");
    }

    @Test
    void whatWasNotRecordedSaysSo() {
        TreatmentSummary treatment = new TreatmentSummary(1L, 2L, false, START, null, null, null, null, true);
        TreatmentSummaryBasis basis = new TreatmentSummaryBasis("En valoración", null, null, List.of(), List.of());

        SummaryInput input = SummaryInput.of(treatment, basis, List.of());

        assertThat(input.text())
                .contains("- Diagnóstico CIE-10: Sin dato", "- Gravedad: Sin dato", "- EVA inicial: Sin dato",
                        "- Sesiones planificadas: Sin dato", "- Frecuencia prevista: Sin dato",
                        "- Intervenciones previstas: Sin dato", "- Sin objetivos registrados",
                        "Sesiones registradas (0)\n- Sin sesiones registradas");
        assertThat(input.completedSessions()).isZero();
        assertThat(input.lastSessionSequence()).isZero();
    }

}
