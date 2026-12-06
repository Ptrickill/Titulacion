package ec.rehabelite.appointments.domain;

import ec.rehabelite.appointments.AppointmentStatus;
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

public interface AppointmentRepository extends JpaRepository<Appointment, Long> {

    /** The statuses that hold their time: they never overlap ({@code ex_appointments_*_overlap} of V12). */
    List<AppointmentStatus> BUSY = List.of(AppointmentStatus.SCHEDULED, AppointmentStatus.ATTENDED);

    /** Projection of {@link #countByStaffBetween}. */
    interface StaffCount {

        Long getStaffId();

        long getTotal();

    }

    /** The appointment locked until the transaction ends: a rescheduling and a status change run one after the other. */
    @Lock(LockModeType.PESSIMISTIC_WRITE)
    @Query("SELECT a FROM Appointment a WHERE a.id = :id")
    Optional<Appointment> findForUpdate(@Param("id") Long id);

    /**
     * MEJ-12: the appointment locked in share mode ({@code FOR SHARE}) until the transaction ends: an equipment
     * reservation waits for a cancellation or a rescheduling of it, which lock it for update.
     */
    @Lock(LockModeType.PESSIMISTIC_READ)
    @Query("SELECT a FROM Appointment a WHERE a.id = :id")
    Optional<Appointment> findForShare(@Param("id") Long id);

    /** MEJ-12: the ids among these of the appointments with that status. */
    @Query("SELECT a.id FROM Appointment a WHERE a.id IN :ids AND a.status = :status")
    List<Long> findIdsWithStatus(@Param("ids") Collection<Long> ids, @Param("status") AppointmentStatus status);

    /**
     * Whether a busy appointment of the physiotherapist on that day overlaps the range; {@code excludedId} is the
     * appointment being rescheduled (0 when booking).
     */
    @Query("""
            SELECT count(a) > 0 FROM Appointment a
            WHERE a.staffRecordId = :staffId AND a.appointmentDate = :date AND a.status IN :statuses
              AND a.startTime < :end AND a.endTime > :start AND a.id <> :excludedId""")
    boolean staffBusy(@Param("staffId") Long staffId, @Param("date") LocalDate date, @Param("start") LocalTime start,
            @Param("end") LocalTime end, @Param("excludedId") Long excludedId,
            @Param("statuses") Collection<AppointmentStatus> statuses);

    /** The same as {@link #staffBusy} for the patient, with any physiotherapist. */
    @Query("""
            SELECT count(a) > 0 FROM Appointment a
            WHERE a.patientId = :patientId AND a.appointmentDate = :date AND a.status IN :statuses
              AND a.startTime < :end AND a.endTime > :start AND a.id <> :excludedId""")
    boolean patientBusy(@Param("patientId") Long patientId, @Param("date") LocalDate date,
            @Param("start") LocalTime start, @Param("end") LocalTime end, @Param("excludedId") Long excludedId,
            @Param("statuses") Collection<AppointmentStatus> statuses);

    /** The appointments between both days (included) in those statuses, in chronological order. */
    @Query("""
            SELECT a FROM Appointment a
            WHERE a.appointmentDate BETWEEN :from AND :to AND a.status IN :statuses
            ORDER BY a.appointmentDate, a.startTime, a.id""")
    List<Appointment> findBetween(@Param("from") LocalDate from, @Param("to") LocalDate to,
            @Param("statuses") Collection<AppointmentStatus> statuses);

    /** The same as {@link #findBetween}, only of one physiotherapist. */
    @Query("""
            SELECT a FROM Appointment a
            WHERE a.staffRecordId = :staffId AND a.appointmentDate BETWEEN :from AND :to AND a.status IN :statuses
            ORDER BY a.appointmentDate, a.startTime, a.id""")
    List<Appointment> findOfStaffBetween(@Param("staffId") Long staffId, @Param("from") LocalDate from,
            @Param("to") LocalDate to, @Param("statuses") Collection<AppointmentStatus> statuses);

    /** The scheduled appointments of the patient that have not ended at that day and time, the nearest first. */
    @Query("""
            SELECT a FROM Appointment a
            WHERE a.patientId = :patientId AND a.status = ec.rehabelite.appointments.AppointmentStatus.SCHEDULED
              AND (a.appointmentDate > :today OR (a.appointmentDate = :today AND a.endTime > :now))
            ORDER BY a.appointmentDate, a.startTime, a.id""")
    List<Appointment> findUpcomingOfPatient(@Param("patientId") Long patientId, @Param("today") LocalDate today,
            @Param("now") LocalTime now);

    /** The scheduled appointments of the physiotherapist that have not ended at that day and time. */
    @Query("""
            SELECT a FROM Appointment a
            WHERE a.staffRecordId = :staffId AND a.status = ec.rehabelite.appointments.AppointmentStatus.SCHEDULED
              AND (a.appointmentDate > :today OR (a.appointmentDate = :today AND a.endTime > :now))""")
    List<Appointment> findUpcomingOfStaff(@Param("staffId") Long staffId, @Param("today") LocalDate today,
            @Param("now") LocalTime now);

    /**
     * The scheduled appointments of the physiotherapist that have not started at that day and time (TEC-17), locked
     * until the transaction ends: a rescheduling or a status change of one of them waits for the cancellation.
     */
    @Lock(LockModeType.PESSIMISTIC_WRITE)
    @Query("""
            SELECT a FROM Appointment a
            WHERE a.staffRecordId = :staffId AND a.status = ec.rehabelite.appointments.AppointmentStatus.SCHEDULED
              AND (a.appointmentDate > :today OR (a.appointmentDate = :today AND a.startTime > :now))
            ORDER BY a.id""")
    List<Appointment> findNotStartedOfStaffForUpdate(@Param("staffId") Long staffId, @Param("today") LocalDate today,
            @Param("now") LocalTime now);

    /** The same as {@link #findNotStartedOfStaffForUpdate} for the patient, with any physiotherapist. */
    @Lock(LockModeType.PESSIMISTIC_WRITE)
    @Query("""
            SELECT a FROM Appointment a
            WHERE a.patientId = :patientId AND a.status = ec.rehabelite.appointments.AppointmentStatus.SCHEDULED
              AND (a.appointmentDate > :today OR (a.appointmentDate = :today AND a.startTime > :now))
            ORDER BY a.id""")
    List<Appointment> findNotStartedOfPatientForUpdate(@Param("patientId") Long patientId,
            @Param("today") LocalDate today, @Param("now") LocalTime now);

    /** How many scheduled appointments of the physiotherapist have not started (TEC-17: the notice before). */
    @Query("""
            SELECT count(a) FROM Appointment a
            WHERE a.staffRecordId = :staffId AND a.status = ec.rehabelite.appointments.AppointmentStatus.SCHEDULED
              AND (a.appointmentDate > :today OR (a.appointmentDate = :today AND a.startTime > :now))""")
    long countNotStartedOfStaff(@Param("staffId") Long staffId, @Param("today") LocalDate today,
            @Param("now") LocalTime now);

    /** The same as {@link #countNotStartedOfStaff} for the patient. */
    @Query("""
            SELECT count(a) FROM Appointment a
            WHERE a.patientId = :patientId AND a.status = ec.rehabelite.appointments.AppointmentStatus.SCHEDULED
              AND (a.appointmentDate > :today OR (a.appointmentDate = :today AND a.startTime > :now))""")
    long countNotStartedOfPatient(@Param("patientId") Long patientId, @Param("today") LocalDate today,
            @Param("now") LocalTime now);

    /** The appointments cancelled by the system between both days (included), in chronological order (TEC-17). */
    @Query("""
            SELECT a FROM Appointment a
            WHERE a.appointmentDate BETWEEN :from AND :to AND a.cancellationReason IS NOT NULL
            ORDER BY a.appointmentDate, a.startTime, a.id""")
    List<Appointment> findSystemCancelledBetween(@Param("from") LocalDate from, @Param("to") LocalDate to);

    /** The same as {@link #findSystemCancelledBetween}, only of one physiotherapist. */
    @Query("""
            SELECT a FROM Appointment a
            WHERE a.staffRecordId = :staffId AND a.appointmentDate BETWEEN :from AND :to
              AND a.cancellationReason IS NOT NULL
            ORDER BY a.appointmentDate, a.startTime, a.id""")
    List<Appointment> findSystemCancelledOfStaffBetween(@Param("staffId") Long staffId, @Param("from") LocalDate from,
            @Param("to") LocalDate to);

    /** The appointments of each physiotherapist between both days (included) in those statuses, in one statement. */
    @Query("""
            SELECT a.staffRecordId AS staffId, count(a) AS total FROM Appointment a
            WHERE a.appointmentDate BETWEEN :from AND :to AND a.status IN :statuses
            GROUP BY a.staffRecordId""")
    List<StaffCount> countByStaffBetween(@Param("from") LocalDate from, @Param("to") LocalDate to,
            @Param("statuses") Collection<AppointmentStatus> statuses);

    /** Whether any appointment exists between both days (MEJ-07: the dev seed only fills an empty week). */
    boolean existsByAppointmentDateBetween(LocalDate from, LocalDate to);

}
