package ec.rehabelite.appointments.domain;

import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.Id;
import jakarta.persistence.Table;
import java.time.Instant;
import lombok.AccessLevel;
import lombok.Getter;
import lombok.NoArgsConstructor;

/**
 * The assigned specialist of a patient (MEJ-13, D89): the physiotherapist of the initial assessment appointment that
 * assigned it, until the patient's treatment is opened. One per patient; it follows the appointment when it is
 * rescheduled with another physiotherapist, and passes to the next initial assessment, or is removed, when it is
 * cancelled. The patient, the staff record and the account belong to other modules: ids only.
 */
@Entity
@Table(name = "assigned_specialists")
@Getter
@NoArgsConstructor(access = AccessLevel.PROTECTED)
public class AssignedSpecialist {

    @Id
    @Column(name = "patient_id")
    private Long patientId;

    @Column(name = "staff_record_id", nullable = false)
    private Long staffRecordId;

    /** The account of the staff record (it never changes), to list the patients of a physiotherapist. */
    @Column(name = "physiotherapist_id", nullable = false)
    private Long physiotherapistId;

    @Column(name = "appointment_id", nullable = false)
    private Long appointmentId;

    @Column(name = "assigned_at", nullable = false)
    private Instant assignedAt;

    public static AssignedSpecialist of(Long patientId, Long staffRecordId, Long physiotherapistId,
            Long appointmentId, Instant now) {
        AssignedSpecialist assigned = new AssignedSpecialist();
        assigned.patientId = patientId;
        assigned.assignTo(staffRecordId, physiotherapistId, appointmentId, now);
        return assigned;
    }

    /** Another physiotherapist or appointment assigns the patient now. */
    public void assignTo(Long newStaffRecordId, Long newPhysiotherapistId, Long newAppointmentId, Instant now) {
        staffRecordId = newStaffRecordId;
        physiotherapistId = newPhysiotherapistId;
        appointmentId = newAppointmentId;
        assignedAt = now;
    }

}
