package ec.rehabelite.shared.web;

import static org.assertj.core.api.Assertions.assertThat;

import ec.rehabelite.AbstractIntegrationTest;
import java.net.URI;
import java.net.http.HttpClient;
import java.net.http.HttpRequest;
import java.net.http.HttpResponse;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.ValueSource;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.boot.test.web.server.LocalServerPort;
import tools.jackson.databind.JsonNode;
import tools.jackson.databind.json.JsonMapper;

/**
 * PRU-04 (RHE-64): the error page of Spring Boot, opened directly, answers 500 because there is no error to show. It is a
 * declared limit, as long as it says nothing: neither the exception, the trace, a message nor what the client sent, even
 * when it asks for them. Only a real server has this page.
 */
@SpringBootTest(webEnvironment = SpringBootTest.WebEnvironment.RANDOM_PORT)
class ErrorPageIntegrationTests extends AbstractIntegrationTest {

    @LocalServerPort
    private int port;

    @Autowired
    private JsonMapper jsonMapper;

    @ParameterizedTest
    @ValueSource(strings = {"/error", "/error?trace=true&message=true&errors=true&exception=true&path=true",
        "/error?q=texto-del-cliente"})
    void openedDirectlyItSaysNothing(String target) throws Exception {
        HttpResponse<String> json = open(target, "application/json");

        assertThat(json.statusCode()).isEqualTo(500);
        JsonNode body = jsonMapper.readTree(json.body());
        assertThat(body.propertyNames()).containsExactlyInAnyOrder("timestamp", "status", "error");
        assertThat(body.path("status").asInt()).isEqualTo(999);
        assertThat(body.path("error").asString()).isEqualTo("None");

        HttpResponse<String> html = open(target, "text/html");
        assertThat(html.statusCode()).isEqualTo(500);
        assertThat(html.body()).doesNotContain("texto-del-cliente", "xception", "ec.rehabelite", "org.springframework",
                "\tat ");
    }

    private HttpResponse<String> open(String target, String accept) throws Exception {
        return HttpClient.newHttpClient().send(
                HttpRequest.newBuilder(URI.create("http://localhost:" + port + target)).header("Accept", accept).build(),
                HttpResponse.BodyHandlers.ofString());
    }

}
