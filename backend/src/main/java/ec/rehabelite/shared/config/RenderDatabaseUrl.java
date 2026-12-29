package ec.rehabelite.shared.config;

import java.net.URI;
import java.net.URISyntaxException;
import java.util.Map;
import java.util.Set;
import org.apache.commons.logging.Log;
import org.springframework.boot.EnvironmentPostProcessor;
import org.springframework.boot.SpringApplication;
import org.springframework.boot.logging.DeferredLogFactory;
import org.springframework.core.env.ConfigurableEnvironment;
import org.springframework.core.env.MapPropertySource;
import org.springframework.util.StringUtils;

/**
 * TEC-07: on Render the database is given as {@code DATABASE_URL}, the {@code connectionString} of the Blueprint
 * ({@code postgresql://user:password@host:port/database}), because {@code fromDatabase} offers neither the host nor
 * the port. When {@code DB_URL} is not defined, this derives it as a JDBC URL with only the host, the port and the
 * database, never the credentials (they come as {@code DB_USERNAME} and {@code DB_PASSWORD}), and requires TLS on the
 * internal connection ({@code sslmode=require}). With {@code DB_URL} defined (development, tests and CI) nothing
 * changes.
 * <p>
 * Registered in {@code META-INF/spring.factories} under {@code org.springframework.boot.EnvironmentPostProcessor}
 * (the package of the interface since Spring Boot 4.0). It runs after the configuration files, so a {@code DB_URL} of
 * {@code .env} also wins. Neither the URL nor its parts are ever logged: the connection string carries the password.
 * Logging is not initialized yet at this stage, so it logs through the {@link DeferredLogFactory} Spring Boot passes.
 */
public class RenderDatabaseUrl implements EnvironmentPostProcessor {

    static final String SOURCE = "DATABASE_URL";
    static final String TARGET = "DB_URL";
    static final String PROPERTY_SOURCE_NAME = "renderDatabaseUrl";
    static final String INVALID = "DATABASE_URL is not a PostgreSQL connection URL "
            + "(postgresql://user:password@host:port/database)";

    private static final Set<String> SCHEMES = Set.of("postgresql", "postgres");
    private static final int DEFAULT_PORT = 5432;

    private final Log log;

    public RenderDatabaseUrl(DeferredLogFactory logFactory) {
        this.log = logFactory.getLog(RenderDatabaseUrl.class);
    }

    @Override
    public void postProcessEnvironment(ConfigurableEnvironment environment, SpringApplication application) {
        String databaseUrl = environment.getProperty(SOURCE);
        if (environment.containsProperty(TARGET) || !StringUtils.hasText(databaseUrl)) {
            return;
        }
        environment.getPropertySources()
                .addLast(new MapPropertySource(PROPERTY_SOURCE_NAME, Map.of(TARGET, jdbcUrl(databaseUrl))));
        log.info("Database JDBC URL derived from DATABASE_URL (credentials excluded, sslmode=require)");
    }

    /**
     * The JDBC URL of a PostgreSQL connection URL: host, port (5432 when absent) and database, with TLS required.
     *
     * @throws IllegalStateException if it is not a PostgreSQL URL with a host and a database; the message never repeats
     *                               the value, which carries the password
     */
    static String jdbcUrl(String databaseUrl) {
        URI uri;
        try {
            uri = new URI(databaseUrl.strip());
        } catch (URISyntaxException e) {
            // The exception message repeats the input: it is not kept as the cause
            throw new IllegalStateException(INVALID);
        }
        String path = uri.getRawPath();
        if (uri.getScheme() == null || !SCHEMES.contains(uri.getScheme()) || uri.getHost() == null
                || path == null || path.length() < 2 || path.indexOf('/', 1) >= 0) {
            throw new IllegalStateException(INVALID);
        }
        int port = uri.getPort() == -1 ? DEFAULT_PORT : uri.getPort();
        return "jdbc:postgresql://" + uri.getHost() + ":" + port + path + "?sslmode=require";
    }

}
