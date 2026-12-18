package ec.rehabelite.patients.domain;

import jakarta.persistence.LockModeType;
import java.util.Collection;
import java.util.List;
import java.util.Optional;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Lock;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;

public interface PatientRepository extends JpaRepository<Patient, Long>, PatientSearch {

    Optional<Patient> findByNationalId(String nationalId);

    /** The patient with that passport (MEJ-15, uq_patients_passport); both values already normalized. */
    Optional<Patient> findByPassportCountryAndPassportNumber(String passportCountry, String passportNumber);

    /** The next number of the medical record of a passport patient (MEJ-15: EXT and these 7 digits). */
    @Query(value = "SELECT nextval('patient_foreign_record_number_seq')", nativeQuery = true)
    long nextForeignRecordNumber();

    /**
     * Locks the patient row until the transaction ends (MEJ-06): consents, requests and the erasure of a patient go
     * one after another.
     */
    @Lock(LockModeType.PESSIMISTIC_WRITE)
    @Query("SELECT p FROM Patient p WHERE p.id = :id")
    Optional<Patient> findForUpdate(@Param("id") Long id);

    /**
     * The patient locked in share mode ({@code FOR SHARE}) until the transaction ends (TEC-17): several bookings read
     * it at once, but a change that locks it for update waits for them, and they wait for it.
     */
    @Lock(LockModeType.PESSIMISTIC_READ)
    @Query("SELECT p FROM Patient p WHERE p.id = :id")
    Optional<Patient> findForShare(@Param("id") Long id);

    /** The patient of a portal account; at most one (uq_patients_portal_user_id). */
    Optional<Patient> findByPortalUserId(Long portalUserId);

    /** Only the names of the patients, in one statement (HU-14). */
    @Query("SELECT p.id AS id, p.firstName AS firstName, p.lastName AS lastName FROM Patient p WHERE p.id IN :ids")
    List<PatientName> findNamesByIdIn(@Param("ids") Collection<Long> ids);

    /** Patients with that email, already normalized (MEJ-02); patients may share one. */
    @Query("SELECT p.id FROM Patient p WHERE p.email = :email ORDER BY p.id")
    List<Long> findIdsByEmail(@Param("email") String email);

    /** Registered patients and those without a portal account (MEJ-05), in one statement. */
    @Query("""
            SELECT count(p) AS patients,
                   coalesce(sum(CASE WHEN p.portalUserId IS NULL THEN 1 ELSE 0 END), 0) AS withoutPortal
            FROM Patient p""")
    RegistryCounts countRegistry();

    interface RegistryCounts {

        long getPatients();

        long getWithoutPortal();

    }

}
