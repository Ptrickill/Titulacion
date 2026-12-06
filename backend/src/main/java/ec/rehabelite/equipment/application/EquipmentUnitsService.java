package ec.rehabelite.equipment.application;

import static java.util.stream.Collectors.toMap;

import ec.rehabelite.equipment.EquipmentUnitSummary;
import ec.rehabelite.equipment.EquipmentUnits;
import ec.rehabelite.equipment.domain.EquipmentUnit;
import ec.rehabelite.equipment.domain.EquipmentUnitRepository;
import java.util.Collection;
import java.util.Map;
import java.util.Optional;
import lombok.RequiredArgsConstructor;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

/** {@link EquipmentUnits} (MEJ-12): the units used in the SOAP sessions. */
@Service
@RequiredArgsConstructor
class EquipmentUnitsService implements EquipmentUnits {

    private final EquipmentUnitRepository repository;

    @Override
    @Transactional(readOnly = true)
    public Optional<EquipmentUnitSummary> find(Long unitId) {
        return repository.findById(unitId).map(EquipmentUnit::summary);
    }

    @Override
    @Transactional(readOnly = true)
    public Map<Long, String> labels(Collection<Long> unitIds) {
        if (unitIds.isEmpty()) {
            return Map.of();
        }
        return repository.findAllById(unitIds).stream()
                .collect(toMap(EquipmentUnit::getId, unit -> unit.summary().label()));
    }

}
