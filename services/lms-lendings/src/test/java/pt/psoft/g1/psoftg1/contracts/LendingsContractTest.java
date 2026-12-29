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
import java.time.LocalDate;
import java.util.List;
import java.util.Optional;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.TestTemplate;
import org.junit.jupiter.api.extension.ExtendWith;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.boot.test.web.server.LocalServerPort;
import org.springframework.security.oauth2.jwt.Jwt;
import org.springframework.security.oauth2.jwt.JwtDecoder;
import org.springframework.test.context.bean.override.mockito.MockitoBean;
import pt.psoft.g1.psoftg1.lendingmanagement.model.Lending;
import pt.psoft.g1.psoftg1.lendingmanagement.model.replica.CopyReplica;
import pt.psoft.g1.psoftg1.lendingmanagement.model.replica.CopyStatus;
import pt.psoft.g1.psoftg1.lendingmanagement.model.replica.MembershipStatus;
import pt.psoft.g1.psoftg1.lendingmanagement.model.replica.ReaderReplica;
import pt.psoft.g1.psoftg1.lendingmanagement.services.LendingService;

@Provider("lms-lendings")
@PactFolder("pacts")
@SpringBootTest(
        webEnvironment = SpringBootTest.WebEnvironment.RANDOM_PORT,
        properties = {
            "lms.messaging.enabled=false",
            "spring.rabbitmq.listener.simple.auto-startup=false"
        })
class LendingsContractTest {

    private static final String ISBN = "9782826012092";

    @LocalServerPort private int port;

    @MockitoBean private LendingService lendingService;

    @MockitoBean private JwtDecoder jwtDecoder;

    @BeforeEach
    void setUp(PactVerificationContext context) {
        context.setTarget(new HttpTestTarget("localhost", port));
        context.addAdditionalTarget(new MessageTestTarget(List.of(LendingsMessages.PACKAGE)));
        when(jwtDecoder.decode(anyString())).thenReturn(librarian());
    }

    @TestTemplate
    @ExtendWith(PactVerificationInvocationContextProvider.class)
    void verifyInteraction(PactVerificationContext context) {
        context.verifyInteraction();
    }

    @State("the lending 2025/4242 exists")
    void lendingExists() {
        CopyReplica copy =
                new CopyReplica(ISBN + "-9", ISBN, "O Inspetor Max", CopyStatus.AVAILABLE);
        ReaderReplica reader =
                new ReaderReplica("2025/7", "ana@gmail.com", "919191919", MembershipStatus.ACTIVE);
        Lending lending =
                Lending.newBootstrappingLending(
                        copy, reader, 2025, 4242, LocalDate.of(2025, 3, 1), null, 15, 200);
        when(lendingService.findByLendingNumber("2025/4242")).thenReturn(Optional.of(lending));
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
