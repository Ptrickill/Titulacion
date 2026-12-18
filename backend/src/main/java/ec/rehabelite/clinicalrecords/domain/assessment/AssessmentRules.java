package ec.rehabelite.clinicalrecords.domain.assessment;

import ec.rehabelite.shared.domain.InvalidRequestException;
import java.util.Collection;
import java.util.HashSet;
import java.util.List;
import java.util.Set;
import java.util.function.Function;

/** Small rules shared by the data of the structured assessment (MEJ-08). */
public final class AssessmentRules {

    private AssessmentRules() {
    }

    /** Trimmed text, or null when blank. */
    public static String clean(String value) {
        if (value == null) {
            return null;
        }
        String stripped = value.strip();
        return stripped.isEmpty() ? null : stripped;
    }

    /** The list, never null. */
    public static <T> List<T> listOf(List<T> values) {
        return values == null ? List.of() : List.copyOf(values);
    }

    /**
     * Checks that no two items have the same key.
     *
     * @throws InvalidRequestException with the message when one repeats
     */
    public static <T, K> void requireUnique(Collection<T> items, Function<T, K> key, String message) {
        Set<K> seen = new HashSet<>();
        for (T item : items) {
            if (!seen.add(key.apply(item))) {
                throw new InvalidRequestException(message);
            }
        }
    }

    /** @throws InvalidRequestException with the message when the condition fails */
    public static void require(boolean condition, String message) {
        if (!condition) {
            throw new InvalidRequestException(message);
        }
    }

}
