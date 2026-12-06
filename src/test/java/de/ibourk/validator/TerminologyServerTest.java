package de.ibourk.validator;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import com.sun.net.httpserver.HttpServer;
import java.io.IOException;
import java.net.InetSocketAddress;
import java.nio.charset.StandardCharsets;
import java.util.List;
import java.util.concurrent.CopyOnWriteArrayList;
import org.junit.jupiter.api.AfterAll;
import org.junit.jupiter.api.BeforeAll;
import org.junit.jupiter.api.Test;

/** The opt-in terminology server, played by a stub that finds no code system and rejects every code. */
class TerminologyServerTest {

    private static final String EMPTY_SEARCH = "{\"resourceType\":\"Bundle\",\"type\":\"searchset\",\"total\":0}";
    private static final String REJECTED = "{\"resourceType\":\"Parameters\",\"parameter\":["
            + "{\"name\":\"result\",\"valueBoolean\":false},{\"name\":\"message\",\"valueString\":\"stub rejects it\"}]}";

    private static final List<String> requests = new CopyOnWriteArrayList<>();
    private static HttpServer stub;
    private static ProfileValidator validator;

    @BeforeAll
    static void start() throws IOException {
        stub = HttpServer.create(new InetSocketAddress("127.0.0.1", 0), 0);
        stub.createContext("/", exchange -> {
            requests.add(exchange.getRequestMethod() + " " + exchange.getRequestURI().getPath());
            String body = exchange.getRequestURI().getPath().contains("$validate-code") ? REJECTED : EMPTY_SEARCH;
            byte[] bytes = body.getBytes(StandardCharsets.UTF_8);
            exchange.getResponseHeaders().add("Content-Type", "application/fhir+json");
            exchange.sendResponseHeaders(200, bytes.length);
            exchange.getResponseBody().write(bytes);
            exchange.close();
        });
        stub.start();
        validator = new ProfileValidator("http://127.0.0.1:" + stub.getAddress().getPort());
    }

    @AfterAll
    static void stop() {
        stub.stop(0);
        validator = null;
    }

    @Test
    void codesOutsideTheBundledPackagesAreAskedOfTheServerAndNoLongerDowngraded() throws IOException {
        Report report = validator.validate(ProfileValidatorTest.sample("ch-ips-bundle-valid.json"), List.of());

        assertThat(requests).isNotEmpty();
        assertThat(requests).anyMatch(r -> r.startsWith("GET /CodeSystem"));
        assertThat(report.issues()).noneMatch(i -> i.message().startsWith(ProfileValidator.TERMINOLOGY_NOT_CHECKED_PREFIX));
    }

    @Test
    void unreachableServerIsReportedInsteadOfAFalseVerdict() throws IOException {
        var offline = new ProfileValidator("http://127.0.0.1:1");
        String json = ProfileValidatorTest.sample("ch-ips-bundle-valid.json");

        assertThatThrownBy(() -> offline.validate(json, List.of())).isInstanceOf(TerminologyServerException.class);
    }
}
