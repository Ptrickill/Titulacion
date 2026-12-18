package ec.rehabelite.shared.web;

import jakarta.validation.ConstraintValidatorContext;
import java.util.Optional;

/** Replaces the default message of a constraint with the message of the rule that the value breaks (MEJ-14). */
final class ConstraintMessages {

    private ConstraintMessages() {
    }

    /** True when there is no problem; otherwise reports the problem as the violation's message. */
    static boolean accept(Optional<String> problem, ConstraintValidatorContext context) {
        if (problem.isEmpty()) {
            return true;
        }
        context.disableDefaultConstraintViolation();
        // The message is a fixed Spanish text of the application: escape the characters of message interpolation
        context.buildConstraintViolationWithTemplate(problem.get().replace("\\", "\\\\").replace("{", "\\{")
                .replace("}", "\\}").replace("$", "\\$")).addConstraintViolation();
        return false;
    }

}
