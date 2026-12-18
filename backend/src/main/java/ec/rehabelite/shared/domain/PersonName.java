package ec.rehabelite.shared.domain;

import java.text.Normalizer;
import java.util.Optional;
import java.util.regex.Pattern;

/**
 * Rule of the first names and the last names of patients and staff (MEJ-14): from 2 to 50 characters, only letters of
 * the Latin script (with accents, ñ and diaeresis) separated by one space, apostrophe or hyphen. No digit, symbol or
 * letter of another script. The value is checked as it is stored: composed (NFC), with the typographic apostrophe as
 * a plain one and without extra spaces ({@link #normalize}). The frontend applies the same rule
 * ({@code shared/validation/person-name.ts}).
 */
public final class PersonName {

    public static final int MIN_LENGTH = 2;
    public static final int MAX_LENGTH = 50;

    public static final String LENGTH_MESSAGE = "Escriba entre 2 y 50 caracteres.";
    public static final String CHARACTERS_MESSAGE = "Use solo letras, espacios, apóstrofo (') o guion (-).";

    private static final Pattern LETTERS = Pattern.compile("^\\p{IsLatin}++(?:[ '\\-]\\p{IsLatin}++)*+$");

    private PersonName() {
    }

    /** Composed characters, the typographic apostrophe (’) as ', and single spaces without spaces at the ends. */
    public static String normalize(String value) {
        if (value == null) {
            return null;
        }
        return Normalizer.normalize(value, Normalizer.Form.NFC).replace('’', '\'').strip()
                .replaceAll("\\s+", " ");
    }

    public static boolean isValid(String value) {
        return problem(value).isEmpty();
    }

    /** The message of the first rule the value breaks, or empty if it follows the rule (null breaks the length). */
    public static Optional<String> problem(String value) {
        String normalized = normalize(value);
        if (normalized == null || normalized.length() < MIN_LENGTH || normalized.length() > MAX_LENGTH) {
            return Optional.of(LENGTH_MESSAGE);
        }
        return LETTERS.matcher(normalized).matches() ? Optional.empty() : Optional.of(CHARACTERS_MESSAGE);
    }

}
