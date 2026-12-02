package ec.rehabelite;

import static org.assertj.core.api.Assertions.assertThat;

import ec.rehabelite.shared.domain.NationalId;
import java.util.HashSet;
import java.util.Set;
import java.util.stream.IntStream;
import org.junit.jupiter.api.Test;

/** The generators of unique test values never repeat in a run, and the national IDs pass the real validation. */
class TestUniqueValuesTests {

    @Test
    void nationalIdsAreValidAndNeverRepeat() {
        Set<String> ids = new HashSet<>();
        IntStream.range(0, 20_000).forEach(i -> {
            String id = TestPatients.uniqueNationalId();
            assertThat(NationalId.isValid(id)).as(id).isTrue();
            int province = Integer.parseInt(id.substring(0, 2));
            assertThat(province).isBetween(1, 24);
            assertThat(Character.digit(id.charAt(2), 10)).isBetween(0, 5);
            assertThat(ids.add(id)).as("repeated %s", id).isTrue();
        });
    }

    /** A search by the beginning (six digits, or the first letters of a tag) must not find the neighbours. */
    @Test
    void consecutiveValuesDoNotShareTheirBeginning() {
        Set<String> prefixes = new HashSet<>();
        Set<String> starts = new HashSet<>();
        IntStream.range(0, 100).forEach(i -> {
            prefixes.add(TestPatients.uniqueNationalId().substring(0, 6));
            starts.add(TestUnique.letters(8).substring(0, 5));
        });
        assertThat(prefixes).hasSizeGreaterThan(95);
        assertThat(starts).hasSizeGreaterThan(95);
    }

    @Test
    void lettersAndEntityIdsNeverRepeat() {
        Set<String> words = new HashSet<>();
        Set<Long> entityIds = new HashSet<>();
        IntStream.range(0, 20_000).forEach(i -> {
            String word = TestUnique.letters(8);
            assertThat(word).hasSize(8).matches("[a-z]+");
            assertThat(words.add(word)).isTrue();
            assertThat(entityIds.add(TestUnique.entityId())).isTrue();
        });
    }

}
