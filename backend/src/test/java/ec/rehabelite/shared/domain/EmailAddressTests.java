package ec.rehabelite.shared.domain;

import static org.assertj.core.api.Assertions.assertThat;

import org.junit.jupiter.api.Test;

/** MEJ-14: emails stored trimmed and in lower case, from 6 to 100 characters with a dot in the domain. */
class EmailAddressTests {

    @Test
    void normalizesSpacesAndCase() {
        assertThat(EmailAddress.normalize("  Rosa.Ortiz@Correo.EC ")).isEqualTo("rosa.ortiz@correo.ec");
        assertThat(EmailAddress.normalize(null)).isNull();
    }

    @Test
    void acceptsTheUsualAddresses() {
        assertThat(EmailAddress.isValid("a@b.ec")).isTrue();
        assertThat(EmailAddress.isValid("rosa.ortiz+citas@correo.com.ec")).isTrue();
        assertThat(EmailAddress.isValid("  ROSA@MI-DOMINIO.COM ")).isTrue();
    }

    @Test
    void theLengthIsFrom6To100Characters() {
        assertThat(EmailAddress.problem("a@b.e")).contains(EmailAddress.LENGTH_MESSAGE);
        assertThat(EmailAddress.problem(null)).contains(EmailAddress.LENGTH_MESSAGE);
        String local = "a".repeat(64);
        assertThat(EmailAddress.problem(local + "@" + "b".repeat(32) + ".ec")).isEmpty();
        assertThat(EmailAddress.problem(local + "@" + "b".repeat(33) + ".ec")).contains(EmailAddress.LENGTH_MESSAGE);
    }

    @Test
    void rejectsAddressesWithoutADotInTheDomainOrWithSpaces() {
        for (String email : new String[] {"rosa@correo", "rosa@@correo.ec", "rosa correo@x.ec", "rosa@correo.e",
            "rosa@-correo.ec", "rosa@correo-.ec", ".rosa@correo.ec", "rosa..o@correo.ec", "rosa@correo.ec.",
            "rosa@correo.123", "rosa.correo.ec"}) {
            assertThat(EmailAddress.problem(email)).as(email).contains(EmailAddress.FORMAT_MESSAGE);
        }
    }

}
