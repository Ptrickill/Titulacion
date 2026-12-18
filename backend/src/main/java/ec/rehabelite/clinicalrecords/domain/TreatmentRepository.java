package ec.rehabelite.clinicalrecords.domain;

import ec.rehabelite.clinicalrecords.ActiveTreatment;
import jakarta.persistence.LockModeType;
import java.util.Collection;
import java.util.List;
import java.util.Optional;
import org.springframework.data.domain.Page;
import org.springframework.data.domain.Pageable;
import org.springframework.data.jpa.repository.EntityGraph;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Lock;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;

public interface TreatmentRepository extends JpaRepository<Treatment, Long>, TreatmentReportQueries {

    /** Projection of {@link #findOpenTreatments}. */
    interface OpenTreatmentRow {

        Long getPatientId();

        Long getTreatmentId();

        TreatmentStatus getStatus();

        Long getResponsibleId();

    }

    /**
     * The open treatment (ACTIVE or, since MEJ-13, IN_ASSESSMENT) of each of the patients that has one (MEJ-08), with
     * its current responsible, in one statement.
     */
    @Query("""
            SELECT r.patientId AS patientId, t.id AS treatmentId, t.status AS status,
                   a.physiotherapistId AS responsibleId
            FROM Treatment t JOIN t.clinicalRecord r
            LEFT JOIN ResponsibleAssignment a ON a.treatment = t AND a.validTo IS NULL
            WHERE r.patientId IN :patientIds
              AND t.status IN (ec.rehabelite.clinicalrecords.domain.TreatmentStatus.ACTIVE,
                               ec.rehabelite.clinicalrecords.domain.TreatmentStatus.IN_ASSESSMENT)""")
    List<OpenTreatmentRow> findOpenTreatments(@Param("patientIds") Collection<Long> patientIds);

    /** MEJ-13: the patients with an open treatment whose current responsible is the physiotherapist, in one statement. */
    @Query("""
            SELECT DISTINCT r.patientId FROM Treatment t JOIN t.clinicalRecord r
            JOIN ResponsibleAssignment a ON a.treatment = t AND a.validTo IS NULL
            WHERE a.physiotherapistId = :physiotherapistId
              AND t.status IN (ec.rehabelite.clinicalrecords.domain.TreatmentStatus.ACTIVE,
                               ec.rehabelite.clinicalrecords.domain.TreatmentStatus.IN_ASSESSMENT)""")
    List<Long> findPatientIdsWithOpenTreatmentOf(@Param("physiotherapistId") Long physiotherapistId);

    /**
     * The treatment with its clinical record, diagnosis and responsible assignments, ready to be mapped outside a
     * transaction. A fetch graph makes every attribute it does not list lazy, so the diagnosis must be listed too.
     */
    @EntityGraph(attributePaths = {"clinicalRecord", "diagnosis", "responsibleAssignments"})
    Optional<Treatment> findWithDetailsById(Long id);

    /**
     * The treatment with its clinical record (for the patient id) and diagnosis in one statement: what
     * TreatmentQueryPort tells the other modules.
     */
    @EntityGraph(attributePaths = {"clinicalRecord", "diagnosis"})
    Optional<Treatment> findSummaryById(Long id);

    /**
     * The treatments of the patient with their diagnosis, in one statement; in no particular order. Not the one
     * IN_ASSESSMENT (MEJ-13: the portal shows a treatment once it is diagnosed); an abandoned one may have no
     * diagnosis, hence the left join.
     */
    @Query("""
            SELECT t FROM Treatment t
            LEFT JOIN FETCH t.diagnosis
            JOIN FETCH t.clinicalRecord r
            WHERE r.patientId = :patientId
              AND t.status <> ec.rehabelite.clinicalrecords.domain.TreatmentStatus.IN_ASSESSMENT""")
    List<Treatment> findByPatientId(Long patientId);

    /** Treatments in the statuses per current responsible (MEJ-04), in one statement. */
    @Query("""
            SELECT new ec.rehabelite.clinicalrecords.domain.ResponsibleLoad(a.physiotherapistId, COUNT(t))
            FROM Treatment t JOIN ResponsibleAssignment a ON a.treatment = t AND a.validTo IS NULL
            WHERE t.status IN :statuses
            GROUP BY a.physiotherapistId""")
    List<ResponsibleLoad> countByCurrentResponsible(Collection<TreatmentStatus> statuses);

    /**
     * Treatments with the status and their current responsible, if any (MEJ-04), the most recent start first. At
     * most one current assignment per treatment (uq_responsible_assignments_current), so no row repeats.
     */
    @Query(value = """
            SELECT new ec.rehabelite.clinicalrecords.ActiveTreatment(t.id, r.patientId, t.startDate,
                   a.physiotherapistId)
            FROM Treatment t JOIN t.clinicalRecord r
            LEFT JOIN ResponsibleAssignment a ON a.treatment = t AND a.validTo IS NULL
            WHERE t.status IN :statuses
            ORDER BY t.startDate DESC, t.id DESC""",
            countQuery = "SELECT COUNT(t) FROM Treatment t WHERE t.status IN :statuses")
    Page<ActiveTreatment> findWithCurrentResponsible(Collection<TreatmentStatus> statuses, Pageable pageable);

    /** As {@link #findWithCurrentResponsible}, only the treatments whose current responsible is one of the ids. */
    @Query(value = """
            SELECT new ec.rehabelite.clinicalrecords.ActiveTreatment(t.id, r.patientId, t.startDate,
                   a.physiotherapistId)
            FROM Treatment t JOIN t.clinicalRecord r
            JOIN ResponsibleAssignment a ON a.treatment = t AND a.validTo IS NULL
            WHERE t.status IN :statuses AND a.physiotherapistId IN :responsibleIds
            ORDER BY t.startDate DESC, t.id DESC""",
            countQuery = """
                    SELECT COUNT(t) FROM Treatment t
                    JOIN ResponsibleAssignment a ON a.treatment = t AND a.validTo IS NULL
                    WHERE t.status IN :statuses AND a.physiotherapistId IN :responsibleIds""")
    Page<ActiveTreatment> findWithCurrentResponsibleIn(Collection<TreatmentStatus> statuses,
            Collection<Long> responsibleIds, Pageable pageable);

    /**
     * The treatments in the statuses whose current responsible is the physiotherapist (MEJ-10: "Inicio"), with their
     * clinical record and diagnosis (none yet IN_ASSESSMENT, MEJ-13), from the most recent start. One statement.
     */
    @Query("""
            SELECT t FROM Treatment t JOIN FETCH t.clinicalRecord LEFT JOIN FETCH t.diagnosis
            JOIN ResponsibleAssignment a ON a.treatment = t AND a.validTo IS NULL
            WHERE t.status IN :statuses AND a.physiotherapistId = :physiotherapistId
            ORDER BY t.startDate DESC, t.id DESC""")
    List<Treatment> findOfCurrentResponsible(Collection<TreatmentStatus> statuses, Long physiotherapistId);

    /** Locks the treatment row until the transaction ends, so concurrent changes run one after the other. */
    @Lock(LockModeType.PESSIMISTIC_WRITE)
    @Query("SELECT t FROM Treatment t WHERE t.id = :id")
    Optional<Treatment> findForUpdate(Long id);

}
