package ec.rehabelite.appointments.web;

import com.fasterxml.jackson.annotation.JsonFormat;
import com.fasterxml.jackson.annotation.JsonInclude;
import ec.rehabelite.appointments.AppointmentStatus;
import ec.rehabelite.appointments.AppointmentType;
import ec.rehabelite.appointments.CancellationReason;
import ec.rehabelite.appointments.application.AppointmentService.Agenda;
import ec.rehabelite.appointments.application.AppointmentService.AppointmentView;
import ec.rehabelite.appointments.application.AppointmentService.PhysioAgenda;
import ec.rehabelite.appointments.application.AppointmentService.PhysioAppointment;
import ec.rehabelite.appointments.application.AppointmentService.SeriesResult;
import ec.rehabelite.appointments.application.AppointmentService.SpecialistSource;
import ec.rehabelite.appointments.application.AppointmentService.SuggestedSpecialist;
import ec.rehabelite.appointments.application.AppointmentService.UpcomingFreeSlots;
import ec.rehabelite.appointments.domain.Appointment;
import ec.rehabelite.appointments.domain.AppointmentSlot;
import ec.rehabelite.shared.config.AppProperties;
import ec.rehabelite.staff.PhysiotherapistSchedule;
import ec.rehabelite.staff.ScheduleSlot;
import io.swagger.v3.oas.annotations.media.Schema;
import java.time.DayOfWeek;
import java.time.LocalDate;
import java.time.LocalTime;
import java.util.List;

/** Response bodies of the agenda (MEJ-07). No clinical data: only who, when and the type. */
final class AppointmentResponses {

    private AppointmentResponses() {
    }

    @Schema(description = "Cita agendada")
    record AppointmentResponse(
            Long id,
            Long patientId,
            @Schema(description = "Nombres y apellidos del paciente") String patientName,
            @Schema(description = "Registro del personal del fisioterapeuta") Long staffId,
            String physiotherapistName,
            @Schema(example = "2026-12-01") LocalDate date,
            @JsonFormat(pattern = "HH:mm") @Schema(type = "string", example = "08:00") LocalTime start,
            @JsonFormat(pattern = "HH:mm") @Schema(type = "string", example = "08:45") LocalTime end,
            AppointmentType type,
            AppointmentStatus status,
            @Schema(description = "Motivo de la cancelación del sistema (TEC-17); null si no la canceló el sistema",
                    nullable = true) CancellationReason cancellationReason,
            @Schema(description = "MEJ-12: solo al reprogramar, las reservas de equipos que se liberaron porque no "
                    + "pudieron seguir a la cita", nullable = true)
            @JsonInclude(JsonInclude.Include.NON_NULL) Integer releasedEquipmentReservations,
            @Schema(description = "MEJ-16: el paciente aún no acepta el tratamiento de sus datos (se agenda, pero no "
                    + "recibe atención hasta aceptarlo)") boolean consentPending) {

        static AppointmentResponse of(AppointmentView view) {
            return of(view, null);
        }

        static AppointmentResponse of(AppointmentView view, Integer releasedEquipmentReservations) {
            Appointment appointment = view.appointment();
            return new AppointmentResponse(appointment.getId(), appointment.getPatientId(), view.patientName(),
                    appointment.getStaffRecordId(), view.physiotherapistName(), appointment.getAppointmentDate(),
                    appointment.getStartTime(), appointment.getEndTime(), appointment.getType(),
                    appointment.getStatus(), appointment.getCancellationReason(), releasedEquipmentReservations,
                    view.consentPending());
        }

    }

    @Schema(description = "MEJ-13: fisioterapeuta que el asistente preselecciona")
    record SuggestedSpecialistResponse(
            @Schema(description = "Registro del personal del fisioterapeuta") Long staffId,
            String fullName,
            @Schema(description = "RESPONSIBLE: responsable del tratamiento activo o en valoración (seguimiento); "
                    + "ASSIGNED: especialista asignado (evaluación inicial)") SpecialistSource source) {

        static SuggestedSpecialistResponse of(SuggestedSpecialist suggested) {
            return new SuggestedSpecialistResponse(suggested.staffId(), suggested.fullName(), suggested.source());
        }

    }

    @Schema(description = "MEJ-13: los próximos espacios libres de un fisioterapeuta")
    record UpcomingFreeSlotsResponse(Long staffId, String fullName, LocalDate from, LocalDate to,
            int durationMinutes, List<FreeSlotResponse> slots) {

        static UpcomingFreeSlotsResponse of(UpcomingFreeSlots free) {
            return new UpcomingFreeSlotsResponse(free.schedule().staffId(), free.schedule().fullName(), free.from(),
                    free.to(), (int) free.duration().toMinutes(),
                    free.slots().stream().map(FreeSlotResponse::of).toList());
        }

    }

    @Schema(description = "MEJ-13: cita de la serie que no se pudo agendar, con el motivo")
    record SeriesConflictResponse(
            @Schema(example = "2026-12-09") LocalDate date,
            @JsonFormat(pattern = "HH:mm") @Schema(type = "string", example = "08:00") LocalTime start,
            @Schema(example = "Ese espacio acaba de ser tomado. Elija otro.") String reason) {
    }

    @Schema(description = "MEJ-13: citas agendadas de la serie y las que chocan, para resolverlas a mano")
    record SeriesResponse(List<AppointmentResponse> created, List<SeriesConflictResponse> conflicts) {

        static SeriesResponse of(SeriesResult result) {
            return new SeriesResponse(result.created().stream().map(AppointmentResponse::of).toList(),
                    result.conflicts().stream()
                            .map(conflict -> new SeriesConflictResponse(conflict.date(), conflict.start(),
                                    conflict.reason()))
                            .toList());
        }

    }

    record SlotResponse(
            @Schema(example = "MONDAY") DayOfWeek day,
            @JsonFormat(pattern = "HH:mm") @Schema(type = "string", example = "08:00") LocalTime start,
            @JsonFormat(pattern = "HH:mm") @Schema(type = "string", example = "12:00") LocalTime end) {

        static SlotResponse of(ScheduleSlot slot) {
            return new SlotResponse(slot.day(), slot.start(), slot.end());
        }

    }

    @Schema(description = "Fisioterapeuta activo de la agenda, con su horario semanal")
    record AgendaPhysiotherapistResponse(Long staffId, String fullName, List<SlotResponse> slots) {

        static AgendaPhysiotherapistResponse of(PhysiotherapistSchedule schedule) {
            return new AgendaPhysiotherapistResponse(schedule.staffId(), schedule.fullName(),
                    schedule.slots().stream().map(SlotResponse::of).toList());
        }

    }

    @Schema(description = "Espacio libre: una cita completa cabe en la franja y no se cruza con otra")
    record FreeSlotResponse(
            Long staffId,
            LocalDate date,
            @JsonFormat(pattern = "HH:mm") @Schema(type = "string", example = "08:45") LocalTime start,
            @JsonFormat(pattern = "HH:mm") @Schema(type = "string", example = "09:30") LocalTime end) {

        static FreeSlotResponse of(AppointmentSlot slot) {
            return new FreeSlotResponse(slot.staffId(), slot.date(), slot.start(), slot.end());
        }

    }

    @Schema(description = "Agenda semanal de la recepción, de lunes a sábado")
    record AgendaResponse(
            LocalDate weekStart,
            @Schema(description = "Sábado de la semana") LocalDate weekEnd,
            @Schema(description = "Hoy en Quito") LocalDate today,
            @JsonFormat(pattern = "HH:mm") @Schema(type = "string", example = "07:00") LocalTime openingTime,
            @JsonFormat(pattern = "HH:mm") @Schema(type = "string", example = "20:00") LocalTime closingTime,
            @Schema(description = "Duración de cada cita, en minutos", example = "45") long durationMinutes,
            List<AgendaPhysiotherapistResponse> physiotherapists,
            @Schema(description = "Citas de la semana (agendadas, atendidas y no asistidas), en orden cronológico")
            List<AppointmentResponse> appointments,
            List<FreeSlotResponse> freeSlots,
            @Schema(description = "Citas de la semana canceladas por el sistema (TEC-17), solo con "
                    + "includeSystemCancelled=true; si no, vacía")
            List<AppointmentResponse> systemCancelled) {

        static AgendaResponse of(Agenda agenda, AppProperties.Clinic clinic) {
            return new AgendaResponse(agenda.week().start(), agenda.week().end(), agenda.today(),
                    clinic.openingTime(), clinic.closingTime(), agenda.duration().toMinutes(),
                    agenda.physiotherapists().stream().map(AgendaPhysiotherapistResponse::of).toList(),
                    agenda.appointments().stream().map(AppointmentResponse::of).toList(),
                    agenda.freeSlots().stream().map(FreeSlotResponse::of).toList(),
                    agenda.systemCancelled().stream().map(AppointmentResponse::of).toList());
        }

    }

    @Schema(description = "Cita de \"Mi agenda\"")
    record PhysioAppointmentResponse(
            Long id,
            Long patientId,
            String patientName,
            LocalDate date,
            @JsonFormat(pattern = "HH:mm") @Schema(type = "string", example = "08:00") LocalTime start,
            @JsonFormat(pattern = "HH:mm") @Schema(type = "string", example = "08:45") LocalTime end,
            AppointmentType type,
            AppointmentStatus status,
            @Schema(description = "El paciente ya tiene historial clínico") boolean hasClinicalRecord,
            @Schema(description = "Tratamiento activo o en valoración (MEJ-13) del paciente, para abrir su valoración "
                    + "(MEJ-08)", nullable = true)
            Long activeTreatmentId,
            @Schema(description = "MEJ-13: ese tratamiento está en valoración (aún sin sesiones)")
            boolean treatmentInAssessment,
            @Schema(description = "Agendada y ya empezó: se puede marcar como atendida o no asistida")
            boolean canRecordAttendance,
            @Schema(description = "MEJ-10: sesión registrada desde la cita", nullable = true) Long sessionId,
            @Schema(description = "MEJ-10: se puede registrar la sesión desde la cita (tratamiento activo, sin sesión, "
                    + "atendida o agendada y ya empezó)") boolean canRegisterSession,
            @Schema(description = "MEJ-16: el paciente aún no acepta el tratamiento de sus datos: no se le crea "
                    + "historial ni se registran sesiones hasta que lo acepte") boolean consentPending) {

        static PhysioAppointmentResponse of(PhysioAppointment row) {
            Appointment appointment = row.appointment();
            return new PhysioAppointmentResponse(appointment.getId(), appointment.getPatientId(), row.patientName(),
                    appointment.getAppointmentDate(), appointment.getStartTime(), appointment.getEndTime(),
                    appointment.getType(), appointment.getStatus(), row.hasClinicalRecord(),
                    row.activeTreatmentId(), row.treatmentInAssessment(), row.canRecordAttendance(), row.sessionId(),
                    row.canRegisterSession(), row.consentPending());
        }

    }

    @Schema(description = "Citas que cancelaría el sistema (TEC-17)")
    record CancellationPreviewResponse(
            @Schema(description = "Citas agendadas que aún no empiezan", example = "3") long count) {
    }

    @Schema(description = "Agenda semanal del fisioterapeuta autenticado")
    record PhysioAgendaResponse(
            LocalDate weekStart,
            LocalDate weekEnd,
            LocalDate today,
            Long staffId,
            String fullName,
            List<PhysioAppointmentResponse> appointments) {

        static PhysioAgendaResponse of(PhysioAgenda agenda) {
            return new PhysioAgendaResponse(agenda.week().start(), agenda.week().end(), agenda.today(),
                    agenda.schedule().staffId(), agenda.schedule().fullName(),
                    agenda.appointments().stream().map(PhysioAppointmentResponse::of).toList());
        }

    }

}
