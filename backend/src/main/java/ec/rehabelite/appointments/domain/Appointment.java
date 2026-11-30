package ec.rehabelite.appointments.domain;

import ec.rehabelite.appointments.AppointmentStatus;
import ec.rehabelite.appointments.AppointmentType;
import ec.rehabelite.appointments.CancellationReason;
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
import java.util.Objects;
import lombok.AccessLevel;
import lombok.Getter;
import lombok.NoArgsConstructor;

/**
 * An appointment of a patient with a physiotherapist (MEJ-07): the day and the hours in local time of Quito, the type
 * and the status. The patient and the physiotherapist's staff record belong to other modules, so they are referenced
 * by id only. An appointment is never deleted: it is cancelled. No clinical free text.
 */
@Entity
@Table(name = "appointments")
@Getter
@NoArgsConstructor(access = AccessLevel.PROTECTED)
public class Appointment {

    @Id
    @GeneratedValue(strategy = GenerationType.IDENTITY)
    private Long id;

    @Column(name = "patient_id", nullable = false, updatable = false)
    private Long patientId;

    @Column(name = "staff_record_id", nullable = false)
    private Long staffRecordId;

    @Column(name = "appointment_date", nullable = false)
    private LocalDate appointmentDate;

    @Column(name = "start_time", nullable = false)
    private LocalTime startTime;

    @Column(name = "end_time", nullable = false)
    private LocalTime endTime;

    @Enumerated(EnumType.STRING)
    @Column(name = "appointment_type", nullable = false, length = 20)
    private AppointmentType type;

    @Enumerated(EnumType.STRING)
    @Column(nullable = false, length = 15)
    private AppointmentStatus status;

    /** Why the system cancelled it (TEC-17); null while not cancelled or when the reception cancelled it. */
    @Enumerated(EnumType.STRING)
    @Column(name = "cancellation_reason", length = 30)
    private CancellationReason cancellationReason;

    @Column(name = "created_by", updatable = false)
    private Long createdBy;

    @Column(name = "created_at", nullable = false, updatable = false)
    private Instant createdAt;

    @Column(name = "updated_by")
    private Long updatedBy;

    @Column(name = "updated_at")
    private Instant updatedAt;

    /** New scheduled appointment; the service has already checked every rule of the booking. */
    public static Appointment book(Long patientId, AppointmentSlot slot, AppointmentType type, Long bookedBy,
            Instant now) {
        Appointment appointment = new Appointment();
        appointment.patientId = patientId;
        appointment.apply(slot, type);
        appointment.status = AppointmentStatus.SCHEDULED;
        appointment.createdBy = bookedBy;
        appointment.createdAt = now;
        return appointment;
    }

    /**
     * Moves the appointment to another slot (or physiotherapist) or changes its type.
     *
     * @return whether anything changed; the same values change nothing
     */
    public boolean reschedule(AppointmentSlot slot, AppointmentType type, Long userId, Instant now) {
        if (slot().equals(slot) && this.type == type) {
            return false;
        }
        apply(slot, type);
        touch(userId, now);
        return true;
    }

    /** Sets the new status; the service has already checked who may set it and when. */
    public void changeStatus(AppointmentStatus newStatus, Long userId, Instant now) {
        status = Objects.requireNonNull(newStatus);
        touch(userId, now);
    }

    /**
     * Cancelled by the system because its physiotherapist or its patient can no longer take it (TEC-17); the service
     * has already checked that it is scheduled and has not started.
     */
    public void cancelBySystem(CancellationReason reason, Long userId, Instant now) {
        status = AppointmentStatus.CANCELLED;
        cancellationReason = Objects.requireNonNull(reason);
        touch(userId, now);
    }

    public AppointmentSlot slot() {
        return new AppointmentSlot(staffRecordId, appointmentDate, startTime, endTime);
    }

    public boolean isScheduled() {
        return status == AppointmentStatus.SCHEDULED;
    }

    /** Whether the appointment has started at that day and time of Quito. */
    public boolean hasStarted(LocalDate today, LocalTime now) {
        return appointmentDate.isBefore(today) || appointmentDate.equals(today) && !startTime.isAfter(now);
    }

    private void apply(AppointmentSlot slot, AppointmentType type) {
        this.staffRecordId = slot.staffId();
        this.appointmentDate = slot.date();
        this.startTime = slot.start();
        this.endTime = slot.end();
        this.type = Objects.requireNonNull(type);
    }

    private void touch(Long userId, Instant now) {
        this.updatedBy = userId;
        this.updatedAt = now;
    }

}
