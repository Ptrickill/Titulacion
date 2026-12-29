package ec.rehabelite.auth.application;

import ec.rehabelite.audit.AuditAction;
import ec.rehabelite.audit.AuditLogService;
import ec.rehabelite.auth.Role;
import ec.rehabelite.auth.domain.StaffTermsAcceptance;
import ec.rehabelite.auth.domain.StaffTermsAcceptanceRepository;
import ec.rehabelite.shared.domain.InvalidRequestException;
import ec.rehabelite.shared.legal.LegalDocument;
import java.time.Clock;
import java.time.Instant;
import lombok.RequiredArgsConstructor;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

/**
 * MEJ-22: the staff accepts the terms of use and confidentiality when it activates its account (D159) and, if it was
 * already active, at its next login (D160); a new version is asked again. A patient never accepts them. Each
 * acceptance is audited as CREATE StaffTermsAcceptance, attributed to the account itself.
 */
@Service
@RequiredArgsConstructor
public class StaffTermsService {

    static final String AUDITED_ENTITY = "StaffTermsAcceptance";
    static final String OUTDATED_TERMS =
            "Las condiciones de uso cambiaron. Vuelva a leerlas antes de aceptarlas.";

    private static final Logger log = LoggerFactory.getLogger(StaffTermsService.class);

    private final StaffTermsCatalog catalog;
    private final StaffTermsAcceptanceRepository repository;
    private final AuditLogService auditLogService;
    private final Clock clock;

    public LegalDocument current() {
        return catalog.current();
    }

    /** Whether the account is of the staff and has not accepted the version in force yet. */
    @Transactional(readOnly = true)
    public boolean pendingFor(Long userId, Role role) {
        return role != Role.PATIENT && !repository.existsByUserIdAndVersion(userId, catalog.current().version());
    }

    /**
     * Records that the staff account accepted the version in force; accepting it again changes nothing.
     *
     * @throws InvalidRequestException if the version is not the one in force
     */
    @Transactional
    public void accept(Long userId, String version) {
        String current = catalog.current().version();
        if (!current.equals(version)) {
            throw new InvalidRequestException(OUTDATED_TERMS);
        }
        if (repository.existsByUserIdAndVersion(userId, current)) {
            return;
        }
        Instant now = clock.instant();
        StaffTermsAcceptance acceptance = repository.save(StaffTermsAcceptance.of(userId, current, now));
        auditLogService.recordFor(userId, AuditAction.CREATE, AUDITED_ENTITY, acceptance.getId());
        log.info("Staff terms accepted userId={} version={}", userId, current);
    }

}
