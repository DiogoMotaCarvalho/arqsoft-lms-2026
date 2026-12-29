package pt.psoft.g1.psoftg1.bookmanagement.services;

import static pt.psoft.g1.psoftg1.bookmanagement.services.CopyLossMessages.COMMAND_REJECTED;
import static pt.psoft.g1.psoftg1.bookmanagement.services.CopyLossMessages.COPY_MARKED_LOST;
import static pt.psoft.g1.psoftg1.bookmanagement.services.CopyLossMessages.LOST_COPY_RESTORED;
import static pt.psoft.g1.psoftg1.bookmanagement.services.CopyLossMessages.MARK_COPY_LOST;
import static pt.psoft.g1.psoftg1.bookmanagement.services.CopyLossMessages.REPLIES_KEY;
import static pt.psoft.g1.psoftg1.bookmanagement.services.CopyLossMessages.RESTORE_LOST_COPY;

import java.util.Optional;
import java.util.function.Consumer;
import lombok.RequiredArgsConstructor;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import pt.psoft.g1.psoftg1.bookmanagement.model.Book;
import pt.psoft.g1.psoftg1.bookmanagement.model.BookCopy;
import pt.psoft.g1.psoftg1.bookmanagement.repositories.BookCopyRepository;
import pt.psoft.g1.psoftg1.bookmanagement.repositories.BookRepository;
import pt.psoft.g1.psoftg1.exceptions.NotFoundException;
import pt.psoft.g1.psoftg1.shared.messaging.Outbox;

@Service
@RequiredArgsConstructor
public class CopyLossServiceImpl implements CopyLossService {

    private final BookCopyRepository bookCopyRepository;

    private final BookRepository bookRepository;

    private final Outbox outbox;

    @Override
    @Transactional
    public void markLost(String sagaId, CopyLossCommand command) {
        Optional<BookCopy> copy = bookCopyRepository.findByCopyId(command.copyId());
        if (copy.isPresent() && !copy.get().isLost()) {
            change(copy.get(), BookCopy::markLost);
            reply(sagaId, COPY_MARKED_LOST, command);
        } else {
            reject(
                    sagaId,
                    MARK_COPY_LOST,
                    "Copy " + command.copyId() + " is unknown or already lost");
        }
    }

    @Override
    @Transactional
    public void restoreLost(String sagaId, CopyLossCommand command) {
        Optional<BookCopy> copy = bookCopyRepository.findByCopyId(command.copyId());
        if (copy.isPresent()) {
            restoreExisting(sagaId, copy.get(), command);
        } else {
            reject(sagaId, RESTORE_LOST_COPY, "Copy " + command.copyId() + " is unknown");
        }
    }

    private void restoreExisting(String sagaId, BookCopy copy, CopyLossCommand command) {
        if (copy.isLost()) {
            change(copy, BookCopy::restoreLost);
            reply(sagaId, LOST_COPY_RESTORED, command);
        } else {
            reply(sagaId, LOST_COPY_RESTORED, command);
        }
    }

    private void change(BookCopy copy, Consumer<BookCopy> transition) {
        transition.accept(copy);
        BookCopy saved = bookCopyRepository.saveAndFlush(copy);
        outbox.publishEvent(
                "books.copy.status-changed",
                "CopyStatusChanged",
                CopyPayload.of(saved, requireBook(saved.getIsbn())));
    }

    private Book requireBook(String isbn) {
        return bookRepository
                .findByIsbn(isbn)
                .orElseThrow(() -> new NotFoundException(Book.class, isbn));
    }

    private void reply(String sagaId, String type, CopyLossCommand command) {
        outbox.sendCommand(REPLIES_KEY, type, sagaId, command);
    }

    private void reject(String sagaId, String command, String reason) {
        outbox.sendCommand(
                REPLIES_KEY, COMMAND_REJECTED, sagaId, new CopyLossRejection(command, reason));
    }
}
