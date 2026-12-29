package pt.psoft.g1.psoftg1.bookmanagement.services;

import pt.psoft.g1.psoftg1.bookmanagement.model.Book;

public record BookPayload(String isbn, String title, String genreId, long version) {

    public static BookPayload of(Book book) {
        return new BookPayload(
                book.getIsbn(),
                book.getTitle().toString(),
                book.getGenre().getGenre(),
                versionOf(book));
    }

    private static long versionOf(Book book) {
        if (book.getVersion() != null) {
            return book.getVersion();
        } else {
            return 0L;
        }
    }
}
