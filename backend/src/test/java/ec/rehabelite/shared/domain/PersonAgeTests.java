package ec.rehabelite.shared.domain;

import static org.assertj.core.api.Assertions.assertThat;

import java.time.LocalDate;
import org.junit.jupiter.api.Test;

/** MEJ-14: at most 100 completed years; at least 0 for a patient and 18 for a staff member. */
class PersonAgeTests {

    private static final LocalDate TODAY = LocalDate.of(2026, 12, 11);

    @Test
    void aPatientIsFromBirthTo100CompletedYears() {
        assertThat(PersonAge.isWithin(TODAY, TODAY, PersonAge.PATIENT_MIN_AGE)).isTrue();
        assertThat(PersonAge.isWithin(LocalDate.of(1926, 12, 12), TODAY, PersonAge.PATIENT_MIN_AGE)).isTrue();
        assertThat(PersonAge.on(LocalDate.of(1926, 12, 12), TODAY)).isEqualTo(99);
        assertThat(PersonAge.isWithin(LocalDate.of(1925, 12, 12), TODAY, PersonAge.PATIENT_MIN_AGE)).isTrue();
        assertThat(PersonAge.isWithin(LocalDate.of(1925, 12, 11), TODAY, PersonAge.PATIENT_MIN_AGE)).isFalse();
    }

    @Test
    void aStaffMemberHasAtLeast18Years() {
        assertThat(PersonAge.isWithin(LocalDate.of(2008, 12, 11), TODAY, PersonAge.STAFF_MIN_AGE)).isTrue();
        assertThat(PersonAge.isWithin(LocalDate.of(2008, 12, 12), TODAY, PersonAge.STAFF_MIN_AGE)).isFalse();
    }

    @Test
    void aMissingBirthDateIsNotWithin() {
        assertThat(PersonAge.isWithin(null, TODAY, PersonAge.PATIENT_MIN_AGE)).isFalse();
    }

}
