package ec.rehabelite.clinicalrecords;

import java.util.Collection;
import java.util.Map;
import java.util.Set;

/**
 * The assigned specialist of the patients (MEJ-13, D89): the physiotherapist of the initial assessment appointment of
 * a patient who has no open treatment yet ("Pendiente de valoración"). Declared here and implemented by
 * {@code appointments}, which keeps the assignments, so this module never depends on it ("Mis Pacientes").
 */
public interface AssignedPatients {

    /** The patients assigned to the physiotherapist (its user id), in one statement. */
    Set<Long> assignedTo(Long physiotherapistId);

    /** The user id of the assigned physiotherapist of each patient among the ids that has one, in one statement. */
    Map<Long, Long> assignedSpecialists(Collection<Long> patientIds);

}
