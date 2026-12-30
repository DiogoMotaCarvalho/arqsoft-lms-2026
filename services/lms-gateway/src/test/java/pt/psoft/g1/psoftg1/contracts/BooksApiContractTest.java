package pt.psoft.g1.psoftg1.contracts;

import static org.assertj.core.api.Assertions.assertThat;

import au.com.dius.pact.consumer.MockServer;
import au.com.dius.pact.consumer.dsl.PactDslJsonBody;
import au.com.dius.pact.consumer.dsl.PactDslWithProvider;
import au.com.dius.pact.consumer.junit5.PactConsumerTestExt;
import au.com.dius.pact.consumer.junit5.PactTestFor;
import au.com.dius.pact.core.model.PactSpecVersion;
import au.com.dius.pact.core.model.V4Pact;
import au.com.dius.pact.core.model.annotations.Pact;
import au.com.dius.pact.core.model.annotations.PactDirectory;
import java.net.http.HttpResponse;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;

@ExtendWith(PactConsumerTestExt.class)
@PactTestFor(providerName = "lms-books", pactVersion = PactSpecVersion.V4)
@PactDirectory("../lms-books/src/test/resources/pacts")
class BooksApiContractTest {

    private static final String BOOK = "/api/books/9782826012092";

    private static final String BOOK_V2 = "/api/v2/books/9782826012092";

    @Pact(consumer = "lms-gateway")
    V4Pact bookByIsbn(PactDslWithProvider builder) {
        return builder.given("the book 9782826012092 exists")
                .uponReceiving("a request for a book by ISBN")
                .path(BOOK)
                .method("GET")
                .matchHeader("Authorization", HttpContract.BEARER, Gateway.TOKEN)
                .willRespondWith()
                .status(200)
                .matchHeader("ETag", HttpContract.ETAG, "\"0\"")
                .body(
                        new PactDslJsonBody()
                                .stringType("isbn", "9782826012092")
                                .stringType("title", "O Inspetor Max")
                                .stringType("genre", "Infantil")
                                .stringType("description", "Um cão detetive")
                                .array("authors")
                                .stringType("Manuel Antonio Pina")
                                .closeArray())
                .toPact(V4Pact.class);
    }

    @Test
    @PactTestFor(pactMethod = "bookByIsbn")
    void ensureGatewayKeepsTheV1BookPath(MockServer mockServer) throws Exception {
        try (Gateway gateway = Gateway.routing("books", mockServer.getUrl())) {
            HttpResponse<String> response = gateway.get(BOOK);

            assertThat(response.statusCode()).isEqualTo(200);
            assertThat(response.headers().firstValue("ETag")).contains("\"0\"");
            assertThat(response.body()).contains("\"isbn\":\"9782826012092\"");
        }
    }

    @Pact(consumer = "lms-gateway")
    V4Pact bookByIsbnV2(PactDslWithProvider builder) {
        return builder.given("the book 9782826012092 exists")
                .uponReceiving("a v2 request for a book by ISBN")
                .path(BOOK_V2)
                .method("GET")
                .matchHeader("Authorization", HttpContract.BEARER, Gateway.TOKEN)
                .willRespondWith()
                .status(200)
                .matchHeader("ETag", HttpContract.ETAG, "\"0\"")
                .body(
                        new PactDslJsonBody()
                                .stringType("isbn", "9782826012092")
                                .stringType("title", "O Inspetor Max")
                                .stringType("genreName", "Infantil")
                                .stringType("description", "Um cão detetive")
                                .array("authors")
                                .stringType("Manuel Antonio Pina")
                                .closeArray())
                .toPact(V4Pact.class);
    }

    @Test
    @PactTestFor(pactMethod = "bookByIsbnV2")
    void ensureGatewayRoutesTheV2BookPath(MockServer mockServer) throws Exception {
        try (Gateway gateway = Gateway.routing("books", mockServer.getUrl())) {
            HttpResponse<String> response = gateway.get(BOOK_V2);

            assertThat(response.statusCode()).isEqualTo(200);
            assertThat(response.body()).contains("\"genreName\":\"Infantil\"");
        }
    }
}
