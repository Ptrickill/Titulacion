package ec.rehabelite.shared.config;

import static org.assertj.core.api.Assertions.assertThat;

import jakarta.servlet.http.HttpServletRequest;
import java.util.Collections;
import java.util.List;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.boot.context.properties.EnableConfigurationProperties;
import org.springframework.boot.test.context.ConfigDataApplicationContextInitializer;
import org.springframework.boot.test.context.runner.ApplicationContextRunner;
import org.springframework.boot.web.servlet.FilterRegistrationBean;
import org.springframework.context.annotation.Configuration;
import org.springframework.context.annotation.Import;
import org.springframework.mock.web.MockFilterChain;
import org.springframework.mock.web.MockHttpServletRequest;
import org.springframework.mock.web.MockHttpServletResponse;

/** TEC-21: the request that reaches the application, with the proxies of application.yml. */
class TrustedForwardedHeaderFilterTests {

    @Configuration(proxyBeanMethods = false)
    @EnableConfigurationProperties(AppProperties.class)
    @Import(ForwardedHeadersConfig.class)
    static class Config {
    }

    private final ApplicationContextRunner runner = new ApplicationContextRunner()
            .withInitializer(new ConfigDataApplicationContextInitializer())
            .withUserConfiguration(Config.class)
            .withPropertyValues("app.jwt.secret=test-only-secret-for-trusted-proxies-0123456789",
                    "app.clinical-data.key=AMRp+cyxpXVxQnCIXks0M2MdvAYMHYNvP5Rl4YUbhYM=");

    private final MockHttpServletRequest request = new MockHttpServletRequest("GET", "/api/audit-logs");

    @BeforeEach
    void connectThroughTheBalancer() {
        request.setRemoteAddr("10.0.0.12");
    }

    @Test
    void theApplicationSeesTheRealAddressAndScheme() {
        request.addHeader("X-Forwarded-For", "203.0.113.99, 198.51.100.20, 172.71.10.5, 10.0.0.3");
        request.addHeader("X-Forwarded-Proto", "https");
        request.addHeader("Accept", "application/json");

        runner.run(context -> {
            var received = filter(context.getBean(FilterRegistrationBean.class));
            assertThat(received.getRemoteAddr()).isEqualTo("198.51.100.20");
            assertThat(received.isSecure()).isTrue();
            assertThat(received.getHeader("Accept")).isEqualTo("application/json");
        });
    }

    @Test
    void theForwardedHeaderOfTheClientIsIgnored() {
        request.addHeader("Forwarded", "for=203.0.113.99;proto=https");

        runner.run(context -> {
            var received = filter(context.getBean(FilterRegistrationBean.class));
            assertThat(received.getRemoteAddr()).isEqualTo("10.0.0.12");
            assertThat(received.isSecure()).isFalse();
            assertThat(received.getHeader("Forwarded")).isNull();
            assertThat(Collections.list(received.getHeaderNames())).doesNotContain("Forwarded");
        });
    }

    @Test
    void aDeploymentCanAddItsOwnProxies() {
        request.addHeader("X-Forwarded-For", "203.0.113.99, 198.51.100.20, 192.0.2.44");

        runner.withPropertyValues("TRUSTED_PROXY_RANGES=192.0.2.0/24, 192.0.3.1").run(context -> {
            assertThat(context.getBean(AppProperties.class).proxies().extraRanges())
                    .isEqualTo(List.of("192.0.2.0/24", "192.0.3.1"));
            assertThat(filter(context.getBean(FilterRegistrationBean.class)).getRemoteAddr())
                    .isEqualTo("198.51.100.20");
        });
    }

    @Test
    void anInvalidRangeStopsTheApplication() {
        runner.withPropertyValues("TRUSTED_PROXY_RANGES=10.0.0.0/99").run(context -> assertThat(context).hasFailed());
    }

    private HttpServletRequest filter(FilterRegistrationBean<?> registration) throws Exception {
        MockFilterChain chain = new MockFilterChain();
        registration.getFilter().doFilter(request, new MockHttpServletResponse(), chain);
        return (HttpServletRequest) chain.getRequest();
    }

}
