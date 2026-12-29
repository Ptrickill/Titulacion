package ec.rehabelite.clinicalrecords.application;

import static org.assertj.core.api.Assertions.assertThat;

import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.CsvSource;

/** MEJ-23: the start of a code that the ICD-10 search compares without the dot, as the DEIS list or the user writes it. */
class Icd10CatalogServiceTests {

    @ParameterizedTest
    @CsvSource(nullValues = "null", value = {
        "m, M", "M5, M5", "m54, M54", "M54., M54", "M54.5, M545", "m545, M545", "G20X, G20", "g20.x, G20",
        "U85X, U85", "lumbago, null", "M5A, null", "M54.55, null", "M54.Y, null", "5M4, null", "'', null",
        "M54 5, null", "ciática, null"
    })
    void readsTheStartOfACodeWithOrWithoutItsDotAndWithTheXOfTheList(String query, String prefix) {
        assertThat(Icd10CatalogService.codePrefix(query)).isEqualTo(prefix);
    }

}
