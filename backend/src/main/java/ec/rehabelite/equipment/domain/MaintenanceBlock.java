package ec.rehabelite.equipment.domain;

import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.GeneratedValue;
import jakarta.persistence.GenerationType;
import jakarta.persistence.Id;
import jakarta.persistence.Table;
import java.time.Instant;
import java.time.LocalDate;
import java.time.LocalTime;
import lombok.AccessLevel;
import lombok.Getter;
import lombok.NoArgsConstructor;

/**
 * Planned maintenance of a unit (MEJ-12, D76): a window of one clinic day (local time of Quito) with a short
 * operational reason, never clinical data. Never deleted: it is cancelled.
 */
@Entity
@Table(name = "equipment_maintenance_blocks")
@Getter
@NoArgsConstructor(access = AccessLevel.PROTECTED)
public class MaintenanceBlock {

    @Id
    @GeneratedValue(strategy = GenerationType.IDENTITY)
    private Long id;

    @Column(name = "unit_id", nullable = false, updatable = false)
    private Long unitId;

    @Column(name = "block_date", nullable = false, updatable = false)
    private LocalDate blockDate;

    @Column(name = "start_time", nullable = false, updatable = false)
    private LocalTime startTime;

    @Column(name = "end_time", nullable = false, updatable = false)
    private LocalTime endTime;

    @Column(name = "reason", nullable = false, length = 150, updatable = false)
    private String reason;

    @Column(name = "created_by", updatable = false)
    private Long createdBy;

    @Column(name = "created_at", nullable = false, updatable = false)
    private Instant createdAt;

    @Column(name = "cancelled_by")
    private Long cancelledBy;

    @Column(name = "cancelled_at")
    private Instant cancelledAt;

    public static MaintenanceBlock plan(Long unitId, LocalDate date, LocalTime start, LocalTime end, String reason,
            Long userId, Instant now) {
        MaintenanceBlock block = new MaintenanceBlock();
        block.unitId = unitId;
        block.blockDate = date;
        block.startTime = start;
        block.endTime = end;
        block.reason = reason;
        block.createdBy = userId;
        block.createdAt = now;
        return block;
    }

    public void cancel(Long userId, Instant now) {
        cancelledBy = userId;
        cancelledAt = now;
    }

    public boolean isCancelled() {
        return cancelledAt != null;
    }

    /** Whether it is planned (not cancelled) and overlaps the window of that day; back-to-back windows do not. */
    public boolean overlaps(LocalDate date, LocalTime start, LocalTime end) {
        return !isCancelled() && blockDate.equals(date) && startTime.isBefore(end) && start.isBefore(endTime);
    }

    /** Whether it has ended at that moment of the clinic's day. */
    public boolean hasEnded(LocalDate today, LocalTime now) {
        return blockDate.isBefore(today) || blockDate.equals(today) && !endTime.isAfter(now);
    }

}
