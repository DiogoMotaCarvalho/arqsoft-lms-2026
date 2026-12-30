package pt.psoft.g1.psoftg1.routing;

import static org.assertj.core.api.Assertions.assertThat;

import com.sun.net.httpserver.HttpExchange;
import com.sun.net.httpserver.HttpServer;
import java.io.IOException;
import java.io.OutputStream;
import java.net.InetSocketAddress;
import java.nio.charset.StandardCharsets;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import org.junit.jupiter.api.AfterAll;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.CsvSource;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.boot.test.web.server.LocalServerPort;
import org.springframework.http.HttpHeaders;
import org.springframework.http.HttpMethod;
import org.springframework.test.context.DynamicPropertyRegistry;
import org.springframework.test.context.DynamicPropertySource;
import org.springframework.test.web.reactive.server.WebTestClient;

@SpringBootTest(webEnvironment = SpringBootTest.WebEnvironment.RANDOM_PORT)
class LegacyPathRoutingTest {

    private static final List<String> BACKENDS =
            List.of("books", "authnusers", "readers", "lendings", "process", "monolith");

    private static final Map<String, HttpServer> STUBS = startStubs();

    @LocalServerPort private int port;

    @DynamicPropertySource
    static void routeToStubs(DynamicPropertyRegistry registry) {
        STUBS.forEach(
                (name, server) ->
                        registry.add(
                                "lms.routes." + name,
                                () -> "http://localhost:" + server.getAddress().getPort()));
    }

    @AfterAll
    static void stopStubs() {
        STUBS.values().forEach(server -> server.stop(0));
    }

    @ParameterizedTest(name = "{0} {1} -> {2}")
    @CsvSource({
        "GET, /api/books/9789720706386, books",
        "GET, /api/books?title=Seed, books",
        "PUT, /api/books/9789720706386, books",
        "PATCH, /api/books/9789720706386, books",
        "GET, /api/books/9789720706386/photo, books",
        "POST, /api/books/search, books",
        "POST, /api/books/9789720706386/copies, books",
        "GET, /api/authors, books",
        "POST, /api/authors, books",
        "GET, /api/authors/1/books, books",
        "GET, /api/authors/1/coauthors, books",
        "GET, /api/v2/books/9789720706386, books",
        "POST, /api/public/login, authnusers",
        "POST, /api/public/register, authnusers",
        "POST, /api/admin/users, authnusers",
        "POST, /api/admin/users/search, authnusers",
        "GET, /api/readers, readers",
        "POST, /api/readers, readers",
        "PATCH, /api/readers, readers",
        "GET, /api/readers/2026/1, readers",
        "GET, /api/readers?phoneNumber=912345678, readers",
        "GET, /api/readers/2026/1/photo, readers",
        "GET, /api/readers/photo, readers",
        "POST, /api/readers/search, readers",
        "GET, /api/readers/2026/1/lendings?isbn=9789720706386, lendings",
        "POST, /api/lendings, lendings",
        "GET, /api/lendings/2026/1, lendings",
        "PATCH, /api/lendings/2026/1, lendings",
        "PATCH, /api/lendings/2026/1/renew, lendings",
        "GET, /api/lendings/overdue, lendings",
        "GET, /api/lendings/avgDuration, lendings",
        "POST, /api/lendings/search, lendings",
        "POST, /api/v1/readers/2026/1/membership-closure, process",
        "GET, /api/v1/operations/42, process",
        "GET, /api/books/top5, lendings",
        "GET, /api/genres/lendingsPerMonthLastTwelveMonths, lendings",
        "GET, /api/genres/lendingsAverageDurationPerMonth?startDate=2026-01-01&endDate=2026-06-30, lendings",
        "POST, /api/lendings/read-model/rebuild, lendings",
        "GET, /api/books/suggestions, monolith",
        "GET, /api/books/9789720706386/avgDuration, monolith",
        "GET, /api/authors/top5, monolith",
        "GET, /api/readers/top5, monolith",
        "GET, /api/readers/top5ByGenre?genre=Fantasia, monolith",
        "GET, /api/lendings/averageMonthlyPerReader, monolith",
        "GET, /api/genres/top5, monolith",
        "POST, /api/genres/avgLendingsPerGenre, monolith",
        "GET, /api/notifications, monolith"
    })
    void ensureLegacyPathReachesItsOwner(String method, String path, String backend) {
        client().method(HttpMethod.valueOf(method))
                .uri(path)
                .exchange()
                .expectStatus()
                .isOk()
                .expectHeader()
                .valueEquals("X-Backend", backend)
                .expectHeader()
                .valueEquals("X-Received", method + " " + path);
    }

    @Test
    void ensureAuthorizationHeaderAndBodyArePassedThrough() {
        String body =
                client().post()
                        .uri("/api/lendings")
                        .header(HttpHeaders.AUTHORIZATION, "Bearer token")
                        .bodyValue("{\"isbn\":\"9789720706386\"}")
                        .exchange()
                        .expectStatus()
                        .isOk()
                        .expectBody(String.class)
                        .returnResult()
                        .getResponseBody();

        assertThat(body).isEqualTo("Bearer token|{\"isbn\":\"9789720706386\"}");
    }

    private WebTestClient client() {
        return WebTestClient.bindToServer().baseUrl("http://localhost:" + port).build();
    }

    private static Map<String, HttpServer> startStubs() {
        Map<String, HttpServer> stubs = new HashMap<>();
        BACKENDS.forEach(name -> stubs.put(name, startStub(name)));
        return stubs;
    }

    private static HttpServer startStub(String name) {
        try {
            HttpServer server = HttpServer.create(new InetSocketAddress("localhost", 0), 0);
            server.createContext("/", exchange -> answer(name, exchange));
            server.start();
            return server;
        } catch (IOException e) {
            throw new IllegalStateException("Cannot start the stub backend " + name, e);
        }
    }

    private static void answer(String name, HttpExchange exchange) throws IOException {
        String received = exchange.getRequestMethod() + " " + exchange.getRequestURI();
        String authorization = exchange.getRequestHeaders().getFirst(HttpHeaders.AUTHORIZATION);
        String requestBody =
                new String(exchange.getRequestBody().readAllBytes(), StandardCharsets.UTF_8);
        byte[] response = (authorization + "|" + requestBody).getBytes(StandardCharsets.UTF_8);
        exchange.getResponseHeaders().add("X-Backend", name);
        exchange.getResponseHeaders().add("X-Received", received);
        exchange.sendResponseHeaders(200, response.length);
        try (OutputStream output = exchange.getResponseBody()) {
            output.write(response);
        }
    }
}
