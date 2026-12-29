package pt.psoft.g1.psoftg1.bookmanagement.model;

import static org.junit.jupiter.api.Assertions.assertDoesNotThrow;
import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertThrows;

import java.util.ArrayList;
import java.util.List;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import pt.psoft.g1.psoftg1.authormanagement.model.Author;
import pt.psoft.g1.psoftg1.genremanagement.model.Genre;

class BookTest {
    private final String validIsbn = "9782826012092";
    private final String validTitle = "Encantos de contar";
    private final Author validAuthor1 =
            new Author(
                    "João Alberto",
                    "O João Alberto nasceu em Chaves e foi pedreiro a maior parte da sua vida.",
                    null);
    private final Author validAuthor2 =
            new Author(
                    "Maria José",
                    "A Maria José nasceu em Viseu e só come laranjas às segundas feiras.",
                    null);
    private final Genre validGenre = new Genre("Fantasia");
    private ArrayList<Author> authors = new ArrayList<>();

    @BeforeEach
    void setUp() {
        authors.clear();
    }

    @Test
    void ensureIsbnNotNull() {
        authors.add(validAuthor1);
        assertThrows(
                IllegalArgumentException.class,
                () -> new Book(null, validTitle, null, validGenre, authors, null));
    }

    @Test
    void ensureTitleNotNull() {
        authors.add(validAuthor1);
        assertThrows(
                IllegalArgumentException.class,
                () -> new Book(validIsbn, null, null, validGenre, authors, null));
    }

    @Test
    void ensureGenreNotNull() {
        authors.add(validAuthor1);
        assertThrows(
                IllegalArgumentException.class,
                () -> new Book(validIsbn, validTitle, null, null, authors, null));
    }

    @Test
    void ensureAuthorsNotNull() {
        authors.add(validAuthor1);
        assertThrows(
                IllegalArgumentException.class,
                () -> new Book(validIsbn, validTitle, null, validGenre, null, null));
    }

    @Test
    void ensureAuthorsNotEmpty() {
        assertThrows(
                IllegalArgumentException.class,
                () -> new Book(validIsbn, validTitle, null, validGenre, authors, null));
    }

    @Test
    void ensureBookCreatedWithMultipleAuthors() {
        authors.add(validAuthor1);
        authors.add(validAuthor2);
        assertDoesNotThrow(() -> new Book(validIsbn, validTitle, null, validGenre, authors, null));
    }

    @Test
    void ensureGenreIsSet() {
        authors.add(validAuthor1);
        final var book = new Book(validIsbn, validTitle, null, validGenre, authors, null);
        assertEquals(validGenre, book.getGenre());
    }

    @Test
    void ensureAuthorsAreSet() {
        authors.add(validAuthor1);
        authors.add(validAuthor2);
        final var book = new Book(validIsbn, validTitle, null, validGenre, authors, null);
        assertEquals(List.of(validAuthor1, validAuthor2), book.getAuthors());
    }

    @Test
    void ensureDescriptionIsSet() {
        authors.add(validAuthor1);
        final var book =
                new Book(validIsbn, validTitle, "Short description", validGenre, authors, null);
        assertEquals("Short description", book.getDescription());
    }

    @Test
    void ensurePhotoIsSet() {
        authors.add(validAuthor1);
        final var book =
                new Book(validIsbn, validTitle, null, validGenre, authors, "photos/cover.png");
        assertEquals("photos/cover.png", book.getPhoto().getPhotoFile());
    }

    @Test
    void ensureBookIsReclassified() {
        authors.add(validAuthor1);
        final var book = new Book(validIsbn, validTitle, null, validGenre, authors, null);
        final var target = new Genre("Thriller");

        book.reclassify(target);

        assertEquals(target, book.getGenre());
    }

    @Test
    void ensureBookCannotBeReclassifiedWithoutGenre() {
        authors.add(validAuthor1);
        final var book = new Book(validIsbn, validTitle, null, validGenre, authors, null);

        assertThrows(IllegalArgumentException.class, () -> book.reclassify(null));
        assertEquals(validGenre, book.getGenre());
    }

    @Test
    void ensureBookWithoutDescriptionHasNoDescription() {
        authors.add(validAuthor1);
        final var book = new Book(validIsbn, validTitle, null, validGenre, authors, null);

        assertEquals(null, book.getDescription());
    }
}
