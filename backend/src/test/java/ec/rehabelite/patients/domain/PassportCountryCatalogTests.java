package ec.rehabelite.patients.domain;

import static org.assertj.core.api.Assertions.assertThat;

import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.List;
import java.util.regex.Matcher;
import java.util.regex.Pattern;
import org.junit.jupiter.api.Test;

/**
 * MEJ-15: the frontend offers exactly the passport countries of the backend (the JDK's ISO 3166-1 alpha-3 codes),
 * each with its alpha-2 code. It reads {@code frontend/src/app/shared/people/countries.ts}, where each one is declared
 * with {@code country(...)}.
 */
class PassportCountryCatalogTests {

    private static final Path LIST = Path.of("..", "frontend", "src", "app", "shared", "people", "countries.ts");

    @Test
    void theFrontendOffersEveryPassportCountryOfTheBackend() throws IOException {
        String source = Files.readString(LIST, StandardCharsets.UTF_8);

        List<String> offered = new ArrayList<>();
        Matcher country = Pattern.compile("country\\('([A-Z]{3})', '([A-Z]{2})'\\)").matcher(source);
        while (country.find()) {
            offered.add(country.group(1) + "|" + country.group(2));
        }

        assertThat(offered).containsExactlyElementsOf(Passport.countryCodes().stream()
                .map(code -> code + "|" + Passport.alpha2(code).orElseThrow()).toList());
    }

}
