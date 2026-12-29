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
@PactTestFor(providerName = "lms-authnusers", pactVersion = PactSpecVersion.V4)
@PactDirectory("../lms-authnusers/src/test/resources/pacts")
class AuthnUsersApiContractTest {

    private static final String LOGIN = "/api/public/login";

    private static final String CREDENTIALS =
            "{\"username\":\"manuel@gmail.com\",\"password\":\"Manuelino123!\"}";

    @Pact(consumer = "lms-gateway")
    V4Pact login(PactDslWithProvider builder) {
        return builder.given("the reader account manuel@gmail.com exists")
                .uponReceiving("a login with valid credentials")
                .path(LOGIN)
                .method("POST")
                .headers("Content-Type", "application/json")
                .body(CREDENTIALS)
                .willRespondWith()
                .status(200)
                .matchHeader("Authorization", ".+", Gateway.TOKEN)
                .body(
                        new PactDslJsonBody()
                                .stringType("username", "manuel@gmail.com")
                                .stringType("fullName", "Manuel Coives"))
                .toPact(V4Pact.class);
    }

    @Test
    @PactTestFor(pactMethod = "login")
    void ensureGatewayKeepsTheV1LoginPath(MockServer mockServer) throws Exception {
        try (Gateway gateway = Gateway.routing("authnusers", mockServer.getUrl())) {
            HttpResponse<String> response = gateway.postJson(LOGIN, CREDENTIALS);

            assertThat(response.statusCode()).isEqualTo(200);
            assertThat(response.headers().firstValue("Authorization")).isPresent();
        }
    }
}
