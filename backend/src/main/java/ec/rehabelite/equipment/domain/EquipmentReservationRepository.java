package ec.rehabelite.equipment.domain;

import jakarta.persistence.LockModeType;
import java.time.LocalDate;
import java.time.LocalTime;
import java.util.Collection;
import java.util.List;
import java.util.Optional;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Lock;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;

public interface EquipmentReservationRepository extends JpaRepository<EquipmentReservation, Long> {

    /** Projection of {@link #countUpcomingByUnit}. */
    interface UnitCount {

        Long getUnitId();

        long getTotal();

    }

    /** The reservation locked until the transaction ends. */
    @Lock(LockModeType.PESSIMISTIC_WRITE)
    @Query("SELECT r FROM EquipmentReservation r WHERE r.id = :id")
    Optional<EquipmentReservation> findForUpdate(@Param("id") Long id);

    /**
     * Whether an active reservation of the unit, other than those of the excluded appointment (0 for none), overlaps
     * the window of that day ({@code [start, end)}).
     */
    @Query("""
            SELECT count(r) > 0 FROM EquipmentReservation r
            WHERE r.unitId = :unitId AND r.reservationDate = :date
              AND r.status = ec.rehabelite.equipment.domain.ReservationStatus.ACTIVE
              AND r.startTime < :end AND r.endTime > :start AND r.appointmentId <> :excludedAppointmentId""")
    boolean existsActiveOverlap(@Param("unitId") Long unitId, @Param("date") LocalDate date,
            @Param("start") LocalTime start, @Param("end") LocalTime end,
            @Param("excludedAppointmentId") Long excludedAppointmentId);

    /** Whether the appointment already has an active reservation of the unit. */
    @Query("""
            SELECT count(r) > 0 FROM EquipmentReservation r
            WHERE r.unitId = :unitId AND r.appointmentId = :appointmentId
              AND r.status = ec.rehabelite.equipment.domain.ReservationStatus.ACTIVE""")
    boolean existsActiveOfAppointmentAndUnit(@Param("appointmentId") Long appointmentId,
            @Param("unitId") Long unitId);

    /** The active reservations of the appointments, locked, by id. */
    @Lock(LockModeType.PESSIMISTIC_WRITE)
    @Query("""
            SELECT r FROM EquipmentReservation r
            WHERE r.appointmentId IN :appointmentIds
              AND r.status = ec.rehabelite.equipment.domain.ReservationStatus.ACTIVE
            ORDER BY r.id""")
    List<EquipmentReservation> findActiveOfAppointmentsForUpdate(
            @Param("appointmentIds") Collection<Long> appointmentIds);

    /** The active reservations of an appointment, by hour. */
    @Query("""
            SELECT r FROM EquipmentReservation r
            WHERE r.appointmentId = :appointmentId
              AND r.status = ec.rehabelite.equipment.domain.ReservationStatus.ACTIVE
            ORDER BY r.startTime, r.id""")
    List<EquipmentReservation> findActiveOfAppointment(@Param("appointmentId") Long appointmentId);

    /** The active reservations of the unit that have not ended (Quito), locked: a change of status releases them. */
    @Lock(LockModeType.PESSIMISTIC_WRITE)
    @Query("""
            SELECT r FROM EquipmentReservation r
            WHERE r.unitId = :unitId AND r.status = ec.rehabelite.equipment.domain.ReservationStatus.ACTIVE
              AND (r.reservationDate > :today OR r.reservationDate = :today AND r.endTime > :now)
            ORDER BY r.id""")
    List<EquipmentReservation> findUpcomingActiveOfUnitForUpdate(@Param("unitId") Long unitId,
            @Param("today") LocalDate today, @Param("now") LocalTime now);

    /** The active reservations of the unit that overlap the window of that day, locked: a maintenance block. */
    @Lock(LockModeType.PESSIMISTIC_WRITE)
    @Query("""
            SELECT r FROM EquipmentReservation r
            WHERE r.unitId = :unitId AND r.reservationDate = :date
              AND r.status = ec.rehabelite.equipment.domain.ReservationStatus.ACTIVE
              AND r.startTime < :end AND r.endTime > :start
            ORDER BY r.id""")
    List<EquipmentReservation> findActiveOverlappingForUpdate(@Param("unitId") Long unitId,
            @Param("date") LocalDate date, @Param("start") LocalTime start, @Param("end") LocalTime end);

    /** The active reservations of the days, of every unit, by day and hour. */
    @Query("""
            SELECT r FROM EquipmentReservation r
            WHERE r.reservationDate BETWEEN :from AND :to
              AND r.status = ec.rehabelite.equipment.domain.ReservationStatus.ACTIVE
            ORDER BY r.reservationDate, r.startTime, r.unitId""")
    List<EquipmentReservation> findActiveBetween(@Param("from") LocalDate from, @Param("to") LocalDate to);

    /**
     * The reservations of a physiotherapist's appointments in the days that "Mi agenda" shows: the active ones and the
     * ones the system released for a reason the physiotherapist should know (maintenance, the unit out of use or the
     * appointment moved where the unit was not free).
     */
    @Query("""
            SELECT r FROM EquipmentReservation r
            WHERE r.staffRecordId = :staffId AND r.reservationDate BETWEEN :from AND :to
              AND (r.status = ec.rehabelite.equipment.domain.ReservationStatus.ACTIVE
                   OR r.releaseReason IN (ec.rehabelite.equipment.domain.ReleaseReason.MAINTENANCE,
                                          ec.rehabelite.equipment.domain.ReleaseReason.UNIT_UNAVAILABLE,
                                          ec.rehabelite.equipment.domain.ReleaseReason.APPOINTMENT_RESCHEDULED))
            ORDER BY r.reservationDate, r.startTime, r.id""")
    List<EquipmentReservation> findShownOfStaffBetween(@Param("staffId") Long staffId, @Param("from") LocalDate from,
            @Param("to") LocalDate to);

    /** The active reservations that have not ended (Quito) of each unit that has one, in one statement. */
    @Query("""
            SELECT r.unitId AS unitId, count(r) AS total FROM EquipmentReservation r
            WHERE r.status = ec.rehabelite.equipment.domain.ReservationStatus.ACTIVE
              AND (r.reservationDate > :today OR r.reservationDate = :today AND r.endTime > :now)
            GROUP BY r.unitId""")
    List<UnitCount> countUpcomingByUnit(@Param("today") LocalDate today, @Param("now") LocalTime now);

    /** Whether the seed already created reservations in those days (dev profile). */
    boolean existsByReservationDateBetween(LocalDate from, LocalDate to);

}
