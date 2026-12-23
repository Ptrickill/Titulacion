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
 * Lets one exam image be decoded at a time (TEC-20): a decoded image takes tens of MB of heap and, for some JPEGs, of
 * native memory, and two of them at once do not fit in the 512 MB of the Render backend. The others wait their turn in
 * order, at most {@code app.exams.processing-wait} (2 minutes); after that the upload answers 503 and nothing is
 * stored. It is called outside any transaction, so a waiting upload holds no database connection.
 */
@Component
class ImageDecodingGate {

    static final String BUSY = "El servidor está procesando otras imágenes. Intente de nuevo en unos minutos.";

    private static final Logger log = LoggerFactory.getLogger(ImageDecodingGate.class);

    private final Semaphore permit = new Semaphore(1, true);
    private final Duration wait;

    ImageDecodingGate(AppProperties properties) {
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
            log.warn("Exam image refused: no turn to decode it within waitSeconds={}", wait.toSeconds());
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
