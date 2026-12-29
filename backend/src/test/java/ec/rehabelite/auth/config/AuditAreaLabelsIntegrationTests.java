package ec.rehabelite.auth.config;

import static org.assertj.core.api.Assertions.assertThat;

import ec.rehabelite.AbstractIntegrationTest;
import ec.rehabelite.auth.config.AuditingAccessDeniedHandler.AuditedResource;
import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.Set;
import java.util.TreeSet;
import java.util.regex.Pattern;
import java.util.stream.Collectors;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.beans.factory.annotation.Qualifier;
import org.springframework.web.servlet.mvc.method.annotation.RequestMappingHandlerMapping;

/**
 * RHE-61: a denied access records the area of the API, which the audit list also shows in Spanish. The areas come from
 * the endpoints of the application, so a new one without a label in {@code audit-labels.ts} fails here.
 */
class AuditAreaLabelsIntegrationTests extends AbstractIntegrationTest {

    private static final Path LABELS = Path.of("..", "frontend", "src", "app", "features", "audit", "audit-labels.ts");
    private static final Pattern KEY = Pattern.compile("^ {2}'?([a-z0-9/-]+)'?: '[^']+',$", Pattern.MULTILINE);

    @Autowired
    @Qualifier("requestMappingHandlerMapping")
    private RequestMappingHandlerMapping mappings;

    @Test
    void everyAreaOfTheApiHasItsLabel() throws IOException {
        Set<String> areas = mappings.getHandlerMethods().keySet().stream()
                .flatMap(mapping -> mapping.getPatternValues().stream())
                .filter(path -> path.startsWith("/api/"))
                .map(path -> AuditedResource.of(path.replaceAll("\\{\\w*[iI]d}", "1")).entityType())
                .collect(Collectors.toCollection(TreeSet::new));

        assertThat(areas).contains("patients", "portal/treatments", "equipment/units");
        assertThat(labelled()).containsAll(areas);
    }

    private static Set<String> labelled() throws IOException {
        String source = Files.readString(LABELS, StandardCharsets.UTF_8);
        int start = source.indexOf("AREA_LABELS:");
        return KEY.matcher(source.substring(start, source.indexOf("};", start))).results()
                .map(match -> match.group(1)).collect(Collectors.toSet());
    }

}
