package ec.rehabelite.clinicalrecords;

import java.util.Collection;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.Set;
import org.springframework.data.domain.Page;
import org.springframework.data.domain.Pageable;

/**
 * Public API of the clinicalrecords module: how other modules (sessions, ...) look a treatment up. They never use
 * the module's web, application or domain packages.
 */
public interface TreatmentQueryPort {

    /** The treatment, without locking it; empty when it does not exist. */
    Optional<TreatmentSummary> find(Long treatmentId);

    /**
     * The treatment, locking its row (PESSIMISTIC_WRITE) until the caller's transaction ends, so concurrent session
     * registrations on the same treatment run one after the other (HU-10: consecutive sequence numbers). Must be
     * called inside a transaction.
     */
    Optional<TreatmentSummary> lockForSessionRegistration(Long treatmentId);

    /**
     * Every treatment of the patient with its current responsible (HU-12): the active one first, then the others
     * from the most recent to the oldest. Empty when the patient has no clinical record. A treatment IN_ASSESSMENT is
     * not listed (MEJ-13); one abandoned during its assessment is, without diagnosis. Two statements, whatever the
     * number of treatments.
     */
    List<PatientTreatment> findByPatient(Long patientId);

    /**
     * Treatments per status among those of the filter (HU-14): ACTIVE, COMPLETED and ABANDONED are always keys, with
     * 0 when there are none. Like every report query, it never counts a treatment IN_ASSESSMENT (MEJ-13). One
     * statement.
     *
     * @throws IllegalArgumentException if the status of the filter is not a treatment status
     */
    Map<String, Long> countByStatus(TreatmentFilter filter);

    /**
     * Ids of the treatments with the status, or of every treatment if it is null (HU-14: the sessions of the
     * treatments in that status). One statement.
     *
     * @throws IllegalArgumentException if the status is not a treatment status
     */
    List<Long> idsWithStatus(String status);

    /**
     * One page of the treatments of the filter (HU-14), from the most recent start date to the oldest, with their
     * patient id, diagnosis and current responsible. The pageable's sort is ignored. Always two statements: the page
     * and the total.
     *
     * @throws IllegalArgumentException if the status of the filter is not a treatment status
     */
    Page<PatientTreatment> search(TreatmentFilter filter, Pageable pageable);

    /**
     * Every treatment of the filter (HU-15: the PDF of the report), in the order of {@link #search}, with the same
     * data. One statement, whatever the number of treatments.
     *
     * @throws IllegalArgumentException if the status of the filter is not a treatment status
     */
    List<PatientTreatment> list(TreatmentFilter filter);

    /**
     * Number of open treatments (ACTIVE or, since MEJ-13, IN_ASSESSMENT) of each current responsible (MEJ-04: the load
     * of each physiotherapist), in one statement (GROUP BY). A physiotherapist without open treatments is not a key.
     */
    Map<Long, Long> activeLoadByResponsible();

    /**
     * One page of the open treatments (MEJ-04; ACTIVE or, since MEJ-13, IN_ASSESSMENT), from the most recent start date
     * to the oldest, with their current responsible and no clinical content. With responsible ids, only the treatments
     * whose current responsible is one of them (an empty collection gives an empty page); null means every open
     * treatment. The pageable's sort is
     * ignored. Two statements: the page and the total.
     */
    Page<ActiveTreatment> activeTreatments(Collection<Long> responsibleIds, Pageable pageable);

    /**
     * The pain map of the initial assessment of the treatment (MEJ-09: the first point of the evolution of the body
     * chart), or empty when it was not recorded. One statement. Not audited here: the caller audits its read.
     */
    Optional<RecordedPainMap> initialPainMap(Long treatmentId);

    /**
     * The interventions of the treatment with a recorded clinical consent of the procedure (MEJ-10, D64: a session
     * applies dry needling only with it), as codes of the catalog. One statement.
     */
    Set<String> consentedInterventions(Long treatmentId);

    /**
     * The coded data of the treatment for an AI summary (HU-16, MEJ-24): the plan, the goals of the templates with
     * their progress, the age by decades and the sex, the medical history, the anamnesis, the alerts, every assessment
     * with its changes and the types of the exams; never a free text nor a date. An unknown treatment gives an empty
     * basis. Not audited here: the caller audits its read.
     */
    TreatmentSummaryBasis summaryBasis(Long treatmentId);

    /**
     * The id of the current responsible of the treatment (HU-17: the responsible may discard a pending AI summary), or
     * empty when the treatment does not exist or has none. One statement.
     */
    Optional<Long> currentResponsible(Long treatmentId);

}
