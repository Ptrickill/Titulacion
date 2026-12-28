package ec.rehabelite.auth.domain;

import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.GeneratedValue;
import jakarta.persistence.GenerationType;
import jakarta.persistence.Id;
import jakarta.persistence.Table;
import java.time.Instant;
import lombok.AccessLevel;
import lombok.Getter;
import lombok.NoArgsConstructor;

/**
 * MEJ-22 (D159, D160): a staff account accepted a version of the terms of use and confidentiality. One row per account
 * and version (uq_staff_terms_acceptances_user_version); never updated nor deleted.
 */
@Entity
@Table(name = "staff_terms_acceptances")
@Getter
@NoArgsConstructor(access = AccessLevel.PROTECTED)
public class StaffTermsAcceptance {

    @Id
    @GeneratedValue(strategy = GenerationType.IDENTITY)
    private Long id;

    @Column(name = "user_id", nullable = false, updatable = false)
    private Long userId;

    @Column(nullable = false, length = 30, updatable = false)
    private String version;

    @Column(name = "accepted_at", nullable = false, updatable = false)
    private Instant acceptedAt;

    public static StaffTermsAcceptance of(Long userId, String version, Instant now) {
        StaffTermsAcceptance acceptance = new StaffTermsAcceptance();
        acceptance.userId = userId;
        acceptance.version = version;
        acceptance.acceptedAt = now;
        return acceptance;
    }

}
