package ec.rehabelite.clinicalrecords;

import ec.rehabelite.shared.domain.InvalidRequestException;
import java.util.Comparator;
import java.util.HashSet;
import java.util.List;
import java.util.Locale;
import java.util.Objects;
import java.util.Set;

/**
 * A painful zone of a body chart (MEJ-09): the zone, its intensity on the EVA (0 to 10), the kinds of pain, whether it
 * is constant or intermittent, superficial or deep, and the zone it radiates to. The pain map of the initial assessment
 * ({@code clinicalrecords}) and the one of each session ({@code sessions}) are lists of them. Only codes and numbers:
 * no free text.
 *
 * @param types      the kinds of pain, without repeats and in the order of the catalog; may be empty
 * @param pattern    constant or intermittent; null when not recorded
 * @param depth      superficial or deep; null when not recorded
 * @param radiatesTo the zone the pain radiates to, never the zone itself; null when it does not radiate
 */
public record PainZone(BodyZone zone, int intensity, List<PainType> types, PainPattern pattern, PainDepth depth,
        BodyZone radiatesTo) {

    /** The most zones of one map: every zone of the silhouette once. */
    public static final int MAX_ZONES = BodyZone.values().length;

    public PainZone {
        require(zone != null, "Elija la zona del dolor.");
        require(intensity >= 0 && intensity <= 10, "La intensidad (EVA) de cada zona debe estar entre 0 y 10.");
        require(types == null || types.stream().noneMatch(Objects::isNull), "Elija un tipo de dolor del catálogo.");
        types = types == null ? List.of() : types.stream().distinct().sorted().toList();
        require(radiatesTo != zone, "Una zona no puede irradiar hacia sí misma.");
    }

    /**
     * The zones of one map, in the order of the catalog, each zone once.
     *
     * @throws InvalidRequestException if a zone repeats or there are more zones than the silhouette has
     */
    public static List<PainZone> normalize(List<PainZone> zones) {
        if (zones == null) {
            return List.of();
        }
        require(zones.size() <= MAX_ZONES, "El mapa del dolor tiene más zonas que la silueta.");
        Set<BodyZone> seen = new HashSet<>();
        for (PainZone zone : zones) {
            require(zone != null, "Elija la zona del dolor.");
            require(seen.add(zone.zone()), "Una zona se repite en el mapa del dolor: " + zone.zone().label() + ".");
        }
        return zones.stream().sorted(Comparator.comparing(PainZone::zone)).toList();
    }

    /**
     * The details of the zone for the clinical export, without its name, e.g. "EVA 6, punzante, intermitente, irradia
     * a pantorrilla izquierda (espalda)".
     */
    public String details() {
        StringBuilder text = new StringBuilder("EVA ").append(intensity);
        types.forEach(type -> text.append(", ").append(type.label().toLowerCase(Locale.ROOT)));
        if (pattern != null) {
            text.append(", ").append(pattern.label().toLowerCase(Locale.ROOT));
        }
        if (depth != null) {
            text.append(", ").append(depth.label().toLowerCase(Locale.ROOT));
        }
        if (radiatesTo != null) {
            text.append(", irradia a ").append(radiatesTo.labelWithView().toLowerCase(Locale.ROOT));
        }
        return text.toString();
    }

    private static void require(boolean condition, String message) {
        if (!condition) {
            throw new InvalidRequestException(message);
        }
    }

    /** Never print clinical data, e.g. in logs or debugger views. */
    @Override
    public String toString() {
        return "PainZone[...]";
    }

    /** The kind of pain, shown with an icon. */
    public enum PainType {
        DULL("Sordo"),
        SHARP("Punzante"),
        BURNING("Quemante"),
        TINGLING("Hormigueo"),
        NUMBNESS("Entumecimiento"),
        STIFFNESS("Rigidez");

        private final String label;

        PainType(String label) {
            this.label = label;
        }

        public String label() {
            return label;
        }
    }

    public enum PainPattern {
        CONSTANT("Constante"),
        INTERMITTENT("Intermitente");

        private final String label;

        PainPattern(String label) {
            this.label = label;
        }

        public String label() {
            return label;
        }
    }

    public enum PainDepth {
        SUPERFICIAL("Superficial"),
        DEEP("Profundo");

        private final String label;

        PainDepth(String label) {
            this.label = label;
        }

        public String label() {
            return label;
        }
    }

}
