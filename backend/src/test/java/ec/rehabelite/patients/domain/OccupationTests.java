package ec.rehabelite.patients.domain;

import static org.assertj.core.api.Assertions.assertThat;

import java.util.Arrays;
import org.junit.jupiter.api.Test;

/** MEJ-14: the closed list of occupations, grouped by ISCO-08, with a short text only for "Otra". */
class OccupationTests {

    @Test
    void onlyOtherTakesAText() {
        assertThat(Occupation.OTHER.acceptsOther("Diseñadora gráfica")).isTrue();
        assertThat(Occupation.OTHER.acceptsOther("Ok")).isTrue();
        assertThat(Occupation.OTHER.acceptsOther("x".repeat(60))).isTrue();
        assertThat(Occupation.OTHER.acceptsOther("x".repeat(61))).isFalse();
        assertThat(Occupation.OTHER.acceptsOther(" x ")).isFalse();
        assertThat(Occupation.OTHER.acceptsOther(null)).isFalse();
        assertThat(Occupation.TEACHER.acceptsOther(null)).isTrue();
        assertThat(Occupation.TEACHER.acceptsOther("  ")).isTrue();
        assertThat(Occupation.TEACHER.acceptsOther("Docente de música")).isFalse();
    }

    @Test
    void everyCodeFitsItsColumnAndItsGroupsFollowIsco08() {
        assertThat(Occupation.values()).allMatch(occupation -> occupation.name().length() <= 40);
        assertThat(Arrays.stream(Occupation.Group.values()).map(Occupation.Group::isco08Code))
                .containsExactly("0", "1", "2", "3", "4", "5", "6", "7", "8", "9", null, null);
        assertThat(Occupation.values()[Occupation.values().length - 1]).isEqualTo(Occupation.OTHER);
    }

}
