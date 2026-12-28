package ec.rehabelite.aisummary.application;

import java.util.Collections;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.concurrent.CopyOnWriteArrayList;
import org.springframework.context.annotation.Primary;
import tools.jackson.databind.json.JsonMapper;

/**
 * Test language model of the AI summaries (HU-16): the tests never call the Claude API. It records every input it
 * receives and answers a fixed summary, or fails or says it is not available when a test asks for it. Registered with
 * {@code @Import} from {@code AbstractIntegrationTest}, never as a scanned component (the throwaway backend of the
 * screenshots runs with the test classpath and shows its summary). A test that changes its behavior calls
 * {@link #reset()} when it ends.
 */
@Primary
public class RecordingSummaryGenerator implements SummaryGenerator {

    public static final String MODEL = "claude-opus-5-5";
    /** The texts it answers, by section, in the order of the format. */
    public static final Map<String, String> TEXTS = texts();
    public static final SummarySections SECTIONS = SummarySections.of(SummaryFormat.CURRENT, TEXTS).orElseThrow();

    /** A summary of HU-16 as it was stored before MEJ-24: the JSON of its five sections, without the format. */
    public static final String V1_CONTENT = """
            {"painEvolution":"La EVA bajó de 7/10 a 4/10.","treatmentResponse":"La tolerancia fue buena.",
             "interventions":"Se aplicó terapia manual.","attendance":"Tres sesiones realizadas de diez.",
             "pointsToReview":"Revisar el objetivo de corto plazo."}""";

    private final List<String> inputs = new CopyOnWriteArrayList<>();
    private volatile boolean available = true;
    private volatile boolean failing;
    private volatile Runnable beforeAnswer = () -> { };

    @Override
    public boolean available() {
        return available;
    }

    @Override
    public GeneratedSummary generate(String input) {
        inputs.add(input);
        beforeAnswer.run();
        if (failing) {
            throw new SummaryGenerationException("status 529");
        }
        return new GeneratedSummary(SECTIONS, MODEL);
    }

    private static Map<String, String> texts() {
        Map<String, String> texts = new LinkedHashMap<>();
        texts.put("synthesis", "Tratamiento por lumbalgia en curso, con menos dolor y mejor función que en la "
                + "valoración inicial (valoración inicial, sesión 3).");
        texts.put("initialState", "Dolor lumbar de inicio insidioso con EVA de 7/10 (valoración inicial).");
        texts.put("painEvolution", "La EVA bajó de 7/10 en la valoración inicial a 4/10 en la sesión 3.");
        texts.put("functionalEvolution", "La flexión de tronco pasó de 50° a 65° (reevaluación 1).");
        texts.put("treatmentResponse", "La tolerancia fue buena y mejoró frente a la sesión anterior (sesión 2).");
        texts.put("interventions", "Terapia manual y electroterapia; ejercicios para casa desde la sesión 1.");
        texts.put("goals", "El objetivo de corto plazo aún no alcanza su meta: EVA 4 frente a 3 (sesión 3).");
        texts.put("attendance", "Tres sesiones realizadas de diez planificadas; una reprogramada.");
        texts.put("pointsToReview", "Sin dato: pruebas especiales en la reevaluación. Revisar el objetivo de corto "
                + "plazo.");
        return Collections.unmodifiableMap(texts);
    }

    /** The body that approves a summary with those texts, except the given section. */
    public static String approvalBody(String key, String text) {
        Map<String, String> texts = new LinkedHashMap<>(TEXTS);
        texts.put(key, text);
        return approvalBody(texts);
    }

    /** The body that approves a summary with these texts by section. */
    public static String approvalBody(Map<String, String> texts) {
        return JsonMapper.builder().build().writeValueAsString(Map.of("sections", texts.entrySet().stream()
                .map(e -> Map.of("key", e.getKey(), "text", e.getValue())).toList()));
    }

    /** The inputs received, the oldest first. */
    public List<String> inputs() {
        return List.copyOf(inputs);
    }

    public void unavailable() {
        available = false;
    }

    public void failing() {
        failing = true;
    }

    /** Runs while the model "thinks", outside any transaction of the request (e.g. to save a summary meanwhile). */
    public void beforeAnswer(Runnable action) {
        beforeAnswer = action;
    }

    public void reset() {
        available = true;
        failing = false;
        beforeAnswer = () -> { };
    }

}
