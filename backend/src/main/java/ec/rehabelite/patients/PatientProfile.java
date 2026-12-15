package ec.rehabelite.patients;

import java.time.LocalDate;
import java.time.Period;

/**
 * Personal and contact data of a patient for the full clinical record view (HU-09). Ethnic self-identification and
 * religion are left out: no other module needs them.
 *
 * @param nationalId null for a patient identified by a passport (MEJ-15)
 * @param identification as shown (MEJ-15): "Cédula 1710034065" or "Pasaporte (Colombia) AB123456"
 * @param sex {@code MALE} or {@code FEMALE}
 * @param address the composed address (MEJ-03), with the place names of the INEC catalog; for a patient registered
 *                before MEJ-03, its former free text
 * @param addressComplete whether the address has its place and streets (false until an old patient is edited)
 * @param hasHealthInsurance "¿Tiene seguro de salud?" (MEJ-03); null after an accepted erasure (MEJ-06)
 * @param healthInsurer the private insurer as shown (MEJ-17): its name, with the plan for BMI, or the text of "Otra";
 *                      null without insurance or while it is still to be recorded. The physiotherapist sees it in the
 *                      record; no other module reads it (the portal, the reports and the AI summaries never do)
 * @param reimbursement what the record offers for the reimbursement of that insurer (MEJ-21); null without one
 */
public record PatientProfile(
        Long id,
        String nationalId,
        String identification,
        String medicalRecordNumber,
        String firstName,
        String lastName,
        LocalDate birthDate,
        String sex,
        String phone,
        String email,
        String address,
        boolean addressComplete,
        String occupation,
        String educationLevel,
        Boolean hasHealthInsurance,
        String healthInsurer,
        ReimbursementOption reimbursement,
        LocalDate admissionDate) {

    /** Completed years on the given date; the age is never stored. */
    public int ageOn(LocalDate date) {
        return Period.between(birthDate, date).getYears();
    }

    /** Never print personal data, e.g. in logs or debugger views. */
    @Override
    public String toString() {
        return "PatientProfile[id=" + id + "]";
    }

}
