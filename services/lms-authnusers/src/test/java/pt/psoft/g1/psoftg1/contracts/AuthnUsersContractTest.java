package pt.psoft.g1.psoftg1.contracts;

import au.com.dius.pact.provider.junit5.HttpTestTarget;
import au.com.dius.pact.provider.junit5.MessageTestTarget;
import au.com.dius.pact.provider.junit5.PactVerificationContext;
import au.com.dius.pact.provider.junit5.PactVerificationInvocationContextProvider;
import au.com.dius.pact.provider.junitsupport.Provider;
import au.com.dius.pact.provider.junitsupport.State;
import au.com.dius.pact.provider.junitsupport.loader.PactFolder;
import java.util.List;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.TestTemplate;
import org.junit.jupiter.api.extension.ExtendWith;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.boot.test.web.server.LocalServerPort;
import pt.psoft.g1.psoftg1.usermanagement.services.UserService;

@Provider("lms-authnusers")
@PactFolder("pacts")
@SpringBootTest(
        webEnvironment = SpringBootTest.WebEnvironment.RANDOM_PORT,
        properties = {
            "lms.messaging.enabled=false",
            "spring.rabbitmq.listener.simple.auto-startup=false"
        })
class AuthnUsersContractTest {

    private static final Logger LOG = LoggerFactory.getLogger(AuthnUsersContractTest.class);

    private static final String USERNAME = "manuel@gmail.com";

    @LocalServerPort private int port;

    @Autowired private UserService userService;

    @BeforeEach
    void setUp(PactVerificationContext context) {
        context.setTarget(new HttpTestTarget("localhost", port));
        context.addAdditionalTarget(new MessageTestTarget(List.of(AuthnUsersMessages.PACKAGE)));
    }

    @TestTemplate
    @ExtendWith(PactVerificationInvocationContextProvider.class)
    void verifyInteraction(PactVerificationContext context) {
        context.verifyInteraction();
    }

    @State("the reader account manuel@gmail.com exists")
    void readerAccountExists() {
        if (!userService.usernameExists(USERNAME)) {
            userService.createReaderAccount(USERNAME, "Manuelino123!", "Manuel Coives");
        } else {
            LOG.info("Reader account {} kept from an earlier interaction", USERNAME);
        }
    }
}
