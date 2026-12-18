package ec.rehabelite.equipment.application;

import ec.rehabelite.audit.AuditAction;
import ec.rehabelite.audit.AuditLogService;
import ec.rehabelite.auth.CurrentUserProvider;
import ec.rehabelite.equipment.domain.EquipmentReservation;
import ec.rehabelite.equipment.domain.ReleaseReason;
import java.time.Clock;
import java.time.Instant;
import java.util.List;
import lombok.RequiredArgsConstructor;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.stereotype.Component;

/**
 * Releases reservations with their reason (MEJ-12), attributed to the user of the request (the physiotherapist, the
 * director or whoever cancelled or moved the appointment) and audited as STATUS_CHANGE EquipmentReservation, one
 * entry per reservation in a single insert. The reservations must be managed (read in the caller's transaction).
 */
@Component
@RequiredArgsConstructor
class ReservationReleases {

    static final String ENTITY = "EquipmentReservation";

    private static final Logger log = LoggerFactory.getLogger(ReservationReleases.class);

    private final AuditLogService auditLogService;
    private final CurrentUserProvider currentUserProvider;
    private final Clock clock;

    void release(List<EquipmentReservation> reservations, ReleaseReason reason) {
        if (reservations.isEmpty()) {
            return;
        }
        Long userId = currentUserProvider.currentUserId().orElse(null);
        Instant now = Instant.now(clock);
        reservations.forEach(reservation -> reservation.release(reason, userId, now));
        auditLogService.recordAll(AuditAction.STATUS_CHANGE, ENTITY,
                reservations.stream().map(EquipmentReservation::getId).toList());
        log.info("Equipment reservations released count={} reason={} by={}", reservations.size(), reason, userId);
    }

}
