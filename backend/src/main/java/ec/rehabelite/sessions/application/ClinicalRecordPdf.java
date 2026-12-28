package ec.rehabelite.sessions.application;

import ec.rehabelite.clinicalrecords.DocumentSection;
import ec.rehabelite.sessions.application.ClinicalRecordExporter.AiSummaryExport;
import ec.rehabelite.sessions.application.ClinicalRecordExporter.ClinicalRecordExport;
import ec.rehabelite.sessions.application.ClinicalRecordExporter.PatientIdentification;
import ec.rehabelite.sessions.application.ClinicalRecordExporter.RecordExport;
import ec.rehabelite.sessions.application.ClinicalRecordExporter.ResponsibleExport;
import ec.rehabelite.sessions.application.ClinicalRecordExporter.SessionExport;
import ec.rehabelite.sessions.application.ClinicalRecordExporter.StatusChangeExport;
import ec.rehabelite.sessions.application.ClinicalRecordExporter.TreatmentExport;
import ec.rehabelite.shared.domain.ClinicCalendar;
import ec.rehabelite.shared.pdf.PdfLayout;
import ec.rehabelite.shared.pdf.PdfLayout.Column;
import java.time.Instant;
import java.time.format.DateTimeFormatter;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;

/**
 * The PDF of the clinical record export (MEJ-06), with the same content as its JSON: identification, habits and
 * medical history, and every treatment with its plan, responsibles, status changes and sessions. Spanish labels, as
 * the frontend shows them.
 */
final class ClinicalRecordPdf {

    static final String TITLE = "Historia clínica";
    static final String INTERNAL_USE = "Uso interno del fisioterapeuta";
    private static final DateTimeFormatter DATE = DateTimeFormatter.ofPattern("dd/MM/yyyy");
    private static final DateTimeFormatter DATE_TIME = DateTimeFormatter.ofPattern("dd/MM/yyyy HH:mm");
    private static final DateTimeFormatter TIME = DateTimeFormatter.ofPattern("HH:mm");
    private static final List<Column> FIELDS = List.of(new Column("Dato", 1, false), new Column("Valor", 3, false));
    private static final Map<String, String> SEX = Map.of("MALE", "Masculino", "FEMALE", "Femenino");
    private static final Map<String, String> SEVERITY = Map.of("MILD", "Leve", "MODERATE", "Moderada",
            "SEVERE", "Grave");
    private static final Map<String, String> TREATMENT_STATUS = Map.of("IN_ASSESSMENT", "En valoración",
            "ACTIVE", "Activo", "COMPLETED", "Finalizado", "ABANDONED", "Abandonado");
    /** MEJ-13: a treatment in assessment, or abandoned during it, has no diagnosis. */
    static final String NO_DIAGNOSIS = "Sin diagnóstico (valoración no completada)";
    private static final String TO_BE_DEFINED = "Por definir";
    private static final Map<String, String> SESSION_STATUS = Map.of("COMPLETED", "Realizada", "RESCHEDULED",
            "Reprogramada", "NO_SHOW", "No asistió");
    private static final Map<String, String> PROGRESS = Map.of("STABLE", "Estable", "IMPROVING", "En mejoría",
            "NEEDS_ATTENTION", "Requiere atención");

    private ClinicalRecordPdf() {
    }

    static byte[] render(ClinicalRecordExport export) {
        PdfLayout pdf = new PdfLayout(TITLE);
        PatientIdentification patient = export.patient();
        pdf.text(TITLE, PdfLayout.TITLE);
        pdf.text(patient.firstName() + " " + patient.lastName(), PdfLayout.HEADING);
        pdf.text("Generado el " + dateTime(export.generatedAt()) + (export.generatedBy() == null ? ""
                : " por " + export.generatedBy()) + ". Documento confidencial: contiene datos de salud.",
                PdfLayout.NOTE);
        pdf.space(8);

        pdf.heading("Identificación del paciente");
        pdf.table(FIELDS, List.of(
                List.of("Identificación", patient.identification()),
                List.of("N.º de historia clínica", patient.medicalRecordNumber()),
                List.of("Fecha de nacimiento", patient.birthDate().format(DATE)),
                List.of("Sexo", SEX.getOrDefault(patient.sex(), patient.sex()))), false);

        RecordExport record = export.clinicalRecord();
        sections(pdf, record.background());
        List<List<String>> legacy = present(List.of(
                List.of("Hábitos", text(record.habits())),
                List.of("Actividad física", text(record.physicalActivity())),
                List.of("Alergias", text(record.allergies())),
                List.of("Medicación actual", text(record.currentMedication())),
                List.of("Antecedentes personales", text(record.personalHistory())),
                List.of("Antecedentes quirúrgicos", text(record.surgicalHistory())),
                List.of("Antecedentes familiares", text(record.familyHistory()))));
        if (!legacy.isEmpty()) {
            pdf.heading(record.background().isEmpty() ? "Hábitos y antecedentes"
                    : "Hábitos y antecedentes · notas del registro anterior");
            pdf.table(FIELDS, legacy, false);
        }

        if (!record.exams().isEmpty()) {
            pdf.heading("Exámenes complementarios (" + record.exams().size() + ")");
            sections(pdf, record.exams());
        }

        int number = 1;
        for (TreatmentExport treatment : record.treatments()) {
            treatment(pdf, number++, treatment);
        }
        if (record.treatments().isEmpty()) {
            pdf.text("El historial no tiene tratamientos.", PdfLayout.BODY);
        }
        return pdf.finish("Rehab Elite · Historia clínica · N.º " + patient.medicalRecordNumber());
    }

    private static void treatment(PdfLayout pdf, int number, TreatmentExport t) {
        pdf.heading("Tratamiento " + number + " · " + TREATMENT_STATUS.getOrDefault(t.status(), t.status())
                + " · desde el " + t.startDate().format(DATE));
        pdf.table(FIELDS, present(List.of(
                List.of("Diagnóstico CIE-10", t.diagnosisCode() == null ? NO_DIAGNOSIS
                        : t.diagnosisCode() + " · " + t.diagnosisDescription()),
                List.of("Motivo de consulta", t.chiefComplaint()),
                List.of("Enfermedad actual", text(t.currentIllness())),
                List.of("Médico remitente", text(t.referringPhysician())),
                List.of("Exámenes complementarios", text(t.complementaryTests())),
                List.of("Gravedad", t.severity() == null ? TO_BE_DEFINED
                        : SEVERITY.getOrDefault(t.severity(), t.severity())),
                List.of("Dolor", joined(t.painType(), t.painLocation(), t.painFrequency())),
                List.of("EVA inicial", t.initialPainScore() == null ? TO_BE_DEFINED : t.initialPainScore() + "/10"),
                List.of("Objetivo", text(t.goal())),
                List.of("Plan", (t.plannedSessions() == null ? TO_BE_DEFINED : t.plannedSessions() + " sesiones")
                        + (t.sessionFrequency() == null ? "" : " · " + t.sessionFrequency())))), false);
        sections(pdf, t.assessment());

        if (!t.responsibles().isEmpty()) {
            pdf.text("Responsables", PdfLayout.BODY);
            List<List<String>> rows = new ArrayList<>();
            for (ResponsibleExport r : t.responsibles()) {
                rows.add(List.of(name(r.name()), dateTime(r.validFrom()),
                        r.validTo() == null ? "Vigente" : dateTime(r.validTo())));
            }
            pdf.table(List.of(new Column("Fisioterapeuta", 2, false), new Column("Desde", 1, false),
                    new Column("Hasta", 1, false)), rows, true);
        }
        if (!t.statusChanges().isEmpty()) {
            pdf.text("Cambios de estado", PdfLayout.BODY);
            List<List<String>> rows = new ArrayList<>();
            for (StatusChangeExport c : t.statusChanges()) {
                rows.add(List.of(dateTime(c.changedAt()), TREATMENT_STATUS.getOrDefault(c.previousStatus(),
                        c.previousStatus()) + " → " + TREATMENT_STATUS.getOrDefault(c.newStatus(), c.newStatus()),
                        c.reason(), name(c.changedByName())));
            }
            pdf.table(List.of(new Column("Fecha", 1, false), new Column("Cambio", 1.2f, false),
                    new Column("Motivo", 2.5f, false), new Column("Por", 1.3f, false)), rows, true);
        }
        pdf.text("Sesiones (" + t.sessions().size() + ")", PdfLayout.BODY);
        if (t.sessions().isEmpty()) {
            pdf.text("Sin sesiones registradas.", PdfLayout.NOTE);
        }
        for (SessionExport s : t.sessions()) {
            List<List<String>> rows = new ArrayList<>(List.of(
                    List.of("Sesión " + String.format("%02d", s.sequenceNumber()),
                            s.sessionDate().format(DATE) + " " + s.sessionTime().format(TIME) + " · "
                                    + s.sessionType()),
                    List.of("Estado", SESSION_STATUS.getOrDefault(s.status(), s.status()) + " · EVA " + s.painScore()
                            + "/10 · " + PROGRESS.getOrDefault(s.progressStatus(), s.progressStatus())),
                    List.of("Fisioterapeuta", name(s.responsibleName())),
                    List.of("Actividades", s.activitiesPerformed() == null ? "—" : s.activitiesPerformed()),
                    List.of("Observaciones clínicas", s.clinicalObservations()),
                    List.of("Indicaciones", s.patientInstructions() == null ? "—" : s.patientInstructions())));
            if (s.painMap() != null) {
                rows.add(List.of("Mapa del dolor", s.painMap().isEmpty() ? "Sin dolor" : String.join("; ",
                        s.painMap())));
            }
            rows.addAll(s.soapDetails());
            pdf.table(FIELDS, rows, false);
            pdf.space(4);
        }
        aiSummaries(pdf, t.aiSummaries());
    }

    /** HU-17 (D110): the approved AI summaries of the treatment, with who generated and who approved each one. */
    private static void aiSummaries(PdfLayout pdf, List<AiSummaryExport> summaries) {
        if (summaries.isEmpty()) {
            return;
        }
        pdf.text("Resúmenes IA validados (" + summaries.size() + ")", PdfLayout.BODY);
        for (AiSummaryExport s : summaries) {
            List<List<String>> rows = new ArrayList<>(List.of(
                    List.of("Generado", dateTime(s.generatedAt()) + " por " + name(s.generatedByName())
                            + (s.model() == null ? "" : " · " + s.model())),
                    List.of("Validado", dateTime(s.reviewedAt()) + " por " + name(s.reviewedByName())
                            + (s.edited() ? " · editado por el fisioterapeuta" : ""))));
            if (s.sessionsIncluded() != null) {
                rows.add(List.of("Sesiones incluidas", s.sessionsIncluded() + ", hasta la sesión "
                        + s.lastSessionSequence()));
            }
            s.systemFacts().forEach(fact -> rows.add(List.of("Calculado por el sistema · " + fact.title(),
                    fact.text())));
            s.sections().forEach(section -> rows.add(List.of(section.title(), section.text())));
            pdf.table(FIELDS, rows, false);
            pdf.space(4);
        }
    }

    /**
     * The sections of the structured assessment (MEJ-08), each as a table; a section for internal use (the yellow
     * flags) says so in its title.
     */
    private static void sections(PdfLayout pdf, List<DocumentSection> sections) {
        for (DocumentSection section : sections) {
            pdf.text(section.title() + (section.internalUse() ? " · " + INTERNAL_USE : ""), PdfLayout.BODY);
            pdf.table(FIELDS, section.entries().stream()
                    .map(entry -> List.of(entry.label(), entry.value())).toList(), false);
        }
    }

    /** The rows whose value is not empty; "—" never fills a row of free text of the record before MEJ-08. */
    private static List<List<String>> present(List<List<String>> rows) {
        return rows.stream().filter(row -> row.get(1) != null && !row.get(1).isBlank()).toList();
    }

    private static String text(String value) {
        return value == null ? "" : value;
    }

    private static String joined(String... parts) {
        return java.util.Arrays.stream(parts).filter(part -> part != null && !part.isBlank())
                .collect(java.util.stream.Collectors.joining(" · "));
    }

    private static String name(String name) {
        return name == null ? "—" : name;
    }

    private static String dateTime(Instant instant) {
        return instant.atZone(ClinicCalendar.ZONE).format(DATE_TIME);
    }

}
