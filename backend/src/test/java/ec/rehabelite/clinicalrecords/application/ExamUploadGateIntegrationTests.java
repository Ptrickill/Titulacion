package ec.rehabelite.clinicalrecords.application;

import static org.assertj.core.api.Assertions.assertThat;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.multipart;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import com.jayway.jsonpath.JsonPath;
import com.zaxxer.hikari.HikariDataSource;
import ec.rehabelite.AbstractIntegrationTest;
import ec.rehabelite.TestExamFiles;
import ec.rehabelite.TestPatients;
import ec.rehabelite.TestTreatments;
import ec.rehabelite.auth.Role;
import ec.rehabelite.auth.application.JwtTokenService;
import ec.rehabelite.auth.domain.User;
import ec.rehabelite.auth.domain.UserRepository;
import ec.rehabelite.shared.domain.ClinicCalendar;
import java.io.IOException;
import java.time.Clock;
import java.time.Instant;
import java.util.List;
import java.util.UUID;
import java.util.concurrent.CompletableFuture;
import java.util.concurrent.CountDownLatch;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import java.util.concurrent.TimeUnit;
import java.util.concurrent.atomic.AtomicBoolean;
import javax.sql.DataSource;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.webmvc.test.autoconfigure.AutoConfigureMockMvc;
import org.springframework.http.HttpHeaders;
import org.springframework.http.MediaType;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.mock.web.MockHttpServletResponse;
import org.springframework.mock.web.MockMultipartFile;
import org.springframework.test.context.TestPropertySource;
import org.springframework.test.web.servlet.MockMvc;

/**
 * TEC-20: an exam upload, whatever its type, waits its turn outside any transaction, and its bytes are read from the
 * request only inside the turn. The test holds the turn of {@link ExamUploadGate} itself to put the uploads in line;
 * the wait is 3 seconds instead of 2 minutes.
 */
@AutoConfigureMockMvc
@TestPropertySource(properties = "app.exams.processing-wait=3s")
class ExamUploadGateIntegrationTests extends AbstractIntegrationTest {

    @Autowired
    private MockMvc mockMvc;

    @Autowired
    private UserRepository userRepository;

    @Autowired
    private JwtTokenService tokenService;

    @Autowired
    private JdbcTemplate jdbc;

    @Autowired
    private DataSource dataSource;

    @Autowired
    private ExamUploadGate gate;

    @Autowired
    private Clock clock;

    /** Own threads: the common pool may have a single one on the CI runner, and these tasks block. */
    private final ExecutorService threads = Executors.newFixedThreadPool(4);
    private final CountDownLatch release = new CountDownLatch(1);
    private CompletableFuture<Void> holder;
    private User physio;
    private String base;

    @BeforeEach
    void setUp() {
        physio = userRepository.save(User.create("turno-" + UUID.randomUUID() + "@rehabelite.test", "not-a-real-hash",
                "Usuario de turnos", Role.PHYSIOTHERAPIST, null, Instant.now()));
        Long patientId = TestPatients.insert(jdbc, "Rosa", "Turnos");
        TestTreatments.insertRecord(jdbc, patientId);
        base = "/api/patients/" + patientId + "/clinical-record/exams";
    }

    @AfterEach
    void releaseTheTurn() throws Exception {
        release.countDown();
        if (holder != null) {
            holder.get(10, TimeUnit.SECONDS);
        }
        threads.shutdownNow();
    }

    @Test
    void twoSimultaneousUploadsToAnExamWithNineFilesStoreOnlyOne() throws Exception {
        Long examId = createExam();
        for (int i = 0; i < 9; i++) {
            assertThat(upload(examId, "placa-" + i + ".png").getStatus()).isEqualTo(201);
        }

        holdTheTurn();
        CompletableFuture<MockHttpServletResponse> first = CompletableFuture.supplyAsync(() -> upload(examId, "a.png"),
                threads);
        CompletableFuture<MockHttpServletResponse> second = CompletableFuture.supplyAsync(() -> upload(examId, "b.png"),
                threads);
        // Both passed the first check (9 files) and wait their turn
        waitUntilWaiting(2);
        release.countDown();

        List<Integer> statuses = List.of(first.get(30, TimeUnit.SECONDS).getStatus(),
                second.get(30, TimeUnit.SECONDS).getStatus());
        assertThat(statuses).containsExactlyInAnyOrder(201, 422);
        MockHttpServletResponse refused = first.get().getStatus() == 422 ? first.get() : second.get();
        assertThat(refused.getContentAsString()).contains("Un examen admite hasta 10 archivos.");
        assertThat(files(examId)).isEqualTo(10);
    }

    @Test
    void anUploadWaitingForItsTurnHoldsNoDatabaseConnection() throws Exception {
        Long examId = createExam();
        holdTheTurn();

        CompletableFuture<MockHttpServletResponse> waiting = CompletableFuture.supplyAsync(() -> upload(examId,
                "placa.png"), threads);
        waitUntilWaiting(1);
        HikariDataSource pool = dataSource.unwrap(HikariDataSource.class);
        assertThat(pool.getHikariPoolMXBean().getActiveConnections()).isZero();

        release.countDown();
        assertThat(waiting.get(30, TimeUnit.SECONDS).getStatus()).isEqualTo(201);
        assertThat(files(examId)).isEqualTo(1);
    }

    @Test
    void aPdfAlsoWaitsItsTurnAndItsBytesAreReadOnlyInsideIt() throws Exception {
        Long examId = createExam();
        holdTheTurn();
        AtomicBoolean read = new AtomicBoolean();

        CompletableFuture<MockHttpServletResponse> waiting = CompletableFuture.supplyAsync(() -> upload(examId,
                new ReadRecordingFile("informe.pdf", "application/pdf", TestExamFiles.pdfWithMetadata(), read)),
                threads);
        waitUntilWaiting(1);
        assertThat(read).isFalse();
        HikariDataSource pool = dataSource.unwrap(HikariDataSource.class);
        assertThat(pool.getHikariPoolMXBean().getActiveConnections()).isZero();

        release.countDown();
        assertThat(waiting.get(30, TimeUnit.SECONDS).getStatus()).isEqualTo(201);
        assertThat(read).isTrue();
        assertThat(files(examId)).isEqualTo(1);
    }

    @Test
    void aFileTheExamCannotTakeIsRefusedWithoutWaitingNorReadingIt() throws Exception {
        Long examId = createExam();
        holdTheTurn();
        AtomicBoolean read = new AtomicBoolean();

        MockHttpServletResponse response = upload(examId, new ReadRecordingFile("grande.pdf", "application/pdf",
                new byte[9 * 1024 * 1024], read));

        assertThat(response.getStatus()).isEqualTo(422);
        assertThat(response.getContentAsString()).contains("El archivo supera el tamaño máximo de 8 MB.");
        assertThat(read).isFalse();
        assertThat(gate.waiting()).isZero();
    }

    @Test
    void anUploadThatDoesNotGetItsTurnAnswers503AndLeavesNothing() throws Exception {
        Long examId = createExam();
        holdTheTurn();
        AtomicBoolean read = new AtomicBoolean();

        MockHttpServletResponse response = upload(examId, new ReadRecordingFile("informe.pdf", "application/pdf",
                TestExamFiles.pdfWithMetadata(), read));

        assertThat(response.getStatus()).isEqualTo(503);
        assertThat(JsonPath.<String>read(response.getContentAsString(), "$.detail")).isEqualTo(ExamUploadGate.BUSY);
        assertThat(read).isFalse();
        assertThat(files(examId)).isZero();
        assertThat(jdbc.queryForObject("SELECT count(*) FROM audit_logs WHERE user_id = ? AND entity_type = "
                + "'ExamFile'", Integer.class, physio.getId())).isZero();
    }

    // ----- helpers -----

    /** A file of the request that says when its bytes are read. */
    private static final class ReadRecordingFile extends MockMultipartFile {

        private final AtomicBoolean read;

        ReadRecordingFile(String name, String type, byte[] content, AtomicBoolean read) {
            super("file", name, type, content);
            this.read = read;
        }

        @Override
        public byte[] getBytes() throws IOException {
            read.set(true);
            return super.getBytes();
        }
    }

    private void holdTheTurn() throws InterruptedException {
        CountDownLatch held = new CountDownLatch(1);
        holder = CompletableFuture.runAsync(() -> gate.run(() -> {
            held.countDown();
            try {
                release.await(60, TimeUnit.SECONDS);
            } catch (InterruptedException e) {
                Thread.currentThread().interrupt();
            }
            return null;
        }), threads);
        assertThat(held.await(5, TimeUnit.SECONDS)).isTrue();
    }

    private void waitUntilWaiting(int count) throws InterruptedException {
        long deadline = System.nanoTime() + TimeUnit.SECONDS.toNanos(10);
        while (gate.waiting() < count && System.nanoTime() < deadline) {
            Thread.sleep(10);
        }
        assertThat(gate.waiting()).isEqualTo(count);
    }

    private Long createExam() throws Exception {
        String body = mockMvc.perform(post(base).header(HttpHeaders.AUTHORIZATION, bearer())
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("""
                                {"type":"XRAY","examDate":"%s","treatmentId":null,"zoneCode":null,"findings":null}"""
                                .formatted(ClinicCalendar.today(clock))))
                .andExpect(status().isCreated())
                .andReturn().getResponse().getContentAsString();
        return ((Number) JsonPath.read(body, "$.id")).longValue();
    }

    private MockHttpServletResponse upload(Long examId, String name) {
        return upload(examId, new MockMultipartFile("file", name, "image/png", TestExamFiles.image(20, 20, "png")));
    }

    private MockHttpServletResponse upload(Long examId, MockMultipartFile file) {
        try {
            return mockMvc.perform(multipart(base + "/{id}/files", examId)
                            .file(file)
                            .header(HttpHeaders.AUTHORIZATION, bearer()))
                    .andReturn().getResponse();
        } catch (Exception e) {
            throw new IllegalStateException(e);
        }
    }

    private int files(Long examId) {
        return jdbc.queryForObject("SELECT count(*) FROM exam_files WHERE exam_id = ?", Integer.class, examId);
    }

    private String bearer() {
        return "Bearer " + tokenService.issue(physio, Instant.now()).token();
    }

}
