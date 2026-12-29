package pt.psoft.g1.psoftg1.bookmanagement.services;

import static org.mockito.Mockito.inOrder;

import jakarta.persistence.EntityManager;
import java.util.List;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.InOrder;
import org.mockito.InjectMocks;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;
import pt.psoft.g1.psoftg1.authormanagement.model.Author;
import pt.psoft.g1.psoftg1.bookmanagement.model.Book;
import pt.psoft.g1.psoftg1.genremanagement.model.Genre;
import pt.psoft.g1.psoftg1.shared.messaging.Outbox;

@ExtendWith(MockitoExtension.class)
class BookAnnouncerTest {

    @Mock private Outbox outbox;

    @Mock private EntityManager entityManager;

    @InjectMocks private BookAnnouncer announcer;

    private final Book book =
            new Book(
                    "9782826012092",
                    "Encantos de contar",
                    null,
                    new Genre("Fantasia"),
                    List.of(new Author("Ana", "Bio", null)),
                    null);

    @Test
    void ensureCreatedBookIsAnnouncedWithItsGenreAfterAFlush() {
        announcer.created(book);

        InOrder order = inOrder(entityManager, outbox);
        order.verify(entityManager).flush();
        order.verify(outbox)
                .publishEvent(
                        "books.book.created",
                        "BookCreated",
                        new BookPayload(
                                "9782826012092",
                                "Encantos de contar",
                                "Fantasia",
                                List.of("Ana"),
                                null,
                                0L));
    }

    @Test
    void ensureUpdatedBooksAreAnnouncedWithTheirGenreAfterOneFlush() {
        announcer.updated(List.of(book));

        InOrder order = inOrder(entityManager, outbox);
        order.verify(entityManager).flush();
        order.verify(outbox)
                .publishEvent(
                        "books.book.updated",
                        "BookUpdated",
                        new BookPayload(
                                "9782826012092",
                                "Encantos de contar",
                                "Fantasia",
                                List.of("Ana"),
                                null,
                                0L));
    }
}
