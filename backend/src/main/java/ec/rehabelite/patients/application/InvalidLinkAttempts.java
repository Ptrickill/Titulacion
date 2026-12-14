package ec.rehabelite.patients.application;

import ec.rehabelite.shared.config.AppProperties;
import java.time.Clock;
import java.time.Instant;
import java.util.ArrayDeque;
import java.util.Deque;
import java.util.Map;
import java.util.concurrent.ConcurrentHashMap;
import org.springframework.stereotype.Component;

/**
 * The unknown or expired consent links each client address tried on the public pages (MEJ-16): after
 * {@code app.consents.max-invalid-links} (10) in {@code app.consents.invalid-link-window} (15 minutes) the address gets
 * the same generic answer, valid link or not, until the window passes. In memory: the application runs as a single
 * instance (Render), and a restart only forgets the count. The address is the one of the audit (X-Forwarded-For
 * behind the proxy of Render).
 */
@Component
class InvalidLinkAttempts {

    /** Beyond this many addresses, the stale ones are dropped before adding one. */
    private static final int MAX_TRACKED = 10_000;

    private final Map<String, Deque<Instant>> attempts = new ConcurrentHashMap<>();
    private final AppProperties properties;
    private final Clock clock;

    InvalidLinkAttempts(AppProperties properties, Clock clock) {
        this.properties = properties;
        this.clock = clock;
    }

    /** Whether the address already reached the limit within the window. */
    boolean isBlocked(String address) {
        Deque<Instant> recent = attempts.get(key(address));
        if (recent == null) {
            return false;
        }
        synchronized (recent) {
            prune(recent, clock.instant());
            return recent.size() >= properties.consents().maxInvalidLinks();
        }
    }

    void record(String address) {
        Instant now = clock.instant();
        if (attempts.size() >= MAX_TRACKED) {
            attempts.values().removeIf(recent -> {
                synchronized (recent) {
                    prune(recent, now);
                    return recent.isEmpty();
                }
            });
        }
        Deque<Instant> recent = attempts.computeIfAbsent(key(address), ignored -> new ArrayDeque<>());
        synchronized (recent) {
            prune(recent, now);
            recent.addLast(now);
        }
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
