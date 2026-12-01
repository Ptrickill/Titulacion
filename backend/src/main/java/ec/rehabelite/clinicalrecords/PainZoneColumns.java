package ec.rehabelite.clinicalrecords;

import ec.rehabelite.clinicalrecords.PainZone.PainDepth;
import ec.rehabelite.clinicalrecords.PainZone.PainPattern;
import ec.rehabelite.clinicalrecords.PainZone.PainType;
import jakarta.persistence.Column;
import jakarta.persistence.Embeddable;
import jakarta.persistence.EnumType;
import jakarta.persistence.Enumerated;
import java.util.Arrays;
import java.util.List;
import java.util.stream.Collectors;
import lombok.AccessLevel;
import lombok.NoArgsConstructor;

/**
 * The columns of a painful zone (MEJ-09), embedded by the zones of the initial assessment
 * ({@code assessment_pain_zones}) and by those of a session ({@code therapy_session_pain_zones}), so both tables keep
 * the same columns and rules. The kinds of pain are their codes separated by commas (e.g. {@code SHARP,TINGLING}),
 * readable in SQL; a CHECK of V16 keeps that format. Only codes and numbers, so nothing is encrypted.
 */
@Embeddable
@NoArgsConstructor(access = AccessLevel.PROTECTED)
public class PainZoneColumns {

    @Enumerated(EnumType.STRING)
    @Column(name = "zone_code", nullable = false, length = 40)
    private BodyZone zone;

    @Column(nullable = false)
    private short intensity;

    @Column(name = "pain_types", length = 80)
    private String painTypes;

    @Enumerated(EnumType.STRING)
    @Column(length = 15)
    private PainPattern pattern;

    @Enumerated(EnumType.STRING)
    @Column(length = 15)
    private PainDepth depth;

    @Enumerated(EnumType.STRING)
    @Column(name = "radiates_to", length = 40)
    private BodyZone radiatesTo;

    public static PainZoneColumns of(PainZone zone) {
        PainZoneColumns columns = new PainZoneColumns();
        columns.zone = zone.zone();
        columns.intensity = (short) zone.intensity();
        columns.painTypes = zone.types().isEmpty() ? null
                : zone.types().stream().map(Enum::name).collect(Collectors.joining(","));
        columns.pattern = zone.pattern();
        columns.depth = zone.depth();
        columns.radiatesTo = zone.radiatesTo();
        return columns;
    }

    public PainZone toZone() {
        List<PainType> types = painTypes == null ? List.of()
                : Arrays.stream(painTypes.split(",")).map(PainType::valueOf).toList();
        return new PainZone(zone, intensity, types, pattern, depth, radiatesTo);
    }

}
