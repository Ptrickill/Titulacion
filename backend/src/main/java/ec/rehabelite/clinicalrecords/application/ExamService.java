package ec.rehabelite.clinicalrecords.application;

import ec.rehabelite.audit.AuditAction;
import ec.rehabelite.audit.AuditLogService;
import ec.rehabelite.auth.CurrentUserProvider;
import ec.rehabelite.clinicalrecords.application.ExamFileProcessor.ProcessedFile;
import ec.rehabelite.clinicalrecords.domain.ClinicalRecord;
import ec.rehabelite.clinicalrecords.domain.ClinicalRecordRepository;
import ec.rehabelite.clinicalrecords.domain.Treatment;
import ec.rehabelite.clinicalrecords.domain.TreatmentStatus;
import ec.rehabelite.clinicalrecords.domain.exam.Exam;
import ec.rehabelite.clinicalrecords.domain.exam.ExamData;
import ec.rehabelite.clinicalrecords.domain.exam.ExamFile;
import ec.rehabelite.clinicalrecords.domain.exam.ExamFileInfo;
import ec.rehabelite.clinicalrecords.domain.exam.ExamFileRepository;
import ec.rehabelite.clinicalrecords.domain.exam.ExamRepository;
import ec.rehabelite.patients.PatientConsents;
import ec.rehabelite.patients.PatientDirectory;
import ec.rehabelite.shared.config.AppProperties;
import ec.rehabelite.shared.crypto.ClinicalDataCipher;
import ec.rehabelite.shared.domain.BusinessRuleException;
import ec.rehabelite.shared.domain.ClinicCalendar;
import ec.rehabelite.shared.domain.InvalidRequestException;
import ec.rehabelite.shared.domain.ResourceNotFoundException;
import java.io.IOException;
import java.io.UncheckedIOException;
import java.time.Clock;
import java.time.Instant;
import java.time.LocalDate;
import java.util.Arrays;
import java.util.Comparator;
import java.util.List;
import java.util.Map;
import java.util.Objects;
import java.util.stream.Collectors;
import lombok.RequiredArgsConstructor;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.transaction.support.TransactionTemplate;

/**
 * The complementary exams of a clinical record and their files (MEJ-11), only for the physiotherapist:
 * <ul>
 * <li>reading them is always possible and audited ({@code READ Exam} of each exam listed, {@code READ ExamFile} to
 * view a file and {@code EXPORT ExamFile} to download it);</li>
 * <li>adding or editing them needs a patient who can receive care ({@link PatientConsents#checkCareAllowed}), like the
 * rest of the record;</li>
 * <li>a file is checked and cleaned by {@link ExamFileProcessor} and stored encrypted with the clinical data key
 * (D67); only the multipart temporary file of the request, deleted when it ends, touches the disk. Exams and files are
 * never deleted (D70).</li>
 * </ul>
 */
@Service
@RequiredArgsConstructor
public class ExamService {

    static final String EXAM_ENTITY = "Exam";
    static final String FILE_ENTITY = "ExamFile";
    static final String EXAM_NOT_FOUND = "El examen no existe.";
    static final String FILE_NOT_FOUND = "El archivo no existe.";
    static final String FUTURE_DATE = "La fecha del examen no puede ser posterior a hoy.";
    static final String FOREIGN_TREATMENT = "El tratamiento no pertenece al historial del paciente.";
    static final String TOO_LARGE = "El archivo supera el tamaño máximo de %d MB.";
    static final String TOO_MANY_FILES = "Un examen admite hasta %d archivos.";

    /** Files of one exam at most: a study rarely needs more, and the database has a storage budget. */
    public static final int MAX_FILES_PER_EXAM = 10;

    private static final Logger log = LoggerFactory.getLogger(ExamService.class);

    private final ClinicalRecordRepository recordRepository;
    private final ExamRepository examRepository;
    private final ExamFileRepository fileRepository;
    private final ExamFileProcessor processor;
    private final ExamUploadGate gate;
    private final ClinicalDataCipher cipher;
    private final PatientDirectory patients;
    private final PatientConsents patientConsents;
    private final AuditLogService auditLogService;
    private final CurrentUserProvider currentUserProvider;
    private final AppProperties properties;
    private final Clock clock;
    private final TransactionTemplate transactionTemplate;

    /** The exams of the patient, the most recent first, with their files (without the bytes). */
    public record ExamsView(String editBlocked, List<TreatmentOption> treatments, List<ExamView> exams,
            long maxFileBytes) {
    }

    /** A treatment the exam can be linked to: its number in the record (1 for the oldest), start and status. */
    public record TreatmentOption(Long id, int number, LocalDate startDate, TreatmentStatus status,
            String diagnosisCode) {
    }

    public record ExamView(Exam exam, List<ExamFileInfo> files) {
    }

    /** A file decrypted to be sent, with the name it is downloaded with (never the original one). */
    public record FileContent(byte[] content, String contentType, String fileName) {

        /** The content is compared by its bytes, not by the array instance. */
        @Override
        public boolean equals(Object other) {
            return other instanceof FileContent file && Arrays.equals(content, file.content)
                    && contentType.equals(file.contentType) && fileName.equals(file.fileName);
        }

        @Override
        public int hashCode() {
            return 31 * Arrays.hashCode(content) + Objects.hash(contentType, fileName);
        }

        /** Never print the bytes. */
        @Override
        public String toString() {
            return "FileContent[" + contentType + "]";
        }
    }

    /**
     * Four reads (patient check, record with its treatments, exams and file metadata) and the audit insert.
     *
     * @throws ResourceNotFoundException if the patient does not exist or has no clinical record
     */
    @Transactional
    public ExamsView list(Long patientId) {
        ClinicalRecord record = recordWithTreatments(patientId);
        List<Exam> exams = examRepository.findByClinicalRecordIdOrderByExamDateDescIdDesc(record.getId());
        List<Long> ids = exams.stream().map(Exam::getId).toList();
        Map<Long, List<ExamFileInfo>> files = ids.isEmpty() ? Map.of()
                : fileRepository.findInfoByExamIds(ids).stream()
                        .collect(Collectors.groupingBy(ExamFileInfo::examId));
        auditLogService.recordAll(AuditAction.READ, EXAM_ENTITY, ids);
        return new ExamsView(patientConsents.careDenial(patientId).orElse(null), treatmentOptions(record),
                exams.stream().map(e -> new ExamView(e, files.getOrDefault(e.getId(), List.of()))).toList(),
                properties.exams().maxFileSize().toBytes());
    }

    /**
     * @throws ResourceNotFoundException if the patient does not exist or has no clinical record
     * @throws BusinessRuleException if the patient cannot receive care or the treatment is of another record
     */
    @Transactional
    public Exam create(Long patientId, ExamData data) {
        ClinicalRecord record = recordWithTreatments(patientId);
        patientConsents.checkCareAllowed(patientId);
        validate(record, data);
        Exam exam = examRepository.save(Exam.create(record.getId(), data, currentUserId(), clock.instant()));
        auditLogService.record(AuditAction.CREATE, EXAM_ENTITY, exam.getId());
        log.info("Exam created examId={} recordId={}", exam.getId(), record.getId());
        return exam;
    }

    /** Same data: nothing changes nor is audited. */
    @Transactional
    public ExamView update(Long patientId, Long examId, ExamData data) {
        ClinicalRecord record = recordWithTreatments(patientId);
        Exam exam = examOf(record, examId);
        patientConsents.checkCareAllowed(patientId);
        validate(record, data);
        if (exam.update(data, currentUserId(), clock.instant())) {
            auditLogService.record(AuditAction.UPDATE, EXAM_ENTITY, exam.getId());
            log.info("Exam updated examId={}", exam.getId());
        }
        return new ExamView(exam, fileRepository.findInfoByExamIds(List.of(exam.getId())));
    }

    /** The bytes of an uploaded file, read only when the upload gets its turn (the request keeps them until then). */
    @FunctionalInterface
    public interface UploadedBytes {

        byte[] read() throws IOException;
    }

    /**
     * Checks, cleans, encrypts and stores a file of the exam, audited as {@code CREATE ExamFile} (TEC-20):
     * <ol>
     * <li>a short transaction checks, with the size the request declares, that the exam can take the file, so a
     * missing exam, a patient without care, a file too large or a full exam answer at once, without waiting;</li>
     * <li>then the upload waits its turn in {@link ExamUploadGate}, outside any transaction (it holds no database
     * connection nor the row of the exam), whatever the type of the file: PDFs too;</li>
     * <li>inside the turn the bytes are read from the request, processed and encrypted, and a last transaction locks
     * the exam, checks again what may have changed meanwhile (the care of the patient, the number of files) and stores
     * the file. So only one upload has its bytes and their copies in memory at a time.</li>
     * </ol>
     *
     * @throws BusinessRuleException if the file is too large, of another type, unreadable, or the exam is full
     * @throws ec.rehabelite.shared.domain.ExternalServiceException if the upload does not get its turn (nothing is
     *         stored nor audited)
     */
    public ExamFileInfo addFile(Long patientId, Long examId, String originalName, long size, UploadedBytes bytes) {
        transactionTemplate.executeWithoutResult(status -> checkUpload(patientId, examId, size));
        String name = displayName(originalName);
        return gate.run(() -> {
            byte[] content = read(bytes);
            requireMaxSize(content.length);
            ProcessedFile processed = processor.process(name, content);
            byte[] encrypted = cipher.encryptBytes(processed.content());
            return transactionTemplate.execute(status -> store(patientId, examId, name, processed, encrypted));
        });
    }

    private static byte[] read(UploadedBytes bytes) {
        try {
            return bytes.read();
        } catch (IOException e) {
            throw new UncheckedIOException(e);
        }
    }

    private void checkUpload(Long patientId, Long examId, long size) {
        ClinicalRecord record = record(patientId);
        Exam exam = examOf(record, examId);
        patientConsents.checkCareAllowed(patientId);
        requireMaxSize(size);
        requireRoomFor(exam);
    }

    private void requireMaxSize(long size) {
        if (size > properties.exams().maxFileSize().toBytes()) {
            throw new BusinessRuleException(TOO_LARGE.formatted(properties.exams().maxFileSize().toMegabytes()));
        }
    }

    private ExamFileInfo store(Long patientId, Long examId, String name, ProcessedFile processed, byte[] encrypted) {
        ClinicalRecord record = record(patientId);
        Exam exam = examRepository.findForUpdate(examId)
                .filter(e -> e.getClinicalRecordId().equals(record.getId()))
                .orElseThrow(() -> new ResourceNotFoundException(EXAM_NOT_FOUND));
        patientConsents.checkCareAllowed(patientId);
        requireRoomFor(exam);
        Instant now = clock.instant();
        ExamFile file = fileRepository.save(ExamFile.of(exam.getId(), name, processed.contentType(),
                processed.content().length, processed.exifOrientation(), encrypted, currentUserId(), now));
        auditLogService.record(AuditAction.CREATE, FILE_ENTITY, file.getId());
        log.info("Exam file stored fileId={} examId={} contentType={} sizeBytes={}", file.getId(), exam.getId(),
                processed.contentType(), processed.content().length);
        return new ExamFileInfo(file.getId(), exam.getId(), name, file.getContentType(), file.getSizeBytes(),
                file.getExifOrientation(), now);
    }

    private void requireRoomFor(Exam exam) {
        if (fileRepository.countByExamId(exam.getId()) >= MAX_FILES_PER_EXAM) {
            throw new BusinessRuleException(TOO_MANY_FILES.formatted(MAX_FILES_PER_EXAM));
        }
    }

    /**
     * The decrypted file, audited as {@code READ ExamFile} to view it or {@code EXPORT ExamFile} to download it.
     *
     * @throws ResourceNotFoundException if the patient, record, exam or file does not exist or belongs to another
     */
    @Transactional
    public FileContent file(Long patientId, Long examId, Long fileId, boolean download) {
        ClinicalRecord record = record(patientId);
        Exam exam = examOf(record, examId);
        ExamFile file = fileRepository.findByIdAndExamId(fileId, exam.getId())
                .orElseThrow(() -> new ResourceNotFoundException(FILE_NOT_FOUND));
        byte[] content = cipher.decryptBytes(file.getContent());
        long position = fileRepository.positionInExam(exam.getId(), file.getId());
        auditLogService.record(download ? AuditAction.EXPORT : AuditAction.READ, FILE_ENTITY, file.getId());
        return new FileContent(content, file.getContentType(),
                "examen-" + exam.getId() + "-" + position + "." + extension(file.getContentType()));
    }

    private void validate(ClinicalRecord record, ExamData data) {
        if (data.examDate().isAfter(ClinicCalendar.today(clock))) {
            throw new InvalidRequestException(FUTURE_DATE);
        }
        if (data.treatmentId() != null
                && record.getTreatments().stream().noneMatch(t -> t.getId().equals(data.treatmentId()))) {
            throw new BusinessRuleException(FOREIGN_TREATMENT);
        }
    }

    private ClinicalRecord recordWithTreatments(Long patientId) {
        requirePatient(patientId);
        return recordRepository.findWithTreatmentsByPatientId(patientId)
                .orElseThrow(() -> new ResourceNotFoundException(ClinicalRecordService.PATIENT_WITHOUT_CLINICAL_RECORD));
    }

    private ClinicalRecord record(Long patientId) {
        requirePatient(patientId);
        return recordRepository.findByPatientId(patientId)
                .orElseThrow(() -> new ResourceNotFoundException(ClinicalRecordService.PATIENT_WITHOUT_CLINICAL_RECORD));
    }

    private void requirePatient(Long patientId) {
        if (patients.find(patientId).isEmpty()) {
            throw new ResourceNotFoundException(ClinicalRecordService.PATIENT_NOT_FOUND);
        }
    }

    private Exam examOf(ClinicalRecord record, Long examId) {
        return examRepository.findById(examId)
                .filter(e -> e.getClinicalRecordId().equals(record.getId()))
                .orElseThrow(() -> new ResourceNotFoundException(EXAM_NOT_FOUND));
    }

    private static List<TreatmentOption> treatmentOptions(ClinicalRecord record) {
        List<Treatment> oldestFirst = record.getTreatments().stream()
                .sorted(Comparator.comparing(Treatment::getStartDate).thenComparing(Treatment::getId))
                .toList();
        return java.util.stream.IntStream.range(0, oldestFirst.size())
                .mapToObj(i -> {
                    Treatment t = oldestFirst.get(i);
                    return new TreatmentOption(t.getId(), i + 1, t.getStartDate(), t.getStatus(),
                            t.getDiagnosis() == null ? null : t.getDiagnosis().getCode());
                })
                .sorted(Comparator.comparingInt(TreatmentOption::number).reversed())
                .toList();
    }

    /** The name shown in the list: without folders or control characters, at most 200 characters. */
    static String displayName(String originalName) {
        String name = originalName == null ? "" : originalName;
        name = name.substring(Math.max(name.lastIndexOf('/'), name.lastIndexOf('\\')) + 1);
        name = name.replaceAll("\\p{Cntrl}", "").strip();
        if (name.length() > 200) {
            int dot = name.lastIndexOf('.');
            String extension = dot > 0 && name.length() - dot <= 6 ? name.substring(dot) : "";
            name = name.substring(0, 200 - extension.length()) + extension;
        }
        return name.isEmpty() ? "archivo" : name;
    }

    private static String extension(String contentType) {
        return switch (contentType) {
            case ExamFileProcessor.PDF -> "pdf";
            case ExamFileProcessor.JPEG -> "jpg";
            default -> "png";
        };
    }

    private Long currentUserId() {
        return currentUserProvider.currentUserId()
                .orElseThrow(() -> new IllegalStateException("Exams need an authenticated user"));
    }

}
