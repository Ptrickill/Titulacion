package ec.rehabelite.aisummary.application;

import com.anthropic.client.AnthropicClient;
import com.anthropic.client.okhttp.AnthropicOkHttpClient;
import com.anthropic.core.JsonValue;
import com.anthropic.core.http.StreamResponse;
import com.anthropic.errors.AnthropicException;
import com.anthropic.errors.AnthropicServiceException;
import com.anthropic.helpers.MessageAccumulator;
import com.anthropic.models.messages.ContentBlock;
import com.anthropic.models.messages.JsonOutputFormat;
import com.anthropic.models.messages.Message;
import com.anthropic.models.messages.MessageCreateParams;
import com.anthropic.models.messages.OutputConfig;
import com.anthropic.models.messages.RawMessageStreamEvent;
import com.anthropic.models.messages.StopReason;
import ec.rehabelite.shared.config.AppProperties;
import java.util.Collections;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.stream.Collectors;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import tools.jackson.core.JacksonException;
import tools.jackson.databind.json.JsonMapper;

/**
 * Adapter of {@link SummaryGenerator} with the official Anthropic SDK (HU-16, D101, adjustments B and C). It asks for
 * the nine sections with a JSON schema ({@code output_config.format}), the configured effort and the configured timeout;
 * above 16000 max tokens it streams. A request is never retried (MEJ-24): after a timeout the model may have already
 * written, and been paid for, an answer nobody read. A refusal of the model is answered by the server-side
 * fallback model ({@code fallbacks: "default"}). Without an API key it is not available and never builds a client.
 * <p>
 * Nothing about the input or the answer reaches the logs or the exception: only the HTTP status or the type of the
 * failure.
 */
class ClaudeSummaryGenerator implements SummaryGenerator, AutoCloseable {

    /** Above this many output tokens the request streams, so a long answer does not hit an HTTP timeout. */
    static final long STREAMING_THRESHOLD = 16_000;
    static final String FALLBACK_BETA = "server-side-fallback-2026-07-01";

    static final String SYSTEM_PROMPT = """
            Eres un asistente que redacta resúmenes clínicos para los fisioterapeutas de una clínica de fisioterapia. \
            Recibirás solo datos codificados de un tratamiento, de sus valoraciones y de sus sesiones, sin datos que \
            identifiquen al paciente. Los porcentajes, los grados, los cambios y las metas alcanzadas ya vienen \
            calculados por el sistema: úsalos tal como llegan y no los recalcules.

            Escribe en español, en tono clínico y conciso, un resumen en nueve secciones:
            synthesis: síntesis del caso y de su evolución, en tres a cinco oraciones.
            initialState: estado inicial, con la anamnesis, los antecedentes, la valoración inicial y la EVA inicial.
            painEvolution: evolución del dolor según la EVA y el mapa del dolor por zonas.
            functionalEvolution: evolución de la goniometría, la fuerza, las pruebas especiales y las escalas entre \
            valoraciones y en las mediciones de las sesiones.
            treatmentResponse: respuesta al tratamiento, con la comparación con la sesión anterior y la tolerancia.
            interventions: intervenciones aplicadas, material, tipos de equipo y ejercicios para casa.
            goals: objetivos, con su meta, su valor actual y su estado.
            attendance: sesiones realizadas, reprogramadas y no asistidas frente a las planificadas, y si hay una \
            reevaluación pendiente.
            pointsToReview: puntos que el fisioterapeuta podría revisar: alertas, cambios llamativos, datos que se \
            contradicen y los datos que faltan.

            Reglas:
            Usa solo los datos recibidos; no inventes, no supongas ni completes ninguno.
            Cita entre paréntesis el dato en que se apoya cada afirmación, por ejemplo (sesión 12), (valoración \
            inicial) o (reevaluación 2).
            Si falta un dato que la sección necesita, escribe "Sin dato: " y cuál falta, y menciónalo también en \
            pointsToReview.
            No propongas diagnósticos ni indiques tratamientos, y no atribuyas causas que los datos no muestren.
            Escribe texto plano, sin Markdown, sin viñetas con símbolos y sin HTML.
            El fisioterapeuta revisará y validará el resumen antes de usarlo.""";

    private static final Map<String, String> SECTIONS = sections();
    private static final Logger log = LoggerFactory.getLogger(ClaudeSummaryGenerator.class);

    private final AppProperties.Ai properties;
    private final JsonMapper jsonMapper;
    private final AnthropicClient client;

    ClaudeSummaryGenerator(AppProperties.Ai properties, JsonMapper jsonMapper) {
        this.properties = properties;
        this.jsonMapper = jsonMapper;
        this.client = this.properties.configured() ? AnthropicOkHttpClient.builder()
                .apiKey(this.properties.anthropicApiKey())
                .baseUrl(this.properties.baseUrl())
                .timeout(this.properties.timeout())
                .maxRetries(0)
                .build() : null;
    }

    @Override
    public boolean available() {
        return client != null;
    }

    @Override
    public GeneratedSummary generate(String input) {
        if (client == null) {
            throw new SummaryGenerationException("not configured");
        }
        Message message = send(paramsFor(input));
        StopReason stopReason = message.stopReason().orElse(null);
        if (StopReason.REFUSAL.equals(stopReason) || StopReason.MAX_TOKENS.equals(stopReason)) {
            log.warn("AI summary not usable stopReason={}", stopReason);
            throw new SummaryGenerationException("stop reason " + stopReason);
        }
        String json = message.content().stream()
                .filter(ContentBlock::isText)
                .map(block -> block.asText().text())
                .collect(Collectors.joining());
        SummarySections sections;
        try {
            sections = SummarySections.of(SummaryFormat.CURRENT, SummarySections.texts(jsonMapper.readTree(json)))
                    .orElse(null);
        } catch (JacksonException ex) {
            log.warn("AI summary answer is not the expected JSON cause={}", ex.getClass().getName());
            throw new SummaryGenerationException("malformed answer");
        }
        if (sections == null) {
            log.warn("AI summary answer misses a section");
            throw new SummaryGenerationException("incomplete answer");
        }
        return new GeneratedSummary(sections, message.model().asString());
    }

    MessageCreateParams paramsFor(String input) {
        return MessageCreateParams.builder()
                .model(properties.model())
                .maxTokens(properties.maxTokens())
                .system(SYSTEM_PROMPT)
                .outputConfig(OutputConfig.builder()
                        .effort(OutputConfig.Effort.of(properties.effort()))
                        .format(JsonOutputFormat.builder().schema(schema()).build())
                        .build())
                .putAdditionalHeader("anthropic-beta", FALLBACK_BETA)
                .putAdditionalBodyProperty("fallbacks", JsonValue.from("default"))
                .addUserMessage(input)
                .build();
    }

    private Message send(MessageCreateParams params) {
        try {
            if (properties.maxTokens() > STREAMING_THRESHOLD) {
                MessageAccumulator accumulator = MessageAccumulator.create();
                try (StreamResponse<RawMessageStreamEvent> stream = client.messages().createStreaming(params)) {
                    stream.stream().forEach(accumulator::accumulate);
                }
                return accumulator.message();
            }
            return client.messages().create(params);
        } catch (AnthropicServiceException ex) {
            log.warn("Claude API rejected the AI summary status={}", ex.statusCode());
            throw new SummaryGenerationException("status " + ex.statusCode());
        } catch (AnthropicException ex) {
            log.warn("Claude API not reachable cause={}", ex.getClass().getName());
            throw new SummaryGenerationException(ex.getClass().getSimpleName());
        } catch (RuntimeException ex) {
            log.warn("AI summary request failed cause={}", ex.getClass().getName());
            throw new SummaryGenerationException(ex.getClass().getSimpleName());
        }
    }

    private static JsonOutputFormat.Schema schema() {
        Map<String, Object> properties = new LinkedHashMap<>();
        SECTIONS.forEach((name, description) -> properties.put(name,
                Map.of("type", "string", "description", description)));
        return JsonOutputFormat.Schema.builder()
                .putAdditionalProperty("type", JsonValue.from("object"))
                .putAdditionalProperty("properties", JsonValue.from(properties))
                .putAdditionalProperty("required", JsonValue.from(List.copyOf(SECTIONS.keySet())))
                .putAdditionalProperty("additionalProperties", JsonValue.from(false))
                .build();
    }

    private static Map<String, String> sections() {
        Map<String, String> sections = new LinkedHashMap<>();
        sections.put("synthesis", "Síntesis del caso y de su evolución, en tres a cinco oraciones.");
        sections.put("initialState", "Estado inicial: anamnesis, antecedentes, valoración inicial y EVA inicial.");
        sections.put("painEvolution", "Evolución del dolor según la EVA y el mapa del dolor por zonas.");
        sections.put("functionalEvolution",
                "Evolución de la goniometría, la fuerza, las pruebas especiales y las escalas.");
        sections.put("treatmentResponse",
                "Respuesta al tratamiento: comparación con la sesión anterior y tolerancia.");
        sections.put("interventions",
                "Intervenciones aplicadas, material, tipos de equipo y ejercicios para casa.");
        sections.put("goals", "Objetivos con su meta, su valor actual y su estado.");
        sections.put("attendance", "Asistencia frente a las sesiones planificadas y reevaluación pendiente.");
        sections.put("pointsToReview",
                "Puntos que el fisioterapeuta podría revisar y datos que faltan, sin indicar tratamientos.");
        return Collections.unmodifiableMap(sections);
    }

    /** Spring calls it when the context closes (the bean's inferred destroy method). */
    @Override
    public void close() {
        if (client != null) {
            client.close();
        }
    }

}
