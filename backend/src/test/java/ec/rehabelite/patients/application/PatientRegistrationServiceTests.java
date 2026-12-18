package ec.rehabelite.patients.application;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.doThrow;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.verifyNoInteractions;
import static org.mockito.Mockito.when;

import ec.rehabelite.audit.AuditAction;
import ec.rehabelite.audit.AuditLogService;
import ec.rehabelite.auth.CurrentUserProvider;
import ec.rehabelite.patients.domain.HealthInsurer;
import ec.rehabelite.patients.domain.HealthPlanType;
import ec.rehabelite.patients.domain.LegalRepresentative;
import ec.rehabelite.patients.domain.Occupation;
import ec.rehabelite.patients.domain.Patient;
import ec.rehabelite.patients.domain.PatientIdentification;
import ec.rehabelite.patients.domain.PatientInsurer;
import ec.rehabelite.patients.domain.PatientRepository;
import ec.rehabelite.patients.domain.PersonalData;
import ec.rehabelite.shared.domain.BusinessRuleException;
import ec.rehabelite.shared.domain.ConflictException;
import ec.rehabelite.shared.domain.InvalidRequestException;
import ec.rehabelite.shared.domain.PostalAddress;
import ec.rehabelite.shared.domain.ResourceNotFoundException;
import ec.rehabelite.shared.domain.Sex;
import java.time.Clock;
import java.time.Instant;
import java.time.LocalDate;
import java.time.ZoneOffset;
import java.util.Map;
import java.util.Optional;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.test.util.ReflectionTestUtils;

class PatientRegistrationServiceTests {

    private static final Long ADMIN_ID = 1L;
    private static final Long NEW_PATIENT_ID = 25L;
    private static final String NATIONAL_ID = "1710034065";
    /** 02:00 UTC on 30 October is still 29 October in Quito (UTC-5). */
    private static final Instant NOW = Instant.parse("2026-10-30T02:00:00Z");

    private final PatientRepository patientRepository = mock(PatientRepository.class);
    private final PatientIdentityRules identityRules = mock(PatientIdentityRules.class);
    private final CurrentUserProvider currentUserProvider = mock(CurrentUserProvider.class);
    private final AuditLogService auditLogService = mock(AuditLogService.class);

    private final ConsentRequestService consentRequests = mock(ConsentRequestService.class);

    private final PatientRegistrationService service = new PatientRegistrationService(patientRepository,
            identityRules, currentUserProvider, auditLogService, consentRequests, Clock.fixed(NOW, ZoneOffset.UTC));

    @BeforeEach
    void setUp() {
        when(currentUserProvider.currentUserId()).thenReturn(Optional.of(ADMIN_ID));
        when(patientRepository.save(any(Patient.class))).thenAnswer(invocation -> {
            Patient patient = invocation.getArgument(0);
            ReflectionTestUtils.setField(patient, "id", NEW_PATIENT_ID);
            return patient;
        });
    }

    @Test
    void registersThePatientAndAuditsTheCreation() {
        Patient patient = service.register(command(NATIONAL_ID, LocalDate.of(2026, 10, 20)));

        assertThat(patient.getId()).isEqualTo(NEW_PATIENT_ID);
        assertThat(patient.getMedicalRecordNumber()).isEqualTo(NATIONAL_ID);
        assertThat(patient.getAdmissionDate()).isEqualTo(LocalDate.of(2026, 10, 20));
        assertThat(patient.getCreatedBy()).isEqualTo(ADMIN_ID);
        assertThat(patient.getCreatedAt()).isEqualTo(NOW);
        assertThat(patient.getReligion()).isNull();
        verify(identityRules).checkIdentification(PatientIdentification.nationalId(NATIONAL_ID), null);
        verify(identityRules).checkEmail("juan.perez@correo.ec", null);
        verify(auditLogService).record(AuditAction.CREATE, PatientRegistrationService.AUDITED_ENTITY, NEW_PATIENT_ID);
        // MEJ-16: a patient with email receives its consent code, after it is saved
        verify(consentRequests).sendAtRegistration(patient);
    }

    @Test
    void aPatientWithoutEmailReceivesNoCode() {
        PersonalData data = personalData();
        PersonalData withoutEmail = new PersonalData(data.firstName(), data.lastName(), data.birthDate(), data.sex(),
                data.phone(), " ", data.address(), data.occupation(), data.occupationOther(), data.educationLevel(),
                data.hasHealthInsurance(), data.insurer(), data.ethnicSelfIdentification(), data.religion());

        Patient patient = service.register(new RegisterPatientCommand(PatientIdentification.nationalId(NATIONAL_ID),
                null, withoutEmail, null));

        assertThat(patient.getEmail()).isNull();
        verifyNoInteractions(consentRequests);
    }

    @Test
    void aPatientUnder15NeedsItsLegalRepresentative() {
        PersonalData data = personalData();
        PersonalData child = new PersonalData(data.firstName(), data.lastName(), LocalDate.of(2016, 3, 15),
                data.sex(), data.phone(), data.email(), data.address(), data.occupation(), data.occupationOther(),
                data.educationLevel(), data.hasHealthInsurance(), data.insurer(), data.ethnicSelfIdentification(),
                data.religion());

        assertThatThrownBy(() -> service.register(new RegisterPatientCommand(
                PatientIdentification.nationalId(NATIONAL_ID), null, child, null)))
                .isInstanceOf(InvalidRequestException.class)
                .hasMessage(LegalRepresentative.REQUIRED_MESSAGE);
        verify(patientRepository, never()).save(any());
        verifyNoInteractions(consentRequests);
    }

    @Test
    void aPassportGetsAForeignMedicalRecordNumberFromTheSequence() {
        when(patientRepository.nextForeignRecordNumber()).thenReturn(42L);
        PatientIdentification passport = PatientIdentification.passport("col", " ab123456 ");

        Patient patient = service.register(new RegisterPatientCommand(passport, LocalDate.of(2026, 10, 20),
                personalData(), null));

        assertThat(patient.getMedicalRecordNumber()).isEqualTo("EXT0000042");
        assertThat(patient.getNationalId()).isNull();
        assertThat(patient.getPassportCountry()).isEqualTo("COL");
        assertThat(patient.getPassportNumber()).isEqualTo("AB123456");
        verify(identityRules).checkIdentification(passport, null);
    }

    @Test
    void withoutAdmissionDateUsesTodayInTheClinic() {
        Patient patient = service.register(command(NATIONAL_ID, null));

        assertThat(patient.getAdmissionDate()).isEqualTo(LocalDate.of(2026, 10, 29));
    }

    @Test
    void aRegisteredNationalIdIsAConflictWithoutSavingOrAuditing() {
        doThrow(new ConflictException(PatientIdentityRules.DUPLICATE_NATIONAL_ID,
                Map.of(PatientIdentityRules.EXISTING_PATIENT_ID, 12L))).when(identityRules)
                .checkIdentification(PatientIdentification.nationalId(NATIONAL_ID), null);

        assertThatThrownBy(() -> service.register(command(NATIONAL_ID, null)))
                .isInstanceOf(ConflictException.class)
                .hasMessage(PatientIdentityRules.DUPLICATE_NATIONAL_ID);
        verify(patientRepository, never()).save(any());
        verifyNoInteractions(auditLogService);
    }

    @Test
    void birthDateAfterAdmissionIsRejectedWithoutSavingOrAuditing() {
        assertThatThrownBy(() -> service.register(command(NATIONAL_ID, LocalDate.of(1990, 1, 1))))
                .isInstanceOf(BusinessRuleException.class);
        verify(patientRepository, never()).save(any());
        verifyNoInteractions(auditLogService);
    }

    @Test
    void unknownPatientIsNotFound() {
        when(patientRepository.findById(99L)).thenReturn(Optional.empty());

        assertThatThrownBy(() -> service.findById(99L))
                .isInstanceOf(ResourceNotFoundException.class)
                .hasMessage(PatientRegistrationService.PATIENT_NOT_FOUND);
    }

    private static RegisterPatientCommand command(String nationalId, LocalDate admissionDate) {
        return new RegisterPatientCommand(PatientIdentification.nationalId(nationalId), admissionDate, personalData(),
                null);
    }

    private static PersonalData personalData() {
        return new PersonalData("Juan Carlos", "Pérez Gómez", LocalDate.of(1996, 3, 15), Sex.MALE, "0987654321",
                "juan.perez@correo.ec",
                new PostalAddress("17", "1701", "170156", "Av. Ilaló", "N12-34", "Río Pita", "Frente al parque"),
                Occupation.ENGINEER_OR_ARCHITECT, null, "Superior", true,
                new PatientInsurer(HealthInsurer.BMI_IGUALAS, null, HealthPlanType.CORPORATE), "Mestizo", "");
    }

}
