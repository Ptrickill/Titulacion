package ec.rehabelite.auth.domain;

import org.springframework.data.jpa.repository.JpaRepository;

public interface StaffTermsAcceptanceRepository extends JpaRepository<StaffTermsAcceptance, Long> {

    boolean existsByUserIdAndVersion(Long userId, String version);

}
