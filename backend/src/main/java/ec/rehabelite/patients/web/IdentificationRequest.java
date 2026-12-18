package ec.rehabelite.patients.web;

import ec.rehabelite.patients.domain.IdentificationType;
import ec.rehabelite.patients.domain.PatientIdentification;

/**
 * The identification part of the requests of a patient (MEJ-15), checked as a whole by {@link ValidIdentification}:
 * the national ID or the passport's country and number. The fields of the other identification are ignored.
 */
interface IdentificationRequest {

    String nationalId();

    String passportCountry();

    String passportNumber();

    /** The identification to check: when registering, NATIONAL_ID if none was sent; when editing, null keeps it. */
    IdentificationType requestedIdentificationType();

    /** The identification sent, normalized, or null when none (editing without it keeps the registered one). */
    default PatientIdentification sentIdentification() {
        IdentificationType type = requestedIdentificationType();
        if (type == null) {
            return null;
        }
        return type == IdentificationType.PASSPORT
                ? PatientIdentification.passport(passportCountry(), passportNumber())
                : PatientIdentification.nationalId(nationalId());
    }

}
