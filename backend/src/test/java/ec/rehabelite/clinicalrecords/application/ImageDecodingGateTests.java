package ec.rehabelite.clinicalrecords.application;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import ec.rehabelite.shared.config.AppProperties;
import ec.rehabelite.shared.domain.ExternalServiceException;
import java.time.Duration;
import java.util.concurrent.CompletableFuture;
import java.util.concurrent.CountDownLatch;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import java.util.concurrent.TimeUnit;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.Test;
import org.mockito.Mockito;
import org.springframework.util.unit.DataSize;

/** TEC-20: one image decoded at a time, the others wait in order up to the limit. */
class ImageDecodingGateTests {

    /** Own threads: the common pool may have a single one on the CI runner, and these tasks block. */
    private final ExecutorService threads = Executors.newFixedThreadPool(2);

    @AfterEach
    void stopTheThreads() {
        threads.shutdownNow();
    }

    @Test
    void theSecondImageWaitsForTheFirstAndThenRuns() throws Exception {
        ImageDecodingGate gate = new ImageDecodingGate(properties(Duration.ofSeconds(10)));
        CountDownLatch started = new CountDownLatch(1);
        CountDownLatch finish = new CountDownLatch(1);
        CompletableFuture<String> first = CompletableFuture.supplyAsync(() -> gate.run(() -> {
            started.countDown();
            await(finish);
            return "first";
        }), threads);
        assertThat(started.await(5, TimeUnit.SECONDS)).isTrue();

        CompletableFuture<String> second = CompletableFuture.supplyAsync(() -> gate.run(() -> "second"), threads);
        waitUntilWaiting(gate, 1);
        assertThat(second).isNotDone();

        finish.countDown();
        assertThat(first.get(5, TimeUnit.SECONDS)).isEqualTo("first");
        assertThat(second.get(5, TimeUnit.SECONDS)).isEqualTo("second");
        assertThat(gate.waiting()).isZero();
    }

    @Test
    void anImageThatDoesNotGetItsTurnWithinTheWaitIsRefusedWith503() throws Exception {
        ImageDecodingGate gate = new ImageDecodingGate(properties(Duration.ofMillis(200)));
        CountDownLatch started = new CountDownLatch(1);
        CountDownLatch finish = new CountDownLatch(1);
        CompletableFuture<Void> holder = CompletableFuture.runAsync(() -> gate.run(() -> {
            started.countDown();
            await(finish);
            return null;
        }), threads);
        assertThat(started.await(5, TimeUnit.SECONDS)).isTrue();

        assertThatThrownBy(() -> gate.run(() -> "never"))
                .isInstanceOf(ExternalServiceException.class).hasMessage(ImageDecodingGate.BUSY);

        finish.countDown();
        holder.get(5, TimeUnit.SECONDS);
    }

    @Test
    void aFailingImageGivesTheTurnBack() {
        ImageDecodingGate gate = new ImageDecodingGate(properties(Duration.ofMillis(200)));

        assertThatThrownBy(() -> gate.run(() -> {
            throw new IllegalStateException("broken");
        })).isInstanceOf(IllegalStateException.class);

        assertThat(gate.run(() -> "next")).isEqualTo("next");
    }

    private static void waitUntilWaiting(ImageDecodingGate gate, int count) throws InterruptedException {
        long deadline = System.nanoTime() + TimeUnit.SECONDS.toNanos(5);
        while (gate.waiting() < count && System.nanoTime() < deadline) {
            Thread.sleep(10);
        }
        assertThat(gate.waiting()).isEqualTo(count);
    }

    private static void await(CountDownLatch latch) {
        try {
            assertThat(latch.await(10, TimeUnit.SECONDS)).isTrue();
        } catch (InterruptedException e) {
            Thread.currentThread().interrupt();
            throw new IllegalStateException(e);
        }
    }

    private static AppProperties properties(Duration wait) {
        AppProperties properties = Mockito.mock(AppProperties.class);
        Mockito.when(properties.exams()).thenReturn(new AppProperties.Exams(DataSize.ofMegabytes(8), 2000, 0.85f,
                DataSize.ofMegabytes(800), 80, wait));
        return properties;
    }

}
