package ec.rehabelite.sessions.application;

import ec.rehabelite.sessions.CodedSessionView;
import ec.rehabelite.sessions.CodedSessionView.CodedDetail;
import ec.rehabelite.sessions.HomeExerciseView;
import ec.rehabelite.sessions.PatientSessionView;
import ec.rehabelite.sessions.SessionCount;
import ec.rehabelite.sessions.SessionPainMap;
import ec.rehabelite.sessions.SessionSummary;
import ec.rehabelite.sessions.TherapySessionQueryPort;
import ec.rehabelite.sessions.domain.SessionStatus;
import ec.rehabelite.sessions.domain.SoapDetails;
import ec.rehabelite.sessions.domain.SoapDetails.AppliedIntervention;
import ec.rehabelite.sessions.domain.TherapySession;
import ec.rehabelite.sessions.domain.TherapySessionRepository;
import java.time.LocalDate;
import java.util.ArrayList;
import java.util.Collection;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import lombok.RequiredArgsConstructor;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

/** Implements {@link TherapySessionQueryPort} for the other modules. */
@Service
@RequiredArgsConstructor
class TherapySessionQueryService implements TherapySessionQueryPort {

    private final TherapySessionRepository sessionRepository;

    @Override
    @Transactional(readOnly = true)
    public List<SessionSummary> chronological(Long treatmentId) {
        return sessionRepository.findTimeline(treatmentId, null, null).stream()
                .map(TherapySessionQueryService::summaryOf)
                .toList();
    }

    @Override
    @Transactional(readOnly = true)
    public Map<Long, Long> completedCounts(Collection<Long> treatmentIds) {
        Map<Long, Long> counts = new HashMap<>();
        treatmentIds.forEach(treatmentId -> counts.put(treatmentId, 0L));
        if (!counts.isEmpty()) {
            sessionRepository.countByTreatmentIdsAndStatus(counts.keySet(), SessionStatus.COMPLETED)
                    .forEach(count -> counts.put(count.getTreatmentId(), count.getSessions()));
        }
        return Map.copyOf(counts);
    }

    @Override
    @Transactional(readOnly = true)
    public List<PatientSessionView> patientView(Long treatmentId) {
        return sessionRepository.findTimeline(treatmentId, null, null).stream()
                .map(session -> patientViewOf(session, true))
                .toList();
    }

    @Override
    @Transactional(readOnly = true)
    public Optional<PatientSessionView> latestPatientInstruction(Long treatmentId) {
        return sessionRepository.findLatestWithPatientInstructions(treatmentId)
                .map(session -> patientViewOf(session, false));
    }

    @Override
    @Transactional(readOnly = true)
    public List<SessionCount> countsByResponsibleAndStatus(Collection<Long> treatmentIds, Long responsibleId,
            LocalDate from, LocalDate to) {
        return sessionRepository.countByResponsibleAndStatus(treatmentIds.toArray(Long[]::new), responsibleId, from, to)
                .stream()
                .map(count -> new SessionCount(count.getResponsibleId(), count.getStatus(), count.getSessions()))
                .toList();
    }

    @Override
    @Transactional(readOnly = true)
    public List<SessionPainMap> painMaps(Long treatmentId) {
        return sessionRepository.findWithPainMap(treatmentId).stream()
                .map(TherapySessionQueryService::painMapOf)
                .toList();
    }

    @Override
    @Transactional(readOnly = true)
    public List<CodedSessionView> codedView(Long treatmentId) {
        return sessionRepository.findTimeline(treatmentId, null, null).stream()
                .map(session -> new CodedSessionView(session.getSequenceNumber(), session.getSessionDate(),
                        session.getStatus().name(), session.getStatus() == SessionStatus.COMPLETED,
                        session.getPainScore(), codedDetails(session.soap())))
                .toList();
    }

    /** The SOAP details and, since MEJ-24, the types of the equipment used; never the unit's name or code. */
    private static List<CodedDetail> codedDetails(SoapDetails soap) {
        List<CodedDetail> details = new ArrayList<>();
        soap.describe().forEach(line -> details.add(new CodedDetail(line.get(0), line.get(1))));
        String equipment = String.join(", ", soap.interventions().stream()
                .filter(intervention -> intervention.equipmentUnitId() != null)
                .map(intervention -> intervention.equipmentType().label()).distinct().toList());
        if (!equipment.isEmpty()) {
            details.add(new CodedDetail("Tipos de equipo usados", equipment));
        }
        return details;
    }

    static SessionPainMap painMapOf(TherapySession session) {
        return new SessionPainMap(session.getId(), session.getSequenceNumber(), session.getSessionDate(),
                session.painMap().orElseThrow());
    }

    /**
     * Only what the patient may read: the clinical observations, the progress status and the SOAP comparison,
     * tolerance and measurements stay in the module. With {@code withSoap} (the list of sessions, MEJ-10), the
     * activities name the interventions applied and the home exercises come with their dose; the latest instruction
     * reads neither (its card shows only the instruction), so it needs no more statements.
     */
    private static PatientSessionView patientViewOf(TherapySession session, boolean withSoap) {
        SoapDetails soap = withSoap ? session.patientSoap() : SoapDetails.NONE;
        return new PatientSessionView(session.getSequenceNumber(), session.getSessionDate(),
                session.getSessionTime(), session.getSessionType(), session.getResponsibleId(),
                session.getPainScore(), activitiesOf(session.getActivitiesPerformed(), soap),
                session.getStatus().name(), session.getPatientInstructions(),
                soap.homeExercises().stream()
                        .map(exercise -> new HomeExerciseView(exercise.label(), exercise.dosage()))
                        .toList());
    }

    /** The names of the interventions applied (MEJ-10, D66), then the text of the activities, if any. */
    static String activitiesOf(String text, SoapDetails soap) {
        String interventions = String.join(", ",
                soap.interventions().stream().map(AppliedIntervention::label).toList());
        if (interventions.isEmpty()) {
            return text;
        }
        return text == null ? interventions : interventions + ". " + text;
    }

    private static SessionSummary summaryOf(TherapySession session) {
        return new SessionSummary(session.getId(), session.getTreatmentId(), session.getSequenceNumber(),
                session.getSessionDate(), session.getSessionTime(), session.getStatus().name(),
                session.getStatus() == SessionStatus.COMPLETED, session.getPainScore());
    }

}
