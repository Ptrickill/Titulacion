package ec.rehabelite.patients.domain;

import jakarta.persistence.LockModeType;
import java.time.Instant;
import java.util.Optional;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Lock;
import org.springframework.data.jpa.repository.Modifying;
import org.springframework.data.jpa.repository.Query;

public interface ConsentRequestRepository extends JpaRepository<ConsentRequest, Long> {

    /** The open request of the patient: at most one (uq_consent_requests_open). */
    @Query("SELECT r FROM ConsentRequest r WHERE r.patientId = :patientId AND r.usedAt IS NULL AND r.closedAt IS NULL")
    Optional<ConsentRequest> findOpen(Long patientId);

    /**
     * The patient of a link, read without loading the request: the acceptance locks the patient first and the request
     * after it (MEJ-22), the same order as the acceptance with the code, so the two never wait on each other.
     */
    @Query("SELECT r.patientId FROM ConsentRequest r WHERE r.linkTokenHash = :linkTokenHash")
    Optional<Long> findPatientIdByLinkTokenHash(String linkTokenHash);

    /** The request, locked: read again once the patient is locked, before it changes. */
    @Lock(LockModeType.PESSIMISTIC_WRITE)
    @Query("SELECT r FROM ConsentRequest r WHERE r.id = :id")
    Optional<ConsentRequest> findForUpdate(Long id);

    /**
     * The request of a link, locked so the same link cannot be used twice at the same time. Taken after the lock of
     * its patient.
     */
    @Lock(LockModeType.PESSIMISTIC_WRITE)
    @Query("SELECT r FROM ConsentRequest r WHERE r.linkTokenHash = :linkTokenHash")
    Optional<ConsentRequest> findForUseByLink(String linkTokenHash);

    /** The request of a link, to show what it asks for. */
    Optional<ConsentRequest> findByLinkTokenHash(String linkTokenHash);

    /** Requests sent to the patient since a moment, used or not: a few per hour at most. */
    long countByPatientIdAndCreatedAtAfter(Long patientId, Instant since);

    @Modifying
    @Query("UPDATE ConsentRequest r SET r.failedAttempts = r.failedAttempts + 1 WHERE r.id = :id")
    int incrementFailedAttempts(Long id);

    @Query("SELECT r.failedAttempts FROM ConsentRequest r WHERE r.id = :id")
    short failedAttemptsOf(Long id);

    /** Closes the open request of the patient, if any (a newer one, a new email, an erasure). */
    @Modifying(flushAutomatically = true, clearAutomatically = false)
    @Query("UPDATE ConsentRequest r SET r.closedAt = :now WHERE r.patientId = :patientId AND r.usedAt IS NULL "
            + "AND r.closedAt IS NULL")
    int closeOpen(Long patientId, Instant now);

}
