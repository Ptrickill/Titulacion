package ec.rehabelite.clinicalrecords;

import static org.assertj.core.api.Assertions.assertThat;

import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.List;
import java.util.regex.Matcher;
import java.util.regex.Pattern;
import org.junit.jupiter.api.Test;

/**
 * MEJ-09 (D55): the silhouette of the frontend draws exactly the zones of the catalog, in its order and with the same
 * labels, views, regions and sides. It reads {@code frontend/src/app/shared/body-chart/body-zones.ts}, where each zone
 * is declared with {@code zone(...)} or, for a right and left pair, {@code pair(...)}.
 */
class BodyZoneCatalogTests {

    private static final Path SILHOUETTE = Path.of("..", "frontend", "src", "app", "shared", "body-chart",
            "body-zones.ts");

    private static final Pattern DECLARATION = Pattern.compile(
            "zone\\(\\s*'([A-Z_]+)',\\s*'([^']+)',\\s*'(FRONT|BACK)',\\s*'([A-Z_]+)',\\s*'(RIGHT|LEFT|NONE)'"
                    + "|pair\\(\\s*'([A-Z_]+)',\\s*'(FRONT|BACK)',\\s*'([A-Z_]+)',\\s*\\[\\s*'([^']+)',\\s*'([^']+)'\\s*]");

    @Test
    void theSilhouetteOfTheFrontendDrawsEveryZoneOfTheCatalog() throws IOException {
        String source = Files.readString(SILHOUETTE, StandardCharsets.UTF_8);
        List<String> drawn = new ArrayList<>();
        Matcher matcher = DECLARATION.matcher(source);
        while (matcher.find()) {
            if (matcher.group(1) != null) {
                drawn.add(String.join("|", matcher.group(1), matcher.group(2), matcher.group(3), matcher.group(4),
                        matcher.group(5)));
            } else {
                String base = matcher.group(6);
                drawn.add(String.join("|", base + "_RIGHT", matcher.group(9), matcher.group(7), matcher.group(8),
                        "RIGHT"));
                drawn.add(String.join("|", base + "_LEFT", matcher.group(10), matcher.group(7), matcher.group(8),
                        "LEFT"));
            }
        }
        List<String> catalog = Arrays.stream(BodyZone.values())
                .map(zone -> String.join("|", zone.name(), zone.label(), zone.view().name(), zone.region().name(),
                        zone.side().name()))
                .toList();
        assertThat(drawn).containsExactlyElementsOf(catalog);
    }

}
