package ec.rehabelite.patients.domain;

import ec.rehabelite.shared.domain.EmailAddress;
import ec.rehabelite.shared.domain.PostalAddress;

/**
 * MEJ-20: the personal data a patient reviews and completes by itself in the portal: its contact (phone, email and
 * structured address), its occupation, its education level and the optional ethnic self-identification and religion.
 * Identification, names, birth date, sex, health insurance and its insurer, the representative and the consents are
 * never here: the reception keeps them. Stored as {@link PersonalData} stores them.
 */
public record OwnPatientData(
        String phone,
        String email,
        PostalAddress address,
        Occupation occupation,
        String occupationOther,
        String educationLevel,
        String ethnicSelfIdentification,
        String religion) {

    public OwnPatientData {
        phone = phone == null ? null : phone.strip();
        email = blankToNull(EmailAddress.normalize(email));
        occupationOther = occupation == Occupation.OTHER && occupationOther != null
                ? blankToNull(occupationOther.replaceAll("\\s+", " "))
                : null;
        educationLevel = educationLevel == null ? null : educationLevel.strip();
        ethnicSelfIdentification = blankToNull(ethnicSelfIdentification);
        religion = blankToNull(religion);
    }

    private static String blankToNull(String value) {
        return value == null || value.isBlank() ? null : value.strip();
    }

    /** Never print personal data, e.g. in logs or debugger views. */
    @Override
    public String toString() {
        return "OwnPatientData[...]";
    }

}
