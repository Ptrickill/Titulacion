package ec.rehabelite.shared.web;

import static org.assertj.core.api.Assertions.assertThat;

import ec.rehabelite.AbstractIntegrationTest;
import ec.rehabelite.auth.Role;
import ec.rehabelite.auth.application.JwtTokenService;
import ec.rehabelite.auth.domain.User;
import ec.rehabelite.auth.domain.UserRepository;
import jakarta.servlet.Filter;
import jakarta.servlet.http.HttpServletRequest;
import java.io.IOException;
import java.net.URI;
import java.net.http.HttpClient;
import java.net.http.HttpRequest;
import java.net.http.HttpResponse;
import java.nio.file.Files;
import java.nio.file.Path;
import java.time.Instant;
import java.util.UUID;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.ValueSource;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.boot.test.web.server.LocalServerPort;
import org.springframework.boot.web.servlet.FilterRegistrationBean;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Import;
import org.springframework.http.HttpHeaders;
import org.springframework.http.MediaType;
import org.springframework.test.context.DynamicPropertyRegistry;
import org.springframework.test.context.DynamicPropertySource;
import tools.jackson.databind.JsonNode;
import tools.jackson.databind.json.JsonMapper;

/**
 * TEC-23: a request that Tomcat cannot read is an error of the client, never a 500. MockMvc does not read the query
 * string nor the multipart body as the server does, so these tests send the requests to a real Tomcat.
 */
@SpringBootTest(webEnvironment = SpringBootTest.WebEnvironment.RANDOM_PORT, properties = {
    "spring.servlet.multipart.max-file-size=100KB",
    "spring.servlet.multipart.max-request-size=200KB",
    "server.tomcat.max-http-form-post-size=1KB"
})
@Import(MalformedRequestIntegrationTests.ReadingFilter.class)
class MalformedRequestIntegrationTests extends AbstractIntegrationTest {

    private static final String FILES = "/api/patients/1/clinical-record/exams/1/files";
    private static final String LOGIN = "/api/auth/login";
    private static final String MULTIPART = "multipart/form-data; boundary=limit";
    private static final String PART = "--limit\r\nContent-Disposition: form-data; name=\"file\"; "
            + "filename=\"examen.pdf\"\r\nContent-Type: application/pdf\r\n\r\n";
    private static final String READ_IN_FILTER = "X-Test-Read-In-Filter";

    @TempDir
    private static Path temporaryFolder;

    @LocalServerPort
    private int port;

    @Autowired
    private UserRepository userRepository;

    @Autowired
    private JwtTokenService tokenService;

    @Autowired
    private JsonMapper jsonMapper;

    private final HttpClient client = HttpClient.newHttpClient();
    private String token;

    @DynamicPropertySource
    static void uploads(DynamicPropertyRegistry registry) {
        registry.add("spring.servlet.multipart.location", () -> uploadFolder().toString());
    }

    /** No filter of the application reads a parameter; this one does, before the security filters. */
    static class ReadingFilter {

        @Bean
        FilterRegistrationBean<Filter> parameterReadingFilter() {
            var registration = new FilterRegistrationBean<Filter>((request, response, chain) -> {
                if (((HttpServletRequest) request).getHeader(READ_IN_FILTER) != null) {
                    request.getParameter("q");
                }
                chain.doFilter(request, response);
            });
            registration.setOrder(-1000);
            return registration;
        }
    }

    @BeforeEach
    void setUp() {
        User physio = userRepository.save(User.create("mal-formada-" + UUID.randomUUID() + "@rehabelite.test",
                "not-a-real-hash", "Usuario de prueba", Role.PHYSIOTHERAPIST, null, Instant.now()));
        token = tokenService.issue(physio, Instant.now()).token();
    }

    @Test
    void aMultipartBodyThatCannotBeReadAnswers400() throws Exception {
        for (String path : new String[] {FILES, LOGIN}) {
            expectProblem(send(post(path, MediaType.MULTIPART_FORM_DATA_VALUE, "sin separador")), 400, path);
            expectProblem(send(post(path, MULTIPART, PART + "cortado")), 400, path);
        }
    }

    @Test
    void theMultipartBodyOfAPublicEndpointAnswers400WithoutASession() throws Exception {
        for (String path : new String[] {LOGIN, "/api/consent-requests/lookup"}) {
            expectProblem(send(anonymousPost(path, MULTIPART, PART + "cortado")), 400, path);
        }
        // A protected one still asks for the session first
        expectProblem(send(anonymousPost(FILES, MULTIPART, PART + "cortado")), 401, FILES);
    }

    @Test
    void aFileOverTheLimitStillAnswers413() throws Exception {
        String file = "x".repeat(110 * 1024);

        JsonNode problem = expectProblem(send(post(FILES, MULTIPART, PART + file + "\r\n--limit--\r\n")), 413, FILES);

        assertThat(problem.path("detail").asString()).isEqualTo("El contenido enviado supera el tamaño permitido.");
    }

    @Test
    void aTemporaryFileThatCannotBeWrittenIsStillA500WithItsErrorId() throws Exception {
        String valid = PART + "contenido\r\n--limit--\r\n";
        // The folder of the uploads is now a file: the request is right and the server cannot keep it
        Files.deleteIfExists(uploadFolder());
        Files.createFile(uploadFolder());
        try {
            JsonNode problem = expectProblem(send(post(FILES, MULTIPART, valid)), 500, FILES);

            assertThat(problem.path("title").asString()).isEqualTo("Error interno");
            assertThat(problem.path("errorId").asString()).isNotBlank();
        } finally {
            Files.delete(uploadFolder());
        }
        // Once the server can write again, the same request reaches the service
        expectProblem(send(post(FILES, MULTIPART, valid)), 404, FILES);
    }

    @ParameterizedTest
    @ValueSource(strings = {"/api/patients", "/api/physio/patients", "/api/icd10-diagnoses"})
    void aQueryStringThatCannotBeReadAnswers400(String path) throws Exception {
        expectProblem(send(get(path + "?=x")), 400, path);
        // More parameters than Tomcat admits
        expectProblem(send(get(path + "?" + "a=1&".repeat(1200))), 400, path);
    }

    @Test
    void aQueryStringThatCannotBeReadWithoutASession() throws Exception {
        expectProblem(send(request("/actuator/health?=x").GET()), 400, "/actuator/health");
        expectProblem(send(request("/api/patients?=x").GET()), 401, "/api/patients");
        // These endpoints never read a parameter: the query string is ignored, as always
        assertThat(send(request("/api/legal/consents?=x").GET()).statusCode()).isEqualTo(200);
        expectProblem(send(anonymousPost(LOGIN + "?=x", MediaType.APPLICATION_JSON_VALUE, "{}")), 400, LOGIN);
    }

    @Test
    void inAFilterTomcatItselfAnswersWithTheStatusOfTheException() throws Exception {
        HttpResponse<String> query = send(get("/api/patients?=x").header(READ_IN_FILTER, "true"));
        HttpResponse<String> body = send(anonymousPost(LOGIN, MediaType.APPLICATION_FORM_URLENCODED_VALUE,
                "a=" + "x".repeat(2000)).header(READ_IN_FILTER, "true"));

        assertThat(query.statusCode()).isEqualTo(400);
        assertThat(body.statusCode()).isEqualTo(413);
        // The error page of Spring Boot, without the message nor the type of the exception
        assertThat(query.body()).contains("\"status\":400").doesNotContain("xception", "trace", "message");
    }

    private static Path uploadFolder() {
        return temporaryFolder.resolve("uploads");
    }

    private HttpRequest.Builder request(String target) {
        return HttpRequest.newBuilder(URI.create("http://localhost:" + port + target));
    }

    private HttpRequest.Builder get(String target) {
        return request(target).header(HttpHeaders.AUTHORIZATION, "Bearer " + token).GET();
    }

    private HttpRequest.Builder anonymousPost(String target, String contentType, String body) {
        return request(target).header(HttpHeaders.CONTENT_TYPE, contentType)
                .POST(HttpRequest.BodyPublishers.ofString(body));
    }

    private HttpRequest.Builder post(String target, String contentType, String body) {
        return anonymousPost(target, contentType, body).header(HttpHeaders.AUTHORIZATION, "Bearer " + token);
    }

    private HttpResponse<String> send(HttpRequest.Builder request) throws IOException, InterruptedException {
        return client.send(request.build(), HttpResponse.BodyHandlers.ofString());
    }

    /** The Spanish problem response of every error; the 400 of a request that cannot be read has one text. */
    private JsonNode expectProblem(HttpResponse<String> response, int status, String instance) {
        assertThat(response.statusCode()).as("%s: %s", instance, response.body()).isEqualTo(status);
        assertThat(response.headers().firstValue(HttpHeaders.CONTENT_TYPE)).hasValueSatisfying(
                type -> assertThat(type).startsWith(MediaType.APPLICATION_PROBLEM_JSON_VALUE));
        JsonNode problem = jsonMapper.readTree(response.body());
        assertThat(problem.path("status").asInt()).isEqualTo(status);
        assertThat(problem.path("instance").asString()).isEqualTo(instance);
        if (status == 400 && !problem.has("errors")) {
            assertThat(problem.path("title").asString()).isEqualTo("Solicitud no válida");
            assertThat(problem.path("detail").asString()).isEqualTo("La solicitud no tiene un formato válido.");
        }
        return problem;
    }

}
