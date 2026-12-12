package ec.rehabelite.patients.domain;

import java.util.Collections;
import java.util.Locale;
import java.util.Map;
import java.util.Optional;
import java.util.Set;
import java.util.TreeMap;

/**
 * Rules of the passport of a patient without an Ecuadorian national ID (MEJ-15).
 * <ul>
 * <li>The country that issued it is an ISO 3166-1 alpha-3 code of the JDK ({@link Locale#getISOCountries}), with no
 * external data; its Spanish name comes from the same JDK.</li>
 * <li>The number has 5 to 20 letters or digits, without spaces or symbols, and is stored in upper case
 * ({@link #normalizeNumber}). The characters are checked one by one, without a regular expression.</li>
 * </ul>
 * The frontend has the same list of countries ({@code shared/people/countries.ts}; {@code PassportCountryCatalogTests}
 * compares them) and the same rule of the number ({@code shared/validation/identification.ts}).
 */
public final class Passport {

    public static final int NUMBER_MIN_LENGTH = 5;
    public static final int NUMBER_MAX_LENGTH = 20;

    public static final String COUNTRY_MESSAGE = "Elija el país que emitió el pasaporte.";
    public static final String NUMBER_REQUIRED_MESSAGE = "Ingrese el número de pasaporte.";
    public static final String NUMBER_MESSAGE =
            "El pasaporte debe tener de 5 a 20 letras o dígitos, sin espacios ni símbolos.";

    private static final Locale SPANISH = Locale.forLanguageTag("es");

    /** Alpha-3 code to alpha-2 code, ordered by the alpha-3 code. */
    private static final Map<String, String> COUNTRIES = countries();

    private Passport() {
    }

    /** The alpha-3 codes of the countries, ordered. */
    public static Set<String> countryCodes() {
        return COUNTRIES.keySet();
    }

    /** The alpha-2 code of an alpha-3 code of the list (the one {@code Intl.DisplayNames} of the frontend uses). */
    public static Optional<String> alpha2(String country) {
        return Optional.ofNullable(country == null ? null : COUNTRIES.get(country));
    }

    public static boolean isValidCountry(String country) {
        return country != null && COUNTRIES.containsKey(country);
    }

    /** The Spanish name of the country ("Colombia"), or the code itself if it is not in the list. */
    public static String countryName(String country) {
        return alpha2(country).map(code -> Locale.of("", code).getDisplayCountry(SPANISH)).orElse(country);
    }

    /** Without spaces at the ends and in upper case; null stays null. Inner spaces stay, so the rule rejects them. */
    public static String normalizeNumber(String number) {
        return number == null ? null : number.strip().toUpperCase(Locale.ROOT);
    }

    /** Upper case for a country code; null stays null. */
    public static String normalizeCountry(String country) {
        return country == null ? null : country.strip().toUpperCase(Locale.ROOT);
    }

    /** The message of the rule the normalized number breaks, or empty (null or blank: the number is missing). */
    public static Optional<String> numberProblem(String number) {
        String normalized = normalizeNumber(number);
        if (normalized == null || normalized.isEmpty()) {
            return Optional.of(NUMBER_REQUIRED_MESSAGE);
        }
        if (normalized.length() < NUMBER_MIN_LENGTH || normalized.length() > NUMBER_MAX_LENGTH) {
            return Optional.of(NUMBER_MESSAGE);
        }
        for (int i = 0; i < normalized.length(); i++) {
            char c = normalized.charAt(i);
            if (!(c >= 'A' && c <= 'Z' || c >= '0' && c <= '9')) {
                return Optional.of(NUMBER_MESSAGE);
            }
        }
        return Optional.empty();
    }

    public static boolean isValidNumber(String number) {
        return numberProblem(number).isEmpty();
    }

    private static Map<String, String> countries() {
        Map<String, String> countries = new TreeMap<>();
        Set<String> alpha3 = Locale.getISOCountries(Locale.IsoCountryCode.PART1_ALPHA3);
        for (String code : Locale.getISOCountries()) {
            String three = Locale.of("", code).getISO3Country();
            if (alpha3.contains(three)) {
                countries.put(three, code);
            }
        }
        return Collections.unmodifiableMap(countries);
    }

}
