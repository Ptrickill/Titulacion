package ec.rehabelite.patients.web;

import ec.rehabelite.auth.AccountSummary;
import ec.rehabelite.catalogs.AddressFormatter;
import ec.rehabelite.patients.application.ConsentService.DataProcessingState;
import ec.rehabelite.patients.domain.Patient;
import java.time.LocalDate;
import org.mapstruct.Context;
import org.mapstruct.Mapper;
import org.mapstruct.Mapping;

@Mapper
interface PatientWebMapper {

    /**
     * The age is calculated on the given date (today in the clinic); it is never stored. The address is composed with
     * the place names of the INEC catalog (MEJ-03), and the portal account (MEJ-02) is the given one, or null. MEJ-06:
     * the state of the DATA_PROCESSING consent (MEJ-16: pending since when, or revoked), and the block of an accepted
     * erasure request.
     */
    @Mapping(target = "age", expression = "java(patient.ageOn(today))")
    @Mapping(target = "identification", expression = "java(patient.identification().label())")
    @Mapping(target = "address", expression = "java(addressFormatter.view(patient.getAddress()))")
    @Mapping(target = "needsCompletion", expression = "java(patient.needsCompletion(today))")
    @Mapping(target = "occupation", expression = "java(patient.occupationText())")
    @Mapping(target = "healthInsurer", source = "patient.healthInsurerCode")
    @Mapping(target = "healthInsurerName", expression = "java(patient.healthInsurerText())")
    @Mapping(target = "portalAccount", expression = "java(PortalAccountResponse.of(account))")
    @Mapping(target = "consentPending", expression = "java(consent.pending())")
    @Mapping(target = "consentPendingSince", expression = "java(consent.pendingSince())")
    @Mapping(target = "consentPendingDays", expression = "java(consent.pendingDays())")
    @Mapping(target = "consentRevoked", expression = "java(consent.revoked())")
    @Mapping(target = "legalRepresentative",
            expression = "java(LegalRepresentativeResponse.of(patient.getRepresentative()))")
    @Mapping(target = "needsRepresentative", expression = "java(patient.needsRepresentative(today))")
    @Mapping(target = "blocked", expression = "java(patient.isBlocked())")
    PatientResponse toResponse(Patient patient, @Context LocalDate today, @Context AddressFormatter addressFormatter,
            @Context AccountSummary account, @Context DataProcessingState consent);

    /** MEJ-16: whether the patient's DATA_PROCESSING consent is still pending (never given). */
    @Mapping(target = "age", expression = "java(patient.ageOn(today))")
    @Mapping(target = "identification", expression = "java(patient.identification().label())")
    @Mapping(target = "needsCompletion", expression = "java(patient.needsCompletion(today))")
    @Mapping(target = "consentPending", expression = "java(consentPending)")
    PatientSummaryResponse toSummary(Patient patient, @Context LocalDate today, @Context boolean consentPending);

}
