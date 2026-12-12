package ec.rehabelite.shared.domain;

import java.time.LocalDate;
import java.time.Period;

/**
 * Age limits of patients and staff (MEJ-14), always calculated from the birth date on today's date in the clinic (the
 * age is never stored): at most 100 completed years, and at least 0 for a patient (the clinic treats children) and 18
 * for a staff member. The frontend applies the same rule ({@code shared/validation/birth-date.ts}).
 */
public final class PersonAge {

    public static final int MAX_AGE = 100;
    public static final int PATIENT_MIN_AGE = 0;
    public static final int STAFF_MIN_AGE = 18;

    public static final String TOO_OLD_MESSAGE =
            "La edad no puede ser mayor de 100 años. Revise la fecha de nacimiento.";
    public static final String STAFF_TOO_YOUNG_MESSAGE = "El personal debe tener al menos 18 años.";

    private PersonAge() {
    }

    /** Completed years on the given date. */
    public static int on(LocalDate birthDate, LocalDate date) {
        return Period.between(birthDate, date).getYears();
    }

    /** Whether the age on the given date is within [minAge, 100]; null is not within. */
    public static boolean isWithin(LocalDate birthDate, LocalDate date, int minAge) {
        if (birthDate == null) {
            return false;
        }
        int age = on(birthDate, date);
        return age >= minAge && age <= MAX_AGE;
    }

}
