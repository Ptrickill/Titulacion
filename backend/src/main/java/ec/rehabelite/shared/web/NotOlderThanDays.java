package ec.rehabelite.shared.web;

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

/**
 * A date that is at most {@link #value()} days before today in the clinic (validation clock of
 * {@code ValidationConfig}), e.g. the admission date of a new patient (MEJ-14). Null and future dates are valid here:
 * combine with @PastOrPresent.
 */
@Documented
@Constraint(validatedBy = NotOlderThanDays.Validator.class)
@Target({ElementType.FIELD, ElementType.PARAMETER, ElementType.RECORD_COMPONENT})
@Retention(RetentionPolicy.RUNTIME)
public @interface NotOlderThanDays {

    int value();

    String message();

    Class<?>[] groups() default {};

    Class<? extends Payload>[] payload() default {};

    class Validator implements ConstraintValidator<NotOlderThanDays, LocalDate> {

        private int days;

        @Override
        public void initialize(NotOlderThanDays annotation) {
            days = annotation.value();
        }

        @Override
        public boolean isValid(LocalDate value, ConstraintValidatorContext context) {
            return value == null
                    || !value.isBefore(LocalDate.now(context.getClockProvider().getClock()).minusDays(days));
        }

    }

}
