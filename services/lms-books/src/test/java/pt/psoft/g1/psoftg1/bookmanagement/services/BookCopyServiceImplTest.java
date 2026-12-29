package pt.psoft.g1.psoftg1.bookmanagement.services;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

import java.util.List;
import java.util.Optional;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.InjectMocks;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;
import pt.psoft.g1.psoftg1.bookmanagement.model.Book;
import pt.psoft.g1.psoftg1.bookmanagement.model.BookCopy;
import pt.psoft.g1.psoftg1.bookmanagement.model.CopyStatus;
import pt.psoft.g1.psoftg1.bookmanagement.repositories.BookCopyRepository;
import pt.psoft.g1.psoftg1.bookmanagement.repositories.BookRepository;
import pt.psoft.g1.psoftg1.exceptions.NotFoundException;

@ExtendWith(MockitoExtension.class)
class BookCopyServiceImplTest {

    private static final String ISBN = "9782826012092";

    @Mock private BookRepository bookRepository;

    @Mock private BookCopyRepository bookCopyRepository;

    @InjectMocks private BookCopyServiceImpl service;

    @Test
    void ensureCopyIsCreatedWithNextSequenceOfTheBook() {
        when(bookRepository.findByIsbn(ISBN)).thenReturn(Optional.of(mock(Book.class)));
        when(bookCopyRepository.countByIsbn(ISBN)).thenReturn(2);
        when(bookCopyRepository.save(any(BookCopy.class))).thenAnswer(call -> call.getArgument(0));

        BookCopy copy = service.create(ISBN);

        assertEquals(ISBN + "-3", copy.getCopyId());
        assertEquals(CopyStatus.AVAILABLE, copy.getStatus());
    }

    @Test
    void ensureCopyOfUnknownBookIsRejected() {
        when(bookRepository.findByIsbn(ISBN)).thenReturn(Optional.empty());

        assertThrows(NotFoundException.class, () -> service.create(ISBN));
        verify(bookCopyRepository, never()).save(any(BookCopy.class));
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
}
