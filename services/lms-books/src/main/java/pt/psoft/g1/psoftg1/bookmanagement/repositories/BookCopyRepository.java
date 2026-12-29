package pt.psoft.g1.psoftg1.bookmanagement.repositories;

import java.util.List;
import java.util.Optional;
import pt.psoft.g1.psoftg1.bookmanagement.model.BookCopy;

public interface BookCopyRepository {

    Optional<BookCopy> findByCopyId(String copyId);

    List<BookCopy> findByIsbn(String isbn);

    int countByIsbn(String isbn);

    BookCopy save(BookCopy copy);

    BookCopy saveAndFlush(BookCopy copy);
}
