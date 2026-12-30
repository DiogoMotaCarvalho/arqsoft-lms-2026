package pt.psoft.g1.psoftg1.bookmanagement.model;

import static org.junit.jupiter.api.Assertions.assertEquals;

import java.util.List;
import org.junit.jupiter.api.Test;
import pt.psoft.g1.psoftg1.authormanagement.model.Author;
import pt.psoft.g1.psoftg1.genremanagement.model.Genre;

class BookSummaryTest {
    private final Author author = new Author("Maria José", "Bio", null);
    private final Genre genre = new Genre("Fantasia");

    @Test
    void ensureSummaryCarriesTitleAuthorsAndGenre() {
        Book book =
                new Book("9782826012092", "Encantos", "Short text", genre, List.of(author), null);

        BookSummary summary = BookSummary.of(book);

        assertEquals("9782826012092", summary.isbn());
        assertEquals("Encantos", summary.title());
        assertEquals(List.of("Maria José"), summary.authors());
        assertEquals("Fantasia", summary.genre());
        assertEquals("Short text", summary.excerpt());
    }

    @Test
    void ensureExcerptIsCutAtTheLimit() {
        String longText = "a".repeat(BookSummary.EXCERPT_LENGTH + 1);
        Book book = new Book("9782826012092", "Encantos", longText, genre, List.of(author), null);

        BookSummary summary = BookSummary.of(book);

        assertEquals("a".repeat(BookSummary.EXCERPT_LENGTH) + "...", summary.excerpt());
    }

    @Test
    void ensureExcerptAtTheLimitIsKept() {
        String text = "a".repeat(BookSummary.EXCERPT_LENGTH);
        Book book = new Book("9782826012092", "Encantos", text, genre, List.of(author), null);

        assertEquals(text, BookSummary.of(book).excerpt());
    }

    @Test
    void ensureExcerptIsEmptyWithoutDescription() {
        Book book = new Book("9782826012092", "Encantos", null, genre, List.of(author), null);

        assertEquals("", BookSummary.of(book).excerpt());
    }
}
