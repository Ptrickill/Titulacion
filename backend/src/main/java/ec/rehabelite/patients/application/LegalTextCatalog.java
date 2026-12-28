package ec.rehabelite.patients.application;

import ec.rehabelite.patients.ConsentType;
import ec.rehabelite.patients.LegalText;
import ec.rehabelite.shared.legal.LegalDocument;
import java.util.EnumMap;
import java.util.List;
import java.util.Map;
import org.springframework.stereotype.Component;

/**
 * The legal texts in force (MEJ-06), versioned in the repository under {@code resources/legal}: the privacy notice and
 * the text of each consent, with the header of {@link LegalDocument}. They are read once at startup, and a missing or
 * malformed file stops the application. Publishing a new version means editing the file and its version: the consents given for an
 * earlier version stay valid and show as "Versión anterior".
 */
@Component
public class LegalTextCatalog {

    static final String PRIVACY_NOTICE = "privacy-notice";
    private static final Map<ConsentType, String> CONSENT_FILES = Map.of(
            ConsentType.DATA_PROCESSING, "consent-data-processing",
            ConsentType.EMAIL_COMMUNICATIONS, "consent-email-communications");

    private final LegalText privacyNotice;
    private final Map<ConsentType, LegalText> consents = new EnumMap<>(ConsentType.class);

    public LegalTextCatalog() {
        privacyNotice = read(PRIVACY_NOTICE);
        for (ConsentType type : ConsentType.values()) {
            consents.put(type, read(CONSENT_FILES.get(type)));
        }
    }

    public LegalText privacyNotice() {
        return privacyNotice;
    }

    public LegalText consent(ConsentType type) {
        return consents.get(type);
    }

    /** The consent texts in the order of {@link ConsentType}. */
    public List<LegalText> consents() {
        return List.copyOf(consents.values());
    }

    /** The version in force of a consent text. */
    public String currentVersion(ConsentType type) {
        return consents.get(type).version();
    }

    static LegalText parse(String key, String source) {
        return of(LegalDocument.parse(key, source));
    }

    private static LegalText read(String key) {
        return of(LegalDocument.read(key));
    }

    private static LegalText of(LegalDocument document) {
        return new LegalText(document.key(), document.version(), document.title(), document.content());
    }

}
