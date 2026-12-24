package ec.rehabelite.clinicalrecords.application;

import ec.rehabelite.shared.config.AppProperties;
import ec.rehabelite.shared.domain.ExternalServiceException;
import java.time.Duration;
import java.util.concurrent.Semaphore;
import java.util.concurrent.TimeUnit;
import java.util.function.Supplier;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.stereotype.Component;

/**
 * Lets one exam file be uploaded at a time (TEC-20): its bytes, the decoded image (tens of MB of heap and, for some
 * JPEGs, of native memory) or the loaded PDF, its cleaned copy and its encrypted copy do not fit twice in the 512 MB of
 * the Render backend. The turn covers the whole upload, whatever its type: the bytes are read from the request, then
 * processed, encrypted and stored inside it. The others wait their turn in order, at most
 * {@code app.exams.processing-wait} (2 minutes); after that the upload answers 503 and nothing is stored. It is taken
 * outside any transaction, so a waiting upload holds no database connection.
 */
@Component
class ExamUploadGate {

    static final String BUSY = "El servidor está procesando otros archivos. Intente de nuevo en unos minutos.";

    private static final Logger log = LoggerFactory.getLogger(ExamUploadGate.class);

    private final Semaphore permit = new Semaphore(1, true);
    private final Duration wait;

    ExamUploadGate(AppProperties properties) {
        this.wait = properties.exams().processingWait();
    }

    /**
     * Runs the work when it is its turn.
     *
     * @throws ExternalServiceException if the turn does not come within the wait (503)
     */
    <T> T run(Supplier<T> work) {
        boolean acquired;
        try {
            acquired = permit.tryAcquire(wait.toMillis(), TimeUnit.MILLISECONDS);
        } catch (InterruptedException e) {
            Thread.currentThread().interrupt();
            throw new ExternalServiceException(BUSY, e);
        }
        if (!acquired) {
            log.warn("Exam upload refused: no turn to process it within waitSeconds={}", wait.toSeconds());
            throw new ExternalServiceException(BUSY, null);
        }
        try {
            return work.get();
        } finally {
            permit.release();
        }
    }

    /** Uploads waiting for their turn (for the tests). */
    int waiting() {
        return permit.getQueueLength();
    }

}
