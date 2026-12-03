package ec.rehabelite.clinicalrecords.web;

import static ec.rehabelite.clinicalrecords.web.ClinicalRecordIntegrationTests.recordBody;
import static ec.rehabelite.clinicalrecords.web.ClinicalRecordIntegrationTests.treatmentBody;
import static org.assertj.core.api.Assertions.assertThat;
import static org.hamcrest.Matchers.containsString;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.multipart;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.put;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.header;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import com.jayway.jsonpath.JsonPath;
import ec.rehabelite.AbstractIntegrationTest;
import ec.rehabelite.TestClinicalRecords;
import ec.rehabelite.TestExamFiles;
import ec.rehabelite.TestPatients;
import ec.rehabelite.auth.Role;
import ec.rehabelite.auth.application.JwtTokenService;
import ec.rehabelite.auth.domain.User;
import ec.rehabelite.auth.domain.UserRepository;
import ec.rehabelite.shared.crypto.ClinicalDataCipher;
import ec.rehabelite.shared.domain.ClinicCalendar;
import java.awt.image.BufferedImage;
import java.io.ByteArrayInputStream;
import java.nio.charset.StandardCharsets;
import java.time.Clock;
import java.time.Instant;
import java.time.LocalDate;
import java.util.List;
import java.util.Map;
import java.util.UUID;
import javax.imageio.ImageIO;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.webmvc.test.autoconfigure.AutoConfigureMockMvc;
import org.springframework.http.HttpHeaders;
import org.springframework.http.MediaType;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.mock.web.MockMultipartFile;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.test.web.servlet.ResultActions;
import org.springframework.test.web.servlet.request.AbstractMockHttpServletRequestBuilder;

/**
 * MEJ-11: the exams of the clinical record and their files. The files are synthetic ({@link TestExamFiles}): their
 * metadata must be gone, their bytes encrypted in the database, and every view or download audited.
 */
@AutoConfigureMockMvc
class ExamIntegrationTests extends AbstractIntegrationTest {

    @Autowired
    private MockMvc mockMvc;

    @Autowired
    private UserRepository userRepository;

    @Autowired
    private JwtTokenService tokenService;

    @Autowired
    private JdbcTemplate jdbc;

    @Autowired
    private ClinicalDataCipher cipher;

    @Autowired
    private Clock clock;

    private User physio;
    private Long patientId;
    private Long recordId;
    private Long treatmentId;
    private String base;

    @BeforeEach
    void setUp() throws Exception {
        physio = createUser(Role.PHYSIOTHERAPIST);
        patientId = TestPatients.insert(jdbc, "Rosa", "Exámenes");
        perform(physio, post("/api/patients/{id}/clinical-record", patientId)
                .contentType(MediaType.APPLICATION_JSON).content(recordBody(treatmentBody(6, 10, "M54.5"))))
                .andExpect(status().isCreated());
        TestClinicalRecords.assessAsBefore(jdbc, patientId, treatmentBody(6, 10, "M54.5"));
        recordId = jdbc.queryForObject("SELECT id FROM clinical_records WHERE patient_id = ?", Long.class, patientId);
        treatmentId = jdbc.queryForObject("SELECT id FROM treatments WHERE clinical_record_id = ?", Long.class,
                recordId);
        base = "/api/patients/" + patientId + "/clinical-record/exams";
    }

    @Test
    void anExamIsRegisteredEditedAndListedWithItsAudit() throws Exception {
        Long examId = createExam("MRI", "KNEE_FRONT_LEFT", "Rotura parcial del menisco medial");
        assertAudit("CREATE", "Exam", examId, 1);
        assertThat(jdbc.queryForObject("SELECT findings FROM exams WHERE id = ?", String.class, examId))
                .startsWith(ClinicalDataCipher.PREFIX);

        String today = ClinicCalendar.today(clock).toString();
        String body = examBody("MRI", today, treatmentId, "KNEE_FRONT_LEFT", "Rotura parcial del menisco medial");
        perform(physio, put(base + "/{id}", examId).contentType(MediaType.APPLICATION_JSON).content(body))
                .andExpect(status().isOk());
        assertAudit("UPDATE", "Exam", examId, 0);
        perform(physio, put(base + "/{id}", examId).contentType(MediaType.APPLICATION_JSON)
                .content(body.replace("medial", "lateral")))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.findings").value("Rotura parcial del menisco lateral"));
        assertAudit("UPDATE", "Exam", examId, 1);
        assertThat(jdbc.queryForObject("SELECT count(*) FROM exams_aud WHERE id = ?", Integer.class, examId))
                .isEqualTo(2);

        perform(physio, get(base))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.editBlocked").doesNotExist())
                .andExpect(jsonPath("$.maxFileBytes").value(8 * 1024 * 1024))
                .andExpect(jsonPath("$.maxFilesPerExam").value(10))
                .andExpect(jsonPath("$.treatments[0].id").value(treatmentId))
                .andExpect(jsonPath("$.treatments[0].number").value(1))
                .andExpect(jsonPath("$.exams[0].id").value(examId))
                .andExpect(jsonPath("$.exams[0].typeLabel").value("Resonancia magnética"))
                .andExpect(jsonPath("$.exams[0].zoneLabel").value("Rodilla izquierda (frente)"))
                .andExpect(jsonPath("$.exams[0].treatmentId").value(treatmentId))
                .andExpect(jsonPath("$.exams[0].files.length()").value(0));
        assertAudit("READ", "Exam", examId, 1);
    }

    @Test
    void theExamDataIsValidated() throws Exception {
        String tomorrow = ClinicCalendar.today(clock).plusDays(1).toString();
        perform(physio, post(base).contentType(MediaType.APPLICATION_JSON)
                .content(examBody("XRAY", tomorrow, null, null, null)))
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.errors[0].message").value("La fecha del examen no puede ser posterior a hoy."));
        perform(physio, post(base).contentType(MediaType.APPLICATION_JSON)
                .content(examBody("XRAY", LocalDate.now().minusDays(3).toString(), null, null, "x".repeat(501))))
                .andExpect(status().isBadRequest());
        Long otherTreatment = otherPatientsTreatment();
        perform(physio, post(base).contentType(MediaType.APPLICATION_JSON)
                .content(examBody("XRAY", ClinicCalendar.today(clock).toString(), otherTreatment, null, null)))
                .andExpect(status().isUnprocessableContent())
                .andExpect(jsonPath("$.detail").value("El tratamiento no pertenece al historial del paciente."));
        perform(physio, post(base).contentType(MediaType.APPLICATION_JSON)
                .content(examBody("DICOM", ClinicCalendar.today(clock).toString(), null, null, null)))
                .andExpect(status().isBadRequest());
    }

    @Test
    void aJpegIsStoredEncryptedWithoutItsMetadataAndEachViewOrDownloadIsAudited() throws Exception {
        Long examId = createExam("XRAY", null, null);
        byte[] original = TestExamFiles.jpegWithMetadata(160, 90, 6);

        String body = upload(examId, "IMG_" + TestExamFiles.SECRET + ".jpg", "image/jpeg", original)
                .andExpect(status().isCreated())
                .andExpect(jsonPath("$.contentType").value("image/jpeg"))
                .andExpect(jsonPath("$.exifOrientation").value(6))
                .andReturn().getResponse().getContentAsString();
        Long fileId = ((Number) JsonPath.read(body, "$.id")).longValue();
        assertAudit("CREATE", "ExamFile", fileId, 1);

        // In the database: the name and the bytes are encrypted, nothing of the file can be read
        Map<String, Object> row = jdbc.queryForMap("SELECT original_name, content FROM exam_files WHERE id = ?",
                fileId);
        assertThat((String) row.get("original_name")).startsWith(ClinicalDataCipher.PREFIX);
        byte[] stored = (byte[]) row.get("content");
        assertThat(new String(stored, 0, 4, StandardCharsets.US_ASCII)).isEqualTo("enc1");
        assertThat(TestExamFiles.contains(stored, "JFIF")).isFalse();
        assertThat(TestExamFiles.contains(stored, TestExamFiles.SECRET)).isFalse();
        byte[] decrypted = cipher.decryptBytes(stored);
        assertThat(TestExamFiles.hasJpegMetadata(decrypted)).isFalse();

        byte[] viewed = perform(physio, get(base + "/{e}/files/{f}", examId, fileId))
                .andExpect(status().isOk())
                .andExpect(header().string(HttpHeaders.CONTENT_TYPE, "image/jpeg"))
                .andExpect(header().string(HttpHeaders.CACHE_CONTROL, "no-store"))
                .andExpect(header().string("X-Content-Type-Options", "nosniff"))
                .andExpect(header().string("Content-Security-Policy", containsString("sandbox")))
                .andExpect(header().string(HttpHeaders.CONTENT_DISPOSITION,
                        "inline; filename=\"examen-" + examId + "-1.jpg\""))
                .andReturn().getResponse().getContentAsByteArray();
        assertThat(viewed).isEqualTo(decrypted);
        assertThat(TestExamFiles.contains(viewed, TestExamFiles.SECRET)).isFalse();
        BufferedImage image = ImageIO.read(new ByteArrayInputStream(viewed));
        assertThat(image.getWidth()).isEqualTo(160);
        assertAudit("READ", "ExamFile", fileId, 1);

        perform(physio, get(base + "/{e}/files/{f}", examId, fileId).param("disposition", "attachment"))
                .andExpect(status().isOk())
                .andExpect(header().string(HttpHeaders.CONTENT_DISPOSITION,
                        "attachment; filename=\"examen-" + examId + "-1.jpg\""));
        assertAudit("EXPORT", "ExamFile", fileId, 1);

        perform(physio, get(base)).andExpect(jsonPath("$.exams[0].files[0].originalName")
                .value("IMG_" + TestExamFiles.SECRET + ".jpg"));
    }

    @Test
    void imagesAreReducedAndPdfsLoseTheirMetadata() throws Exception {
        Long examId = createExam("MEDICAL_REPORT", null, "Informe del traumatólogo");

        upload(examId, "placa.png", "image/png", TestExamFiles.pngWithMetadata(2600, 1300))
                .andExpect(status().isCreated())
                .andExpect(jsonPath("$.contentType").value("image/png"));
        upload(examId, "informe.pdf", "application/pdf", TestExamFiles.pdfWithMetadata())
                .andExpect(status().isCreated())
                .andExpect(jsonPath("$.contentType").value("application/pdf"));

        List<Map<String, Object>> files = jdbc.queryForList(
                "SELECT id, content FROM exam_files WHERE exam_id = ? ORDER BY id", examId);
        byte[] png = cipher.decryptBytes((byte[]) files.get(0).get("content"));
        BufferedImage image = ImageIO.read(new ByteArrayInputStream(png));
        assertThat(image.getWidth()).isEqualTo(2000);
        assertThat(image.getHeight()).isEqualTo(1000);
        assertThat(TestExamFiles.contains(png, TestExamFiles.SECRET)).isFalse();
        byte[] pdf = cipher.decryptBytes((byte[]) files.get(1).get("content"));
        assertThat(TestExamFiles.contains(pdf, TestExamFiles.SECRET)).isFalse();

        Long pdfId = ((Number) files.get(1).get("id")).longValue();
        perform(physio, get(base + "/{e}/files/{f}", examId, pdfId).param("disposition", "attachment"))
                .andExpect(header().string(HttpHeaders.CONTENT_TYPE, "application/pdf"))
                .andExpect(header().string(HttpHeaders.CONTENT_DISPOSITION,
                        "attachment; filename=\"examen-" + examId + "-2.pdf\""));
    }

    @Test
    void aFakeTypeAnEncryptedPdfOrATooLargeFileIsRefusedAndNothingIsStored() throws Exception {
        Long examId = createExam("LABORATORY", null, null);

        upload(examId, "resultado.pdf", "application/pdf", "MZ not a pdf".getBytes(StandardCharsets.US_ASCII))
                .andExpect(status().isUnprocessableContent())
                .andExpect(jsonPath("$.detail").value("Solo se admiten archivos PDF, JPG o PNG."));
        upload(examId, "foto.jpg", "image/jpeg", TestExamFiles.image(30, 30, "png"))
                .andExpect(status().isUnprocessableContent())
                .andExpect(jsonPath("$.detail").value(containsString("no coincide con su contenido")));
        upload(examId, "resultado.pdf", "application/pdf", TestExamFiles.encryptedPdf())
                .andExpect(status().isUnprocessableContent())
                .andExpect(jsonPath("$.detail")
                        .value("El PDF está protegido con contraseña o cifrado. Adjunte una copia sin protección."));
        byte[] tooLarge = new byte[8 * 1024 * 1024 + 1];
        System.arraycopy(TestExamFiles.image(10, 10, "png"), 0, tooLarge, 0, 8);
        upload(examId, "grande.png", "image/png", tooLarge)
                .andExpect(status().isUnprocessableContent())
                .andExpect(jsonPath("$.detail").value("El archivo supera el tamaño máximo de 8 MB."));

        assertThat(jdbc.queryForObject("SELECT count(*) FROM exam_files WHERE exam_id = ?", Integer.class, examId))
                .isZero();
        assertAudit("CREATE", "ExamFile", null, 0);
    }

    @Test
    void onlyThePhysiotherapistUsesTheExamsAndAnotherPatientsFileIsNotFound() throws Exception {
        Long examId = createExam("XRAY", null, null);
        String body = upload(examId, "placa.png", "image/png", TestExamFiles.image(20, 20, "png"))
                .andReturn().getResponse().getContentAsString();
        Long fileId = ((Number) JsonPath.read(body, "$.id")).longValue();

        for (Role role : List.of(Role.ADMINISTRATOR, Role.OPERATIONS_DIRECTOR, Role.PATIENT)) {
            User user = createUser(role);
            perform(user, get(base)).andExpect(status().isForbidden());
            perform(user, get(base + "/{e}/files/{f}", examId, fileId)).andExpect(status().isForbidden());
        }

        Long otherPatient = TestPatients.insert(jdbc, "Luis", "Otro");
        perform(physio, post("/api/patients/{id}/clinical-record", otherPatient)
                .contentType(MediaType.APPLICATION_JSON).content(recordBody(treatmentBody(5, 8, "M54.5"))))
                .andExpect(status().isCreated());
        perform(physio, get("/api/patients/{p}/clinical-record/exams/{e}/files/{f}", otherPatient, examId, fileId))
                .andExpect(status().isNotFound())
                .andExpect(jsonPath("$.detail").value("El examen no existe."));
        perform(physio, get(base + "/{e}/files/{f}", examId, fileId + 1_000_000))
                .andExpect(status().isNotFound());
        perform(physio, get("/api/patients/{p}/clinical-record/exams", TestPatients.insert(jdbc, "Sin", "Historial")))
                .andExpect(status().isNotFound())
                .andExpect(jsonPath("$.detail").value("El paciente no tiene historial clínico."));
    }

    @Test
    void aPatientWithoutConsentKeepsTheExamsReadableButReceivesNoNewOnes() throws Exception {
        Long examId = createExam("ULTRASOUND", null, null);
        jdbc.update("UPDATE patient_consents SET revoked_at = now(), revoked_by = ?, revocation_channel = "
                + "'PHYSICAL_SIGNATURE' WHERE patient_id = ? AND revoked_at IS NULL", physio.getId(), patientId);

        perform(physio, get(base))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.editBlocked").value(containsString("consentimiento")))
                .andExpect(jsonPath("$.exams[0].id").value(examId));
        perform(physio, post(base).contentType(MediaType.APPLICATION_JSON)
                .content(examBody("XRAY", ClinicCalendar.today(clock).toString(), null, null, null)))
                .andExpect(status().isUnprocessableContent());
        upload(examId, "placa.png", "image/png", TestExamFiles.image(20, 20, "png"))
                .andExpect(status().isUnprocessableContent());
    }

    @Test
    void theClinicalExportListsTheExamsButNeverTheirFiles() throws Exception {
        Long examId = createExam("CT", "HEAD_FRONT", "Sin hallazgos agudos");
        upload(examId, "tac.png", "image/png", TestExamFiles.image(20, 20, "png")).andExpect(status().isCreated());

        String json = perform(physio, get("/api/patients/{id}/clinical-record/export.json", patientId))
                .andExpect(status().isOk())
                .andReturn().getResponse().getContentAsString();
        assertThat(JsonPath.<String>read(json, "$.clinicalRecord.exams[0].title")).startsWith("Tomografía · ");
        assertThat(JsonPath.<List<String>>read(json, "$.clinicalRecord.exams[0].entries[*].value"))
                .contains("Tomografía", "Tratamiento 1", "Cabeza y cara (frente)", "Sin hallazgos agudos",
                        "1 archivo");
        assertThat(json).doesNotContain("tac.png").doesNotContain("iVBOR");
    }

    @Test
    void theDirectorSeesTheStorageOfTheExamsAgainstItsBudget() throws Exception {
        Long examId = createExam("XRAY", null, null);
        upload(examId, "placa.png", "image/png", TestExamFiles.image(20, 20, "png")).andExpect(status().isCreated());
        User director = createUser(Role.OPERATIONS_DIRECTOR);

        perform(director, get("/api/operations/exam-storage"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.usedBytes").isNumber())
                .andExpect(jsonPath("$.files").isNumber())
                .andExpect(jsonPath("$.budgetBytes").value(800L * 1024 * 1024))
                .andExpect(jsonPath("$.alertPercent").value(80))
                .andExpect(jsonPath("$.alert").value(false));
        perform(physio, get("/api/operations/exam-storage")).andExpect(status().isForbidden());
        assertThat(jdbc.queryForObject("SELECT count(*) FROM audit_logs WHERE user_id = ?", Integer.class,
                director.getId())).isZero();
    }

    // ----- helpers -----

    private Long createExam(String type, String zone, String findings) throws Exception {
        String body = perform(physio, post(base).contentType(MediaType.APPLICATION_JSON)
                .content(examBody(type, ClinicCalendar.today(clock).toString(), treatmentId, zone, findings)))
                .andExpect(status().isCreated())
                .andReturn().getResponse().getContentAsString();
        return ((Number) JsonPath.read(body, "$.id")).longValue();
    }

    private ResultActions upload(Long examId, String name, String type, byte[] bytes) throws Exception {
        return perform(physio, multipart(base + "/{id}/files", examId)
                .file(new MockMultipartFile("file", name, type, bytes)));
    }

    private Long otherPatientsTreatment() throws Exception {
        Long other = TestPatients.insert(jdbc, "Ana", "Ajena");
        perform(physio, post("/api/patients/{id}/clinical-record", other)
                .contentType(MediaType.APPLICATION_JSON).content(recordBody(treatmentBody(5, 8, "M54.5"))))
                .andExpect(status().isCreated());
        return jdbc.queryForObject("""
                SELECT t.id FROM treatments t JOIN clinical_records r ON r.id = t.clinical_record_id
                WHERE r.patient_id = ?""", Long.class, other);
    }

    private static String examBody(String type, String date, Long treatment, String zone, String findings) {
        return """
                {"type":"%s","examDate":"%s","treatmentId":%s,"zoneCode":%s,"findings":%s}"""
                .formatted(type, date, treatment, zone == null ? "null" : "\"" + zone + "\"",
                        findings == null ? "null" : "\"" + findings + "\"");
    }

    private void assertAudit(String action, String entity, Long id, int expected) {
        Integer count = id == null
                ? jdbc.queryForObject("SELECT count(*) FROM audit_logs WHERE user_id = ? AND action = ? "
                        + "AND entity_type = ?", Integer.class, physio.getId(), action, entity)
                : jdbc.queryForObject("SELECT count(*) FROM audit_logs WHERE user_id = ? AND action = ? "
                        + "AND entity_type = ? AND entity_id = ?", Integer.class, physio.getId(), action, entity, id);
        assertThat(count).as("%s %s %s", action, entity, id).isEqualTo(expected);
    }

    private ResultActions perform(User user, AbstractMockHttpServletRequestBuilder<?> request) throws Exception {
        return mockMvc.perform(request.header(HttpHeaders.AUTHORIZATION,
                "Bearer " + tokenService.issue(user, Instant.now()).token()));
    }

    private User createUser(Role role) {
        return userRepository.save(User.create("examenes-" + UUID.randomUUID() + "@rehabelite.test",
                "not-a-real-hash", "Usuario de exámenes", role, null, Instant.now()));
    }

}
