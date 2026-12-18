package ec.rehabelite.sessions.domain;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import ec.rehabelite.sessions.domain.SoapDetails.AppliedIntervention;
import ec.rehabelite.sessions.domain.SoapDetails.HomeExercisePrescription;
import ec.rehabelite.sessions.domain.SoapDetails.Measurement;
import ec.rehabelite.shared.domain.BusinessRuleException;
import ec.rehabelite.shared.domain.InvalidRequestException;
import java.time.Instant;
import java.time.LocalDate;
import java.time.LocalTime;
import java.util.List;
import org.junit.jupiter.api.Test;

/** MEJ-10: the rules of the SOAP details of a session. */
class SoapDetailsTests {

    @Test
    void theListsFollowTheOrderOfTheCatalogsAndTheRangeOfMotionGoesFirst() {
        SoapDetails soap = new SoapDetails(SessionComparison.SAME, Tolerance.FAIR,
                List.of(new Measurement(MeasurementKind.STRENGTH, "KNEE_EXTENSORS", MeasurementSide.RIGHT, 4),
                        new Measurement(MeasurementKind.ROM, "KNEE_FLEXION", MeasurementSide.RIGHT, 100),
                        new Measurement(MeasurementKind.ROM, "KNEE_FLEXION", MeasurementSide.LEFT, 120)),
                List.of(new AppliedIntervention("TENS", 10), new AppliedIntervention("MANUAL_THERAPY", 20)),
                List.of(new HomeExercisePrescription("CALF_RAISE", 2, 15, 1),
                        new HomeExercisePrescription("CHIN_TUCK", 3, 10, 2)));

        assertThat(soap.measurements()).extracting(m -> m.code() + ":" + m.side())
                .containsExactly("KNEE_FLEXION:LEFT", "KNEE_FLEXION:RIGHT", "KNEE_EXTENSORS:RIGHT");
        assertThat(soap.interventions()).extracting(AppliedIntervention::code).containsExactly("MANUAL_THERAPY", "TENS");
        assertThat(soap.homeExercises()).extracting(HomeExercisePrescription::code)
                .containsExactly("CHIN_TUCK", "CALF_RAISE");
        assertThat(soap.isEmpty()).isFalse();
        assertThat(SoapDetails.NONE.isEmpty()).isTrue();
    }

    @Test
    void theDoseAndTheExportReadAsTheClinicWritesThem() {
        assertThat(new HomeExercisePrescription("GLUTE_BRIDGE", 1, 1, 1).dosage())
                .isEqualTo("1 serie de 1 repetición, 1 vez al día");
        SoapDetails soap = new SoapDetails(SessionComparison.WORSE, Tolerance.POOR,
                List.of(new Measurement(MeasurementKind.ROM, "TRUNK_FLEXION", MeasurementSide.NONE, 60),
                        new Measurement(MeasurementKind.STRENGTH, "HIP_ABDUCTORS", MeasurementSide.LEFT, 3)),
                List.of(new AppliedIntervention("DRY_NEEDLING", 5)), List.of());

        assertThat(soap.describe()).containsExactly(
                List.of("Comparado con la sesión anterior", "Peor"),
                List.of("Mediciones", "Columna dorsolumbar · Flexión: 60°; Abductores de cadera izquierdo: 3/5"),
                List.of("Tolerancia", "Mala"),
                List.of("Intervenciones", "Punción seca (5 min)"));
        assertThat(soap.invasiveInterventions()).containsExactly("DRY_NEEDLING");
        assertThat(SoapDetails.NONE.describe()).isEmpty();
    }

    @Test
    void aCodeOutsideItsCatalogARepeatedItemOrAValueOutOfRangeIsA400() {
        assertThatThrownBy(() -> new Measurement(MeasurementKind.ROM, "KNEE_EXTENSORS", MeasurementSide.LEFT, 10))
                .isInstanceOf(InvalidRequestException.class).hasMessage("El movimiento no existe en el catálogo.");
        assertThatThrownBy(() -> new Measurement(MeasurementKind.ROM, "TRUNK_FLEXION", MeasurementSide.LEFT, 10))
                .hasMessage("Columna dorsolumbar · Flexión no tiene lado.");
        assertThatThrownBy(() -> new Measurement(MeasurementKind.ROM, "KNEE_FLEXION", MeasurementSide.LEFT, 201))
                .hasMessage("Los grados deben estar entre -90 y 200.");
        assertThatThrownBy(() -> new AppliedIntervention("TENS", 0))
                .hasMessage("La duración de una intervención va de 1 a 120 minutos.");
        assertThatThrownBy(() -> new HomeExercisePrescription("GLUTE_BRIDGE", 11, 10, 1))
                .hasMessage("Las series de un ejercicio van de 1 a 10.");
        assertThatThrownBy(() -> new HomeExercisePrescription("GLUTE_BRIDGE", 3, 10, 6))
                .hasMessage("Un ejercicio se hace de 1 a 5 veces al día.");
        assertThatThrownBy(() -> new HomeExercisePrescription("PILATES", 3, 10, 1))
                .hasMessage("El ejercicio no existe en el catálogo.");
        assertThatThrownBy(() -> new SoapDetails(null, null,
                List.of(new Measurement(MeasurementKind.ROM, "KNEE_FLEXION", MeasurementSide.LEFT, 90),
                        new Measurement(MeasurementKind.ROM, "KNEE_FLEXION", MeasurementSide.LEFT, 95)),
                List.of(), List.of()))
                .hasMessage("Una medición se repite en el mismo lado.");
        assertThatThrownBy(() -> new SoapDetails(null, null, List.of(),
                List.of(new AppliedIntervention("TENS", 5), new AppliedIntervention("TENS", 10)), List.of()))
                .hasMessage("Una intervención se repite en la sesión.");
    }

    @Test
    void theMaterialFollowsTheOrderOfItsCatalogAndIsDescribedWithTheIntervention() {
        AppliedIntervention strengthening = new AppliedIntervention("STRENGTHENING", 20, null,
                List.of("ELASTIC_BAND", "WEIGHTS"));
        assertThat(strengthening.materials()).containsExactly("WEIGHTS", "ELASTIC_BAND");
        assertThat(strengthening.materialLabels()).containsExactly("Pesas", "Banda elástica");
        assertThat(new AppliedIntervention("STRETCHING", 5, null, null).materials()).isEmpty();
        SoapDetails soap = new SoapDetails(null, null, List.of(),
                List.of(strengthening, new AppliedIntervention("ELECTRICAL_STIMULATION", 10)), List.of());

        assertThat(soap.describe()).containsExactly(List.of("Intervenciones",
                "Fortalecimiento (20 min, material: Pesas, Banda elástica); "
                        + "Corrientes de estimulación (EMS) (10 min)"));
        assertThatThrownBy(() -> new AppliedIntervention("STRETCHING", 5, null, List.of("TREADMILL")))
                .isInstanceOf(InvalidRequestException.class).hasMessage("El material no existe en el catálogo.");
        assertThatThrownBy(() -> new AppliedIntervention("STRETCHING", 5, null, List.of("BOSU", "BOSU")))
                .hasMessage("Un material se repite en la intervención.");
        assertThatThrownBy(() -> new AppliedIntervention("STRETCHING", 5, null, java.util.Arrays.asList("BOSU", null)))
                .hasMessage("Elija el material usado.");
    }

    @Test
    void onlyACompletedSessionHasSoapDetailsAndASessionNeedsActivitiesOrInterventions() {
        SoapDetails soap = new SoapDetails(SessionComparison.BETTER, null, List.of(), List.of(), List.of());
        assertThatThrownBy(() -> TherapySession.register(1L, 1, 7L, data(SessionStatus.NO_SHOW, "Faltó", soap),
                Instant.now())).isInstanceOf(BusinessRuleException.class);
        assertThatThrownBy(() -> TherapySession.register(1L, 1, 7L, data(SessionStatus.COMPLETED, " ",
                SoapDetails.NONE), Instant.now()))
                .isInstanceOf(InvalidRequestException.class)
                .hasMessage("Indique las actividades realizadas o elija las intervenciones aplicadas.");

        SoapDetails withIntervention = new SoapDetails(null, Tolerance.GOOD, List.of(),
                List.of(new AppliedIntervention("MANUAL_THERAPY", 20, null, List.of("BOBATH_BALL"))), List.of());
        TherapySession session = TherapySession.register(1L, 1, 7L, 99L,
                data(SessionStatus.COMPLETED, null, withIntervention), Instant.now());
        assertThat(session.getActivitiesPerformed()).isNull();
        assertThat(session.getAppointmentId()).isEqualTo(99L);
        assertThat(session.soap()).isEqualTo(withIntervention);
        // The same SOAP details change nothing
        assertThat(session.correct(data(SessionStatus.COMPLETED, "", withIntervention), 7L, Instant.now()))
                .isFalse();
    }

    private static TherapySessionData data(SessionStatus status, String activities, SoapDetails soap) {
        return new TherapySessionData(LocalDate.of(2026, 11, 4), LocalTime.of(9, 30), "Fisioterapia lumbar",
                activities, "Buena tolerancia", null, 4, ProgressStatus.IMPROVING, status, null, soap);
    }

}
