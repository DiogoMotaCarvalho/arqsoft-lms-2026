package pt.psoft.g1.psoftg1.contracts;

import static org.mockito.ArgumentMatchers.anyString;
import static org.mockito.Mockito.when;

import au.com.dius.pact.provider.junit5.HttpTestTarget;
import au.com.dius.pact.provider.junit5.MessageTestTarget;
import au.com.dius.pact.provider.junit5.PactVerificationContext;
import au.com.dius.pact.provider.junit5.PactVerificationInvocationContextProvider;
import au.com.dius.pact.provider.junitsupport.Provider;
import au.com.dius.pact.provider.junitsupport.State;
import au.com.dius.pact.provider.junitsupport.loader.PactFolder;
import java.time.Instant;
import java.util.List;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.TestTemplate;
import org.junit.jupiter.api.extension.ExtendWith;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.boot.test.web.server.LocalServerPort;
import org.springframework.security.oauth2.jwt.Jwt;
import org.springframework.security.oauth2.jwt.JwtDecoder;
import org.springframework.test.context.bean.override.mockito.MockitoBean;
import pt.psoft.g1.psoftg1.lostcopy.services.LostCopySaga;
import pt.psoft.g1.psoftg1.sagamanagement.model.SagaInstance;
import pt.psoft.g1.psoftg1.sagamanagement.services.SagaOutcomeAwaiter;

@Provider("lms-library-process")
@PactFolder("pacts")
@SpringBootTest(
        webEnvironment = SpringBootTest.WebEnvironment.RANDOM_PORT,
        properties = {
            "lms.messaging.enabled=false",
            "spring.rabbitmq.listener.simple.auto-startup=false"
        })
class LibraryProcessContractTest {

    @LocalServerPort private int port;

    @MockitoBean private LostCopySaga lostCopy;

    @MockitoBean private SagaOutcomeAwaiter awaiter;

    @MockitoBean private JwtDecoder jwtDecoder;

    @BeforeEach
    void setUp(PactVerificationContext context) {
        context.setTarget(new HttpTestTarget("localhost", port));
        context.addAdditionalTarget(new MessageTestTarget(List.of(LibraryProcessMessages.PACKAGE)));
        when(jwtDecoder.decode(anyString())).thenReturn(librarian());
    }

    @TestTemplate
    @ExtendWith(PactVerificationInvocationContextProvider.class)
    void verifyInteraction(PactVerificationContext context) {
        context.verifyInteraction();
    }

    @State("the lost copy saga of the lending 2025/7 completes")
    void lossCompletes() {
        SagaInstance saga = SagaInstance.start(LostCopySaga.TYPE, "BlockReader", "{}");
        saga.complete();
        whenTheLossOf("2025/7", saga);
    }

    @State("the lost copy saga of the lending 2025/8 is rejected")
    void lossIsRejected() {
        SagaInstance saga = SagaInstance.start(LostCopySaga.TYPE, "CloseLendingAsLost", "{}");
        saga.compensate("Lending 2025/8 is not active");
        saga.markCompensated();
        whenTheLossOf("2025/8", saga);
    }

    private void whenTheLossOf(String lendingNumber, SagaInstance saga) {
        when(lostCopy.start(lendingNumber)).thenReturn(saga);
        when(awaiter.await(saga.getSagaId())).thenReturn(saga);
    }

    private static Jwt librarian() {
        return Jwt.withTokenValue("token")
                .header("alg", "RS256")
                .subject("2,maria@gmail.com")
                .claim("roles", "LIBRARIAN")
                .issuedAt(Instant.now())
                .expiresAt(Instant.now().plusSeconds(60))
                .build();
    }
}
