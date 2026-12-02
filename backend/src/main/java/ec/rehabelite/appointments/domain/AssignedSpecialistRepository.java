package ec.rehabelite.appointments.domain;

import java.util.Collection;
import java.util.List;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;

public interface AssignedSpecialistRepository extends JpaRepository<AssignedSpecialist, Long> {

    /** The patients assigned to the physiotherapist (its account), in one statement. */
    @Query("SELECT s.patientId FROM AssignedSpecialist s WHERE s.physiotherapistId = :physiotherapistId")
    List<Long> findPatientIdsOf(@Param("physiotherapistId") Long physiotherapistId);

    List<AssignedSpecialist> findByPatientIdIn(Collection<Long> patientIds);

    List<AssignedSpecialist> findByAppointmentIdIn(Collection<Long> appointmentIds);

}
