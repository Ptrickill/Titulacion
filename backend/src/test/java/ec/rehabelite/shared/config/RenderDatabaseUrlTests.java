package ec.rehabelite.shared.config;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import java.util.function.Supplier;
import org.junit.jupiter.api.Test;
import org.springframework.boot.SpringApplication;
import org.springframework.mock.env.MockEnvironment;

/** TEC-07: the JDBC URL derived from the DATABASE_URL of Render, never with its credentials. */
class RenderDatabaseUrlTests {

    private static final String PASSWORD = "Xk9Secret-Only-For-Tests";
    private static final String RENDER_URL = "postgresql://rehab_app:" + PASSWORD + "@dpg-test-a:5432/rehab_elite";

    /** DeferredLogFactory's only abstract method takes a supplier of the destination log. */
    private final RenderDatabaseUrl processor = new RenderDatabaseUrl(Supplier::get);

    @Test
    void derivesTheJdbcUrlWithoutTheCredentialsAndWithTls() {
        assertThat(RenderDatabaseUrl.jdbcUrl(RENDER_URL))
                .isEqualTo("jdbc:postgresql://dpg-test-a:5432/rehab_elite?sslmode=require")
                .doesNotContain(PASSWORD).doesNotContain("rehab_app");
    }

    @Test
    void acceptsThePostgresSchemeAndUsesTheDefaultPort() {
        assertThat(RenderDatabaseUrl.jdbcUrl(" postgres://u:p@db.internal/clinic "))
                .isEqualTo("jdbc:postgresql://db.internal:5432/clinic?sslmode=require");
    }

    @Test
    void rejectsWhatIsNotAPostgresqlUrlWithoutRepeatingTheValue() {
        for (String invalid : new String[] {"mysql://u:" + PASSWORD + "@h:3306/db",
                "postgresql://u:" + PASSWORD + "@h:5432/", "postgresql://u:" + PASSWORD + "@h:5432/a/b",
                "postgresql:///db", "not a url " + PASSWORD, "jdbc:postgresql://h:5432/db"}) {
            assertThatThrownBy(() -> RenderDatabaseUrl.jdbcUrl(invalid))
                    .isInstanceOf(IllegalStateException.class)
                    .hasMessage(RenderDatabaseUrl.INVALID)
                    .hasNoCause();
        }
    }

    @Test
    void setsDbUrlOnlyWhenItIsMissing() {
        MockEnvironment environment = new MockEnvironment().withProperty("DATABASE_URL", RENDER_URL);

        processor.postProcessEnvironment(environment, new SpringApplication());

        assertThat(environment.getProperty("DB_URL"))
                .isEqualTo("jdbc:postgresql://dpg-test-a:5432/rehab_elite?sslmode=require");
    }

    @Test
    void neverReplacesADbUrlThatIsAlreadyDefined() {
        MockEnvironment environment = new MockEnvironment()
                .withProperty("DATABASE_URL", RENDER_URL)
                .withProperty("DB_URL", "jdbc:postgresql://localhost:5432/rehab_elite");

        processor.postProcessEnvironment(environment, new SpringApplication());

        assertThat(environment.getProperty("DB_URL")).isEqualTo("jdbc:postgresql://localhost:5432/rehab_elite");
        assertThat(environment.getPropertySources().contains(RenderDatabaseUrl.PROPERTY_SOURCE_NAME)).isFalse();
    }

    @Test
    void doesNothingWithoutDatabaseUrl() {
        MockEnvironment environment = new MockEnvironment().withProperty("DATABASE_URL", " ");

        processor.postProcessEnvironment(environment, new SpringApplication());

        assertThat(environment.containsProperty("DB_URL")).isFalse();
    }

}
