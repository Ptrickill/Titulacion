package ec.rehabelite.shared.web;

import ec.rehabelite.shared.domain.PersonAge;
import jakarta.validation.Constraint;
import jakarta.validation.ConstraintValidator;
import jakarta.validation.ConstraintValidatorContext;
import jakarta.validation.Payload;
import java.lang.annotation.Documented;
import java.lang.annotation.ElementType;
import java.lang.annotation.Retention;
import java.lang.annotation.RetentionPolicy;
import java.lang.annotation.Target;
import java.time.LocalDate;
import java.util.Optional;

/**
 * A birth date whose age today (in the clinic, from the validation clock of {@code ValidationConfig}) is within
 * [{@link #minAge()}, 100] (MEJ-14, {@link PersonAge}); null is valid, combine with @NotNull and @Past.
 */
@Documented
@Constraint(validatedBy = ValidBirthDate.Validator.class)
@Target({ElementType.FIELD, ElementType.PARAMETER, ElementType.RECORD_COMPONENT})
@Retention(RetentionPolicy.RUNTIME)
public @interface ValidBirthDate {

    /** Minimum completed years: 0 for a patient (the default), 18 for a staff member. */
    int minAge() default PersonAge.PATIENT_MIN_AGE;

    /** Message when the person is younger than {@link #minAge()}; needed only with a minimum above 0. */
    String minAgeMessage() default "";

    String message() default PersonAge.TOO_OLD_MESSAGE;

    Class<?>[] groups() default {};

    Class<? extends Payload>[] payload() default {};

    class Validator implements ConstraintValidator<ValidBirthDate, LocalDate> {

        private int minAge;
        private String minAgeMessage;

        @Override
        public void initialize(ValidBirthDate annotation) {
            minAge = annotation.minAge();
            minAgeMessage = annotation.minAgeMessage();
        }

        @Override
        public boolean isValid(LocalDate value, ConstraintValidatorContext context) {
            if (value == null) {
                return true;
            }
            LocalDate today = LocalDate.now(context.getClockProvider().getClock());
            if (value.isAfter(today)) {
                return true; // @Past reports it
            }
            int age = PersonAge.on(value, today);
            if (age > PersonAge.MAX_AGE) {
                return ConstraintMessages.accept(Optional.of(PersonAge.TOO_OLD_MESSAGE), context);
            }
            return age >= minAge || ConstraintMessages.accept(Optional.of(minAgeMessage), context);
        }

    }

}
