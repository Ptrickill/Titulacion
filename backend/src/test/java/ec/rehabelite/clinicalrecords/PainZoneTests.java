package ec.rehabelite.clinicalrecords;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import ec.rehabelite.clinicalrecords.PainZone.PainDepth;
import ec.rehabelite.clinicalrecords.PainZone.PainPattern;
import ec.rehabelite.clinicalrecords.PainZone.PainType;
import ec.rehabelite.shared.domain.InvalidRequestException;
import java.util.Arrays;
import java.util.List;
import java.util.Set;
import java.util.stream.Collectors;
import org.junit.jupiter.api.Test;

/** MEJ-09: the rules of a painful zone and of a pain map, and the catalog of zones. */
class PainZoneTests {

    @Test
    void aZoneKeepsEachKindOfPainOnceInTheOrderOfTheCatalog() {
        PainZone zone = new PainZone(BodyZone.LUMBAR_SPINE, 7,
                List.of(PainType.STIFFNESS, PainType.DULL, PainType.STIFFNESS), PainPattern.CONSTANT, null, null);
        assertThat(zone.types()).containsExactly(PainType.DULL, PainType.STIFFNESS);
        assertThat(new PainZone(BodyZone.LUMBAR_SPINE, 0, null, null, null, null).types()).isEmpty();
        assertThat(zone.toString()).doesNotContain("LUMBAR");
    }

    @Test
    void aZoneHasAnIntensityFrom0To10AndNeverRadiatesToItself() {
        assertThatThrownBy(() -> new PainZone(BodyZone.LUMBAR_SPINE, 11, null, null, null, null))
                .isInstanceOf(InvalidRequestException.class)
                .hasMessage("La intensidad (EVA) de cada zona debe estar entre 0 y 10.");
        assertThatThrownBy(() -> new PainZone(BodyZone.LUMBAR_SPINE, -1, null, null, null, null))
                .isInstanceOf(InvalidRequestException.class);
        assertThatThrownBy(() -> new PainZone(BodyZone.CALF_LEFT, 4, null, null, null, BodyZone.CALF_LEFT))
                .hasMessage("Una zona no puede irradiar hacia sí misma.");
        assertThatThrownBy(() -> new PainZone(null, 4, null, null, null, null)).hasMessage("Elija la zona del dolor.");
        assertThatThrownBy(() -> new PainZone(BodyZone.CALF_LEFT, 4, Arrays.asList(PainType.DULL, null), null, null,
                null)).hasMessage("Elija un tipo de dolor del catálogo.");
    }

    @Test
    void aMapHasEachZoneOnceInTheOrderOfTheCatalog() {
        PainZone calf = new PainZone(BodyZone.CALF_LEFT, 3, null, null, null, null);
        PainZone knee = new PainZone(BodyZone.KNEE_FRONT_LEFT, 6, null, null, null, BodyZone.CALF_LEFT);
        assertThat(PainZone.normalize(List.of(calf, knee))).containsExactly(knee, calf);
        assertThat(PainZone.normalize(null)).isEmpty();
        assertThatThrownBy(() -> PainZone.normalize(List.of(calf, calf)))
                .hasMessage("Una zona se repite en el mapa del dolor: Pantorrilla izquierda.");
    }

    @Test
    void theDetailsNameEveryRecordedQuality() {
        PainZone zone = new PainZone(BodyZone.KNEE_FRONT_LEFT, 6, List.of(PainType.TINGLING, PainType.SHARP),
                PainPattern.INTERMITTENT, PainDepth.DEEP, BodyZone.CALF_LEFT);
        assertThat(zone.details())
                .isEqualTo("EVA 6, punzante, hormigueo, intermitente, profundo, irradia a pantorrilla izquierda "
                        + "(espalda)");
        assertThat(new PainZone(BodyZone.SACRUM, 2, null, null, null, null).details()).isEqualTo("EVA 2");
    }

    @Test
    void theCatalogHasAbout50ZonesWithUniqueLabelsAndBothSidesOfEachPair() {
        assertThat(BodyZone.values()).hasSize(51);
        Set<String> labels = Arrays.stream(BodyZone.values()).map(BodyZone::label).collect(Collectors.toSet());
        assertThat(labels).hasSize(BodyZone.values().length);
        for (BodyZone zone : BodyZone.values()) {
            if (zone.name().endsWith("_RIGHT")) {
                BodyZone left = BodyZone.valueOf(zone.name().replaceAll("_RIGHT$", "_LEFT"));
                assertThat(zone.side()).isEqualTo(BodyZone.Side.RIGHT);
                assertThat(left.side()).isEqualTo(BodyZone.Side.LEFT);
                assertThat(left.view()).isEqualTo(zone.view());
                assertThat(left.region()).isEqualTo(zone.region());
            }
        }
        assertThat(BodyZone.KNEE_BACK_LEFT.labelWithView()).isEqualTo("Hueco poplíteo izquierdo (espalda)");
    }

    @Test
    void theColumnsKeepTheKindsOfPainAsCodesSeparatedByCommas() {
        PainZone zone = new PainZone(BodyZone.NECK_BACK, 5, List.of(PainType.BURNING, PainType.DULL), null,
                PainDepth.SUPERFICIAL, BodyZone.SCAPULA_LEFT);
        assertThat(PainZoneColumns.of(zone).toZone()).isEqualTo(zone);
        PainZone plain = new PainZone(BodyZone.NECK_BACK, 5, null, null, null, null);
        assertThat(PainZoneColumns.of(plain).toZone()).isEqualTo(plain);
    }

}
