package ec.rehabelite.patients.application;

import ec.rehabelite.patients.domain.ReimbursementForm;
import java.io.IOException;
import java.io.InputStream;
import java.io.UncheckedIOException;
import java.nio.charset.StandardCharsets;
import java.util.Arrays;
import java.util.EnumMap;
import java.util.Map;
import java.util.function.Function;
import org.springframework.core.io.ClassPathResource;
import org.springframework.stereotype.Component;

/**
 * The official reimbursement forms (MEJ-21), read once at startup from {@code resources/reimbursement-forms}. A missing
 * file, or one that is not a PDF, stops the application, as the legal texts do. The bytes are served exactly as stored.
 */
@Component
public class ReimbursementFormCatalog {

    private static final byte[] PDF_SIGNATURE = "%PDF-".getBytes(StandardCharsets.US_ASCII);

    private final Map<ReimbursementForm, byte[]> contents;

    public ReimbursementFormCatalog() {
        contents = load(ReimbursementFormCatalog::readResource);
    }

    /** Reads every form with the reader and checks that each one is a PDF. */
    static Map<ReimbursementForm, byte[]> load(Function<String, byte[]> reader) {
        Map<ReimbursementForm, byte[]> loaded = new EnumMap<>(ReimbursementForm.class);
        for (ReimbursementForm form : ReimbursementForm.values()) {
            byte[] content = reader.apply(form.resource());
            if (content.length < PDF_SIGNATURE.length
                    || !Arrays.equals(content, 0, PDF_SIGNATURE.length, PDF_SIGNATURE, 0, PDF_SIGNATURE.length)) {
                throw new IllegalStateException("Reimbursement form is not a PDF: " + form.resource());
            }
            loaded.put(form, content);
        }
        return loaded;
    }

    /** A copy of the form exactly as stored. */
    public byte[] content(ReimbursementForm form) {
        return contents.get(form).clone();
    }

    private static byte[] readResource(String location) {
        try (InputStream in = new ClassPathResource(location).getInputStream()) {
            return in.readAllBytes();
        } catch (IOException e) {
            throw new UncheckedIOException("Missing reimbursement form " + location, e);
        }
    }

}
