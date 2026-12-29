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
@PactTestFor(providerName = "lms-lendings", pactVersion = PactSpecVersion.V4)
@PactDirectory("../lms-lendings/src/test/resources/pacts")
class LendingsApiContractTest {

    private static final String LENDING = "/api/lendings/2025/4242";

    private static final String DATE = "\\d{4}-\\d{2}-\\d{2}";

    @Pact(consumer = "lms-gateway")
    V4Pact lendingByNumber(PactDslWithProvider builder) {
        return builder.given("the lending 2025/4242 exists")
                .uponReceiving("a request for a lending by lending number")
                .path(LENDING)
                .method("GET")
                .matchHeader("Authorization", HttpContract.BEARER, Gateway.TOKEN)
                .willRespondWith()
                .status(200)
                .matchHeader("ETag", HttpContract.ETAG, "\"0\"")
                .matchHeader("Content-Type", "application/hal\\+json.*", "application/hal+json")
                .body(
                        new PactDslJsonBody()
                                .stringType("lendingNumber", "2025/4242")
                                .stringType("bookTitle", "O Inspetor Max")
                                .stringMatcher("startDate", DATE, "2025-03-01")
                                .stringMatcher("limitDate", DATE, "2025-03-16"))
                .toPact(V4Pact.class);
    }

    @Test
    @PactTestFor(pactMethod = "lendingByNumber")
    void ensureGatewayKeepsTheV1LendingPath(MockServer mockServer) throws Exception {
        try (Gateway gateway = Gateway.routing("lendings", mockServer.getUrl())) {
            HttpResponse<String> response = gateway.get(LENDING);

            assertThat(response.statusCode()).isEqualTo(200);
            assertThat(response.body()).contains("\"lendingNumber\":\"2025/4242\"");
        }
    }
}
