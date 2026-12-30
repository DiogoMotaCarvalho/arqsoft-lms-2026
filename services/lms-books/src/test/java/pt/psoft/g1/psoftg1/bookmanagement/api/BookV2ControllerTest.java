package pt.psoft.g1.psoftg1.bookmanagement.api;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.mockito.Mockito.when;

import java.util.List;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.InjectMocks;
import org.mockito.Mock;
import org.mockito.Spy;
import org.mockito.junit.jupiter.MockitoExtension;
import org.springframework.http.HttpStatus;
import org.springframework.mock.web.MockHttpServletRequest;
import org.springframework.test.util.ReflectionTestUtils;
import org.springframework.web.context.request.RequestContextHolder;
import org.springframework.web.context.request.ServletRequestAttributes;
import pt.psoft.g1.psoftg1.authormanagement.model.Author;
import pt.psoft.g1.psoftg1.bookmanagement.model.Book;
import pt.psoft.g1.psoftg1.bookmanagement.services.BookService;
import pt.psoft.g1.psoftg1.genremanagement.model.Genre;

@ExtendWith(MockitoExtension.class)
class BookV2ControllerTest {
    private static final String ISBN = "9782826012092";

    private static final String GENRE = "Infantil";

    @Mock private BookService bookService;

    @Spy private BookViewMapper bookViewMapper = new BookViewMapperImpl();

    @InjectMocks private BookV2Controller controller;

    private final Book book =
            new Book(
                    ISBN,
                    "O Inspetor Max",
                    "Um cão detetive",
                    new Genre(GENRE),
                    List.of(new Author("Manuel Antonio Pina", "Poeta", null)),
                    null);

    @BeforeEach
    void setUp() {
        RequestContextHolder.setRequestAttributes(
                new ServletRequestAttributes(new MockHttpServletRequest()));
        ReflectionTestUtils.setField(book, "version", 3L);
    }

    @AfterEach
    void tearDown() {
        RequestContextHolder.resetRequestAttributes();
    }

    @Test
    void ensureV2ReturnsTheGenreAsGenreNameWithTheEtag() {
        when(bookService.findByIsbn(ISBN)).thenReturn(book);

        var response = controller.findByIsbn(ISBN);

        assertEquals(HttpStatus.OK, response.getStatusCode());
        assertEquals("\"3\"", response.getHeaders().getETag());
        assertEquals(GENRE, response.getBody().getGenreName());
        assertEquals(ISBN, response.getBody().getIsbn());
        assertEquals(List.of("Manuel Antonio Pina"), response.getBody().getAuthors());
    }

    @Test
    void ensureV1ViewKeepsTheGenreField() {
        assertEquals(GENRE, bookViewMapper.toBookView(book).getGenre());
    }
}
