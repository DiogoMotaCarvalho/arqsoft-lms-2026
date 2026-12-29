package pt.psoft.g1.psoftg1.bookmanagement.services;

import pt.psoft.g1.psoftg1.bookmanagement.model.Book;
import pt.psoft.g1.psoftg1.bookmanagement.model.BookCopy;

public record CopyPayload(String copyId, String isbn, String title, String status, long version) {

    public static CopyPayload of(BookCopy copy, Book book) {
        return new CopyPayload(
                copy.getCopyId(),
                copy.getIsbn(),
                book.getTitle().toString(),
                copy.getStatus().name(),
                versionOf(copy));
    }

    private static long versionOf(BookCopy copy) {
        if (copy.getVersion() != null) {
            return copy.getVersion();
        } else {
            return 0L;
        }
    }
}
