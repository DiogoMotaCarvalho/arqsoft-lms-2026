package pt.psoft.g1.psoftg1.bookmanagement.services;

import java.util.List;
import pt.psoft.g1.psoftg1.bookmanagement.model.BookCopy;

public interface BookCopyService {

    BookCopy create(String isbn);

    List<BookCopy> findByIsbn(String isbn);

    void lend(String copyId, String lendingNumber);

    void giveBack(String copyId, String lendingNumber);
}
