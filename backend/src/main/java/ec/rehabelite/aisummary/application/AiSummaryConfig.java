package ec.rehabelite.aisummary.application;

import ec.rehabelite.shared.config.AppProperties;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;
import tools.jackson.databind.json.JsonMapper;

/** HU-16: the language model behind the AI summaries, the Claude API with the settings of {@code app.ai}. */
@Configuration
class AiSummaryConfig {

    @Bean
    SummaryGenerator summaryGenerator(AppProperties properties, JsonMapper jsonMapper) {
        return new ClaudeSummaryGenerator(properties.ai(), jsonMapper);
    }

}
