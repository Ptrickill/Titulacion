package ec.rehabelite.aisummary.application;

import java.util.List;
import java.util.concurrent.CopyOnWriteArrayList;
import org.springframework.context.annotation.Primary;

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
    public static final SummarySections SECTIONS = new SummarySections(
            "La EVA bajó de 7/10 en la evaluación inicial a 4/10 en la sesión 3.",
            "La tolerancia fue buena y el paciente refirió mejoría frente a la sesión anterior desde la sesión 2.",
            "Se aplicaron terapia manual y electroterapia (TENS); se indicaron ejercicios para casa desde la sesión 1.",
            "Tres sesiones realizadas de diez planificadas; una sesión reprogramada.",
            "Revisar el avance del objetivo de corto plazo antes de la próxima reevaluación.");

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
