package ec.rehabelite.patients.web;

import ec.rehabelite.patients.domain.IdentificationType;
import ec.rehabelite.patients.domain.Passport;
import jakarta.validation.Constraint;
import jakarta.validation.ConstraintValidator;
import jakarta.validation.ConstraintValidatorContext;
import jakarta.validation.Payload;
import java.lang.annotation.Documented;
import java.lang.annotation.ElementType;
import java.lang.annotation.Retention;
import java.lang.annotation.RetentionPolicy;
import java.lang.annotation.Target;
import java.util.Optional;

/**
 * The identification of a patient (MEJ-15), on the request: with a national ID it is required (its rule is
 * {@code @ValidNationalId} on the field); with a passport, the country must be one of the list and the number follow
 * {@link Passport}. Each problem is reported on its field ({@code nationalId}, {@code passportCountry} or
 * {@code passportNumber}) with its message.
 */
@Documented
@Constraint(validatedBy = ValidIdentification.Validator.class)
@Target(ElementType.TYPE)
@Retention(RetentionPolicy.RUNTIME)
@interface ValidIdentification {

    String NATIONAL_ID_REQUIRED = "Ingrese la cédula.";

    String message() default "La identificación no es válida.";

    Class<?>[] groups() default {};

    Class<? extends Payload>[] payload() default {};

    class Validator implements ConstraintValidator<ValidIdentification, IdentificationRequest> {

        @Override
        public boolean isValid(IdentificationRequest request, ConstraintValidatorContext context) {
            IdentificationType type = request == null ? null : request.requestedIdentificationType();
            if (type == null) {
                return true;
            }
            context.disableDefaultConstraintViolation();
            boolean valid = true;
            if (type == IdentificationType.NATIONAL_ID) {
                if (request.nationalId() == null || request.nationalId().isBlank()) {
                    report(context, "nationalId", NATIONAL_ID_REQUIRED);
                    valid = false;
                }
                return valid;
            }
            if (!Passport.isValidCountry(Passport.normalizeCountry(request.passportCountry()))) {
                report(context, "passportCountry", Passport.COUNTRY_MESSAGE);
                valid = false;
            }
            Optional<String> numberProblem = Passport.numberProblem(request.passportNumber());
            if (numberProblem.isPresent()) {
                report(context, "passportNumber", numberProblem.get());
                valid = false;
            }
            return valid;
        }

        private static void report(ConstraintValidatorContext context, String field, String message) {
            context.buildConstraintViolationWithTemplate(message).addPropertyNode(field).addConstraintViolation();
        }

    }

}
