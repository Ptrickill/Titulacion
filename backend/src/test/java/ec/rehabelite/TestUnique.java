package ec.rehabelite;

import java.math.BigInteger;
import java.util.concurrent.ThreadLocalRandom;
import java.util.concurrent.atomic.AtomicLong;

/**
 * Values the integration tests need unique during the whole run (the Testcontainers database is shared): a counter of
 * the JVM, started at a random offset so two runs do not look alike, never repeats a value in the same run. Random
 * values do: with thousands of them some end up equal.
 */
public final class TestUnique {

    private static final AtomicLong COUNTER = new AtomicLong(ThreadLocalRandom.current().nextLong(1L << 40));
    /** Odd and not a multiple of 13, so coprime with every power of 26. */
    private static final BigInteger SPREAD = BigInteger.valueOf(6_364_136_223_846_793_005L);

    private TestUnique() {
    }

    /** The next value of the counter. */
    public static long next() {
        return COUNTER.getAndIncrement();
    }

    /**
     * {@code length} lowercase letters, never repeated in the run: the counter modulo 26^length, spread by a
     * permutation (a multiplier coprime with 26), written in base 26. Consecutive values do not share their first
     * letters, so a search by the beginning of one finds only the test's own data.
     */
    public static String letters(int length) {
        BigInteger space = BigInteger.valueOf(26).pow(length);
        long value = BigInteger.valueOf(next()).mod(space).multiply(SPREAD).mod(space).longValueExact();
        char[] letters = new char[length];
        for (int i = length - 1; i >= 0; i--) {
            letters[i] = (char) ('a' + Math.floorMod(value, 26));
            value /= 26;
        }
        return new String(letters);
    }

    /** An entity id above every id the tests insert (identity columns start at 1), never repeated in the run. */
    public static long entityId() {
        return 1_000_000_000L + next();
    }

}
