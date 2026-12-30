package pt.psoft.g1.psoftg1.bookmanagement.api;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.verifyNoInteractions;
import static org.mockito.Mockito.when;

import io.getunleash.Unleash;
import io.getunleash.UnleashContext;
import io.getunleash.variant.Payload;
import io.getunleash.variant.Variant;
import io.micrometer.core.instrument.MeterRegistry;
import io.micrometer.core.instrument.simple.SimpleMeterRegistry;
import java.util.List;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.ArgumentMatchers;
import org.mockito.InjectMocks;
import org.mockito.Mock;
import org.mockito.Spy;
import org.mockito.junit.jupiter.MockitoExtension;
import org.springframework.http.HttpStatus;
import org.springframework.security.oauth2.jwt.Jwt;
import pt.psoft.g1.psoftg1.authormanagement.model.Author;
import pt.psoft.g1.psoftg1.bookmanagement.model.AuthorsFirstSummary;
import pt.psoft.g1.psoftg1.bookmanagement.model.Book;
import pt.psoft.g1.psoftg1.bookmanagement.model.BookSummary;
import pt.psoft.g1.psoftg1.bookmanagement.services.BookService;
import pt.psoft.g1.psoftg1.exceptions.NotFoundException;
import pt.psoft.g1.psoftg1.genremanagement.model.Genre;

@ExtendWith(MockitoExtension.class)
class BookSummaryControllerTest {
    private static final String ISBN = "9782826012092";

    private static final String SUBJECT = "7,reader@mail.com";

    @Mock private BookService bookService;

    @Mock private Unleash unleash;

    @Spy private MeterRegistry meterRegistry = new SimpleMeterRegistry();

    @InjectMocks private BookSummaryController controller;

    private final Jwt jwt =
            Jwt.withTokenValue("token").header("alg", "none").subject(SUBJECT).build();

    private final Book book =
            new Book(
                    ISBN,
                    "Encantos",
                    "Text",
                    new Genre("Fantasia"),
                    List.of(new Author("Maria José", "Bio", null)),
                    null);

    @Test
    void ensureSummaryIsNotFoundWhenTheFlagIsOff() {
        when(unleash.getVariant(eq(BookSummaryController.FLAG), any(UnleashContext.class)))
                .thenReturn(Variant.DISABLED_VARIANT);

        assertThrows(NotFoundException.class, () -> controller.findSummary(ISBN, jwt));
        verifyNoInteractions(bookService);
    }

    @Test
    void ensureVariantAIsReturnedWhenTheFlagIsOnWithoutVariants() {
        givenVariantForTheUserOfTheToken(new Variant("disabled", (Payload) null, false, true));

        var response = controller.findSummary(ISBN, jwt);

        assertEquals(HttpStatus.OK, response.getStatusCode());
        assertEquals("A", response.getHeaders().getFirst(BookSummaryController.VARIANT_HEADER));
        assertEquals(BookSummary.of(book), response.getBody());
    }

    @Test
    void ensureVariantAReturnsTheCurrentSummaryFormat() {
        givenVariantForTheUserOfTheToken(new Variant("A", (Payload) null, true, true));

        var response = controller.findSummary(ISBN, jwt);

        assertEquals("A", response.getHeaders().getFirst(BookSummaryController.VARIANT_HEADER));
        assertEquals(BookSummary.of(book), response.getBody());
        assertEquals(1.0, countOf("A"));
    }

    @Test
    void ensureVariantBReturnsTheAuthorsFirstFormat() {
        givenVariantForTheUserOfTheToken(new Variant("B", (Payload) null, true, true));

        var response = controller.findSummary(ISBN, jwt);

        assertEquals(HttpStatus.OK, response.getStatusCode());
        assertEquals("B", response.getHeaders().getFirst(BookSummaryController.VARIANT_HEADER));
        assertEquals(AuthorsFirstSummary.of(BookSummary.of(book)), response.getBody());
        assertEquals(1.0, countOf("B"));
    }

    private void givenVariantForTheUserOfTheToken(Variant variant) {
        when(unleash.getVariant(
                        eq(BookSummaryController.FLAG),
                        ArgumentMatchers.<UnleashContext>argThat(
                                c -> c.getUserId().orElse("").equals(SUBJECT))))
                .thenReturn(variant);
        when(bookService.findByIsbn(ISBN)).thenReturn(book);
    }

    private double countOf(String variant) {
        return meterRegistry
                .counter(BookSummaryController.VARIANT_METER, "variant", variant)
                .count();
    }
}
