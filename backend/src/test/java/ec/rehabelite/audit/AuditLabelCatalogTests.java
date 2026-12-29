package ec.rehabelite.audit;

import static org.assertj.core.api.Assertions.assertThat;

import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.Arrays;
import java.util.List;
import java.util.Set;
import java.util.TreeSet;
import java.util.regex.MatchResult;
import java.util.regex.Pattern;
import java.util.stream.Stream;
import org.junit.jupiter.api.Test;

/**
 * RHE-61: the audit list shows every action and every entity in Spanish, also in its filters. It reads
 * {@code frontend/src/app/features/audit/audit-labels.ts}, so an {@link AuditAction} or an audited entity without a
 * label fails here.
 */
class AuditLabelCatalogTests {

    private static final Path LABELS = Path.of("..", "frontend", "src", "app", "features", "audit", "audit-labels.ts");
    private static final Path SOURCES = Path.of("src", "main", "java");
    private static final Pattern LISTED = Pattern.compile("^ {2}'([A-Z_]+)',$", Pattern.MULTILINE);
    private static final Pattern KEY = Pattern.compile("^ {2}'?([A-Za-z_]+)'?: '[^']+',$", Pattern.MULTILINE);
    /** The name of an entity in a class that audits: a constant in upper camel case. */
    private static final Pattern ENTITY = Pattern.compile("static final String [A-Z_]+ = \"([A-Z][a-z][A-Za-z]+)\";");

    @Test
    void everyActionHasItsLabelItsToneAndItsPlaceInTheFilter() throws IOException {
        List<String> actions = Arrays.stream(AuditAction.values()).map(Enum::name).toList();

        assertThat(keys(LISTED, "AUDIT_ACTIONS:", "];")).containsExactlyElementsOf(actions);
        assertThat(keys(KEY, "AUDIT_ACTION_LABELS:", "};")).containsExactlyElementsOf(actions);
        assertThat(keys(KEY, "AUDIT_ACTION_TONES:", "};")).containsExactlyElementsOf(actions);
    }

    @Test
    void everyEntityRecordedByAServiceHasItsLabel() throws IOException {
        Set<String> entities = auditedEntities();

        assertThat(entities).contains("Patient", "EquipmentReservation", "ContraindicationOverride", "AiSummary");
        assertThat(keys(KEY, "ENTITY_LABELS:", "};")).containsExactlyInAnyOrderElementsOf(entities);
    }

    private static List<String> keys(Pattern pattern, String from, String to) throws IOException {
        String source = Files.readString(LABELS, StandardCharsets.UTF_8);
        int start = source.indexOf(from);
        assertThat(start).as(from).isNotNegative();
        return pattern.matcher(source.substring(start, source.indexOf(to, start))).results()
                .map(match -> match.group(1)).toList();
    }

    private static Set<String> auditedEntities() throws IOException {
        Set<String> entities = new TreeSet<>();
        try (Stream<Path> files = Files.walk(SOURCES)) {
            for (Path file : files.filter(path -> path.toString().endsWith(".java")).toList()) {
                String source = Files.readString(file, StandardCharsets.UTF_8);
                if (source.contains("AuditAction.")) {
                    ENTITY.matcher(source).results().map((MatchResult match) -> match.group(1)).forEach(entities::add);
                }
            }
        }
        return entities;
    }

}
