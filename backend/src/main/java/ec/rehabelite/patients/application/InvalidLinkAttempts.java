package ec.rehabelite.patients.application;

import ec.rehabelite.shared.config.AppProperties;
import java.time.Clock;
import java.time.Instant;
import java.util.ArrayDeque;
import java.util.Deque;
import java.util.concurrent.ConcurrentHashMap;
import org.springframework.stereotype.Component;

/**
 * The unknown or expired consent links each client address tried on the public pages (MEJ-16): after
 * {@code app.consents.max-invalid-links} (10) in {@code app.consents.invalid-link-window} (15 minutes) the address gets
 * the same generic answer, valid link or not, until the window passes. In memory: the application runs as a single
 * instance (Render), and a restart only forgets the count. The address is the one of the audit: the
 * client cannot forge it (TrustedForwardedHeaderFilter).
 */
@Component
class InvalidLinkAttempts {

    /** Beyond this many addresses, the stale ones are dropped before adding one. */
    private static final int MAX_TRACKED = 10_000;

    private final ConcurrentHashMap<String, Deque<Instant>> attempts = new ConcurrentHashMap<>();
    private final AppProperties properties;
    private final Clock clock;

    InvalidLinkAttempts(AppProperties properties, Clock clock) {
        this.properties = properties;
        this.clock = clock;
    }

    /**
     * Whether the address already reached the limit within the window. Each deque is only read or changed inside
     * {@link ConcurrentHashMap#computeIfPresent} or {@link ConcurrentHashMap#compute}, which run atomically per key.
     */
    boolean isBlocked(String address) {
        Instant now = clock.instant();
        boolean[] blocked = {false};
        attempts.computeIfPresent(key(address), (ignored, recent) -> {
            prune(recent, now);
            blocked[0] = recent.size() >= properties.consents().maxInvalidLinks();
            return recent.isEmpty() ? null : recent;
        });
        return blocked[0];
    }

    void record(String address) {
        Instant now = clock.instant();
        if (attempts.size() >= MAX_TRACKED) {
            for (String tracked : attempts.keySet()) {
                attempts.computeIfPresent(tracked, (ignored, recent) -> {
                    prune(recent, now);
                    return recent.isEmpty() ? null : recent;
                });
            }
        }
        attempts.compute(key(address), (ignored, recent) -> {
            Deque<Instant> kept = recent == null ? new ArrayDeque<>() : recent;
            prune(kept, now);
            kept.addLast(now);
            return kept;
        });
    }

    private void prune(Deque<Instant> recent, Instant now) {
        Instant since = now.minus(properties.consents().invalidLinkWindow());
        while (!recent.isEmpty() && !recent.peekFirst().isAfter(since)) {
            recent.pollFirst();
        }
    }

    private static String key(String address) {
        return address == null ? "" : address;
    }

}
