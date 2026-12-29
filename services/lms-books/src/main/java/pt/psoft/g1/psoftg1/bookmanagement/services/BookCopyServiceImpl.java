package pt.psoft.g1.psoftg1.bookmanagement.services;

import java.util.List;
import lombok.RequiredArgsConstructor;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import pt.psoft.g1.psoftg1.bookmanagement.model.Book;
import pt.psoft.g1.psoftg1.bookmanagement.model.BookCopy;
import pt.psoft.g1.psoftg1.bookmanagement.repositories.BookCopyRepository;
import pt.psoft.g1.psoftg1.bookmanagement.repositories.BookRepository;
import pt.psoft.g1.psoftg1.exceptions.NotFoundException;

@Service
@RequiredArgsConstructor
public class BookCopyServiceImpl implements BookCopyService {

    private final BookRepository bookRepository;

    private final BookCopyRepository bookCopyRepository;

    @Override
    @Transactional
    public BookCopy create(String isbn) {
        requireBook(isbn);
        int sequence = bookCopyRepository.countByIsbn(isbn) + 1;
        return bookCopyRepository.save(new BookCopy(isbn, sequence));
    }

    @Override
    public List<BookCopy> findByIsbn(String isbn) {
        requireBook(isbn);
        return bookCopyRepository.findByIsbn(isbn);
    }

    private Book requireBook(String isbn) {
        return bookRepository
                .findByIsbn(isbn)
                .orElseThrow(() -> new NotFoundException(Book.class, isbn));
    }
}
