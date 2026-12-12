package ec.rehabelite.shared.domain;

import java.util.Locale;
import java.util.Optional;
import java.util.regex.Pattern;

/**
 * Email addresses of accounts, patients and staff (MEJ-14). Every email is stored without spaces at the ends and in
 * lower case ({@link #normalize}); V22 left the stored ones that way and its CHECK constraints keep them so, which
 * makes the unique constraints of the accounts and the staff records case-insensitive.
 * <p>
 * The rule of the registration and edition forms: from 6 to 100 characters ("a@b.ec" is the shortest real address)
 * and {@code local@domain.tld}, with at least one dot in the domain and a top-level domain of letters. The login and
 * the forgotten password only normalize, so an existing account with a longer email can always sign in. The
 * frontend applies the same rule ({@code shared/validation/email.ts}).
 */
public final class EmailAddress {

    public static final int MIN_LENGTH = 6;
    public static final int MAX_LENGTH = 100;

    public static final String LENGTH_MESSAGE = "El correo debe tener entre 6 y 100 caracteres.";
    public static final String FORMAT_MESSAGE = "Ingrese un correo válido, por ejemplo nombre@dominio.com.";

    private static final String LABEL = "[a-z0-9](?:[a-z0-9-]*[a-z0-9])?";
    // Possessive repetitions: a dot never belongs to a part, so they match the same as the greedy ones without
    // backtracking. The domain is one or more "label." followed by the letters of the top-level domain.
    private static final Pattern FORMAT = Pattern.compile(
            "^[a-z0-9!#$%&'*+/=?^_`{|}~-]++(?:\\.[a-z0-9!#$%&'*+/=?^_`{|}~-]++)*+@(?:" + LABEL
                    + "\\.)++[a-z]{2,}$");

    private EmailAddress() {
    }

    /** Without spaces at the ends and in lower case; null stays null. */
    public static String normalize(String email) {
        return email == null ? null : email.strip().toLowerCase(Locale.ROOT);
    }

    public static boolean isValid(String email) {
        return problem(email).isEmpty();
    }

    /** The message of the first rule the normalized email breaks, or empty (null breaks the length). */
    public static Optional<String> problem(String email) {
        String normalized = normalize(email);
        if (normalized == null || normalized.length() < MIN_LENGTH || normalized.length() > MAX_LENGTH) {
            return Optional.of(LENGTH_MESSAGE);
        }
        return FORMAT.matcher(normalized).matches() ? Optional.empty() : Optional.of(FORMAT_MESSAGE);
    }

}
