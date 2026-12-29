package ec.rehabelite.shared.config;

import java.net.InetAddress;
import java.net.UnknownHostException;
import java.util.ArrayList;
import java.util.List;
import java.util.regex.Pattern;
import org.springframework.security.web.util.matcher.IpAddressMatcher;

/**
 * The address of the client behind the proxies (TEC-21). Each proxy appends to X-Forwarded-For the address it received
 * the request from, and keeps what the client sent: only the end of the chain can be trusted. So the chain is read from
 * the connection backwards, skipping the known proxies, and the client is the first address that is not one of them.
 */
public class ClientAddressResolver {

    private static final Pattern IPV4 = Pattern.compile("\\d{1,3}(\\.\\d{1,3}){3}");
    private static final Pattern IPV4_WITH_PORT = Pattern.compile("(\\d{1,3}(?:\\.\\d{1,3}){3}):\\d{1,5}");
    private static final Pattern IPV6_IN_BRACKETS = Pattern.compile("\\[([0-9a-fA-F:.]+)](?::\\d{1,5})?");
    private static final Pattern IPV6 = Pattern.compile("[0-9a-fA-F:.]+");
    /** The longest IPv6 address (45), in brackets and with its port. The client writes these entries. */
    private static final int MAX_LENGTH = 53;

    private final List<IpAddressMatcher> trustedProxies;

    /** @param trustedProxies addresses or CIDR ranges of the proxies */
    public ClientAddressResolver(List<String> trustedProxies) {
        this.trustedProxies = trustedProxies.stream().map(IpAddressMatcher::new).toList();
    }

    /**
     * @param connectionAddress the address of the connection, which nobody can forge
     * @param forwardedFor      the values of X-Forwarded-For, in order; each one may hold several addresses
     * @return the last address of the chain that is not a known proxy. When every address is one, the first of them;
     *         when an entry is not an IP address, the one that follows it: whatever is before it cannot be trusted
     */
    public String resolve(String connectionAddress, List<String> forwardedFor) {
        List<String> chain = new ArrayList<>();
        forwardedFor.forEach(value -> chain.addAll(List.of(value.split(",", -1))));
        String client = connectionAddress;
        for (int i = chain.size() - 1; i >= 0 && isTrusted(client); i--) {
            String previous = addressOf(chain.get(i).strip());
            if (previous == null) {
                return client;
            }
            client = previous;
        }
        return client;
    }

    private boolean isTrusted(String address) {
        return addressOf(address) != null
                && trustedProxies.stream().anyMatch(range -> range.matches(addressOf(address)));
    }

    private static boolean isIpv6(String address) {
        return address.indexOf(':') >= 0 && IPV6.matcher(address).matches();
    }

    /** The IP address without its port, or null when it is not one. Never resolves a host name. */
    private static String addressOf(String entry) {
        if (entry == null || entry.length() > MAX_LENGTH) {
            return null;
        }
        var ipv4WithPort = IPV4_WITH_PORT.matcher(entry);
        var ipv6InBrackets = IPV6_IN_BRACKETS.matcher(entry);
        String address = entry;
        if (ipv4WithPort.matches()) {
            address = ipv4WithPort.group(1);
        } else if (ipv6InBrackets.matches()) {
            address = ipv6InBrackets.group(1);
        }
        if (!IPV4.matcher(address).matches() && !isIpv6(address)) {
            return null;
        }
        try {
            // With only digits and dots, or with a colon, the text is parsed as an address: there is no DNS lookup
            InetAddress.getByName(address);
            return address;
        } catch (UnknownHostException ex) {
            return null;
        }
    }

}
