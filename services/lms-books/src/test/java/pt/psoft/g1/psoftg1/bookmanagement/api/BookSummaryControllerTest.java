package pt.psoft.g1.psoftg1.bookmanagement.api;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.verifyNoInteractions;
import static org.mockito.Mockito.when;

import io.getunleash.Unleash;
import io.getunleash.UnleashContext;
import java.util.List;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.ArgumentMatchers;
import org.mockito.InjectMocks;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;
import org.springframework.http.HttpStatus;
import org.springframework.security.oauth2.jwt.Jwt;
import pt.psoft.g1.psoftg1.authormanagement.model.Author;
import pt.psoft.g1.psoftg1.bookmanagement.model.Book;
import pt.psoft.g1.psoftg1.bookmanagement.model.BookSummary;
import pt.psoft.g1.psoftg1.bookmanagement.services.BookService;
import pt.psoft.g1.psoftg1.exceptions.NotFoundException;
import pt.psoft.g1.psoftg1.genremanagement.model.Genre;

@ExtendWith(MockitoExtension.class)
class BookSummaryControllerTest {
    private static final String ISBN = "9782826012092";

    @Mock private BookService bookService;

    @Mock private Unleash unleash;

    @InjectMocks private BookSummaryController controller;

    private final Jwt jwt =
            Jwt.withTokenValue("token").header("alg", "none").subject("7,reader@mail.com").build();

    @Test
    void ensureSummaryIsNotFoundWhenTheFlagIsOff() {
        when(unleash.isEnabled(eq(BookSummaryController.FLAG), any(UnleashContext.class)))
                .thenReturn(false);

        assertThrows(NotFoundException.class, () -> controller.findSummary(ISBN, jwt));
        verifyNoInteractions(bookService);
    }

    @Test
    void ensureSummaryIsReturnedWhenTheFlagIsOnForTheUserOfTheToken() {
        Book book =
                new Book(
                        ISBN,
                        "Encantos",
                        "Text",
                        new Genre("Fantasia"),
                        List.of(new Author("Maria José", "Bio", null)),
                        null);
        when(unleash.isEnabled(
                        eq(BookSummaryController.FLAG),
                        ArgumentMatchers.<UnleashContext>argThat(
                                c -> c.getUserId().orElse("").equals("7,reader@mail.com"))))
                .thenReturn(true);
        when(bookService.findByIsbn(ISBN)).thenReturn(book);

        var response = controller.findSummary(ISBN, jwt);

        assertEquals(HttpStatus.OK, response.getStatusCode());
        assertEquals(BookSummary.of(book), response.getBody());
    }
}
