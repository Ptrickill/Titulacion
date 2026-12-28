package ec.rehabelite.clinicalrecords.application;

import ec.rehabelite.clinicalrecords.domain.Icd10Diagnosis;
import ec.rehabelite.clinicalrecords.domain.Icd10DiagnosisRepository;
import java.util.List;
import java.util.Locale;
import lombok.RequiredArgsConstructor;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

/**
 * Search in the ICD-10 catalog, to choose the diagnosis of a treatment (HU-07). Since MEJ-23 it offers only the codes a
 * treatment can take (the principal ones, without U82-U85), the frequent ones first, and accepts a code written with
 * or without its dot or with the X of the DEIS list (M545, G20X).
 */
@Service
@RequiredArgsConstructor
public class Icd10CatalogService {

    static final int MAX_RESULTS = 20;

    private final Icd10DiagnosisRepository diagnosisRepository;

    /** Up to 20 selectable entries whose code starts with the query or whose description contains it. */
    @Transactional(readOnly = true)
    public List<Icd10Diagnosis> search(String query) {
        String text = sanitize(query);
        return diagnosisRepository.search(codePrefix(text), text, MAX_RESULTS);
    }

    /** LIKE wildcards typed by the user are removed so they match literally nothing special. */
    private static String sanitize(String query) {
        return query == null ? "" : query.replaceAll("[%_\\\\]", "").strip();
    }

    /**
     * The start of a code without its dot, or null if the query cannot be one: a letter, up to two digits and, after
     * an optional dot, one digit or the X that the DEIS list writes in a category without subdivisions (G20X is G20).
     * Checked character by character, without a regular expression.
     */
    static String codePrefix(String query) {
        String code = query.toUpperCase(Locale.ROOT);
        if (code.isEmpty() || code.charAt(0) < 'A' || code.charAt(0) > 'Z') {
            return null;
        }
        StringBuilder prefix = new StringBuilder().append(code.charAt(0));
        int i = 1;
        while (i < code.length() && i < 3 && isDigit(code.charAt(i))) {
            prefix.append(code.charAt(i++));
        }
        if (i == code.length()) {
            return prefix.toString();
        }
        if (prefix.length() < 3) {
            return null;
        }
        if (code.charAt(i) == '.') {
            i++;
        }
        if (i == code.length()) {
            return prefix.toString();
        }
        char last = code.charAt(i);
        if (i != code.length() - 1 || !(isDigit(last) || last == 'X')) {
            return null;
        }
        return last == 'X' ? prefix.toString() : prefix.append(last).toString();
    }

    private static boolean isDigit(char c) {
        return c >= '0' && c <= '9';
    }

}
