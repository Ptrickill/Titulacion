package ec.rehabelite.patients.web;

import ec.rehabelite.patients.domain.HealthInsurer;
import ec.rehabelite.patients.domain.HealthPlanType;
import ec.rehabelite.patients.domain.PatientInsurer;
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
 * The private insurer of a patient (MEJ-17), on the request: with health insurance it is required, the text of "Otra
 * (especifique)" goes only with OTHER (2 to 60 characters) and the type of plan only with BMI Igualas Médicas, where it
 * is required; without health insurance the three go empty. Each problem is reported on its field
 * ({@code healthInsurer}, {@code healthInsurerOther} or {@code healthPlanType}) with its message. A missing answer to
 * "¿Tiene seguro de salud?" is left to its {@code @NotNull}.
 */
@Documented
@Constraint(validatedBy = ValidHealthInsurer.Validator.class)
@Target(ElementType.TYPE)
@Retention(RetentionPolicy.RUNTIME)
@interface ValidHealthInsurer {

    String message() default "La aseguradora no es válida.";

    Class<?>[] groups() default {};

    Class<? extends Payload>[] payload() default {};

    /** The insurance part of the requests of a patient. */
    interface Request {

        Boolean hasHealthInsurance();

        HealthInsurer healthInsurer();

        String healthInsurerOther();

        HealthPlanType healthPlanType();

        /** The insurer sent, or null without insurance. */
        default PatientInsurer insurer() {
            return Boolean.TRUE.equals(hasHealthInsurance())
                    ? PatientInsurer.of(healthInsurer(), healthInsurerOther(), healthPlanType())
                    : null;
        }

    }

    class Validator implements ConstraintValidator<ValidHealthInsurer, Request> {

        @Override
        public boolean isValid(Request request, ConstraintValidatorContext context) {
            if (request == null || request.hasHealthInsurance() == null) {
                return true;
            }
            context.disableDefaultConstraintViolation();
            HealthInsurer insurer = request.healthInsurer();
            String other = request.healthInsurerOther();
            HealthPlanType planType = request.healthPlanType();
            if (!request.hasHealthInsurance()) {
                boolean empty = insurer == null && (other == null || other.isBlank()) && planType == null;
                if (!empty) {
                    report(context, "healthInsurer", PatientInsurer.WITHOUT_INSURANCE);
                }
                return empty;
            }
            if (insurer == null) {
                report(context, "healthInsurer", PatientInsurer.REQUIRED);
                return false;
            }
            boolean valid = true;
            if (!PatientInsurer.acceptsOther(insurer, other)) {
                report(context, "healthInsurerOther", insurer == HealthInsurer.OTHER
                        ? PatientInsurer.OTHER_MESSAGE : PatientInsurer.OTHER_NOT_ALLOWED);
                valid = false;
            }
            if (insurer.needsPlanType() != (planType != null)) {
                report(context, "healthPlanType", insurer.needsPlanType()
                        ? PatientInsurer.PLAN_TYPE_REQUIRED : PatientInsurer.PLAN_TYPE_NOT_ALLOWED);
                valid = false;
            }
            return valid;
        }

        private static void report(ConstraintValidatorContext context, String field, String message) {
            context.buildConstraintViolationWithTemplate(message).addPropertyNode(field).addConstraintViolation();
        }

    }

}
