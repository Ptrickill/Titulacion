package ec.rehabelite.shared.config;

import jakarta.servlet.DispatcherType;
import org.springframework.boot.web.servlet.FilterRegistrationBean;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;
import org.springframework.core.Ordered;

/**
 * The headers of the proxies (TEC-21), before any other filter: so the audit, the limit of invalid consent links and
 * HSTS see the client's address and scheme. server.forward-headers-strategy is none: Spring Boot adds no other filter.
 */
@Configuration(proxyBeanMethods = false)
class ForwardedHeadersConfig {

    @Bean
    FilterRegistrationBean<TrustedForwardedHeaderFilter> trustedForwardedHeaderFilter(AppProperties properties) {
        var filter = new TrustedForwardedHeaderFilter(new ClientAddressResolver(properties.proxies().allRanges()));
        var registration = new FilterRegistrationBean<>(filter);
        registration.setDispatcherTypes(DispatcherType.REQUEST, DispatcherType.ASYNC, DispatcherType.ERROR);
        registration.setOrder(Ordered.HIGHEST_PRECEDENCE);
        return registration;
    }

}
