package ec.rehabelite.patients.domain;

import ec.rehabelite.shared.domain.EmailAddress;
import ec.rehabelite.shared.domain.NameCase;
import ec.rehabelite.shared.domain.PostalAddress;
import ec.rehabelite.shared.domain.Sex;
import java.time.LocalDate;

/**
 * Personal (non-clinical) data of a patient. Names and surnames are stored without extra spaces and with a capital
 * initial (MEJ-03, {@link NameCase}), text is stored trimmed, the email normalized ({@link EmailAddress}), and blank
 * optional values (ethnic self-identification, religion) as null. MEJ-14: the occupation is a code of
 * {@link Occupation}, with its short text only for {@link Occupation#OTHER}. MEJ-17: with health insurance, its
 * private insurer ({@link PatientInsurer}); without it, none.
 */
public record PersonalData(
        String firstName,
        String lastName,
        LocalDate birthDate,
        Sex sex,
        String phone,
        String email,
        PostalAddress address,
        Occupation occupation,
        String occupationOther,
        String educationLevel,
        boolean hasHealthInsurance,
        PatientInsurer insurer,
        String ethnicSelfIdentification,
        String religion) {

    public PersonalData {
        // MEJ-17: only a patient with health insurance has an insurer
        insurer = hasHealthInsurance ? insurer : null;
        firstName = NameCase.of(firstName);
        lastName = NameCase.of(lastName);
        phone = strip(phone);
        // MEJ-16: a patient may have no email (blank is none)
        email = blankToNull(EmailAddress.normalize(email));
        occupationOther = occupation == Occupation.OTHER ? blankToNull(collapse(occupationOther)) : null;
        educationLevel = strip(educationLevel);
        ethnicSelfIdentification = blankToNull(ethnicSelfIdentification);
        religion = blankToNull(religion);
    }

    private static String collapse(String value) {
        return value == null ? null : value.replaceAll("\\s+", " ");
    }

    private static String strip(String value) {
        return value == null ? null : value.strip();
    }

    private static String blankToNull(String value) {
        return value == null || value.isBlank() ? null : value.strip();
    }

    /** Never print personal data, e.g. in logs or debugger views. */
    @Override
    public String toString() {
        return "PersonalData[...]";
    }

}
