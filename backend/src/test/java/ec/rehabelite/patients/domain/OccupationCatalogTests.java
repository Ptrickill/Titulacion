package ec.rehabelite.patients.domain;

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
 * MEJ-14: the frontend offers exactly the occupations of the backend, in the same order, groups and labels. It reads
 * {@code frontend/src/app/shared/people/occupations.ts}, where each one is declared with {@code occupation(...)} and
 * each group with {@code group(...)}.
 */
class OccupationCatalogTests {

    private static final Path LIST = Path.of("..", "frontend", "src", "app", "shared", "people", "occupations.ts");

    @Test
    void theFrontendOffersEveryOccupationOfTheBackend() throws IOException {
        String source = Files.readString(LIST, StandardCharsets.UTF_8);

        List<String> offered = new ArrayList<>();
        Matcher occupation = Pattern.compile("occupation\\('([A-Z_]+)', '([A-Z_]+)', '([^']+)'\\)").matcher(source);
        while (occupation.find()) {
            offered.add(String.join("|", occupation.group(1), occupation.group(2), occupation.group(3)));
        }
        assertThat(offered).containsExactlyElementsOf(Arrays.stream(Occupation.values())
                .map(o -> String.join("|", o.name(), o.group().name(), o.label())).toList());

        List<String> groups = new ArrayList<>();
        Matcher group = Pattern.compile("group\\('([A-Z_]+)', '([^']+)'\\)").matcher(source);
        while (group.find()) {
            groups.add(group.group(1) + "|" + group.group(2));
        }
        assertThat(groups).containsExactlyElementsOf(Arrays.stream(Occupation.Group.values())
                .map(g -> g.name() + "|" + g.label()).toList());
    }

}
