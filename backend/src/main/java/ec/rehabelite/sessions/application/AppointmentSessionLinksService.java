package ec.rehabelite.sessions.application;

import static java.util.stream.Collectors.toMap;

import ec.rehabelite.appointments.AppointmentSessionLinks;
import ec.rehabelite.sessions.domain.AppointmentSession;
import ec.rehabelite.sessions.domain.TherapySessionRepository;
import java.util.Collection;
import java.util.Map;
import lombok.RequiredArgsConstructor;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

/** {@link AppointmentSessionLinks} (MEJ-10, D62): which appointments of "Mi agenda" already have their session. */
@Service
@RequiredArgsConstructor
class AppointmentSessionLinksService implements AppointmentSessionLinks {

    private final TherapySessionRepository sessionRepository;

    @Override
    @Transactional(readOnly = true)
    public Map<Long, Long> sessionsOf(Collection<Long> appointmentIds) {
        if (appointmentIds.isEmpty()) {
            return Map.of();
        }
        return sessionRepository.findSessionsOfAppointments(appointmentIds).stream()
                .collect(toMap(AppointmentSession::getAppointmentId, AppointmentSession::getSessionId));
    }

}
