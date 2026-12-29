package pt.psoft.g1.psoftg1.bookmanagement.services;

import java.util.List;
import java.util.function.Consumer;
import lombok.RequiredArgsConstructor;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import pt.psoft.g1.psoftg1.bookmanagement.model.Book;
import pt.psoft.g1.psoftg1.bookmanagement.model.BookCopy;
import pt.psoft.g1.psoftg1.bookmanagement.model.CopyStatus;
import pt.psoft.g1.psoftg1.bookmanagement.repositories.BookCopyRepository;
import pt.psoft.g1.psoftg1.bookmanagement.repositories.BookRepository;
import pt.psoft.g1.psoftg1.exceptions.NotFoundException;
import pt.psoft.g1.psoftg1.shared.messaging.Outbox;

@Service
@RequiredArgsConstructor
public class BookCopyServiceImpl implements BookCopyService {

    private final BookRepository bookRepository;

    private final BookCopyRepository bookCopyRepository;

    private final Outbox outbox;

    @Override
    @Transactional
    public BookCopy create(String isbn) {
        Book book = requireBook(isbn);
        int sequence = bookCopyRepository.countByIsbn(isbn) + 1;
        BookCopy copy = bookCopyRepository.saveAndFlush(new BookCopy(isbn, sequence));
        outbox.publishEvent("books.copy.created", "CopyCreated", CopyPayload.of(copy, book));
        return copy;
    }

    @Override
    public List<BookCopy> findByIsbn(String isbn) {
        requireBook(isbn);
        return bookCopyRepository.findByIsbn(isbn);
    }

    @Override
    @Transactional
    public void lend(String copyId) {
        changeStatus(copyId, CopyStatus.LENT, BookCopy::lend);
    }

    @Override
    @Transactional
    public void giveBack(String copyId) {
        changeStatus(copyId, CopyStatus.AVAILABLE, BookCopy::giveBack);
    }

    private void changeStatus(String copyId, CopyStatus target, Consumer<BookCopy> transition) {
        BookCopy copy =
                bookCopyRepository
                        .findByCopyId(copyId)
                        .orElseThrow(() -> new NotFoundException(BookCopy.class, copyId));
        if (copy.getStatus() != target) {
            transition.accept(copy);
            BookCopy saved = bookCopyRepository.saveAndFlush(copy);
            outbox.publishEvent(
                    "books.copy.status-changed",
                    "CopyStatusChanged",
                    CopyPayload.of(saved, requireBook(saved.getIsbn())));
        }
    }

    private Book requireBook(String isbn) {
        return bookRepository
                .findByIsbn(isbn)
                .orElseThrow(() -> new NotFoundException(Book.class, isbn));
    }
}
