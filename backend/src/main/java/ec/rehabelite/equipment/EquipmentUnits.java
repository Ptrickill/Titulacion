package ec.rehabelite.equipment;

import java.util.Collection;
import java.util.Map;
import java.util.Optional;

/**
 * Public API of the equipment catalog (MEJ-12), for the SOAP sessions (module sessions): the unit used in an
 * intervention must exist and be of the type the intervention needs, and the session shows its label. Read only; no
 * patient data.
 */
public interface EquipmentUnits {

    /** The unit, whatever its status (a session may be recorded after the unit went to maintenance). */
    Optional<EquipmentUnitSummary> find(Long unitId);

    /** The label of each unit among the ids ("Ultrasonido Sonopuls (US-01)"), in one statement; none for no ids. */
    Map<Long, String> labels(Collection<Long> unitIds);

}
