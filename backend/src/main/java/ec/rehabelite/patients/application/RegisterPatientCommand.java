package ec.rehabelite.patients.application;

import ec.rehabelite.patients.domain.LegalRepresentative;
import ec.rehabelite.patients.domain.PatientIdentification;
import ec.rehabelite.patients.domain.PersonalData;
import java.time.LocalDate;

/**
 * Admission and personal data of a new patient; the medical record number is assigned by the server. MEJ-15: the
 * identification is the national ID or a passport. MEJ-16: no consent is recorded by the reception (the patient gives
 * it with the code emailed to it); the legal representative, required under 15, or null.
 */
public record RegisterPatientCommand(PatientIdentification identification, LocalDate admissionDate,
        PersonalData personalData, LegalRepresentative representative) {

    /** Never print personal data, e.g. in logs or debugger views. */
    @Override
    public String toString() {
        return "RegisterPatientCommand[...]";
    }

}
