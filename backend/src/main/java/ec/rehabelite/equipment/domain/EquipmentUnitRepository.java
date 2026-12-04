package ec.rehabelite.equipment.domain;

import jakarta.persistence.LockModeType;
import java.util.Collection;
import java.util.List;
import java.util.Optional;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Lock;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;

public interface EquipmentUnitRepository extends JpaRepository<EquipmentUnit, Long> {

    /** The catalog, by type (in the order of the enum) and code. */
    @Query("SELECT u FROM EquipmentUnit u ORDER BY u.type, u.code")
    List<EquipmentUnit> findAllOrdered();

    boolean existsByCode(String code);

    boolean existsByCodeAndIdNot(String code, Long id);

    /**
     * The unit locked until the transaction ends: two reservations of it, a reservation and a maintenance block, or a
     * reservation and a change of status run one after the other.
     */
    @Lock(LockModeType.PESSIMISTIC_WRITE)
    @Query("SELECT u FROM EquipmentUnit u WHERE u.id = :id")
    Optional<EquipmentUnit> findForUpdate(@Param("id") Long id);

    /** Several units locked in ascending id (D75), the same order for every transaction, so none waits in a cycle. */
    @Lock(LockModeType.PESSIMISTIC_WRITE)
    @Query("SELECT u FROM EquipmentUnit u WHERE u.id IN :ids ORDER BY u.id")
    List<EquipmentUnit> findAllForUpdate(@Param("ids") Collection<Long> ids);

}
