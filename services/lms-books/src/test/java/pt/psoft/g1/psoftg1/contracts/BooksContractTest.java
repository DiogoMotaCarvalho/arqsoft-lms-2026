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
import org.springframework.test.util.ReflectionTestUtils;
import pt.psoft.g1.psoftg1.authormanagement.model.Author;
import pt.psoft.g1.psoftg1.bookmanagement.model.Book;
import pt.psoft.g1.psoftg1.bookmanagement.services.BookService;
import pt.psoft.g1.psoftg1.genremanagement.model.Genre;

@Provider("lms-books")
@PactFolder("pacts")
@SpringBootTest(
        webEnvironment = SpringBootTest.WebEnvironment.RANDOM_PORT,
        properties = {
            "spring.profiles.active=bootstrap",
            "lms.messaging.enabled=false",
            "spring.rabbitmq.listener.simple.auto-startup=false"
        })
class BooksContractTest {

    private static final String ISBN = "9782826012092";

    @LocalServerPort private int port;

    @MockitoBean private BookService bookService;

    @MockitoBean private JwtDecoder jwtDecoder;

    @BeforeEach
    void setUp(PactVerificationContext context) {
        context.setTarget(new HttpTestTarget("localhost", port));
        context.addAdditionalTarget(new MessageTestTarget(List.of(BooksMessages.PACKAGE)));
        when(jwtDecoder.decode(anyString())).thenReturn(reader());
    }

    @TestTemplate
    @ExtendWith(PactVerificationInvocationContextProvider.class)
    void verifyInteraction(PactVerificationContext context) {
        context.verifyInteraction();
    }

    @State("the book 9782826012092 exists")
    void bookExists() {
        Book book =
                new Book(
                        ISBN,
                        "O Inspetor Max",
                        "Um cão detetive",
                        new Genre("Infantil"),
                        List.of(new Author("Manuel Antonio Pina", "Poeta", null)),
                        null);
        ReflectionTestUtils.setField(book, "version", 0L);
        when(bookService.findByIsbn(ISBN)).thenReturn(book);
    }

    private static Jwt reader() {
        return Jwt.withTokenValue("token")
                .header("alg", "RS256")
                .subject("1,manuel@gmail.com")
                .claim("roles", "READER")
                .issuedAt(Instant.now())
                .expiresAt(Instant.now().plusSeconds(60))
                .build();
    }
}
