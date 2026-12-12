package ec.rehabelite.shared.domain;

import static org.assertj.core.api.Assertions.assertThat;

import org.junit.jupiter.api.Test;

/** MEJ-14: first names and last names, from 2 to 50 Latin letters separated by one space, apostrophe or hyphen. */
class PersonNameTests {

    @Test
    void acceptsLatinLettersWithAccentsAndTheThreeSeparators() {
        assertThat(PersonName.isValid("María José")).isTrue();
        assertThat(PersonName.isValid("Ñusta Güilcapi")).isTrue();
        assertThat(PersonName.isValid("O'Brien")).isTrue();
        assertThat(PersonName.isValid("Pérez-Gómez")).isTrue();
        assertThat(PersonName.isValid("de la Torre")).isTrue();
        assertThat(PersonName.isValid("Lí")).isTrue();
    }

    @Test
    void normalizesSpacesTheTypographicApostropheAndTheDecomposedAccents() {
        assertThat(PersonName.normalize("  María   José ")).isEqualTo("María José");
        assertThat(PersonName.normalize("O\u2019Brien")).isEqualTo("O'Brien");
        assertThat(PersonName.normalize("Jose\u0301")).isEqualTo("José");
        assertThat(PersonName.isValid("O\u2019Brien")).isTrue();
        assertThat(PersonName.isValid("Jose\u0301")).isTrue();
        assertThat(PersonName.normalize(null)).isNull();
    }

    @Test
    void theLengthIsFrom2To50Characters() {
        assertThat(PersonName.problem("A")).contains(PersonName.LENGTH_MESSAGE);
        assertThat(PersonName.problem("   ")).contains(PersonName.LENGTH_MESSAGE);
        assertThat(PersonName.problem(null)).contains(PersonName.LENGTH_MESSAGE);
        assertThat(PersonName.problem("a".repeat(50))).isEmpty();
        assertThat(PersonName.problem("a".repeat(51))).contains(PersonName.LENGTH_MESSAGE);
    }

    @Test
    void rejectsDigitsSymbolsRepeatedSeparatorsAndOtherScripts() {
        for (String name : new String[] {"Juan2", "Ana.", "Rosa@", "Ana--María", "Ana  'Paz", "-Ana", "Ana'",
            "Ana_María", "Иван", "李娜", "Ana \uD83D\uDE00"}) {
            assertThat(PersonName.problem(name)).as(name).contains(PersonName.CHARACTERS_MESSAGE);
        }
    }

}
