package ec.rehabelite.equipment.domain;

import ec.rehabelite.equipment.EquipmentUnitSummary;
import ec.rehabelite.shared.domain.EquipmentType;
import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.EnumType;
import jakarta.persistence.Enumerated;
import jakarta.persistence.GeneratedValue;
import jakarta.persistence.GenerationType;
import jakarta.persistence.Id;
import jakarta.persistence.Table;
import java.time.Instant;
import lombok.AccessLevel;
import lombok.Getter;
import lombok.NoArgsConstructor;

/**
 * A unit of equipment of the clinic (MEJ-12): its name, type, unique code and status. Never deleted: it goes out of
 * service. Not clinical data, so it has no Envers versions; its changes are in the audit log.
 */
@Entity
@Table(name = "equipment_units")
@Getter
@NoArgsConstructor(access = AccessLevel.PROTECTED)
public class EquipmentUnit {

    @Id
    @GeneratedValue(strategy = GenerationType.IDENTITY)
    private Long id;

    @Column(name = "name", nullable = false, length = 80)
    private String name;

    @Enumerated(EnumType.STRING)
    @Column(name = "equipment_type", nullable = false, length = 20)
    private EquipmentType type;

    @Column(name = "code", nullable = false, length = 20)
    private String code;

    @Enumerated(EnumType.STRING)
    @Column(name = "status", nullable = false, length = 20)
    private EquipmentUnitStatus status;

    @Column(name = "created_by", updatable = false)
    private Long createdBy;

    @Column(name = "created_at", nullable = false, updatable = false)
    private Instant createdAt;

    @Column(name = "updated_by")
    private Long updatedBy;

    @Column(name = "updated_at")
    private Instant updatedAt;

    public static EquipmentUnit create(EquipmentUnitData data, Long userId, Instant now) {
        EquipmentUnit unit = new EquipmentUnit();
        unit.name = data.name();
        unit.code = data.code();
        unit.type = data.type();
        unit.status = EquipmentUnitStatus.AVAILABLE;
        unit.createdBy = userId;
        unit.createdAt = now;
        return unit;
    }

    /** @return whether something changed; the same data changes nothing */
    public boolean update(EquipmentUnitData data, Long userId, Instant now) {
        if (data.name().equals(name) && data.code().equals(code) && data.type() == type) {
            return false;
        }
        name = data.name();
        code = data.code();
        type = data.type();
        touch(userId, now);
        return true;
    }

    /** @return whether it changed; the current status changes nothing */
    public boolean changeStatus(EquipmentUnitStatus newStatus, Long userId, Instant now) {
        if (newStatus == status) {
            return false;
        }
        status = newStatus;
        touch(userId, now);
        return true;
    }

    public boolean isAvailable() {
        return status == EquipmentUnitStatus.AVAILABLE;
    }

    public EquipmentUnitSummary summary() {
        return new EquipmentUnitSummary(id, name, code, type);
    }

    private void touch(Long userId, Instant now) {
        updatedBy = userId;
        updatedAt = now;
    }

}
