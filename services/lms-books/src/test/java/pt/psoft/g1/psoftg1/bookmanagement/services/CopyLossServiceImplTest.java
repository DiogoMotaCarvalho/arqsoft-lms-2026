package pt.psoft.g1.psoftg1.bookmanagement.services;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyString;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

import java.util.Optional;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.ArgumentCaptor;
import org.mockito.Captor;
import org.mockito.InjectMocks;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;
import pt.psoft.g1.psoftg1.bookmanagement.model.Book;
import pt.psoft.g1.psoftg1.bookmanagement.model.BookCopy;
import pt.psoft.g1.psoftg1.bookmanagement.model.CopyStatus;
import pt.psoft.g1.psoftg1.bookmanagement.model.Title;
import pt.psoft.g1.psoftg1.bookmanagement.repositories.BookCopyRepository;
import pt.psoft.g1.psoftg1.bookmanagement.repositories.BookRepository;
import pt.psoft.g1.psoftg1.shared.messaging.Outbox;

@ExtendWith(MockitoExtension.class)
class CopyLossServiceImplTest {

    private static final String ISBN = "9782826012092";

    private static final String COPY_ID = ISBN + "-1";

    private static final String SAGA = "saga-1";

    private static final CopyLossCommand COMMAND = new CopyLossCommand(COPY_ID);

    @Captor private ArgumentCaptor<CopyPayload> payload;

    @Mock private BookCopyRepository bookCopyRepository;

    @Mock private BookRepository bookRepository;

    @Mock private Outbox outbox;

    @InjectMocks private CopyLossServiceImpl service;

    @Test
    void ensureLentCopyIsMarkedLostAnnouncedAndConfirmed() {
        BookCopy copy = lentCopy();
        whenCopyIsSaved(copy);

        service.markLost(SAGA, COMMAND);

        assertEquals(CopyStatus.LOST, copy.getStatus());
        verify(outbox)
                .publishEvent(
                        eq("books.copy.status-changed"),
                        eq("CopyStatusChanged"),
                        payload.capture());
        assertEquals("LOST", payload.getValue().status());
        verify(outbox).sendCommand("process.replies", "CopyMarkedLost", SAGA, COMMAND);
    }

    @Test
    void ensureLostCopyCannotBeMarkedLostAgain() {
        BookCopy copy = lentCopy();
        copy.markLost();
        when(bookCopyRepository.findByCopyId(COPY_ID)).thenReturn(Optional.of(copy));

        service.markLost(SAGA, COMMAND);

        verify(outbox)
                .sendCommand(
                        "process.replies",
                        "CommandRejected",
                        SAGA,
                        new CopyLossRejection(
                                "MarkCopyLost", "Copy " + COPY_ID + " is unknown or already lost"));
        verify(bookCopyRepository, never()).saveAndFlush(any());
    }

    @Test
    void ensureUnknownCopyCannotBeMarkedLost() {
        when(bookCopyRepository.findByCopyId(COPY_ID)).thenReturn(Optional.empty());

        service.markLost(SAGA, COMMAND);

        verify(outbox)
                .sendCommand(
                        "process.replies",
                        "CommandRejected",
                        SAGA,
                        new CopyLossRejection(
                                "MarkCopyLost", "Copy " + COPY_ID + " is unknown or already lost"));
    }

    @Test
    void ensureLostCopyIsRestoredAsLentAnnouncedAndConfirmed() {
        BookCopy copy = lentCopy();
        copy.markLost();
        whenCopyIsSaved(copy);

        service.restoreLost(SAGA, COMMAND);

        assertEquals(CopyStatus.LENT, copy.getStatus());
        verify(outbox)
                .publishEvent(
                        eq("books.copy.status-changed"),
                        eq("CopyStatusChanged"),
                        payload.capture());
        assertEquals("LENT", payload.getValue().status());
        verify(outbox).sendCommand("process.replies", "LostCopyRestored", SAGA, COMMAND);
    }

    @Test
    void ensureRestoringACopyThatIsNotLostOnlyConfirms() {
        BookCopy copy = lentCopy();
        when(bookCopyRepository.findByCopyId(COPY_ID)).thenReturn(Optional.of(copy));

        service.restoreLost(SAGA, COMMAND);

        assertEquals(CopyStatus.LENT, copy.getStatus());
        verify(outbox, never()).publishEvent(anyString(), anyString(), any());
        verify(outbox).sendCommand("process.replies", "LostCopyRestored", SAGA, COMMAND);
    }

    @Test
    void ensureUnknownCopyCannotBeRestored() {
        when(bookCopyRepository.findByCopyId(COPY_ID)).thenReturn(Optional.empty());

        service.restoreLost(SAGA, COMMAND);

        verify(outbox)
                .sendCommand(
                        "process.replies",
                        "CommandRejected",
                        SAGA,
                        new CopyLossRejection(
                                "RestoreLostCopy", "Copy " + COPY_ID + " is unknown"));
    }

    private void whenCopyIsSaved(BookCopy copy) {
        Book book = mock(Book.class);
        when(book.getTitle()).thenReturn(new Title("O Inspetor Max"));
        when(bookCopyRepository.findByCopyId(COPY_ID)).thenReturn(Optional.of(copy));
        when(bookCopyRepository.saveAndFlush(copy)).thenReturn(copy);
        when(bookRepository.findByIsbn(ISBN)).thenReturn(Optional.of(book));
    }

    private static BookCopy lentCopy() {
        BookCopy copy = new BookCopy(ISBN, 1);
        copy.lendFor("2026/1");
        return copy;
    }
}
