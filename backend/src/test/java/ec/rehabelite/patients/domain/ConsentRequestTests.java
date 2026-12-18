package ec.rehabelite.patients.domain;

import static org.assertj.core.api.Assertions.assertThat;

import java.time.Duration;
import java.time.Instant;
import java.util.HashSet;
import java.util.Set;
import org.junit.jupiter.api.Test;

/** MEJ-16 (D17): the one-time code and link of a consent request, of which only the hashes are stored. */
class ConsentRequestTests {

    private static final Instant NOW = Instant.parse("2026-12-10T15:00:00Z");

    @Test
    void theCodeHasSixDigitsAndTheTokenIsLongAndUrlSafe() {
        Set<String> codes = new HashSet<>();
        for (int i = 0; i < 200; i++) {
            String code = ConsentSecrets.newCode();
            assertThat(ConsentSecrets.looksLikeCode(code)).as(code).isTrue();
            codes.add(code);
        }
        assertThat(codes).hasSizeGreaterThan(150);
        assertThat(ConsentSecrets.newToken()).hasSize(43).matches("[A-Za-z0-9_-]+");
        assertThat(ConsentSecrets.newSalt()).hasSize(32);
    }

    @Test
    void onlySixDigitsLookLikeACode() {
        assertThat(ConsentSecrets.looksLikeCode("012345")).isTrue();
        assertThat(ConsentSecrets.looksLikeCode(null)).isFalse();
        assertThat(ConsentSecrets.looksLikeCode("12345")).isFalse();
        assertThat(ConsentSecrets.looksLikeCode("1234567")).isFalse();
        assertThat(ConsentSecrets.looksLikeCode("12345a")).isFalse();
        assertThat(ConsentSecrets.looksLikeCode(" 12345")).isFalse();
        assertThat(ConsentSecrets.looksLikeCode("１２３４５６")).as("full-width digits").isFalse();
    }

    @Test
    void theRequestKeepsOnlyHashesAndRecognizesItsCode() {
        ConsentRequest request = issue("482913", "token-del-enlace");

        assertThat(request.getCodeHash()).hasSize(64).doesNotContain("482913");
        assertThat(request.getLinkTokenHash()).isEqualTo(ConsentSecrets.tokenHash("token-del-enlace"))
                .doesNotContain("token-del-enlace");
        assertThat(request.matchesCode("482913")).isTrue();
        assertThat(request.matchesCode("482914")).isFalse();
        // The salt is the request's own: the same code gives another hash in another request
        assertThat(issue("482913", "otro-token").getCodeHash()).isNotEqualTo(request.getCodeHash());
    }

    @Test
    void theCodeExpiresBeforeTheLinkAndRunsOutOfAttempts() {
        ConsentRequest request = issue("482913", "token");

        assertThat(request.acceptsCode(NOW.plus(Duration.ofMinutes(9)), 5)).isTrue();
        assertThat(request.acceptsCode(NOW.plus(Duration.ofMinutes(10)), 5)).isFalse();
        assertThat(request.acceptsLink(NOW.plus(Duration.ofHours(47)))).isTrue();
        assertThat(request.acceptsLink(NOW.plus(Duration.ofHours(48)))).isFalse();

        for (int i = 0; i < 4; i++) {
            request.recordFailedAttempt();
        }
        assertThat(request.acceptsCode(NOW, 5)).isTrue();
        request.recordFailedAttempt();
        assertThat(request.acceptsCode(NOW, 5)).isFalse();
        assertThat(request.acceptsLink(NOW)).as("the attempts limit only the code").isTrue();
    }

    @Test
    void aUsedOrClosedRequestNoLongerWorks() {
        ConsentRequest used = issue("482913", "token");
        used.markUsed(NOW);
        ConsentRequest closed = issue("482913", "token");
        closed.close(NOW);

        for (ConsentRequest request : new ConsentRequest[] {used, closed}) {
            assertThat(request.isOpen()).isFalse();
            assertThat(request.acceptsCode(NOW, 5)).isFalse();
            assertThat(request.acceptsLink(NOW)).isFalse();
        }
    }

    @Test
    void theLabelOfARepresentativeNamesItsIdentificationAndRelationship() {
        LegalRepresentative representative = LegalRepresentative.of("  MARÍA josé ", "ortiz  vega",
                PatientIdentification.nationalId("1710034065"), RepresentativeRelationship.MOTHER);

        assertThat(representative.fullName()).isEqualTo("María José Ortiz Vega");
        assertThat(representative.label()).isEqualTo("María José Ortiz Vega, Cédula 1710034065, Madre");
        assertThat(representative.toString()).doesNotContain("María", "1710034065");
    }

    private static ConsentRequest issue(String code, String token) {
        return ConsentRequest.issue(7L, code, token, NOW, NOW.plus(Duration.ofMinutes(10)),
                NOW.plus(Duration.ofHours(48)), 3L);
    }

}
