package pt.psoft.g1.psoftg1.bookmanagement.services;

import jakarta.persistence.EntityManager;
import java.util.List;
import lombok.RequiredArgsConstructor;
import org.springframework.stereotype.Component;
import org.springframework.transaction.annotation.Propagation;
import org.springframework.transaction.annotation.Transactional;
import pt.psoft.g1.psoftg1.bookmanagement.model.Book;
import pt.psoft.g1.psoftg1.shared.messaging.Outbox;

@Component
@RequiredArgsConstructor
public class BookAnnouncer {

    private final Outbox outbox;

    private final EntityManager entityManager;

    @Transactional(propagation = Propagation.MANDATORY)
    public void created(Book book) {
        entityManager.flush();
        outbox.publishEvent("books.book.created", "BookCreated", BookPayload.of(book));
    }

    @Transactional(propagation = Propagation.MANDATORY)
    public void updated(List<Book> books) {
        entityManager.flush();
        books.forEach(
                book ->
                        outbox.publishEvent(
                                "books.book.updated", "BookUpdated", BookPayload.of(book)));
    }
}
