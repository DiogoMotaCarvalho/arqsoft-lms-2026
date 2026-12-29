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
import java.util.Optional;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.TestTemplate;
import org.junit.jupiter.api.extension.ExtendWith;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.boot.test.web.server.LocalServerPort;
import org.springframework.security.oauth2.jwt.Jwt;
import org.springframework.security.oauth2.jwt.JwtDecoder;
import org.springframework.test.context.bean.override.mockito.MockitoBean;
import org.springframework.test.util.ReflectionTestUtils;
import pt.psoft.g1.psoftg1.external.service.ApiNinjasService;
import pt.psoft.g1.psoftg1.readermanagement.model.ReaderDetails;
import pt.psoft.g1.psoftg1.readermanagement.model.ReaderNumber;
import pt.psoft.g1.psoftg1.readermanagement.services.ReaderService;

@Provider("lms-readers")
@PactFolder("pacts")
@SpringBootTest(
        webEnvironment = SpringBootTest.WebEnvironment.RANDOM_PORT,
        properties = {
            "lms.messaging.enabled=false",
            "spring.rabbitmq.listener.simple.auto-startup=false"
        })
class ReadersContractTest {

    @LocalServerPort private int port;

    @MockitoBean private ReaderService readerService;

    @MockitoBean private ApiNinjasService apiNinjasService;

    @MockitoBean private JwtDecoder jwtDecoder;

    @BeforeEach
    void setUp(PactVerificationContext context) {
        context.setTarget(new HttpTestTarget("localhost", port));
        context.addAdditionalTarget(new MessageTestTarget(List.of(ReadersMessages.PACKAGE)));
        when(jwtDecoder.decode(anyString())).thenReturn(librarian());
    }

    @TestTemplate
    @ExtendWith(PactVerificationInvocationContextProvider.class)
    void verifyInteraction(PactVerificationContext context) {
        context.verifyInteraction();
    }

    @State("the reader 2026/7 exists")
    void readerExists() {
        ReaderDetails reader =
                new ReaderDetails(
                        new ReaderNumber(2026, 7),
                        "manuel@gmail.com",
                        "Manuel Coives",
                        "2000-01-01",
                        "919191919",
                        true,
                        false,
                        false,
                        null,
                        null);
        ReflectionTestUtils.setField(reader, "version", 0L);
        when(readerService.findByReaderNumber("2026/7")).thenReturn(Optional.of(reader));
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
