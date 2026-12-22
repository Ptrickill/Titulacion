package ec.rehabelite.shared.config;

import static org.assertj.core.api.Assertions.assertThat;
import static org.junit.jupiter.api.Assumptions.assumeTrue;

import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.boot.WebApplicationType;
import org.springframework.boot.builder.SpringApplicationBuilder;
import org.springframework.context.ConfigurableApplicationContext;
import org.springframework.context.annotation.Configuration;

/**
 * TEC-07: a real Spring Boot startup loads {@link RenderDatabaseUrl} from {@code META-INF/spring.factories} and
 * derives {@code DB_URL}, which {@code spring.datasource.url} resolves, from the {@code DATABASE_URL} of Render without
 * the credentials. {@code render-database-url-test.yml} repeats the datasource URL of {@code application.yml} without
 * its {@code .env} import, so a local {@code .env} cannot change the result.
 */
class RenderDatabaseUrlIntegrationTests {

    private static final String PASSWORD = "Xk9Secret-Only-For-Tests";
    private static final String RENDER_URL = "postgresql://rehab_app:" + PASSWORD
            + "@dpg-test-a.virginia-postgres.render.com:5432/rehab_elite";
    private static final String JDBC_URL =
            "jdbc:postgresql://dpg-test-a.virginia-postgres.render.com:5432/rehab_elite?sslmode=require";

    @Configuration(proxyBeanMethods = false)
    static class EmptyApplication {
    }

    @BeforeEach
    void noDbUrlInTheOperatingSystem() {
        assumeTrue(System.getenv("DB_URL") == null, "DB_URL is defined in the environment of this machine");
    }

    @Test
    void theStartupDerivesDbUrlFromDatabaseUrlWithoutTheCredentials() {
        try (ConfigurableApplicationContext context = start("--DATABASE_URL=" + RENDER_URL)) {
            String dbUrl = context.getEnvironment().getProperty("DB_URL");

            assertThat(dbUrl).isEqualTo(JDBC_URL).doesNotContain(PASSWORD).doesNotContain("rehab_app");
            assertThat(context.getEnvironment().getProperty("spring.datasource.url")).isEqualTo(JDBC_URL);
        }
    }

    @Test
    void aDbUrlOfTheConfigurationWinsOverDatabaseUrl() {
        try (ConfigurableApplicationContext context = start("--DATABASE_URL=" + RENDER_URL,
                "--DB_URL=jdbc:postgresql://localhost:5432/rehab_elite")) {
            assertThat(context.getEnvironment().getProperty("spring.datasource.url"))
                    .isEqualTo("jdbc:postgresql://localhost:5432/rehab_elite");
        }
    }

    @Test
    void withoutDatabaseUrlTheLocalDefaultStays() {
        try (ConfigurableApplicationContext context = start()) {
            assertThat(context.getEnvironment().containsProperty("DB_URL")).isFalse();
            assertThat(context.getEnvironment().getProperty("spring.datasource.url"))
                    .isEqualTo("jdbc:postgresql://localhost:5432/rehab_elite");
        }
    }

    private static ConfigurableApplicationContext start(String... arguments) {
        String[] all = new String[arguments.length + 1];
        all[0] = "--spring.config.name=render-database-url-test";
        System.arraycopy(arguments, 0, all, 1, arguments.length);
        return new SpringApplicationBuilder(EmptyApplication.class)
                .web(WebApplicationType.NONE)
                .logStartupInfo(false)
                .run(all);
    }

}
