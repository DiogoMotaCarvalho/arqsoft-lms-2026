package pt.psoft.g1.psoftg1.bookmanagement.services;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.times;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

import java.util.List;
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
import pt.psoft.g1.psoftg1.exceptions.NotFoundException;
import pt.psoft.g1.psoftg1.shared.messaging.Outbox;

@ExtendWith(MockitoExtension.class)
class BookCopyServiceImplTest {

    private static final String ISBN = "9782826012092";

    private static final String TITLE = "O Inspetor Max";

    @Captor private ArgumentCaptor<CopyPayload> payload;

    @Mock private BookRepository bookRepository;

    @Mock private BookCopyRepository bookCopyRepository;

    @Mock private Outbox outbox;

    @InjectMocks private BookCopyServiceImpl service;

    @Test
    void ensureCopyIsCreatedWithNextSequenceOfTheBook() {
        Book book = book();
        when(bookRepository.findByIsbn(ISBN)).thenReturn(Optional.of(book));
        when(bookCopyRepository.countByIsbn(ISBN)).thenReturn(2);
        when(bookCopyRepository.saveAndFlush(any(BookCopy.class)))
                .thenAnswer(call -> call.getArgument(0));

        BookCopy copy = service.create(ISBN);

        assertEquals(ISBN + "-3", copy.getCopyId());
        assertEquals(CopyStatus.AVAILABLE, copy.getStatus());
    }

    @Test
    void ensureCreatedCopyIsAnnouncedWithItsTitle() {
        Book book = book();
        when(bookRepository.findByIsbn(ISBN)).thenReturn(Optional.of(book));
        when(bookCopyRepository.countByIsbn(ISBN)).thenReturn(0);
        when(bookCopyRepository.saveAndFlush(any(BookCopy.class)))
                .thenAnswer(call -> call.getArgument(0));

        service.create(ISBN);

        verify(outbox).publishEvent(eq("books.copy.created"), eq("CopyCreated"), payload.capture());
        assertEquals(ISBN + "-1", payload.getValue().copyId());
        assertEquals(TITLE, payload.getValue().title());
        assertEquals("AVAILABLE", payload.getValue().status());
    }

    @Test
    void ensureCopyOfUnknownBookIsRejected() {
        when(bookRepository.findByIsbn(ISBN)).thenReturn(Optional.empty());

        assertThrows(NotFoundException.class, () -> service.create(ISBN));
        verify(bookCopyRepository, never()).saveAndFlush(any(BookCopy.class));
        verify(outbox, never()).publishEvent(any(), any(), any());
    }

    @Test
    void ensureLentCopyChangesStatusAndIsAnnounced() {
        BookCopy copy = new BookCopy(ISBN, 1);
        when(bookCopyRepository.findByCopyId(ISBN + "-1")).thenReturn(Optional.of(copy));
        Book book = book();
        when(bookRepository.findByIsbn(ISBN)).thenReturn(Optional.of(book));
        when(bookCopyRepository.saveAndFlush(copy)).thenReturn(copy);

        service.lend(ISBN + "-1", "2026/1");

        assertEquals(CopyStatus.LENT, copy.getStatus());
        verify(outbox)
                .publishEvent(
                        eq("books.copy.status-changed"),
                        eq("CopyStatusChanged"),
                        payload.capture());
        assertEquals("LENT", payload.getValue().status());
    }

    @Test
    void ensureReturnedCopyBecomesAvailableAgain() {
        BookCopy copy = new BookCopy(ISBN, 1);
        copy.lendFor("2026/1");
        when(bookCopyRepository.findByCopyId(ISBN + "-1")).thenReturn(Optional.of(copy));
        Book book = book();
        when(bookRepository.findByIsbn(ISBN)).thenReturn(Optional.of(book));
        when(bookCopyRepository.saveAndFlush(copy)).thenReturn(copy);

        service.giveBack(ISBN + "-1", "2026/1");

        assertEquals(CopyStatus.AVAILABLE, copy.getStatus());
        verify(outbox)
                .publishEvent(
                        eq("books.copy.status-changed"),
                        eq("CopyStatusChanged"),
                        payload.capture());
        assertEquals("AVAILABLE", payload.getValue().status());
    }

    @Test
    void ensureCopyAlreadyInTheTargetStatusIsLeftUnchanged() {
        BookCopy copy = new BookCopy(ISBN, 1);
        copy.lendFor("2026/1");
        when(bookCopyRepository.findByCopyId(ISBN + "-1")).thenReturn(Optional.of(copy));

        service.lend(ISBN + "-1", "2026/1");

        assertEquals(CopyStatus.LENT, copy.getStatus());
        verify(bookCopyRepository, never()).saveAndFlush(any(BookCopy.class));
        verify(outbox, never()).publishEvent(any(), any(), any());
    }

    @Test
    void ensureCreationArrivingAfterItsReturnIsNotAnnounced() {
        BookCopy copy = new BookCopy(ISBN, 1);
        when(bookCopyRepository.findByCopyId(ISBN + "-1")).thenReturn(Optional.of(copy));

        service.giveBack(ISBN + "-1", "2026/7");
        service.lend(ISBN + "-1", "2026/7");

        assertEquals(CopyStatus.AVAILABLE, copy.getStatus());
        verify(bookCopyRepository, times(2)).save(copy);
        verify(outbox, never()).publishEvent(any(), any(), any());
    }

    @Test
    void ensureStatusChangeOfUnknownCopyIsRejected() {
        when(bookCopyRepository.findByCopyId(ISBN + "-9")).thenReturn(Optional.empty());

        assertThrows(NotFoundException.class, () -> service.lend(ISBN + "-9", "2026/1"));
    }

    @Test
    void ensureCopiesOfBookAreListed() {
        BookCopy copy = new BookCopy(ISBN, 1);
        when(bookRepository.findByIsbn(ISBN)).thenReturn(Optional.of(mock(Book.class)));
        when(bookCopyRepository.findByIsbn(ISBN)).thenReturn(List.of(copy));

        assertEquals(List.of(copy), service.findByIsbn(ISBN));
    }

    @Test
    void ensureCopiesOfUnknownBookAreRejected() {
        when(bookRepository.findByIsbn(ISBN)).thenReturn(Optional.empty());

        assertThrows(NotFoundException.class, () -> service.findByIsbn(ISBN));
    }

    private static Book book() {
        Book book = mock(Book.class);
        when(book.getTitle()).thenReturn(new Title(TITLE));
        return book;
    }
}
