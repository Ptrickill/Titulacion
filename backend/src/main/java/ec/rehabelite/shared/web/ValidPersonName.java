package ec.rehabelite.shared.web;

import ec.rehabelite.shared.domain.PersonName;
import jakarta.validation.Constraint;
import jakarta.validation.ConstraintValidator;
import jakarta.validation.ConstraintValidatorContext;
import jakarta.validation.Payload;
import java.lang.annotation.Documented;
import java.lang.annotation.ElementType;
import java.lang.annotation.Retention;
import java.lang.annotation.RetentionPolicy;
import java.lang.annotation.Target;

/**
 * First names or last names following {@link PersonName} (MEJ-14), with the message of the rule they break; null
 * or blank is valid (one error per field): combine with @NotBlank.
 */
@Documented
@Constraint(validatedBy = ValidPersonName.Validator.class)
@Target({ElementType.FIELD, ElementType.PARAMETER, ElementType.RECORD_COMPONENT})
@Retention(RetentionPolicy.RUNTIME)
public @interface ValidPersonName {

    String message() default PersonName.CHARACTERS_MESSAGE;

    Class<?>[] groups() default {};

    Class<? extends Payload>[] payload() default {};

    class Validator implements ConstraintValidator<ValidPersonName, String> {

        @Override
        public boolean isValid(String value, ConstraintValidatorContext context) {
            return value == null || value.isBlank() || ConstraintMessages.accept(PersonName.problem(value), context);
        }

    }

}
