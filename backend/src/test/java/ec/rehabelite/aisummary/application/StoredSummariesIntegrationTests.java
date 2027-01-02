package ec.rehabelite.aisummary.application;

import static org.assertj.core.api.Assertions.assertThat;

import ec.rehabelite.AbstractIntegrationTest;
import java.util.stream.Collectors;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.EnumSource;
import org.springframework.beans.factory.annotation.Autowired;
import tools.jackson.databind.json.JsonMapper;

/** TEC-23: the JSON that is already stored in ai_summaries is still read with the JSON settings of the API. */
class StoredSummariesIntegrationTests extends AbstractIntegrationTest {

    @Autowired
    private JsonMapper jsonMapper;

    @ParameterizedTest
    @EnumSource(SummaryFormat.class)
    void theSectionsOfEveryFormatAreRead(SummaryFormat format) {
        String sections = format.sections().stream().map(section -> "\"%s\": \"Texto de 2 a 3\"".formatted(section.key()))
                .collect(Collectors.joining(", ", "{", "}"));
        String stored = format == SummaryFormat.V1 ? sections
                : "{\"format\": %d, \"sections\": %s}".formatted(format.version(), sections);

        SummarySections read = SummarySections.fromJson(stored, jsonMapper);

        assertThat(read.format()).isEqualTo(format);
        assertThat(read.sections()).hasSameSizeAs(format.sections())
                .allSatisfy(section -> assertThat(section.text()).isEqualTo("Texto de 2 a 3"));
    }

    @Test
    void theFactsOfTheSystemAreRead() {
        SystemFacts facts = jsonMapper.readValue("""
                {"initialPainScore": 7, "currentPainScore": 4, "completedSessions": 6, "plannedSessions": 10,
                 "rescheduledSessions": 1, "missedSessions": 2, "goalsAchieved": 1, "goalsTotal": 3,
                 "reassessmentDue": true, "sessionsSinceAssessment": 6, "reassessmentEvery": 6, "alerts": ["2"]}
                """, SystemFacts.class);

        assertThat(facts.completedSessions()).isEqualTo(6);
        assertThat(facts.reassessmentDue()).isTrue();
        assertThat(facts.alerts()).containsExactly("2");
    }

}
