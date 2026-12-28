package ec.rehabelite.aisummary.application;

import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.Set;
import java.util.stream.Collectors;
import tools.jackson.databind.JsonNode;
import tools.jackson.databind.json.JsonMapper;

/**
 * The texts of the sections of an AI summary (HU-16), one per section of its {@link SummaryFormat}. Each one is plain
 * text: the frontend shows it as is, never as Markdown or HTML. Stored in ai_summaries as JSON,
 * {@code {"format": 2, "sections": {"synthesis": "..."}}}; the summaries before MEJ-24 stored only their five sections,
 * without the format.
 */
public final class SummarySections {

    /** A section with its key, its title and its text. */
    public record Section(String key, String title, String text) {

        /** Never print clinical data, e.g. in logs or debugger views. */
        @Override
        public String toString() {
            return "Section[key=" + key + "]";
        }
    }

    private static final String FORMAT_PROPERTY = "format";
    private static final String SECTIONS_PROPERTY = "sections";

    private final SummaryFormat format;
    private final List<Section> sections;

    private SummarySections(SummaryFormat format, List<Section> sections) {
        this.format = format;
        this.sections = sections;
    }

    /**
     * The sections with their texts by key, without the blank space around each text.
     *
     * @return empty when the keys are not exactly the ones of the format, or a text is missing or blank
     */
    public static Optional<SummarySections> of(SummaryFormat format, Map<String, String> texts) {
        Set<String> keys = format.sections().stream().map(SummaryFormat.Section::key).collect(Collectors.toSet());
        if (!keys.equals(texts.keySet())
                || texts.values().stream().anyMatch(text -> text == null || text.isBlank())) {
            return Optional.empty();
        }
        return Optional.of(new SummarySections(format, format.sections().stream()
                .map(s -> new Section(s.key(), s.title(), texts.get(s.key()).strip())).toList()));
    }

    public SummaryFormat format() {
        return format;
    }

    /** The sections in the order of the format. */
    public List<Section> sections() {
        return sections;
    }

    String toJson(JsonMapper jsonMapper) {
        Map<String, String> texts = new LinkedHashMap<>();
        sections.forEach(section -> texts.put(section.key(), section.text()));
        Map<String, Object> content = new LinkedHashMap<>();
        content.put(FORMAT_PROPERTY, format.version());
        content.put(SECTIONS_PROPERTY, texts);
        return jsonMapper.writeValueAsString(content);
    }

    /** @throws IllegalStateException if the stored content has not the sections of its format */
    static SummarySections fromJson(String json, JsonMapper jsonMapper) {
        JsonNode content = jsonMapper.readTree(json);
        boolean withFormat = content.has(SECTIONS_PROPERTY);
        SummaryFormat format = withFormat ? SummaryFormat.ofVersion(content.path(FORMAT_PROPERTY).asInt(0)).orElse(null)
                : SummaryFormat.V1;
        return Optional.ofNullable(format)
                .flatMap(f -> of(f, texts(withFormat ? content.get(SECTIONS_PROPERTY) : content)))
                .orElseThrow(() -> new IllegalStateException(
                        "The stored AI summary has not the sections of its format"));
    }

    /** The texts of a JSON object by key; a value that is not a text is null. */
    static Map<String, String> texts(JsonNode object) {
        Map<String, String> texts = new LinkedHashMap<>();
        object.properties()
                .forEach(p -> texts.put(p.getKey(), p.getValue().isString() ? p.getValue().asString() : null));
        return texts;
    }

    @Override
    public boolean equals(Object other) {
        return other instanceof SummarySections that && format == that.format && sections.equals(that.sections);
    }

    @Override
    public int hashCode() {
        return 31 * format.hashCode() + sections.hashCode();
    }

    /** Never print clinical data, e.g. in logs or debugger views. */
    @Override
    public String toString() {
        return "SummarySections[format=" + format.version() + "]";
    }

}
