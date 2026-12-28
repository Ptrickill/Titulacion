package ec.rehabelite.shared.legal;

import java.io.IOException;
import java.io.InputStream;
import java.io.UncheckedIOException;
import java.nio.charset.StandardCharsets;
import org.springframework.core.io.ClassPathResource;

/**
 * A legal text versioned in the repository under {@code resources/legal} (MEJ-06, MEJ-22): the privacy notice, the
 * text of each consent and the terms of the staff. Each file starts with a header between {@code ---} lines with its
 * {@code version} (at most 30 characters) and {@code title}, followed by its Markdown content. Shared so that each
 * module reads its own texts with the same rules ({@code patients} the notice and the consents, {@code auth} the terms
 * of the staff) without depending on the other.
 */
public record LegalDocument(String key, String version, String title, String content) {

    /** The longest version, the length of the columns that keep it. */
    public static final int MAX_VERSION_LENGTH = 30;

    /**
     * Reads {@code legal/<key>.md} from the classpath.
     *
     * @throws UncheckedIOException if the file is missing
     * @throws IllegalStateException if its header is missing or malformed
     */
    public static LegalDocument read(String key) {
        try (InputStream in = new ClassPathResource("legal/" + key + ".md").getInputStream()) {
            return parse(key, new String(in.readAllBytes(), StandardCharsets.UTF_8));
        } catch (IOException e) {
            throw new UncheckedIOException("Missing legal text " + key, e);
        }
    }

    /**
     * Parses a legal text: its header and its content.
     *
     * @throws IllegalStateException if the header is missing, unterminated or without a version or a title
     */
    public static LegalDocument parse(String key, String source) {
        String text = source.replace("\r\n", "\n");
        if (!text.startsWith("---\n")) {
            throw new IllegalStateException("Legal text without header: " + key);
        }
        int end = text.indexOf("\n---\n", 4);
        if (end < 0) {
            throw new IllegalStateException("Legal text with an unterminated header: " + key);
        }
        String version = null;
        String title = null;
        for (String line : text.substring(4, end).split("\n")) {
            int colon = line.indexOf(':');
            if (colon < 0) {
                continue;
            }
            String name = line.substring(0, colon).strip();
            String value = line.substring(colon + 1).strip();
            if (name.equals("version")) {
                version = value;
            } else if (name.equals("title")) {
                title = value;
            }
        }
        if (version == null || version.isEmpty() || version.length() > MAX_VERSION_LENGTH || title == null
                || title.isEmpty()) {
            throw new IllegalStateException("Legal text without a version (at most 30 characters) or a title: " + key);
        }
        return new LegalDocument(key, version, title, text.substring(end + 5).strip());
    }

}
