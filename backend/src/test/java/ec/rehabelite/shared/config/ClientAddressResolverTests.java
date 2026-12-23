package ec.rehabelite.shared.config;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatIllegalArgumentException;

import java.util.List;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.CsvSource;

/** TEC-21: the client's address is read from the end of the chain, so the client cannot write another one. */
class ClientAddressResolverTests {

    private static final String BALANCER = "10.0.0.12";

    private final ClientAddressResolver resolver = new ClientAddressResolver(
            List.of("10.0.0.0/8", "172.64.0.0/13", "2606:4700::/32", "192.0.2.10"));

    @ParameterizedTest
    @CsvSource(delimiter = '|', value = {
            // What the client writes stays first and is never reached
            "203.0.113.99, 198.51.100.20, 172.71.10.5, 10.0.0.3  | 198.51.100.20",
            "10.0.0.1, 198.51.100.20, 172.71.10.5                | 198.51.100.20",
            "198.51.100.20                                       | 198.51.100.20",
            "198.51.100.20, 192.0.2.10                           | 198.51.100.20",
            "198.51.100.20:51234, 172.71.10.5:443                | 198.51.100.20",
            "2001:db8::7, 2606:4700::1                           | 2001:db8::7",
            "[2001:db8::7]:51234, 172.71.10.5                    | 2001:db8::7",
            // Only proxies: the first one
            "10.0.0.1, 172.71.10.5                               | 10.0.0.1",
            // Nothing before an entry that is not an address can be trusted
            "203.0.113.99, unknown, 172.71.10.5                  | 172.71.10.5",
            "203.0.113.99, , 172.71.10.5                         | 172.71.10.5",
            "203.0.113.99, abcd                                  | 10.0.0.12",
            "203.0.113.99, 999.1.1.1                             | 10.0.0.12",
            "clinic.example.com                                  | 10.0.0.12"})
    void takesTheLastAddressThatIsNotAProxy(String forwardedFor, String client) {
        assertThat(resolver.resolve(BALANCER, List.of(forwardedFor))).isEqualTo(client);
    }

    @Test
    void anEntryLongerThanAnyAddressIsNotOne() {
        assertThat(resolver.resolve(BALANCER, List.of("203.0.113.99, " + "a:".repeat(4_000)))).isEqualTo(BALANCER);
    }

    @Test
    void joinsARepeatedHeaderInOrder() {
        assertThat(resolver.resolve(BALANCER, List.of("203.0.113.99", "198.51.100.20, 172.71.10.5")))
                .isEqualTo("198.51.100.20");
    }

    @Test
    void ignoresTheHeaderOfAConnectionThatDoesNotComeFromAProxy() {
        assertThat(resolver.resolve("198.51.100.20", List.of("203.0.113.99"))).isEqualTo("198.51.100.20");
    }

    @Test
    void withoutTheHeaderIsTheConnection() {
        assertThat(resolver.resolve(BALANCER, List.of())).isEqualTo(BALANCER);
    }

    @Test
    void anInvalidRangeIsRejected() {
        List<String> ranges = List.of("10.0.0.0/99");
        assertThatIllegalArgumentException().isThrownBy(() -> new ClientAddressResolver(ranges));
    }

}
