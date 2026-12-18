package ec.rehabelite.patients;

import java.time.LocalDate;

/**
 * A patient in the people registry (MEJ-02): identification and contact, whether data is still to be completed and
 * the portal account, if any. Personal data only, never clinical data. MEJ-06: {@code blocked} by an accepted erasure
 * request; such a patient has nothing to complete (its contact data was cleared on purpose). MEJ-15: {@code nationalId}
 * is null for a patient identified by a passport, and {@code identification} is as shown ("Cédula 1710034065" or
 * "Pasaporte (Colombia) AB123456"). MEJ-16: {@code consentPendingSince} is the registration day of a patient that never
 * accepted DATA_PROCESSING, with the days it has been pending; both null otherwise (and for a blocked patient).
 */
public record PatientRegistryEntry(
        Long id,
        String nationalId,
        String identification,
        String firstName,
        String lastName,
        String email,
        String phone,
        boolean needsCompletion,
        Long portalUserId,
        boolean blocked,
        LocalDate consentPendingSince,
        Long consentPendingDays) {

    /** Never print personal data, e.g. in logs or debugger views. */
    @Override
    public String toString() {
        return "PatientRegistryEntry[id=" + id + "]";
    }

}
