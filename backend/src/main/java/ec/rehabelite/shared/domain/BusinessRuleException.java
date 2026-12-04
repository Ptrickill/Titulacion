package ec.rehabelite.shared.domain;

import java.util.Map;

/**
 * A business rule was violated (e.g. registering a session on a completed treatment). Mapped to HTTP 422.
 * The message is user-facing, so it must be written in Spanish and contain no personal data. The optional properties
 * (only ids, codes or counts, never personal data) are added to the problem response, e.g. the contraindications to
 * confirm before reserving an equipment (MEJ-12).
 */
public class BusinessRuleException extends RuntimeException {

    private final transient Map<String, Object> properties;

    public BusinessRuleException(String userMessage) {
        this(userMessage, Map.of());
    }

    public BusinessRuleException(String userMessage, Map<String, Object> properties) {
        super(userMessage);
        this.properties = Map.copyOf(properties);
    }

    public Map<String, Object> getProperties() {
        return properties;
    }

}
