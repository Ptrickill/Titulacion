package ec.rehabelite.patients.domain;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import ec.rehabelite.shared.domain.BusinessRuleException;
import ec.rehabelite.shared.domain.PostalAddress;
import ec.rehabelite.shared.domain.Sex;
import java.time.Instant;
import java.time.LocalDate;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.ValueSource;

/** MEJ-15: the rules of the passport, the label of the identification and when a patient may change it. */
class PassportTests {

    private static final Instant NOW = Instant.parse("2026-10-30T15:00:00Z");

    @ParameterizedTest
    @ValueSource(strings = {"AB123", "ab123456", " ZZ0000001 ", "12345678901234567890", "A1B2C3"})
    void acceptsFiveToTwentyLettersOrDigitsInAnyCase(String number) {
        assertThat(Passport.isValidNumber(number)).isTrue();
    }

    @ParameterizedTest
    @ValueSource(strings = {"AB12", "123456789012345678901", "AB 12345", "AB-12345", "AB.12345", "ÑA12345",
            "AB12345\t9"})
    void rejectsShortLongOrSymbolNumbersWithTheRuleMessage(String number) {
        assertThat(Passport.numberProblem(number)).contains(Passport.NUMBER_MESSAGE);
    }

    @Test
    void aMissingNumberHasItsOwnMessage() {
        assertThat(Passport.numberProblem(null)).contains(Passport.NUMBER_REQUIRED_MESSAGE);
        assertThat(Passport.numberProblem("   ")).contains(Passport.NUMBER_REQUIRED_MESSAGE);
    }

    @Test
    void theNumberIsStoredInUpperCaseWithoutOuterSpaces() {
        assertThat(Passport.normalizeNumber("  ab123456 ")).isEqualTo("AB123456");
        assertThat(Passport.normalizeNumber(null)).isNull();
    }

    @Test
    void theCountriesAreTheIsoAlpha3CodesOfTheJdkWithTheirSpanishName() {
        assertThat(Passport.countryCodes()).contains("COL", "PER", "VEN", "USA", "ESP", "ECU")
                .allMatch(code -> code.matches("[A-Z]{3}")).hasSizeGreaterThan(240);
        assertThat(Passport.isValidCountry("COL")).isTrue();
        assertThat(Passport.isValidCountry("col")).isFalse();
        assertThat(Passport.isValidCountry("XXX")).isFalse();
        assertThat(Passport.isValidCountry(null)).isFalse();
        assertThat(Passport.alpha2("COL")).contains("CO");
        assertThat(Passport.countryName("COL")).isEqualTo("Colombia");
        assertThat(Passport.countryName("ESP")).isEqualTo("España");
    }

    @Test
    void theLabelNamesTheTypeTheCountryAndTheNumber() {
        assertThat(PatientIdentification.nationalId("1710034065").label()).isEqualTo("Cédula 1710034065");
        assertThat(PatientIdentification.passport("col", "ab123456").label())
                .isEqualTo("Pasaporte (Colombia) AB123456");
        assertThat(PatientIdentification.passport("COL", "AB123456").toString()).doesNotContain("AB123456");
    }

    @Test
    void aPassportPatientMayRenewItsPassportOrRegisterItsNationalIdOnce() {
        Patient patient = Patient.register(PatientIdentification.passport("COL", "AB123456"), "EXT0000001",
                LocalDate.of(2026, 10, 30), personalData(), 1L, NOW);

        assertThat(patient.update(PatientIdentification.passport("COL", "CD789012"), LocalDate.of(2026, 10, 30),
                personalData(), 2L, NOW)).isTrue();
        assertThat(patient.getPassportNumber()).isEqualTo("CD789012");

        assertThat(patient.update(PatientIdentification.nationalId("1710034065"), LocalDate.of(2026, 10, 30),
                personalData(), 2L, NOW)).isTrue();
        assertThat(patient.getIdentificationType()).isEqualTo(IdentificationType.NATIONAL_ID);
        assertThat(patient.getNationalId()).isEqualTo("1710034065");
        assertThat(patient.getPassportCountry()).isNull();
        assertThat(patient.getPassportNumber()).isNull();
        assertThat(patient.getMedicalRecordNumber()).isEqualTo("EXT0000001");

        assertThatThrownBy(() -> patient.update(PatientIdentification.passport("COL", "CD789012"),
                LocalDate.of(2026, 10, 30), personalData(), 2L, NOW))
                .isInstanceOf(BusinessRuleException.class)
                .hasMessage(Patient.NO_PASSPORT_AFTER_NATIONAL_ID);
    }

    @Test
    void aNationalIdNeverChangesAndTheSameIdentificationIsNoChange() {
        Patient patient = Patient.register("1710034065", LocalDate.of(2026, 10, 30), personalData(), 1L, NOW);

        assertThat(patient.update(PatientIdentification.nationalId("1710034065"), LocalDate.of(2026, 10, 30),
                personalData(), 2L, NOW)).isFalse();
        assertThat(patient.identificationProblem(PatientIdentification.nationalId("0950000067")))
                .isEqualTo(Patient.NATIONAL_ID_FIXED);
        assertThatThrownBy(() -> patient.update(PatientIdentification.nationalId("0950000067"),
                LocalDate.of(2026, 10, 30), personalData(), 2L, NOW))
                .isInstanceOf(BusinessRuleException.class)
                .hasMessage(Patient.NATIONAL_ID_FIXED);
    }

    private static PersonalData personalData() {
        return new PersonalData("Valentina", "Restrepo Gómez", LocalDate.of(1991, 8, 21), Sex.FEMALE, "0990000116",
                "valentina.restrepo@correo.ec",
                new PostalAddress("17", "1701", "170112", "Av. de Prueba", "E5-20", "Calle Ficticia", "Departamento 4B"),
                Occupation.ENGINEER_OR_ARCHITECT, null, "Superior", false, null, null, null);
    }

}
