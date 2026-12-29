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
@PactTestFor(providerName = "lms-library-process", pactVersion = PactSpecVersion.V4)
@PactDirectory("../lms-library-process/src/test/resources/pacts")
class LibraryProcessApiContractTest {

    private static final String ACTIVE_LOSS = "/api/v1/lendings/2025/7/loss";

    private static final String RETURNED_LOSS = "/api/v1/lendings/2025/8/loss";

    @Pact(consumer = "lms-gateway")
    V4Pact lossOfAnActiveLending(PactDslWithProvider builder) {
        return builder.given("the lost copy saga of the lending 2025/7 completes")
                .uponReceiving("a report of the loss of the copy of an active lending")
                .path(ACTIVE_LOSS)
                .method("POST")
                .matchHeader("Authorization", HttpContract.BEARER, Gateway.TOKEN)
                .willRespondWith()
                .status(200)
                .body(operation("COMPLETED"))
                .toPact(V4Pact.class);
    }

    @Pact(consumer = "lms-gateway")
    V4Pact lossOfAReturnedLending(PactDslWithProvider builder) {
        return builder.given("the lost copy saga of the lending 2025/8 is rejected")
                .uponReceiving("a report of the loss of the copy of a returned lending")
                .path(RETURNED_LOSS)
                .method("POST")
                .matchHeader("Authorization", HttpContract.BEARER, Gateway.TOKEN)
                .willRespondWith()
                .status(409)
                .body(
                        operation("COMPENSATED")
                                .stringType("failureReason", "Lending 2025/8 is not active"))
                .toPact(V4Pact.class);
    }

    @Test
    @PactTestFor(pactMethod = "lossOfAnActiveLending")
    void ensureGatewayRoutesTheLossReportToTheProcessApi(MockServer mockServer) throws Exception {
        try (Gateway gateway = Gateway.routing("process", mockServer.getUrl())) {
            HttpResponse<String> response = gateway.post(ACTIVE_LOSS);

            assertThat(response.statusCode()).isEqualTo(200);
            assertThat(response.body()).contains("\"status\":\"COMPLETED\"");
        }
    }

    @Test
    @PactTestFor(pactMethod = "lossOfAReturnedLending")
    void ensureGatewayKeepsTheConflictOfARejectedLoss(MockServer mockServer) throws Exception {
        try (Gateway gateway = Gateway.routing("process", mockServer.getUrl())) {
            HttpResponse<String> response = gateway.post(RETURNED_LOSS);

            assertThat(response.statusCode()).isEqualTo(409);
            assertThat(response.body()).contains("Lending 2025/8 is not active");
        }
    }

    private static PactDslJsonBody operation(String status) {
        return new PactDslJsonBody()
                .stringType("operationId", "1f0c6a52-3c1e-4b8e-9d2a-5e7f8a9b0c1d")
                .stringValue("type", "LostCopy")
                .stringMatcher("status", "STARTED|COMPLETED|COMPENSATING|COMPENSATED", status);
    }
}
