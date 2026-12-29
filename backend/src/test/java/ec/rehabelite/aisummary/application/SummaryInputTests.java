package ec.rehabelite.aisummary.application;

import static org.assertj.core.api.Assertions.assertThat;

import ec.rehabelite.clinicalrecords.BodyZone;
import ec.rehabelite.clinicalrecords.PainZone;
import ec.rehabelite.clinicalrecords.PainZone.PainType;
import ec.rehabelite.clinicalrecords.RecordedPainMap;
import ec.rehabelite.clinicalrecords.TreatmentSummary;
import ec.rehabelite.clinicalrecords.TreatmentSummaryBasis;
import ec.rehabelite.clinicalrecords.TreatmentSummaryBasis.CodedBlock;
import ec.rehabelite.clinicalrecords.TreatmentSummaryBasis.Facts;
import ec.rehabelite.sessions.CodedSessionView;
import ec.rehabelite.sessions.CodedSessionView.CodedDetail;
import ec.rehabelite.sessions.SessionPainMap;
import java.time.LocalDate;
import java.util.List;
import org.junit.jupiter.api.Test;

/** HU-16, MEJ-24: the text of the input of an AI summary and the facts the system saves with it. */
class SummaryInputTests {

    private static final LocalDate START = LocalDate.of(2026, 11, 2);
    private static final TreatmentSummary TREATMENT = new TreatmentSummary(1L, 2L, true, START, 7, 10, "M54.5",
            "Lumbago no especificado", false);
    private static final TreatmentSummaryBasis BASIS = new TreatmentSummaryBasis("En curso", "Moderada", 3,
            List.of("TENS", "Terapia manual"), List.of("b280 Sensación de dolor"),
            List.of("Corto plazo: Reducir el dolor · meta 3 (EVA) · valor actual 4, no alcanza la meta · 4 semanas · "
                    + "en curso"),
            List.of(new CodedBlock("Paciente", List.of("Rango de edad: 50 a 59 años", "Sexo: Mujer")),
                    new CodedBlock("Antecedentes", List.of()),
                    new CodedBlock("Alertas", List.of("Contraindicación: Marcapasos"))),
            List.of(new CodedBlock("Valoración inicial · día 1 del tratamiento",
                    List.of("Fuerza (Daniels) · Flexores de tronco: 3/5"))),
            "todavía no corresponde (cada 6 sesiones realizadas; 1 desde la última valoración)",
            List.of("Radiografía"), new Facts(4, 1, 2, false, 1, 6, List.of("Contraindicación: Marcapasos")));
    private static final List<CodedSessionView> SESSIONS = List.of(
            new CodedSessionView(1, START, "COMPLETED", true, 6, List.of(new CodedDetail("Tolerancia", "Buena"))),
            new CodedSessionView(2, START.plusDays(3), "NO_SHOW", false, 6, List.of()),
            new CodedSessionView(3, START.plusDays(7), "RESCHEDULED", false, 0, List.of()));

    @Test
    void theTextHasEveryPartAndEachSessionSaysItsDayOfTheTreatment() {
        RecordedPainMap initial = new RecordedPainMap(START, List.of(
                zone(BodyZone.LUMBAR_SPINE, 7, PainType.SHARP), zone(BodyZone.CALF_LEFT, 3)));
        List<SessionPainMap> maps = List.of(
                new SessionPainMap(8L, 1, START, List.of(zone(BodyZone.LUMBAR_SPINE, 6))),
                new SessionPainMap(9L, 4, START.plusDays(9), List.of(zone(BodyZone.LUMBAR_SPINE, 4),
                        zone(BodyZone.KNEE_FRONT_LEFT, 2))));

        SummaryInput input = SummaryInput.of(TREATMENT, BASIS, initial, maps, SESSIONS);

        assertThat(input.text()).isEqualTo("""
                Tratamiento
                - Diagnóstico CIE-10: M54.5 Lumbago no especificado
                - Estado: En curso
                - Gravedad: Moderada
                - EVA inicial: 7/10
                - Sesiones planificadas: 10
                - Frecuencia prevista: 3 por semana
                - Intervenciones previstas: TENS, Terapia manual
                - Categorías CIF: b280 Sensación de dolor

                Paciente
                - Rango de edad: 50 a 59 años
                - Sexo: Mujer

                Antecedentes
                - Sin dato

                Alertas
                - Contraindicación: Marcapasos

                Objetivos de las plantillas
                - Corto plazo: Reducir el dolor · meta 3 (EVA) · valor actual 4, no alcanza la meta · 4 semanas · en curso

                Valoración inicial · día 1 del tratamiento
                - Fuerza (Daniels) · Flexores de tronco: 3/5

                Mapa del dolor por zonas
                - Valoración inicial (día 1 del tratamiento): %1$s: EVA 7, punzante; %2$s: EVA 3
                - Más reciente, sesión 4 (día 10 del tratamiento): %1$s: EVA 4; %3$s: EVA 2
                - Cambio por zona: %3$s: zona nueva, EVA 2; %1$s: de EVA 7 a 4; %2$s: de EVA 3 a sin dolor

                Tipos de examen registrados
                - Radiografía

                Asistencia
                - Realizadas: 1 de 10 planificadas
                - Reprogramadas: 1
                - No asistió: 1
                - Reevaluación: todavía no corresponde (cada 6 sesiones realizadas; 1 desde la última valoración)

                Sesiones registradas (3)
                Sesión 1 · día 1 del tratamiento · Realizada · EVA 6/10
                  - Tolerancia: Buena
                Sesión 2 · día 4 del tratamiento · No asistió
                Sesión 3 · día 8 del tratamiento · Reprogramada""".formatted(
                BodyZone.LUMBAR_SPINE.labelWithView(), BodyZone.CALF_LEFT.labelWithView(),
                BodyZone.KNEE_FRONT_LEFT.labelWithView()));
        assertThat(input.sessionsIncluded()).isEqualTo(3);
        assertThat(input.completedSessions()).isEqualTo(1);
        assertThat(input.rescheduledSessions()).isEqualTo(1);
        assertThat(input.missedSessions()).isEqualTo(1);
        assertThat(input.lastSessionSequence()).isEqualTo(3);
        assertThat(input.toString()).doesNotContain("Lumbago");
    }

    @Test
    void whatWasNotRecordedSaysSo() {
        TreatmentSummary treatment = new TreatmentSummary(1L, 2L, false, START, null, null, null, null, true);
        TreatmentSummaryBasis basis = new TreatmentSummaryBasis("En valoración", null, null, List.of(), List.of(),
                List.of(), List.of(), List.of(), null, List.of(), Facts.NONE);

        SummaryInput input = SummaryInput.of(treatment, basis, null, List.of(), List.of());

        assertThat(input.text())
                .contains("- Diagnóstico CIE-10: Sin dato", "- Gravedad: Sin dato", "- EVA inicial: Sin dato",
                        "- Sesiones planificadas: Sin dato", "- Frecuencia prevista: Sin dato",
                        "- Intervenciones previstas: Sin dato", "- Categorías CIF: Sin dato",
                        "Objetivos de las plantillas\n- Sin dato", "Valoraciones\n- Sin dato",
                        "Mapa del dolor por zonas\n- Sin dato", "Tipos de examen registrados\n- Sin dato",
                        "- Realizadas: 0\n", "- Reevaluación: Sin dato", "Sesiones registradas (0)\n- Sin dato");
        assertThat(input.completedSessions()).isZero();
        assertThat(input.lastSessionSequence()).isZero();
    }

    @Test
    void aMapWithoutZonesSaysThatNothingHurts() {
        SummaryInput input = SummaryInput.of(TREATMENT, BASIS, new RecordedPainMap(START, List.of()),
                List.of(new SessionPainMap(8L, 1, START, List.of())), SESSIONS);

        assertThat(input.text()).contains("Valoración inicial (día 1 del tratamiento): sin dolor",
                "Más reciente, sesión 1 (día 1 del tratamiento): sin dolor",
                "Cambio por zona: sin dolor en ambos mapas");
    }

    @Test
    void theFactsOfTheSystemComeFromTheTreatmentAndItsSessions() {
        SummaryInput input = SummaryInput.of(TREATMENT, BASIS, null, List.of(), SESSIONS);

        SystemFacts facts = SystemFacts.of(TREATMENT, BASIS.facts(), input);

        assertThat(facts).isEqualTo(new SystemFacts(7, 4, 1, 10, 1, 1, 1, 2, false, 1, 6,
                List.of("Contraindicación: Marcapasos")));
        assertThat(facts.describe()).containsExactly(
                List.of("EVA inicial y actual", "7/10 → 4/10"),
                List.of("Asistencia", "1 realizadas de 10 planificadas, 1 reprogramadas, 1 no asistidas"),
                List.of("Objetivos logrados", "1 de 2"),
                List.of("Reevaluación", "Sin reevaluación pendiente"),
                List.of("Alertas", "Contraindicación: Marcapasos"));
        assertThat(facts.toString()).doesNotContain("Marcapasos");
    }

    @Test
    void theDayOfTheTreatmentNeverSaysTheDate() {
        assertThat(TreatmentSummaryBasis.dayOf(START, START)).isEqualTo("día 1 del tratamiento");
        assertThat(TreatmentSummaryBasis.dayOf(START, START.minusDays(1))).isEqualTo("1 día antes del tratamiento");
        assertThat(TreatmentSummaryBasis.dayOf(START, START.minusDays(5))).isEqualTo("5 días antes del tratamiento");
    }

    private static PainZone zone(BodyZone zone, int intensity, PainType... types) {
        return new PainZone(zone, intensity, List.of(types), null, null, null);
    }

}
