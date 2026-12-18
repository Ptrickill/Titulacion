package ec.rehabelite.equipment.domain;

import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.EnumType;
import jakarta.persistence.Enumerated;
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
 * A reservation of a unit for a window of an appointment (MEJ-12), by the appointment's physiotherapist (its staff
 * record), in local time of Quito. The appointment and the staff record are ids of other modules, without a JPA
 * relation. Never deleted: it is released, with the reason. When the patient had a contraindication for the type of
 * the unit, it keeps who confirmed it and when.
 */
@Entity
@Table(name = "equipment_reservations")
@Getter
@NoArgsConstructor(access = AccessLevel.PROTECTED)
public class EquipmentReservation {

    @Id
    @GeneratedValue(strategy = GenerationType.IDENTITY)
    private Long id;

    @Column(name = "unit_id", nullable = false, updatable = false)
    private Long unitId;

    @Column(name = "appointment_id", nullable = false, updatable = false)
    private Long appointmentId;

    @Column(name = "staff_record_id", nullable = false, updatable = false)
    private Long staffRecordId;

    @Column(name = "reservation_date", nullable = false)
    private LocalDate reservationDate;

    @Column(name = "start_time", nullable = false)
    private LocalTime startTime;

    @Column(name = "end_time", nullable = false)
    private LocalTime endTime;

    @Enumerated(EnumType.STRING)
    @Column(name = "status", nullable = false, length = 20)
    private ReservationStatus status;

    @Enumerated(EnumType.STRING)
    @Column(name = "release_reason", length = 30)
    private ReleaseReason releaseReason;

    @Column(name = "released_by")
    private Long releasedBy;

    @Column(name = "released_at")
    private Instant releasedAt;

    @Column(name = "contraindication_confirmed_by", updatable = false)
    private Long contraindicationConfirmedBy;

    @Column(name = "contraindication_confirmed_at", updatable = false)
    private Instant contraindicationConfirmedAt;

    @Column(name = "created_by", updatable = false)
    private Long createdBy;

    @Column(name = "created_at", nullable = false, updatable = false)
    private Instant createdAt;

    @Column(name = "updated_by")
    private Long updatedBy;

    @Column(name = "updated_at")
    private Instant updatedAt;

    /**
     * @param contraindicationConfirmed whether the physiotherapist confirmed a contraindication of the patient for the
     *                                  type of the unit (only when there was one)
     */
    public static EquipmentReservation reserve(Long unitId, Long appointmentId, Long staffRecordId, LocalDate date,
            LocalTime start, LocalTime end, boolean contraindicationConfirmed, Long userId, Instant now) {
        EquipmentReservation reservation = new EquipmentReservation();
        reservation.unitId = unitId;
        reservation.appointmentId = appointmentId;
        reservation.staffRecordId = staffRecordId;
        reservation.reservationDate = date;
        reservation.startTime = start;
        reservation.endTime = end;
        reservation.status = ReservationStatus.ACTIVE;
        if (contraindicationConfirmed) {
            reservation.contraindicationConfirmedBy = userId;
            reservation.contraindicationConfirmedAt = now;
        }
        reservation.createdBy = userId;
        reservation.createdAt = now;
        return reservation;
    }

    public void release(ReleaseReason reason, Long userId, Instant now) {
        status = ReservationStatus.RELEASED;
        releaseReason = reason;
        releasedBy = userId;
        releasedAt = now;
        touch(userId, now);
    }

    /** Follows its appointment to another day or time (D75). */
    public void move(LocalDate date, LocalTime start, LocalTime end, Long userId, Instant now) {
        reservationDate = date;
        startTime = start;
        endTime = end;
        touch(userId, now);
    }

    public boolean isActive() {
        return status == ReservationStatus.ACTIVE;
    }

    /** Whether it has ended at that moment of the clinic's day. */
    public boolean hasEnded(LocalDate today, LocalTime now) {
        return reservationDate.isBefore(today) || reservationDate.equals(today) && !endTime.isAfter(now);
    }

    /** Whether it overlaps the window of that day; back-to-back windows do not overlap. */
    public boolean overlaps(LocalDate date, LocalTime start, LocalTime end) {
        return reservationDate.equals(date) && startTime.isBefore(end) && start.isBefore(endTime);
    }

    private void touch(Long userId, Instant now) {
        updatedBy = userId;
        updatedAt = now;
    }

}
