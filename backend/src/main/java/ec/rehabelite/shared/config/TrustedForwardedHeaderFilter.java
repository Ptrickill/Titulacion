package ec.rehabelite.shared.config;

import jakarta.servlet.FilterChain;
import jakarta.servlet.ServletException;
import jakarta.servlet.http.HttpServletRequest;
import jakarta.servlet.http.HttpServletRequestWrapper;
import jakarta.servlet.http.HttpServletResponse;
import java.io.IOException;
import java.util.Collections;
import java.util.Enumeration;
import java.util.List;
import org.springframework.web.filter.ForwardedHeaderFilter;

/**
 * Spring's {@link ForwardedHeaderFilter} takes the first address of X-Forwarded-For, or the one of Forwarded, and both
 * can be written by the client (TEC-21). This one gives it only the address of the {@link ClientAddressResolver} and
 * hides Forwarded, which the proxies of Render pass through untouched. The scheme and the host still come from
 * X-Forwarded-Proto and X-Forwarded-Host.
 */
class TrustedForwardedHeaderFilter extends ForwardedHeaderFilter {

    private static final String FORWARDED = "Forwarded";
    private static final String FORWARDED_FOR = "X-Forwarded-For";

    private final ClientAddressResolver clientAddresses;

    TrustedForwardedHeaderFilter(ClientAddressResolver clientAddresses) {
        this.clientAddresses = clientAddresses;
    }

    @Override
    protected void doFilterInternal(HttpServletRequest request, HttpServletResponse response, FilterChain chain)
            throws ServletException, IOException {
        super.doFilterInternal(new TrustedRequest(request, clientAddresses), response, chain);
    }

    private static final class TrustedRequest extends HttpServletRequestWrapper {

        /** The only value of X-Forwarded-For, or none when the request does not bring the header. */
        private final List<String> forwardedFor;

        TrustedRequest(HttpServletRequest request, ClientAddressResolver clientAddresses) {
            super(request);
            List<String> received = Collections.list(request.getHeaders(FORWARDED_FOR));
            this.forwardedFor = received.isEmpty() ? List.of()
                    : List.of(clientAddresses.resolve(request.getRemoteAddr(), received));
        }

        @Override
        public String getHeader(String name) {
            Enumeration<String> values = getHeaders(name);
            return values.hasMoreElements() ? values.nextElement() : null;
        }

        @Override
        public Enumeration<String> getHeaders(String name) {
            if (FORWARDED.equalsIgnoreCase(name)) {
                return Collections.emptyEnumeration();
            }
            return FORWARDED_FOR.equalsIgnoreCase(name) ? Collections.enumeration(forwardedFor)
                    : super.getHeaders(name);
        }

        @Override
        public Enumeration<String> getHeaderNames() {
            return Collections.enumeration(Collections.list(super.getHeaderNames()).stream()
                    .filter(name -> !FORWARDED.equalsIgnoreCase(name)).toList());
        }

    }

}
