package ec.rehabelite.patients.domain;

/**
 * The identification of a patient (MEJ-15): the national ID, or the passport's country (ISO 3166-1 alpha-3) and
 * number. Exactly one of the two is filled, already normalized: the passport in upper case
 * ({@link Passport#normalizeNumber}). The rules of the values are checked by the request ({@code @ValidIdentification})
 * and by the database (V23).
 */
public record PatientIdentification(IdentificationType type, String nationalId, String passportCountry,
        String passportNumber) {

    public static PatientIdentification nationalId(String nationalId) {
        return new PatientIdentification(IdentificationType.NATIONAL_ID, nationalId == null ? null : nationalId.strip(),
                null, null);
    }

    public static PatientIdentification passport(String country, String number) {
        return new PatientIdentification(IdentificationType.PASSPORT, null, Passport.normalizeCountry(country),
                Passport.normalizeNumber(number));
    }

    public boolean isPassport() {
        return type == IdentificationType.PASSPORT;
    }

    /** The number written to identify the patient: the national ID or the passport number. */
    public String number() {
        return isPassport() ? passportNumber : nationalId;
    }

    /** As shown (MEJ-15): "Cédula 1710034065" or "Pasaporte (Colombia) AB123456". */
    public String label() {
        return isPassport()
                ? IdentificationType.PASSPORT.label() + " (" + Passport.countryName(passportCountry) + ") "
                        + passportNumber
                : IdentificationType.NATIONAL_ID.label() + " " + nationalId;
    }

    /** Never print personal data, e.g. in logs or debugger views. */
    @Override
    public String toString() {
        return "PatientIdentification[type=" + type + "]";
    }

}
