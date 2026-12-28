package ec.rehabelite.aisummary.application;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import com.sun.net.httpserver.HttpServer;
import ec.rehabelite.shared.config.AppProperties;
import java.io.IOException;
import java.io.InputStream;
import java.net.InetAddress;
import java.net.InetSocketAddress;
import java.nio.charset.StandardCharsets;
import java.time.Duration;
import java.util.List;
import java.util.Queue;
import java.util.concurrent.ConcurrentLinkedQueue;
import java.util.concurrent.CopyOnWriteArrayList;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.springframework.boot.test.system.CapturedOutput;
import org.springframework.boot.test.system.OutputCaptureExtension;
import tools.jackson.databind.JsonNode;
import tools.jackson.databind.json.JsonMapper;

/**
 * HU-16: the Claude adapter against a local HTTP server of the JDK (it never calls Anthropic). It sends the input with
 * the system prompt, the JSON schema of the nine sections, the configured effort and the server-side fallback; above
 * 16000 max tokens it streams. A refusal, a truncated or malformed answer, an error status or a timeout is a
 * {@link SummaryGenerationException}, and neither the input nor the answer reach the exception or the logs.
 */
@ExtendWith(OutputCaptureExtension.class)
class ClaudeSummaryGeneratorTests {

    private static final String API_KEY = "test-only-anthropic-key";
    private static final String INPUT = "Tratamiento\n- Diagnóstico CIE-10: M54.5 Lumbago no especificado\n"
            + "Sesiones registradas (1)\nSesión 1 · día 1 del tratamiento · Realizada · EVA 6/10";
    private static final String SECTIONS_JSON = "{\"synthesis\":\"Mejora desde la sesión 1.\","
            + "\"initialState\":\"EVA 6 (valoración inicial).\","
            + "\"painEvolution\":\"La EVA bajó de 6 a 4 en la sesión 3.\","
            + "\"functionalEvolution\":\"Sin dato: reevaluaciones.\",\"treatmentResponse\":\"Tolerancia buena.\","
            + "\"interventions\":\"Terapia manual.\",\"goals\":\"Sin dato: objetivos.\","
            + "\"attendance\":\"Tres sesiones realizadas de diez.\",\"pointsToReview\":\"Revisar la meta.\"}";

    private final JsonMapper json = JsonMapper.builder().build();
    private final ExecutorService serverThreads = Executors.newCachedThreadPool();
    private final List<Exchange> received = new CopyOnWriteArrayList<>();
    private final Queue<Answer> answers = new ConcurrentLinkedQueue<>();
    private HttpServer server;

    private record Exchange(String path, String apiKey, String beta, String body) {
    }

    private record Answer(int status, String contentType, String body, Duration delay) {
    }

    @BeforeEach
    void startServer() throws IOException {
        server = HttpServer.create(new InetSocketAddress(InetAddress.getLoopbackAddress(), 0), 0);
        server.setExecutor(serverThreads);
        server.createContext("/", exchange -> {
            try (InputStream body = exchange.getRequestBody()) {
                received.add(new Exchange(exchange.getRequestURI().getPath(),
                        keyOf(exchange.getRequestHeaders().getFirst("x-api-key"),
                                exchange.getRequestHeaders().getFirst("Authorization")),
                        exchange.getRequestHeaders().getFirst("anthropic-beta"),
                        new String(body.readAllBytes(), StandardCharsets.UTF_8)));
            }
            Answer answer = answers.size() > 1 ? answers.poll() : answers.peek();
            try {
                Thread.sleep(answer.delay().toMillis());
            } catch (InterruptedException ex) {
                Thread.currentThread().interrupt();
                return;
            }
            byte[] bytes = answer.body().getBytes(StandardCharsets.UTF_8);
            exchange.getResponseHeaders().add("Content-Type", answer.contentType());
            exchange.sendResponseHeaders(answer.status(), bytes.length);
            exchange.getResponseBody().write(bytes);
            exchange.close();
        });
        server.start();
    }

    @AfterEach
    void stopServer() {
        server.stop(0);
        serverThreads.shutdownNow();
    }

    @Test
    void sendsTheInputWithTheSchemaTheEffortAndTheFallbackAndReadsTheSections(CapturedOutput output) {
        answers.add(json(200, message("end_turn", SECTIONS_JSON)));

        SummaryGenerator.GeneratedSummary summary;
        try (ClaudeSummaryGenerator generator = generator(16000, Duration.ofSeconds(10))) {
            assertThat(generator.available()).isTrue();
            summary = generator.generate(INPUT);
        }

        assertThat(summary.model()).isEqualTo("claude-opus-5-5");
        assertThat(text(summary, "painEvolution")).isEqualTo("La EVA bajó de 6 a 4 en la sesión 3.");
        assertThat(text(summary, "pointsToReview")).isEqualTo("Revisar la meta.");
        assertThat(received).hasSize(1);
        Exchange exchange = received.getFirst();
        assertThat(exchange.path()).isEqualTo("/v1/messages");
        assertThat(exchange.apiKey()).isEqualTo(API_KEY);
        assertThat(exchange.beta()).contains(ClaudeSummaryGenerator.FALLBACK_BETA);
        JsonNode body = json.readTree(exchange.body());
        assertThat(body.get("model").asString()).isEqualTo("claude-opus-5-5");
        assertThat(body.get("max_tokens").asInt()).isEqualTo(16000);
        assertThat(body.has("stream")).isFalse();
        assertThat(body.get("fallbacks").asString()).isEqualTo("default");
        assertThat(body.get("output_config").get("effort").asString()).isEqualTo("medium");
        JsonNode format = body.get("output_config").get("format");
        assertThat(format.get("type").asString()).isEqualTo("json_schema");
        assertThat(format.get("schema").get("required").valueStream().map(JsonNode::asString).toList())
                .containsExactlyElementsOf(SummaryFormat.CURRENT.sections().stream().map(SummaryFormat.Section::key)
                        .toList())
                .hasSize(9);
        assertThat(format.get("schema").get("additionalProperties").asBoolean()).isFalse();
        assertThat(body.get("system").toString()).contains("no inventes", "Sin dato: ", "(reevaluación 2)",
                "No propongas diagnósticos ni indiques tratamientos", "sin Markdown");
        assertThat(body.get("messages").get(0).get("role").asString()).isEqualTo("user");
        assertThat(body.get("messages").get(0).toString()).contains("M54.5 Lumbago no especificado");
        assertThat(output).doesNotContain(API_KEY, "Lumbago", "La EVA bajó");
    }

    @Test
    void aboveSixteenThousandTokensTheRequestStreams() {
        answers.add(new Answer(200, "text/event-stream", stream(SECTIONS_JSON), Duration.ZERO));

        SummaryGenerator.GeneratedSummary summary;
        try (ClaudeSummaryGenerator generator = generator(20000, Duration.ofSeconds(10))) {
            summary = generator.generate(INPUT);
        }

        assertThat(json.readTree(received.getFirst().body()).get("stream").asBoolean()).isTrue();
        assertThat(text(summary, "attendance")).isEqualTo("Tres sesiones realizadas de diez.");
        assertThat(summary.model()).isEqualTo("claude-opus-5-5");
    }

    @Test
    void aRefusalIsAFailureWithoutTheInput(CapturedOutput output) {
        answers.add(json(200, message("refusal", "")));

        try (ClaudeSummaryGenerator generator = generator(16000, Duration.ofSeconds(10))) {
            assertThatThrownBy(() -> generator.generate(INPUT))
                    .isInstanceOf(SummaryGenerationException.class)
                    .hasMessageContaining("refusal")
                    .hasMessageNotContaining("Lumbago");
        }
        assertThat(output).contains("stopReason=refusal").doesNotContain("Lumbago");
    }

    @Test
    void aTruncatedAnswerIsAFailure() {
        answers.add(json(200, message("max_tokens", "{\"painEvolution\":\"La EVA")));

        try (ClaudeSummaryGenerator generator = generator(16000, Duration.ofSeconds(10))) {
            assertThatThrownBy(() -> generator.generate(INPUT))
                    .isInstanceOf(SummaryGenerationException.class)
                    .hasMessageContaining("max_tokens");
        }
    }

    @Test
    void anAnswerThatIsNotTheSchemaIsAFailure(CapturedOutput output) {
        answers.add(json(200, message("end_turn", "La EVA bajó de 6 a 4")));

        try (ClaudeSummaryGenerator generator = generator(16000, Duration.ofSeconds(10))) {
            assertThatThrownBy(() -> generator.generate(INPUT))
                    .isInstanceOf(SummaryGenerationException.class)
                    .hasMessage("malformed answer");
        }
        assertThat(output).doesNotContain("La EVA bajó");
    }

    @Test
    void anAnswerWithAnEmptySectionIsAFailure() {
        answers.add(json(200, message("end_turn", SECTIONS_JSON.replace("Revisar la meta.", " "))));

        try (ClaudeSummaryGenerator generator = generator(16000, Duration.ofSeconds(10))) {
            assertThatThrownBy(() -> generator.generate(INPUT))
                    .isInstanceOf(SummaryGenerationException.class)
                    .hasMessage("incomplete answer");
        }
    }

    @Test
    void anAnswerWithoutASectionOrWithAnotherOneIsAFailure() {
        for (String body : List.of(SECTIONS_JSON.replace("\"goals\"", "\"objectives\""),
                RecordingSummaryGenerator.V1_CONTENT, "[]")) {
            answers.clear();
            answers.add(json(200, message("end_turn", body)));
            try (ClaudeSummaryGenerator generator = generator(16000, Duration.ofSeconds(10))) {
                assertThatThrownBy(() -> generator.generate(INPUT)).hasMessage("incomplete answer");
            }
        }
    }

    @Test
    void aServerErrorIsAFailureWithItsStatusAndIsNotRetried(CapturedOutput output) {
        answers.add(json(529, "{\"type\":\"error\",\"error\":{\"type\":\"overloaded_error\",\"message\":\"x\"}}"));

        try (ClaudeSummaryGenerator generator = generator(16000, Duration.ofSeconds(10))) {
            assertThatThrownBy(() -> generator.generate(INPUT))
                    .isInstanceOf(SummaryGenerationException.class)
                    .hasMessageContaining("529");
        }
        assertThat(received).hasSize(1);
        assertThat(output).contains("status=529").doesNotContain("Lumbago", API_KEY);
    }

    @Test
    void aRejectedRequestIsNotRetried() {
        answers.add(json(400, "{\"type\":\"error\",\"error\":{\"type\":\"invalid_request_error\",\"message\":\"x\"}}"));

        try (ClaudeSummaryGenerator generator = generator(16000, Duration.ofSeconds(10))) {
            assertThatThrownBy(() -> generator.generate(INPUT))
                    .isInstanceOf(SummaryGenerationException.class)
                    .hasMessageContaining("400");
        }
        assertThat(received).hasSize(1);
    }

    @Test
    void anAnswerSlowerThanTheTimeoutIsAFailureAndIsNotRetried() {
        answers.add(new Answer(200, "application/json", message("end_turn", SECTIONS_JSON), Duration.ofSeconds(5)));
        long start = System.nanoTime();

        try (ClaudeSummaryGenerator generator = generator(16000, Duration.ofMillis(300))) {
            assertThatThrownBy(() -> generator.generate(INPUT))
                    .isInstanceOf(SummaryGenerationException.class)
                    .hasMessageNotContaining("Lumbago");
        }
        assertThat(Duration.ofNanos(System.nanoTime() - start)).isLessThan(Duration.ofSeconds(5));
        assertThat(received).hasSize(1);
    }

    @Test
    void withoutAnApiKeyItIsNotAvailableAndSendsNothing() {
        try (ClaudeSummaryGenerator generator = new ClaudeSummaryGenerator(properties(null, 16000,
                Duration.ofSeconds(10)), json)) {
            assertThat(generator.available()).isFalse();
            assertThatThrownBy(() -> generator.generate(INPUT)).isInstanceOf(SummaryGenerationException.class);
        }
        assertThat(received).isEmpty();
    }

    @Test
    void theSettingsNeverPrintTheApiKey() {
        assertThat(properties(API_KEY, 16000, Duration.ofSeconds(10)).toString()).doesNotContain(API_KEY);
    }

    private static String text(SummaryGenerator.GeneratedSummary summary, String key) {
        return summary.sections().sections().stream().filter(s -> s.key().equals(key)).findFirst().orElseThrow()
                .text();
    }

    private ClaudeSummaryGenerator generator(int maxTokens, Duration timeout) {
        return new ClaudeSummaryGenerator(properties(API_KEY, maxTokens, timeout), json);
    }

    private AppProperties.Ai properties(String apiKey, int maxTokens, Duration timeout) {
        return new AppProperties.Ai(apiKey, "claude-opus-5-5",
                "http://" + server.getAddress().getHostString() + ":" + server.getAddress().getPort(), timeout,
                maxTokens, "medium");
    }

    /** The SDK sends the key as x-api-key or as a bearer token, depending on its version. */
    private static String keyOf(String apiKeyHeader, String authorization) {
        if (apiKeyHeader != null) {
            return apiKeyHeader;
        }
        return authorization != null && authorization.startsWith("Bearer ")
                ? authorization.substring("Bearer ".length()) : null;
    }

    private static Answer json(int status, String body) {
        return new Answer(status, "application/json", body, Duration.ZERO);
    }

    private String message(String stopReason, String text) {
        return "{\"id\":\"msg_test\",\"type\":\"message\",\"role\":\"assistant\",\"model\":\"claude-opus-5-5\","
                + "\"content\":[{\"type\":\"text\",\"text\":" + json.writeValueAsString(text) + "}],"
                + "\"stop_reason\":\"" + stopReason + "\",\"stop_sequence\":null,"
                + "\"usage\":{\"input_tokens\":120,\"output_tokens\":80}}";
    }

    private String stream(String text) {
        String half = text.substring(0, text.length() / 2);
        String rest = text.substring(text.length() / 2);
        return event("message_start", "{\"type\":\"message_start\",\"message\":{\"id\":\"msg_test\",\"type\":\"message\","
                + "\"role\":\"assistant\",\"model\":\"claude-opus-5-5\",\"content\":[],\"stop_reason\":null,"
                + "\"stop_sequence\":null,\"usage\":{\"input_tokens\":120,\"output_tokens\":1}}}")
                + event("content_block_start", "{\"type\":\"content_block_start\",\"index\":0,"
                        + "\"content_block\":{\"type\":\"text\",\"text\":\"\"}}")
                + event("content_block_delta", "{\"type\":\"content_block_delta\",\"index\":0,"
                        + "\"delta\":{\"type\":\"text_delta\",\"text\":" + json.writeValueAsString(half) + "}}")
                + event("content_block_delta", "{\"type\":\"content_block_delta\",\"index\":0,"
                        + "\"delta\":{\"type\":\"text_delta\",\"text\":" + json.writeValueAsString(rest) + "}}")
                + event("content_block_stop", "{\"type\":\"content_block_stop\",\"index\":0}")
                + event("message_delta", "{\"type\":\"message_delta\",\"delta\":{\"stop_reason\":\"end_turn\","
                        + "\"stop_sequence\":null},\"usage\":{\"output_tokens\":80}}")
                + event("message_stop", "{\"type\":\"message_stop\"}");
    }

    private static String event(String name, String data) {
        return "event: " + name + "\ndata: " + data + "\n\n";
    }

}
