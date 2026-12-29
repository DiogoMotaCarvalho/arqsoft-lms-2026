package pt.psoft.g1.psoftg1.bookmanagement.services;

import java.util.List;
import pt.psoft.g1.psoftg1.authormanagement.model.Author;
import pt.psoft.g1.psoftg1.bookmanagement.model.Book;

public record BookPayload(
        String isbn,
        String title,
        String genre,
        List<String> authors,
        String description,
        long version) {

    public static BookPayload of(Book book) {
        return new BookPayload(
                book.getIsbn(),
                book.getTitle().toString(),
                book.getGenre().getGenre(),
                book.getAuthors().stream().map(Author::getName).toList(),
                book.getDescription(),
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
