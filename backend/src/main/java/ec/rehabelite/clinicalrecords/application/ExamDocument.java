package ec.rehabelite.clinicalrecords.application;

import ec.rehabelite.clinicalrecords.DocumentSection;
import ec.rehabelite.clinicalrecords.DocumentSection.Entry;
import ec.rehabelite.clinicalrecords.domain.exam.Exam;
import java.time.format.DateTimeFormatter;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;

/**
 * The exams of the export of the clinical record (MEJ-11, D72): one section per exam, the most recent first, with its
 * type, date, treatment, zone, findings and number of files. The files themselves are never exported.
 */
final class ExamDocument {

    private static final DateTimeFormatter DATE = DateTimeFormatter.ofPattern("dd/MM/yyyy");

    private ExamDocument() {
    }

    /**
     * @param fileCounts the number of files of each exam
     * @param treatmentNumbers the number of each treatment in the export (1 for the oldest)
     */
    static List<DocumentSection> sections(List<Exam> exams, Map<Long, Long> fileCounts,
            Map<Long, Integer> treatmentNumbers) {
        return exams.stream().map(exam -> section(exam, fileCounts.getOrDefault(exam.getId(), 0L),
                treatmentNumbers.get(exam.getTreatmentId()))).toList();
    }

    private static DocumentSection section(Exam exam, long files, Integer treatmentNumber) {
        List<Entry> entries = new ArrayList<>();
        entries.add(new Entry("Tipo", exam.getType().label()));
        entries.add(new Entry("Fecha", exam.getExamDate().format(DATE)));
        entries.add(new Entry("Tratamiento", treatmentNumber == null ? "Sin tratamiento"
                : "Tratamiento " + treatmentNumber));
        if (exam.getZone() != null) {
            entries.add(new Entry("Región", exam.getZone().labelWithView()));
        }
        if (exam.getFindings() != null) {
            entries.add(new Entry("Hallazgos", exam.getFindings()));
        }
        entries.add(new Entry("Archivos adjuntos", files == 1 ? "1 archivo" : files + " archivos"));
        return new DocumentSection(exam.getType().label() + " · " + exam.getExamDate().format(DATE), false,
                List.copyOf(entries));
    }

}
