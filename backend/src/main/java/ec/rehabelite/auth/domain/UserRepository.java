package ec.rehabelite.auth.domain;

import ec.rehabelite.auth.Role;
import jakarta.persistence.LockModeType;
import java.util.List;
import java.util.Optional;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Lock;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;

public interface UserRepository extends JpaRepository<User, Long> {

    /** Emails are stored in lower case, so the argument must already be normalized. */
    Optional<User> findByEmail(String email);

    /**
     * The BCrypt hash of an account, read without locking it, to compare the password before the login decides; empty
     * for an unknown email and for an account pending activation. The email must already be normalized.
     */
    @Query("SELECT u.passwordHash FROM User u WHERE u.email = :email")
    Optional<String> findPasswordHash(@Param("email") String email);

    /** The account of a login, locked until the transaction ends (RHE-61). The email must already be normalized. */
    @Lock(LockModeType.PESSIMISTIC_WRITE)
    @Query("SELECT u FROM User u WHERE u.email = :email")
    Optional<User> findByEmailForUpdate(@Param("email") String email);

    /** An account locked until the transaction ends, so simultaneous wrong passwords are all counted (RHE-61). */
    @Lock(LockModeType.PESSIMISTIC_WRITE)
    @Query("SELECT u FROM User u WHERE u.id = :id")
    Optional<User> findByIdForUpdate(@Param("id") Long id);

    boolean existsByEmail(String email);

    /** Accounts whose email or pending new email (MEJ-02) is the given one; both arguments already normalized. */
    List<User> findByEmailOrPendingEmail(String email, String pendingEmail);

    @Query("SELECT u.id FROM User u WHERE u.role = :role")
    List<Long> findIdsByRole(@Param("role") Role role);

    boolean existsByRole(Role role);

    /** INACTIVE: deactivated; PENDING_ACTIVATION: enabled, email not verified; ACTIVE: enabled and verified. */
    @Query("""
            SELECT u.id FROM User u
            WHERE (:status = 'INACTIVE' AND u.active = false)
               OR (:status = 'PENDING_ACTIVATION' AND u.active = true AND u.emailVerifiedAt IS NULL)
               OR (:status = 'ACTIVE' AND u.active = true AND u.emailVerifiedAt IS NOT NULL)""")
    List<Long> findIdsByStatus(@Param("status") String status);

    /**
     * Per role: how many accounts, how many of them are active (enabled and verified) and how many wait for their
     * activation (enabled, not verified), in one statement.
     */
    @Query("""
            SELECT u.role AS role, count(u) AS accounts,
                   sum(CASE WHEN u.active = true AND u.emailVerifiedAt IS NOT NULL THEN 1 ELSE 0 END) AS active,
                   sum(CASE WHEN u.active = true AND u.emailVerifiedAt IS NULL THEN 1 ELSE 0 END) AS pending
            FROM User u GROUP BY u.role""")
    List<RoleCount> countByRole();

    interface RoleCount {

        Role getRole();

        long getAccounts();

        long getActive();

        long getPending();

    }

    /**
     * The active operations directors (enabled and verified), locked until the transaction ends (MEJ-05): two
     * directors deactivating each other at the same time run one after the other, and the second one sees that only
     * one director is left.
     */
    @Lock(LockModeType.PESSIMISTIC_WRITE)
    @Query("""
            SELECT u FROM User u
            WHERE u.role = ec.rehabelite.auth.Role.OPERATIONS_DIRECTOR AND u.active = true
              AND u.emailVerifiedAt IS NOT NULL
            ORDER BY u.id""")
    List<User> lockActiveDirectors();

    /** Whether an active (enabled and verified) account of that role exists (MEJ-05: the initial director). */
    @Query("""
            SELECT count(u) > 0 FROM User u
            WHERE u.role = :role AND u.active = true AND u.emailVerifiedAt IS NOT NULL""")
    boolean existsActiveWithRole(@Param("role") Role role);

    /** Active account whose session version matches the token's (HU-03 and MEJ-01). */
    boolean existsByIdAndActiveTrueAndSessionVersion(Long id, int sessionVersion);

    List<User> findByEmailEndingWith(String suffix);

    Optional<User> findByIdAndRoleAndActiveTrue(Long id, Role role);

    List<User> findByRoleAndActiveTrueOrderByFullNameAsc(Role role);

    List<User> findByRoleOrderByFullNameAscIdAsc(Role role);

}
