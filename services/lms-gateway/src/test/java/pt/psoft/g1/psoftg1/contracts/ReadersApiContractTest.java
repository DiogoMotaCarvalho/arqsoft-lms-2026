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
@PactTestFor(providerName = "lms-readers", pactVersion = PactSpecVersion.V4)
@PactDirectory("../lms-readers/src/test/resources/pacts")
class ReadersApiContractTest {

    private static final String READER = "/api/readers/2026/7";

    @Pact(consumer = "lms-gateway")
    V4Pact readerByNumber(PactDslWithProvider builder) {
        return builder.given("the reader 2026/7 exists")
                .uponReceiving("a request for a reader by reader number")
                .path(READER)
                .method("GET")
                .matchHeader("Authorization", HttpContract.BEARER, Gateway.TOKEN)
                .willRespondWith()
                .status(200)
                .matchHeader("ETag", HttpContract.ETAG, "\"0\"")
                .body(
                        new PactDslJsonBody()
                                .stringType("readerNumber", "2026/7")
                                .stringType("email", "manuel@gmail.com")
                                .stringType("fullName", "Manuel Coives")
                                .stringType("phoneNumber", "919191919")
                                .stringMatcher(
                                        "membershipStatus", "ACTIVE|CLOSED|BLOCKED", "ACTIVE"))
                .toPact(V4Pact.class);
    }

    @Test
    @PactTestFor(pactMethod = "readerByNumber")
    void ensureGatewayKeepsTheV1ReaderPath(MockServer mockServer) throws Exception {
        try (Gateway gateway = Gateway.routing("readers", mockServer.getUrl())) {
            HttpResponse<String> response = gateway.get(READER);

            assertThat(response.statusCode()).isEqualTo(200);
            assertThat(response.body()).contains("\"readerNumber\":\"2026/7\"");
        }
    }
}
