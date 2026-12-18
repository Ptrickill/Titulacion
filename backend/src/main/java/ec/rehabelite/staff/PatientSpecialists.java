package ec.rehabelite.staff;

import java.util.Collection;
import java.util.Map;

/**
 * The specialist of each patient for the reception's registry (MEJ-13, D93): the current responsible of the patient's
 * open treatment (active or in assessment) or, without one, the physiotherapist assigned by an initial assessment
 * appointment. Only the name, never clinical data. Declared here and implemented by {@code appointments}, which knows
 * both, so this module never depends on it (as {@link ScheduleChangeGuard}).
 */
public interface PatientSpecialists {

    /** The name of the specialist of each patient among the ids that has one; a fixed number of statements. */
    Map<Long, String> namesOf(Collection<Long> patientIds);

}
