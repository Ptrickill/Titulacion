package ec.rehabelite.sessions.web;

import ec.rehabelite.audit.EntityVersion;
import ec.rehabelite.clinicalrecords.TreatmentSummary;
import ec.rehabelite.sessions.application.TherapySessionService.NamedSession;
import ec.rehabelite.sessions.application.TherapySessionService.SessionVersions;
import ec.rehabelite.sessions.application.TherapySessionService.Timeline;
import ec.rehabelite.sessions.domain.TherapySession;
import ec.rehabelite.sessions.web.PainMapDtos.PainZoneResponse;
import ec.rehabelite.sessions.web.SoapDtos.SoapResponse;
import ec.rehabelite.sessions.web.TherapySessionResponses.DiagnosisResponse;
import ec.rehabelite.sessions.web.TherapySessionResponses.PainPointResponse;
import ec.rehabelite.sessions.web.TherapySessionResponses.StaffResponse;
import ec.rehabelite.sessions.web.TherapySessionResponses.TherapySessionResponse;
import ec.rehabelite.sessions.web.TherapySessionResponses.TherapySessionVersionResponse;
import ec.rehabelite.sessions.web.TherapySessionResponses.TimelineResponse;
import ec.rehabelite.sessions.web.TherapySessionResponses.TimelineTreatmentResponse;
import java.time.LocalDate;
import java.util.List;
import org.mapstruct.Mapper;
import org.mapstruct.Mapping;

@Mapper
interface TherapySessionWebMapper {

    /**
     * The responsible, the pain map and the SOAP parameters fill the properties of the same name; every other one comes
     * from the session.
     */
    @Mapping(target = "id", source = "session.id")
    TherapySessionResponse toResponse(TherapySession session, StaffResponse responsible,
            List<PainZoneResponse> painMap, SoapResponse soap);

    /** One session, with its pain map (MEJ-09) and its SOAP details (MEJ-10). */
    default TherapySessionResponse toResponse(NamedSession named) {
        TherapySession session = named.session();
        return toResponse(session, new StaffResponse(session.getResponsibleId(), named.responsibleName()),
                PainZoneResponse.of(named.painMap()), SoapResponse.of(named.soap(), named.equipmentLabels()));
    }

    /** A session of a page: without its pain map nor its SOAP details, so a page reads no child rows. */
    default TherapySessionResponse toListedResponse(TherapySession session, StaffResponse responsible) {
        return toResponse(session, responsible, null, null);
    }

    default TimelineResponse toResponse(Timeline timeline, LocalDate from, LocalDate to) {
        TreatmentSummary treatment = timeline.treatment();
        TimelineTreatmentResponse treatmentResponse = new TimelineTreatmentResponse(treatment.id(),
                treatment.patientId(), treatment.active(), treatment.startDate(), treatment.initialPainScore(),
                treatment.plannedSessions(), timeline.completedSessions(),
                treatment.diagnosisCode() == null ? null
                        : new DiagnosisResponse(treatment.diagnosisCode(), treatment.diagnosisDescription()),
                treatment.inAssessment());
        List<TherapySessionResponse> sessions = timeline.sessions().stream()
                .map(session -> toResponse(session,
                        new StaffResponse(session.getResponsibleId(), timeline.nameOf(session.getResponsibleId())),
                        null, SoapResponse.of(timeline.soapOf(session.getId()), timeline.equipmentLabels())))
                .toList();
        List<PainPointResponse> painCurve = timeline.painCurve().stream()
                .map(point -> new PainPointResponse(point.label(), point.date(), point.painScore(), point.sessionId(),
                        point.sequenceNumber()))
                .toList();
        return new TimelineResponse(treatmentResponse, from, to, sessions, painCurve);
    }

    default List<TherapySessionVersionResponse> toResponses(SessionVersions versions) {
        return versions.versions().stream().map(version -> toResponse(version, versions)).toList();
    }

    private TherapySessionVersionResponse toResponse(EntityVersion<TherapySession> version,
            SessionVersions versions) {
        TherapySession session = version.entity();
        StaffResponse changedBy = version.changedBy() == null
                ? null
                : new StaffResponse(version.changedBy(), versions.nameOf(version.changedBy()));
        StaffResponse responsible =
                new StaffResponse(session.getResponsibleId(), versions.nameOf(session.getResponsibleId()));
        return new TherapySessionVersionResponse(version.revision(), version.type(), version.changedAt(), changedBy,
                toResponse(session, responsible, PainZoneResponse.of(versions.painMapOf(version.revision())),
                        SoapResponse.of(versions.soapOf(version.revision()),
                                versions.equipmentLabels())));
    }

}
